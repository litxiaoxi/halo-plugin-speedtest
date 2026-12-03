const WARMUP_MS = 1000;
const SAMPLE_MS = 100;
// A 100ms window is dominated by TCP bursts and browser buffering, which makes
// the gauge jump between wildly different values. Two seconds tracks the real
// link capacity while still reacting within a 10-second test.
const RATE_WINDOW_MS = 2000;
// XHR upload progress arrives in socket-buffer bursts, so uploads need a
// wider window to settle on the real link rate.
const UPLOAD_WINDOW_MS = 4000;
const RANDOM_BLOCK = 64 * 1024;

export class SpeedTestError extends Error {
  constructor(code, message, details = {}) {
    super(message);
    this.name = "SpeedTestError";
    this.code = code;
    this.status = details.status ?? 0;
    this.retryAfter = details.retryAfter ?? 0;
  }
}

export async function runSpeedTest(config, callbacks = {}, externalSignal) {
  const controller = new AbortController();
  const abort = () => controller.abort();
  if (externalSignal?.aborted) {
    controller.abort();
  } else {
    externalSignal?.addEventListener("abort", abort, { once: true });
  }

  const signal = controller.signal;

  try {
    callbacks.onPhase?.("ping");
    const ping = await measurePing(config, callbacks, signal);
    callbacks.onMetric?.("ping", ping.latencyMs);
    callbacks.onMetric?.("jitter", ping.jitterMs);

    callbacks.onPhase?.("download");
    const download = await measureDownload(config, callbacks, signal);
    callbacks.onMetric?.("download", download.mbps);

    callbacks.onPhase?.("upload");
    const upload = await measureUpload(config, callbacks, signal);
    callbacks.onMetric?.("upload", upload.mbps);

    const result = {
      ping: ping.latencyMs,
      jitter: ping.jitterMs,
      download: download.mbps,
      upload: upload.mbps,
      downloadPeak: download.peakMbps,
      uploadPeak: upload.peakMbps,
    };

    callbacks.onPhase?.("complete");
    callbacks.onComplete?.(result);
    return result;
  } catch (error) {
    if (signal.aborted) {
      throw new SpeedTestError("cancelled", "测试已取消");
    }
    if (error instanceof SpeedTestError) {
      throw error;
    }
    throw new SpeedTestError("unknown", "测速失败，请稍后重试");
  } finally {
    externalSignal?.removeEventListener("abort", abort);
  }
}

async function measurePing(config, callbacks, signal) {
  const total = Math.max(3, config.pingSamples || 10);
  const samples = [];

  for (let index = 0; index < total; index += 1) {
    if (signal.aborted) {
      throw new SpeedTestError("cancelled", "测试已取消");
    }

    const startedAt = performance.now();
    let response;
    try {
      response = await fetch(
        `${config.apiBase}/ping?ts=${Date.now()}-${index}`,
        {
          cache: "no-store",
          credentials: "same-origin",
          signal,
        }
      );
    } catch (error) {
      if (signal.aborted) {
        throw new SpeedTestError("cancelled", "测试已取消");
      }
      throw new SpeedTestError("network_error", "无法连接测速服务器");
    }

    // Record when the response headers arrive so reading the (empty) body does
    // not inflate the measured round trip.
    const elapsedMs = performance.now() - startedAt;

    if (!response.ok) {
      throw await responseError(response);
    }
    await response.arrayBuffer();

    samples.push(elapsedMs);
    callbacks.onProgress?.({
      phase: "ping",
      index: index + 1,
      total,
      progress: (index + 1) / total,
      elapsedMs,
    });
  }

  const usable = samples.length > 4 ? samples.slice(2) : samples;
  return {
    latencyMs: round1(median(usable)),
    jitterMs: round1(meanAbsoluteDiff(usable)),
    samples,
  };
}

async function measureDownload(config, callbacks, signal) {
  const durationMs = Math.max(1, config.testDurationSeconds) * 1000;
  const connections = adaptiveConnections(config.connections);
  const internal = new AbortController();
  const abortInternal = () => internal.abort();

  if (signal.aborted) {
    abortInternal();
  } else {
    signal.addEventListener("abort", abortInternal, { once: true });
  }

  const now = performance.now();
  const state = {
    startedAt: now,
    deadline: now + durationMs,
    totalBytes: 0,
    warmupBytes: 0,
    warmupEnd: 0,
    history: [],
    peakMbps: 0,
  };

  const sampleTimer = setInterval(() => sampleDownload(state, callbacks), SAMPLE_MS);
  const deadlineTimer = setTimeout(() => internal.abort(), durationMs);

  try {
    await Promise.all(
      Array.from({ length: connections }, (_, index) =>
        downloadWorker(index, config, state, internal.signal)
      )
    );
  } catch (error) {
    if (signal.aborted) {
      throw new SpeedTestError("cancelled", "测试已取消");
    }
    if (!internal.signal.aborted) {
      throw error;
    }
  } finally {
    clearInterval(sampleTimer);
    clearTimeout(deadlineTimer);
    internal.abort();
    signal.removeEventListener("abort", abortInternal);
  }

  if (signal.aborted) {
    throw new SpeedTestError("cancelled", "测试已取消");
  }

  sampleDownload(state, callbacks, true);
  const endedAt = performance.now();
  const warmupEnd = state.warmupEnd || state.startedAt;
  const measuredBytes = Math.max(0, state.totalBytes - state.warmupBytes);
  const measuredMs = Math.max(1, endedAt - warmupEnd);
  return {
    mbps: round1((measuredBytes * 8) / (measuredMs / 1000) / 1e6),
    bytes: state.totalBytes,
    peakMbps: round1(state.peakMbps),
  };
}

function sampleDownload(state, callbacks, force = false) {
  const now = performance.now();
  if (!force && now >= state.deadline) {
    return;
  }
  if (!force && !state.warmupEnd && now - state.startedAt >= WARMUP_MS) {
    state.warmupEnd = now;
    state.warmupBytes = state.totalBytes;
  }

  const instantMbps = windowedMbps(
    state.history, now, state.totalBytes, RATE_WINDOW_MS);
  // Keep partial-window noise out of the peak shown in the chart header.
  if (now - state.startedAt >= WARMUP_MS + RATE_WINDOW_MS) {
    state.peakMbps = Math.max(state.peakMbps, instantMbps);
  }

  callbacks.onProgress?.({
    phase: "download",
    instantMbps,
    totalBytes: state.totalBytes,
    elapsedMs: now - state.startedAt,
    progress: Math.min(1, (now - state.startedAt) / (state.deadline - state.startedAt)),
    peakMbps: state.peakMbps,
  });
}

async function downloadWorker(index, config, state, signal) {
  while (!signal.aborted && performance.now() < state.deadline) {
    const url = `${config.apiBase}/download?bytes=${config.maxDownloadBytes}`
      + `&w=${index}&ts=${Date.now()}`;

    let response;
    try {
      response = await fetch(url, {
        cache: "no-store",
        credentials: "same-origin",
        signal,
      });
    } catch (error) {
      if (signal.aborted) {
        return;
      }
      throw new SpeedTestError("network_error", "下载测试连接失败");
    }

    if (!response.ok) {
      throw await responseError(response);
    }

    if (!response.body || typeof response.body.getReader !== "function") {
      await xhrDownload(url, state, signal);
      continue;
    }

    const reader = response.body.getReader();
    try {
      while (!signal.aborted) {
        const { done, value } = await reader.read();
        if (done) {
          break;
        }
        if (value) {
          state.totalBytes += value.byteLength;
        }
        if (performance.now() >= state.deadline) {
          await reader.cancel().catch(() => {});
          break;
        }
      }
    } catch (error) {
      if (signal.aborted) {
        return;
      }
      throw error;
    } finally {
      reader.releaseLock?.();
    }
  }
}

function xhrDownload(url, state, signal) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    const baseBytes = state.totalBytes;
    let settled = false;

    const finish = (error) => {
      if (settled) {
        return;
      }
      settled = true;
      signal.removeEventListener("abort", onAbort);
      if (error) {
        reject(error);
      } else {
        resolve();
      }
    };

    const onAbort = () => xhr.abort();

    xhr.open("GET", url, true);
    xhr.responseType = "arraybuffer";
    xhr.onprogress = (event) => {
      if (event.lengthComputable) {
        state.totalBytes = baseBytes + event.loaded;
      }
      if (performance.now() >= state.deadline) {
        xhr.abort();
      }
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        finish();
      } else {
        finish(httpError(xhr.status, xhr.getResponseHeader("Retry-After")));
      }
    };
    xhr.onerror = () => finish(new SpeedTestError("network_error", "下载测试连接失败"));
    xhr.onabort = () => finish();
    signal.addEventListener("abort", onAbort, { once: true });
    xhr.send();
  });
}

async function measureUpload(config, callbacks, signal) {
  const durationMs = Math.max(1, config.testDurationSeconds) * 1000;
  const connections = adaptiveConnections(config.connections);
  const blob = buildRandomBlob(config.maxUploadBytes);
  const internal = new AbortController();
  const abortInternal = () => internal.abort();

  if (signal.aborted) {
    abortInternal();
  } else {
    signal.addEventListener("abort", abortInternal, { once: true });
  }

  const now = performance.now();
  const state = {
    startedAt: now,
    deadline: now + durationMs,
    completedBytes: 0,
    activeBytes: 0,
    warmupTotal: 0,
    warmupEnd: 0,
    history: [],
    peakMbps: 0,
    total() {
      return this.completedBytes + this.activeBytes;
    },
  };

  const sampleTimer = setInterval(() => sampleUpload(state, callbacks), SAMPLE_MS);
  const deadlineTimer = setTimeout(() => internal.abort(), durationMs);

  try {
    await Promise.all(
      Array.from({ length: connections }, (_, index) =>
        uploadWorker(index, config, blob, state, internal.signal)
      )
    );
  } catch (error) {
    if (signal.aborted) {
      throw new SpeedTestError("cancelled", "测试已取消");
    }
    if (!internal.signal.aborted) {
      throw error;
    }
  } finally {
    clearInterval(sampleTimer);
    clearTimeout(deadlineTimer);
    internal.abort();
    signal.removeEventListener("abort", abortInternal);
  }

  if (signal.aborted) {
    throw new SpeedTestError("cancelled", "测试已取消");
  }

  sampleUpload(state, callbacks, true);
  const endedAt = performance.now();
  const warmupEnd = state.warmupEnd || state.startedAt;
  const measuredBytes = Math.max(0, state.total() - state.warmupTotal);
  const measuredMs = Math.max(1, endedAt - warmupEnd);
  return {
    mbps: round1((measuredBytes * 8) / (measuredMs / 1000) / 1e6),
    bytes: state.total(),
    peakMbps: round1(state.peakMbps),
  };
}

function sampleUpload(state, callbacks, force = false) {
  const now = performance.now();
  if (!force && now >= state.deadline) {
    return;
  }
  if (!force && !state.warmupEnd && now - state.startedAt >= WARMUP_MS) {
    state.warmupEnd = now;
    state.warmupTotal = state.total();
  }

  const total = state.total();
  // Upload progress events arrive in batches, so the rate is computed between
  // event timestamps instead of between arbitrary 100ms ticks.
  const instantMbps = eventWindowedMbps(state.history, UPLOAD_WINDOW_MS);
  // XHR upload progress measures bytes handed to the socket buffer, so the
  // first samples burst far above the line rate. Only trust the peak once the
  // window is full.
  if (now - state.startedAt >= WARMUP_MS + UPLOAD_WINDOW_MS) {
    state.peakMbps = Math.max(state.peakMbps, instantMbps);
  }

  callbacks.onProgress?.({
    phase: "upload",
    instantMbps,
    totalBytes: total,
    elapsedMs: now - state.startedAt,
    progress: Math.min(1, (now - state.startedAt) / (state.deadline - state.startedAt)),
    peakMbps: state.peakMbps,
  });
}

function uploadWorker(index, config, blob, state, signal) {
  return new Promise((resolve, reject) => {
    const worker = { loaded: 0 };
    let settled = false;

    const finish = (error) => {
      if (settled) {
        return;
      }
      settled = true;
      state.activeBytes -= worker.loaded;
      worker.loaded = 0;
      if (error) {
        reject(error);
      } else {
        resolve();
      }
    };

    const send = () => {
      if (signal.aborted || performance.now() >= state.deadline) {
        finish();
        return;
      }

      const xhr = new XMLHttpRequest();
      const onAbort = () => xhr.abort();
      let cleanedUp = false;
      const cleanup = () => {
        if (cleanedUp) {
          return;
        }
        cleanedUp = true;
        signal.removeEventListener("abort", onAbort);
      };

      xhr.open(
        "POST",
        `${config.apiBase}/upload?w=${index}&ts=${Date.now()}`,
        true
      );
      xhr.setRequestHeader("Content-Type", "application/octet-stream");
      xhr.upload.onprogress = (event) => {
        if (!event.lengthComputable) {
          return;
        }
        const delta = event.loaded - worker.loaded;
        worker.loaded = event.loaded;
        state.activeBytes += delta;
        recordUploadEvent(state);
      };
      xhr.onload = () => {
        cleanup();
        if (xhr.status >= 200 && xhr.status < 300) {
          state.activeBytes -= worker.loaded;
          worker.loaded = 0;
          state.completedBytes += uploadedBytes(xhr.responseText, blob.size);
          recordUploadEvent(state);
          send();
        } else {
          finish(httpError(xhr.status, xhr.getResponseHeader("Retry-After")));
        }
      };
      xhr.onerror = () => {
        cleanup();
        finish(new SpeedTestError("network_error", "上传测试连接失败"));
      };
      xhr.onabort = () => {
        cleanup();
        state.completedBytes += worker.loaded;
        state.activeBytes -= worker.loaded;
        worker.loaded = 0;
        finish();
      };

      signal.addEventListener("abort", onAbort, { once: true });
      xhr.send(blob);
    };

    send();
  });
}

function buildRandomBlob(size) {
  const total = Math.max(1, Math.min(size, 128 * 1024 * 1024));
  const parts = [];
  let remaining = total;

  while (remaining > 0) {
    const length = Math.min(1024 * 1024, remaining);
    const bytes = new Uint8Array(length);
    fillRandom(bytes);
    parts.push(bytes);
    remaining -= length;
  }

  return new Blob(parts, { type: "application/octet-stream" });
}

function fillRandom(bytes) {
  if (globalThis.crypto?.getRandomValues) {
    for (let offset = 0; offset < bytes.length; offset += RANDOM_BLOCK) {
      const view = bytes.subarray(
        offset,
        Math.min(offset + RANDOM_BLOCK, bytes.length)
      );
      globalThis.crypto.getRandomValues(view);
    }
    return;
  }

  for (let index = 0; index < bytes.length; index += 1) {
    bytes[index] = Math.floor(Math.random() * 256);
  }
}

function adaptiveConnections(configured) {
  const value = Math.max(1, Math.min(8, configured || 4));
  if (typeof window !== "undefined"
    && window.matchMedia?.("(max-width: 640px)").matches) {
    return Math.min(value, 2);
  }
  return value;
}

async function responseError(response) {
  let retryAfter = 0;
  if (response.status === 429) {
    retryAfter = Number(response.headers.get("Retry-After") || 0);
  }
  return httpError(response.status, retryAfter);
}

function uploadedBytes(responseText, fallback) {
  try {
    const payload = JSON.parse(responseText);
    return Number.isFinite(payload.bytes) && payload.bytes > 0
      ? payload.bytes
      : fallback;
  } catch (error) {
    return fallback;
  }
}

function httpError(status, retryAfter) {
  if (status === 403 || status === 404) {
    return new SpeedTestError("disabled", "测速功能未开启或不可用", { status });
  }
  if (status === 413) {
    return new SpeedTestError("payload_too_large", "上传数据超过服务器限制", { status });
  }
  if (status === 429) {
    return new SpeedTestError("rate_limited", "请求过于频繁，请稍后再试", {
      status,
      retryAfter: Number(retryAfter || 0),
    });
  }
  return new SpeedTestError("http_error", `服务器返回 ${status}`, { status });
}

/**
 * Records the cumulative upload byte count at each progress event. Upload
 * progress fires in batches, so arbitrary timer samples frequently read a
 * stale counter and make the rate oscillate.
 */
function recordUploadEvent(state) {
  const now = performance.now();
  const bytes = state.total();
  state.history.push({ t: now, bytes });
  while (state.history.length > 2
      && now - state.history[1].t > UPLOAD_WINDOW_MS) {
    state.history.shift();
  }
}

/**
 * Upload rate between event timestamps. Using the newest record for the end
 * of the window keeps both ends of the interval based on fresh byte counts.
 */
function eventWindowedMbps(history, windowMs) {
  if (history.length < 2) {
    return 0;
  }
  const latest = history[history.length - 1];
  let oldest = history[0];
  for (let index = history.length - 1; index >= 0; index -= 1) {
    if (latest.t - history[index].t >= windowMs) {
      oldest = history[index];
      break;
    }
  }
  const span = latest.t - oldest.t;
  // At the start the socket buffer accepts a burst of data in a few
  // milliseconds; a short span would report an absurd rate. Report 0 until
  // there is at least a second of real upload progress.
  if (span < 1000) {
    return 0;
  }
  return ((latest.bytes - oldest.bytes) * 8) / (span / 1000) / 1e6;
}

/**
 * Sliding-window throughput for the download counter, which advances
 * continuously. Until the window has enough samples it falls back to the
 * average since the start, which still ramps smoothly instead of exposing a
 * noisy 100ms delta.
 */
function windowedMbps(history, now, bytes, windowMs) {
  history.push({ t: now, bytes });
  while (history.length > 2 && now - history[1].t > windowMs) {
    history.shift();
  }
  const first = history[0];
  const span = now - first.t;
  if (span <= 0) {
    return 0;
  }
  return ((bytes - first.bytes) * 8) / (span / 1000) / 1e6;
}

function median(values) {
  if (!values.length) {
    return 0;
  }
  const sorted = [...values].sort((left, right) => left - right);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 0
    ? (sorted[middle - 1] + sorted[middle]) / 2
    : sorted[middle];
}

function meanAbsoluteDiff(values) {
  if (values.length < 2) {
    return 0;
  }
  let total = 0;
  for (let index = 1; index < values.length; index += 1) {
    total += Math.abs(values[index] - values[index - 1]);
  }
  return total / (values.length - 1);
}

function round1(value) {
  return Number.isFinite(value) ? Math.round(value * 10) / 10 : 0;
}
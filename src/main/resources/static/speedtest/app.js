import { runSpeedTest, SpeedTestError } from "./engine.js";

const API_BASE = document.getElementById("app").dataset.apiBase;
const RING_CIRCUMFERENCE = 678.584;
const THEME_KEY = "speedtest-theme";
const CHART_LIMIT = 80;

const elements = {
  page: document.getElementById("app"),
  stageLabel: document.getElementById("stage-label"),
  stageDetail: document.getElementById("stage-detail"),
  currentSpeed: document.getElementById("current-speed"),
  currentUnit: document.getElementById("current-unit"),
  currentHint: document.getElementById("current-hint"),
  ringProgress: document.getElementById("ring-progress"),
  startButton: document.getElementById("start-button"),
  cancelButton: document.getElementById("cancel-button"),
  retryButton: document.getElementById("retry-button"),
  statusText: document.getElementById("status-text"),
  themeToggle: document.getElementById("theme-toggle"),
  chart: document.getElementById("speed-chart"),
  chartPeak: document.getElementById("chart-peak"),
  resultCard: document.getElementById("result-card"),
  resultDownload: document.getElementById("result-download"),
  resultUpload: document.getElementById("result-upload"),
  resultPing: document.getElementById("result-ping"),
  resultJitter: document.getElementById("result-jitter"),
  metrics: {
    download: document.getElementById("metric-download"),
    upload: document.getElementById("metric-upload"),
    ping: document.getElementById("metric-ping"),
    jitter: document.getElementById("metric-jitter"),
  },
};

const state = {
  config: null,
  running: false,
  completed: false,
  controller: null,
  chart: [],
  peak: 0,
};

const chartContext = elements.chart.getContext("2d");

initTheme();
bindEvents();
loadConfig();
drawChart();

function initTheme() {
  const stored = readTheme();
  const theme = stored === "light" || stored === "dark"
    ? stored
    : (window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "dark");
  applyTheme(theme);
}

function readTheme() {
  try {
    return window.localStorage.getItem(THEME_KEY);
  } catch (error) {
    return null;
  }
}

function storeTheme(theme) {
  try {
    window.localStorage.setItem(THEME_KEY, theme);
  } catch (error) {
    // Ignore storage failures (private mode, disabled storage).
  }
}

function applyTheme(theme) {
  document.documentElement.dataset.theme = theme;
  if (elements.themeToggle) {
    const next = theme === "light" ? "深色" : "浅色";
    elements.themeToggle.setAttribute("aria-label", `切换到${next}模式`);
    elements.themeToggle.setAttribute("title", `切换到${next}模式`);
  }
  drawChart();
}

function toggleTheme() {
  const current = document.documentElement.dataset.theme;
  const next = current === "light" ? "dark" : "light";
  storeTheme(next);
  applyTheme(next);
}

async function loadConfig() {
  setStatus("正在检查测速服务…", false);
  try {
    const response = await fetch(`${API_BASE}/config`, {
      cache: "no-store",
      credentials: "same-origin",
    });
    if (!response.ok) {
      throw new Error("Speed test is not enabled");
    }
    const config = await response.json();
    if (!config.enabled) {
      throw new Error("Speed test is not enabled");
    }
    state.config = { ...config, apiBase: API_BASE };
    elements.startButton.disabled = false;
    setStatus("", false);
    setStage("准备就绪", `单次测试约 ${config.testDurationSeconds * 2 + 2} 秒`);
    setSpeed("--", "Mbps", "等待开始");
  } catch (error) {
    elements.startButton.disabled = true;
    setStatus("测速功能未开启或服务器不可用，请联系站点管理员。", true);
    setStage("暂不可用", "无法读取测速配置");
  }
}

function bindEvents() {
  elements.startButton.addEventListener("click", startTest);
  elements.retryButton.addEventListener("click", startTest);
  elements.cancelButton.addEventListener("click", cancelTest);
  elements.themeToggle.addEventListener("click", toggleTheme);
  window.addEventListener("resize", drawChart);

  document.addEventListener("visibilitychange", () => {
    if (state.running && document.hidden) {
      setStatus("页面进入后台，浏览器可能限制网络请求，结果可能不准确。", false);
    }
  });
}

async function startTest() {
  if (state.running || !state.config) {
    return;
  }

  state.running = true;
  state.completed = false;
  state.controller = new AbortController();
  state.chart = [];
  state.peak = 0;

  resetMetrics();
  elements.resultCard.hidden = true;
  elements.startButton.disabled = true;
  elements.startButton.textContent = "测速中…";
  elements.cancelButton.hidden = false;
  elements.page.classList.add("is-running");
  setStatus("测试进行中，请保持页面在前台。", false);
  setStage("准备中", "正在建立连接");
  setRing(0);
  setSpeed("--", "Mbps", "准备中");
  setActiveMetric(null);
  drawChart();

  try {
    await runSpeedTest(
      state.config,
      {
        onPhase: handlePhase,
        onProgress: handleProgress,
        onMetric: handleMetric,
        onComplete: handleComplete,
      },
      state.controller.signal
    );
  } catch (error) {
    handleError(error);
  } finally {
    state.running = false;
    state.controller = null;
    elements.page.classList.remove("is-running");
    elements.cancelButton.hidden = true;
    elements.startButton.disabled = false;
    elements.startButton.textContent = state.completed ? "重新测速" : "开始测速";
  }
}

function cancelTest() {
  if (state.controller) {
    state.controller.abort();
  }
}

function handlePhase(phase) {
  if (phase === "ping") {
    setStage("延迟测试", "正在测量往返延迟与抖动");
    setActiveMetric("ping");
    setRing(0);
    setSpeed("--", "ms", "采样中");
    return;
  }

  if (phase === "download") {
    state.chart = [];
    state.peak = 0;
    setStage("下载测试", "正在测量从服务器到浏览器的速度");
    setActiveMetric("download");
    setRing(0);
    setSpeed("0.0", "Mbps", "实时下载");
    updatePeak();
    drawChart();
    return;
  }

  if (phase === "upload") {
    state.chart = [];
    state.peak = 0;
    setStage("上传测试", "正在测量从浏览器到服务器的速度");
    setActiveMetric("upload");
    setRing(0);
    setSpeed("0.0", "Mbps", "实时上传");
    updatePeak();
    drawChart();
    return;
  }

  if (phase === "complete") {
    setActiveMetric(null);
    setRing(1);
  }
}

function handleProgress(progress) {
  if (progress.phase === "ping") {
    setRing(progress.progress);
    setSpeed(String(Math.round(progress.elapsedMs)), "ms", `第 ${progress.index}/${progress.total} 次`);
    elements.metrics.ping.textContent = formatNumber(progress.elapsedMs);
    return;
  }

  if (progress.phase === "download" || progress.phase === "upload") {
    setRing(progress.progress);
    setSpeed(formatNumber(progress.instantMbps, 1), "Mbps",
      progress.phase === "download" ? "实时下载" : "实时上传");
    elements.metrics[progress.phase].textContent = formatNumber(progress.instantMbps, 1);
    state.peak = Math.max(state.peak, progress.peakMbps || 0);
    pushChart(progress.instantMbps);
    updatePeak();
  }
}

function handleMetric(name, value) {
  if (!elements.metrics[name]) {
    return;
  }
  elements.metrics[name].textContent = formatNumber(value, 1);
  if (name === "download") {
    elements.currentSpeed.textContent = formatNumber(value, 1);
    elements.currentUnit.textContent = "Mbps";
    elements.currentHint.textContent = "下载完成";
  }
  if (name === "upload") {
    elements.currentSpeed.textContent = formatNumber(value, 1);
    elements.currentUnit.textContent = "Mbps";
    elements.currentHint.textContent = "上传完成";
  }
}

function handleComplete(result) {
  state.completed = true;
  setStage("测试完成", "结果已生成，可再次测试");
  setStatus("测试完成。结果受网络环境、代理和浏览器并发影响，仅供参考。", false);
  setActiveMetric(null);
  setRing(1);
  setSpeed(formatNumber(result.download, 1), "Mbps", "下载");
  elements.resultDownload.textContent = formatNumber(result.download, 1);
  elements.resultUpload.textContent = formatNumber(result.upload, 1);
  elements.resultPing.textContent = formatNumber(result.ping, 1);
  elements.resultJitter.textContent = formatNumber(result.jitter, 1);
  elements.resultCard.hidden = false;
  elements.cancelButton.hidden = true;
  elements.startButton.disabled = false;
  elements.startButton.textContent = "重新测速";
}

function handleError(error) {
  const message = errorMessage(error);
  setStatus(message, error.code !== "cancelled");
  setActiveMetric(null);
  elements.page.classList.remove("is-running");

  if (error.code === "cancelled") {
    setStage("已取消", "可以重新开始测试");
    setSpeed("--", "Mbps", "已取消");
    return;
  }

  setStage("测试失败", "请检查网络后重试");
  setSpeed("--", "Mbps", "失败");
}

function errorMessage(error) {
  if (!(error instanceof SpeedTestError)) {
    return "测速失败，请稍后重试。";
  }
  switch (error.code) {
    case "disabled":
      return "测速功能未开启或不可用，请联系站点管理员。";
    case "payload_too_large":
      return "上传被服务器拒绝：可能超过反向代理的 client_max_body_size 限制。";
    case "rate_limited":
      return error.retryAfter > 0
        ? `请求过于频繁，请 ${error.retryAfter} 秒后再试。`
        : "请求过于频繁，请稍后再试。";
    case "network_error":
      return "网络连接失败，请检查网络后重试。";
    case "cancelled":
      return "测试已取消。";
    default:
      return "测速失败，请稍后重试。";
  }
}

function resetMetrics() {
  Object.values(elements.metrics).forEach((element) => {
    element.textContent = "--";
  });
  elements.chartPeak.textContent = "峰值 --";
  state.chart = [];
  state.peak = 0;
}

function setStage(kicker, detail) {
  elements.stageLabel.textContent = kicker;
  elements.stageDetail.textContent = detail;
}

function setSpeed(value, unit, hint) {
  elements.currentSpeed.textContent = value;
  elements.currentUnit.textContent = unit;
  elements.currentHint.textContent = hint;
}

function setStatus(text, isError) {
  elements.statusText.textContent = text;
  elements.statusText.classList.toggle("is-error", Boolean(isError));
}

function setRing(progress) {
  const value = Math.max(0, Math.min(1, Number(progress) || 0));
  elements.ringProgress.style.strokeDashoffset = String(
    RING_CIRCUMFERENCE * (1 - value)
  );
}

function setActiveMetric(name) {
  document.querySelectorAll(".st-metric").forEach((element) => {
    element.classList.toggle("is-active", element.dataset.metric === name);
  });
}

function pushChart(value) {
  state.chart.push(Math.max(0, Number(value) || 0));
  if (state.chart.length > CHART_LIMIT) {
    state.chart.shift();
  }
  scheduleDraw();
}

let drawScheduled = false;

function scheduleDraw() {
  if (drawScheduled) {
    return;
  }
  drawScheduled = true;
  requestAnimationFrame(() => {
    drawScheduled = false;
    drawChart();
  });
}

function updatePeak() {
  elements.chartPeak.textContent = state.peak > 0
    ? `峰值 ${formatNumber(state.peak, 1)} Mbps`
    : "峰值 --";
}

function drawChart() {
  const canvas = elements.chart;
  const width = canvas.clientWidth;
  const height = canvas.clientHeight;
  if (!width || !height) {
    return;
  }

  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  const pixelWidth = Math.floor(width * ratio);
  const pixelHeight = Math.floor(height * ratio);
  if (canvas.width !== pixelWidth || canvas.height !== pixelHeight) {
    canvas.width = pixelWidth;
    canvas.height = pixelHeight;
  }

  const context = chartContext;
  context.setTransform(ratio, 0, 0, ratio, 0, 0);
  context.clearRect(0, 0, width, height);

  const colors = readChartColors();
  const padding = { top: 10, right: 2, bottom: 16, left: 2 };
  const innerWidth = width - padding.left - padding.right;
  const innerHeight = height - padding.top - padding.bottom;

  context.save();
  context.strokeStyle = colors.grid;
  context.lineWidth = 1;
  for (let index = 0; index <= 3; index += 1) {
    const y = padding.top + (innerHeight * index) / 3;
    context.beginPath();
    context.moveTo(padding.left, y);
    context.lineTo(width - padding.right, y);
    context.stroke();
  }
  context.restore();

  if (state.chart.length < 2) {
    context.fillStyle = colors.muted;
    context.font = "12px " + getComputedStyle(document.body).fontFamily;
    context.textAlign = "center";
    context.fillText("等待测速数据", width / 2, height / 2 + 4);
    return;
  }

  const maxValue = Math.max(10, state.peak * 1.15);
  const step = innerWidth / Math.max(1, state.chart.length - 1);
  const points = state.chart.map((value, index) => {
    const x = padding.left + step * index;
    const y = padding.top
      + (1 - Math.min(1, value / maxValue)) * innerHeight;
    return [x, y];
  });

  const gradient = context.createLinearGradient(0, padding.top, 0, height);
  gradient.addColorStop(0, colors.fillTop);
  gradient.addColorStop(1, colors.fillBottom);

  context.beginPath();
  context.moveTo(points[0][0], height - padding.bottom);
  points.forEach(([x, y]) => context.lineTo(x, y));
  context.lineTo(points[points.length - 1][0], height - padding.bottom);
  context.closePath();
  context.fillStyle = gradient;
  context.fill();

  context.beginPath();
  points.forEach(([x, y], index) => {
    if (index === 0) {
      context.moveTo(x, y);
    } else {
      context.lineTo(x, y);
    }
  });
  context.strokeStyle = colors.accent;
  context.lineWidth = 2;
  context.lineJoin = "round";
  context.lineCap = "round";
  context.stroke();
}

function readChartColors() {
  const styles = getComputedStyle(document.documentElement);
  const accent = styles.getPropertyValue("--st-accent").trim() || "#22d3ee";
  const muted = styles.getPropertyValue("--st-muted").trim() || "#8b9bb4";
  const border = styles.getPropertyValue("--st-border").trim() || "rgba(148,163,184,0.16)";
  return {
    accent,
    muted,
    grid: border,
    fillTop: withAlpha(accent, 0.24),
    fillBottom: withAlpha(accent, 0),
  };
}

function withAlpha(color, alpha) {
  if (color.startsWith("#")) {
    const hex = color.slice(1);
    const normalized = hex.length === 3
      ? hex.split("").map((part) => part + part).join("")
      : hex;
    const value = Number.parseInt(normalized, 16);
    if (Number.isFinite(value)) {
      const red = (value >> 16) & 255;
      const green = (value >> 8) & 255;
      const blue = value & 255;
      return `rgba(${red}, ${green}, ${blue}, ${alpha})`;
    }
  }
  return color;
}

function formatNumber(value, digits = 1) {
  const number = Number(value);
  if (!Number.isFinite(number)) {
    return "--";
  }
  return number.toLocaleString("zh-CN", {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
}
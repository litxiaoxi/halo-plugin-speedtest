// The static assets are served with a long cache lifetime. Import the engine
// with the same content-hash version used by the HTML so a redeployed build is
// never masked by a cached engine.js.
const ASSET_VERSION = document.getElementById("app").dataset.assetVersion || "dev";
const { runSpeedTest, SpeedTestError } =
  await import(`./engine.js?v=${encodeURIComponent(ASSET_VERSION)}`);

const API_BASE = document.getElementById("app").dataset.apiBase;
const THEME_KEY = "speedtest-theme";
const CHART_LIMIT = 80;

const GAUGE = {
  cx: 150,
  cy: 150,
  startAngle: 150,
  sweep: 240,
  tickInner: 86,
  tickOuter: 94,
  labelRadius: 133,
};

// Gauge scales stay divisible into quarters so the tick labels read cleanly.
const SCALE_STEPS = [20, 40, 100, 200, 400, 1000, 2000, 4000, 10000];
const DEFAULT_SCALE = 1000;
const SVG_NS = "http://www.w3.org/2000/svg";

const elements = {
  page: document.getElementById("app"),
  stageLabel: document.getElementById("stage-label"),
  flowNote: document.getElementById("flow-note"),
  gaugeMode: document.getElementById("gauge-mode"),
  gaugeSub: document.getElementById("gauge-sub"),
  currentSpeed: document.getElementById("current-speed"),
  currentUnit: document.getElementById("current-unit"),
  currentHint: document.getElementById("current-hint"),
  gaugeProgress: document.getElementById("gauge-progress"),
  gaugeTicks: document.getElementById("gauge-ticks"),
  gaugeLabels: document.getElementById("gauge-labels"),
  livePill: document.getElementById("live-pill"),
  metricsTip: document.getElementById("metrics-tip"),
  startButton: document.getElementById("start-button"),
  cancelButton: document.getElementById("cancel-button"),
  statusText: document.getElementById("status-text"),
  themeToggle: document.getElementById("theme-toggle"),
  chart: document.getElementById("speed-chart"),
  chartPeak: document.getElementById("chart-peak"),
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
  scale: DEFAULT_SCALE,
};

const chartContext = elements.chart.getContext("2d");

initEmbed();
initTheme();
buildGauge();
bindEvents();
loadConfig();
drawChart();

function initEmbed() {
  const embed = new URLSearchParams(window.location.search).get("embed") === "1";
  elements.page.classList.toggle("is-embed", embed);
}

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
    updateFlowNote(config);
    elements.startButton.disabled = false;
    setStatus("", false);
    setStage("准备就绪", "点击“开始测速”，过程约 " + (config.testDurationSeconds * 2 + 2) + " 秒");
    setGaugeMode("等待开始");
    setSpeed("--", "Mbps", "等待开始");
  } catch (error) {
    elements.startButton.disabled = true;
    setStatus("测速功能未开启或服务器不可用，请联系站点管理员。", true);
    setStage("暂不可用", "无法读取测速配置");
    setGaugeMode("暂不可用");
  }
}

function updateFlowNote(config) {
  const duration = Number(config.testDurationSeconds) || 10;
  if (elements.flowNote) {
    elements.flowNote.textContent =
      `下载、上传各 ${duration} 秒，整体约 ${duration * 2 + 2} 秒；结果不保存，刷新页面即丢弃。`;
  }
}

function bindEvents() {
  elements.startButton.addEventListener("click", startTest);
  elements.cancelButton.addEventListener("click", cancelTest);
  elements.themeToggle.addEventListener("click", toggleTheme);
  window.addEventListener("resize", drawChart);

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && state.running) {
      cancelTest();
    }
  });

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
  elements.startButton.disabled = true;
  elements.startButton.textContent = "测速中…";
  elements.cancelButton.hidden = false;
  elements.livePill.hidden = false;
  elements.page.classList.add("is-running");
  setStatus("测试进行中，请保持页面在前台。", false);
  setGaugeMode("准备中");
  setGaugeScale(DEFAULT_SCALE);
  setGaugeRatio(0);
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
    elements.livePill.hidden = true;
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
    setGaugeMode("延迟测试");
    setGaugeRatio(0);
    setSpeed("--", "ms", "采样中");
    setActiveMetric("ping");
    return;
  }

  if (phase === "download") {
    state.chart = [];
    state.peak = 0;
    setStage("下载测试", "正在测量从服务器到浏览器的速度");
    setGaugeMode("下载速度");
    setGaugeScale(DEFAULT_SCALE);
    setGaugeRatio(0);
    setSpeed("0.00", "Mbps", "实时下载");
    setActiveMetric("download");
    updatePeak();
    drawChart();
    return;
  }

  if (phase === "upload") {
    state.chart = [];
    state.peak = 0;
    setStage("上传测试", "正在测量从浏览器到服务器的速度");
    setGaugeMode("上传速度");
    setGaugeScale(DEFAULT_SCALE);
    setGaugeRatio(0);
    setSpeed("0.00", "Mbps", "实时上传");
    setActiveMetric("upload");
    updatePeak();
    drawChart();
    return;
  }

  if (phase === "complete") {
    setActiveMetric(null);
  }
}

function handleProgress(progress) {
  if (progress.phase === "ping") {
    setSpeed(String(Math.round(progress.elapsedMs)), "ms",
      `第 ${progress.index}/${progress.total} 次`);
    elements.metrics.ping.textContent = formatNumber(progress.elapsedMs);
    return;
  }

  if (progress.phase === "download" || progress.phase === "upload") {
    const instant = Math.max(0, progress.instantMbps || 0);
    state.peak = Math.max(state.peak, progress.peakMbps || 0);

    const nextScale = scaleForSpeed(Math.max(state.peak, instant));
    if (nextScale !== state.scale) {
      setGaugeScale(nextScale);
    }
    setGaugeRatio(gaugeAmount(instant, state.scale));

    setSpeed(formatSpeed(instant), "Mbps",
      progress.phase === "download" ? "实时下载" : "实时上传");
    elements.metrics[progress.phase].textContent = formatNumber(instant, 1);
    pushChart(instant);
    updatePeak();
  }
}

function handleMetric(name, value) {
  if (!elements.metrics[name]) {
    return;
  }
  elements.metrics[name].textContent = formatNumber(value, 1);
}

function handleComplete(result) {
  state.completed = true;
  const scale = scaleForSpeed(Math.max(result.download, 0));
  setGaugeScale(scale);
  setGaugeRatio(gaugeAmount(result.download, scale));
  setSpeed(formatSpeed(result.download), "Mbps", "下载结果");
  setStage("测试完成", "结果已生成，可再次测试");
  setGaugeMode("测试完成",
    `下载 ${formatSpeed(result.download)} · 上传 ${formatSpeed(result.upload)} Mbps`);
  setStatus("测试完成。结果受网络环境、代理和浏览器并发影响，仅供参考。", false);
  setActiveMetric(null);
  elements.cancelButton.hidden = true;
  elements.startButton.disabled = false;
  elements.startButton.textContent = "重新测速";
}

function handleError(error) {
  const message = errorMessage(error);
  setStatus(message, error.code !== "cancelled");
  setActiveMetric(null);
  setGaugeRatio(0);
  elements.page.classList.remove("is-running");

  if (error.code === "cancelled") {
    setStage("已取消", "可以重新开始测试");
    setGaugeMode("已取消");
    setSpeed("--", "Mbps", "已取消");
    return;
  }

  setStage("测试失败", "请检查网络后重试");
  setGaugeMode("测试失败");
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
  elements.gaugeSub.textContent = detail;
  elements.metricsTip.textContent = kicker;
}

function setGaugeMode(title, sub) {
  elements.gaugeMode.textContent = title;
  if (sub !== undefined) {
    elements.gaugeSub.textContent = sub;
  }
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

function polarPoint(radius, fraction) {
  const angle = (GAUGE.startAngle + GAUGE.sweep * fraction) * Math.PI / 180;
  return [
    GAUGE.cx + radius * Math.cos(angle),
    GAUGE.cy + radius * Math.sin(angle),
  ];
}

function buildGauge() {
  const ticks = document.createDocumentFragment();
  for (let index = 0; index <= 20; index += 1) {
    const fraction = index / 20;
    const [x1, y1] = polarPoint(GAUGE.tickInner, fraction);
    const [x2, y2] = polarPoint(GAUGE.tickOuter, fraction);
    const line = document.createElementNS(SVG_NS, "line");
    line.setAttribute("x1", x1.toFixed(2));
    line.setAttribute("y1", y1.toFixed(2));
    line.setAttribute("x2", x2.toFixed(2));
    line.setAttribute("y2", y2.toFixed(2));
    if (index % 5 === 0) {
      line.setAttribute("class", "is-major");
    }
    ticks.appendChild(line);
  }
  elements.gaugeTicks.replaceChildren(ticks);
  setGaugeScale(state.scale);
  setGaugeRatio(0);
}

function setGaugeScale(scale) {
  state.scale = scale;
  const labels = document.createDocumentFragment();
  [0, 0.25, 0.5, 0.75, 1].forEach((fraction) => {
    const [x, y] = polarPoint(GAUGE.labelRadius, fraction);
    const text = document.createElementNS(SVG_NS, "text");
    text.setAttribute("x", x.toFixed(2));
    text.setAttribute("y", y.toFixed(2));
    text.setAttribute("text-anchor", "middle");
    text.setAttribute("dominant-baseline", "middle");
    text.textContent = formatScale(scale * fraction);
    labels.appendChild(text);
  });
  elements.gaugeLabels.replaceChildren(labels);
}

function setGaugeRatio(ratio) {
  const value = Math.max(0, Math.min(1, Number(ratio) || 0));
  elements.gaugeProgress.style.strokeDashoffset = String(100 * (1 - value));
  // A zero-length dash still paints the round cap as a stray dot.
  elements.gaugeProgress.style.opacity = value > 0 ? "1" : "0";
}

function scaleForSpeed(speed) {
  const target = Math.max(SCALE_STEPS[0], (Number(speed) || 0) * 1.06);
  return SCALE_STEPS.find((step) => step >= target)
    ?? SCALE_STEPS[SCALE_STEPS.length - 1];
}

function gaugeAmount(speed, scale) {
  const ratio = Math.min(1, Math.max(0, (Number(speed) || 0) / scale));
  // Compressing the ratio keeps low speeds readable without pinning the
  // needle on every fast connection.
  return Math.pow(ratio, 0.6);
}

function formatScale(value) {
  if (value >= 1000) {
    const thousands = value / 1000;
    return `${Number.isInteger(thousands) ? thousands : thousands.toFixed(1)}k`;
  }
  return String(Math.round(value));
}

function setActiveMetric(name) {
  document.querySelectorAll(".st-stat").forEach((element) => {
    element.classList.toggle("is-active", element.dataset.metric === name);
  });
  document.querySelectorAll(".st-step").forEach((element) => {
    element.classList.toggle("is-active", element.dataset.step === name);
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

  // The reported peak stays 0 until the smoothing window fills, but the chart
  // already holds warm-up samples. Scale against both so those samples are not
  // clamped to the top edge.
  const dataPeak = state.chart.reduce((max, value) => Math.max(max, value), 0);
  const maxValue = Math.max(10, state.peak, dataPeak) * 1.15;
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
  context.lineWidth = 2.2;
  context.lineJoin = "round";
  context.lineCap = "round";
  context.stroke();
}

function readChartColors() {
  const styles = getComputedStyle(document.documentElement);
  const accent = styles.getPropertyValue("--st-accent").trim() || "#2563eb";
  const muted = styles.getPropertyValue("--st-faint").trim() || "#94a3b8";
  const grid = styles.getPropertyValue("--st-chart-grid").trim()
    || "rgba(15,23,42,0.06)";
  return {
    accent,
    muted,
    grid,
    fillTop: withAlpha(accent, 0.20),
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

function formatSpeed(value) {
  const number = Number(value);
  if (!Number.isFinite(number)) {
    return "--";
  }
  if (number < 10) {
    return number.toFixed(2);
  }
  if (number < 100) {
    return number.toFixed(1);
  }
  return String(Math.round(number));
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
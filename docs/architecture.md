# Halo 网络测速插件技术架构

| 项 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 日期 | 2026-12-02 |
| 状态 | MVP 架构设计 |
| 作者 | Litx |
| 关联文档 | [requirements.md](./requirements.md) |
| 目标 Halo | `>=2.27.0`，开发验证基于 Halo 2.27.3 |
| Java | 21 |

## 1. 架构概览

```text
┌──────────────────────────── Browser ─────────────────────────────┐
│  Public page /speedtest                 Console SPA (Vue)        │
│  ├─ static HTML shell                   └─ GET /apis/console...  │
│  ├─ /plugins/.../app.js                                          │
│  ├─ GET  /apis/api.../config                                     │
│  ├─ GET  /apis/api.../ping                                       │
│  ├─ GET  /apis/api.../download                                   │
│  └─ POST /apis/api.../upload                                     │
└───────────────────────────────┬──────────────────────────────────┘
                                │ HTTP(S)
┌───────────────────────────────▼──────────────────────────────────┐
│ Halo / Spring WebFlux (Reactor Netty)                            │
│                                                                  │
│  SpeedTestPageRouter        → /speedtest (static HTML)           │
│  PublicSpeedTestEndpoint    → /apis/api.speedtest.litx.cn/...    │
│  ConsoleSpeedTestEndpoint   → /apis/console.api.speedtest...     │
│                                                                  │
│  SpeedTestSettingsService   → ReactiveSettingFetcher             │
│  SpeedTestRateLimiter       → per-IP bytes / requests / streams  │
│  RandomChunkFactory         → 1 MiB incompressible buffer        │
│  SpeedTestPageRenderer      → cached HTML + asset version        │
└──────────────────────────────────────────────────────────────────┘
```

### 1.1 关键决策

| 决策 | 选择 | 原因 |
|---|---|---|
| 公共页形态 | 独立完整 HTML，插件路由直接返回 | 不同站点主题差异大，不能依赖主题布局与 CSS |
| 公共页前端 | 原生 ES Module + CSS，无框架、无图表库 | 体积小、无外部请求、易跨主题复用 |
| 结果存储 | 不落库 | 降低隐私、存储、清理成本；MVP 只需展示本次结果 |
| 开放策略 | 匿名访问 + 按 IP 限流限额 | 满足访客即开即用，同时控制带宽滥用 |
| 流式实现 | `Flux<DataBuffer>` / `bodyToFlux(DataBuffer.class)` | 避免把大响应/请求读入内存 |
| 限流实现 | 单实例内存滑动窗口 + 并发计数 | 无需外部依赖；多实例限制在文档中说明 |
| 控制台 | 同源 iframe 嵌入与公共页相同的测速页 | 管理员可在公共页关闭时测速，复用同一引擎与 UI |
| 公共 API 权限 | RoleTemplate 聚合到 `anonymous` | Halo 官方匿名访问机制 |
| 页面资源 | `ReverseProxy` 只暴露 `/plugins/plugin-speedtest/assets/speedtest/**` | 避免遮蔽 Halo 控制台 UI 的 `/assets/ui/**` |

## 2. 技术栈

| 层 | 选型 |
|---|---|
| Halo | 2.27.x，`>=2.27.0` |
| Java | 21 |
| 服务端 | Spring WebFlux / Reactor / Reactor Netty |
| 构建 | Gradle + `run.halo.plugin.devtools` |
| 控制台 UI | Vue 3 + TypeScript + Vite + pnpm + `@halo-dev/components` |
| 公共页 | 原生 ES2022 Module、CSS、Canvas/SVG，无运行时依赖 |
| 数据存储 | 无（MVP） |
| 外部服务 | 无 |

## 3. 插件结构

```text
halo-plugin-speedtest/
├── build.gradle
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat
├── docs/
│   ├── requirements.md
│   └── architecture.md
├── src/
│   ├── main/
│   │   ├── java/cn/litx/speedtest/
│   │   │   ├── SpeedtestPlugin.java
│   │   │   ├── SpeedTestPluginConfig.java
│   │   │   ├── endpoint/
│   │   │   │   ├── PublicSpeedTestEndpoint.java
│   │   │   │   └── ConsoleSpeedTestEndpoint.java
│   │   │   ├── router/
│   │   │   │   └── SpeedTestPageRouter.java
│   │   │   ├── service/
│   │   │   │   ├── SpeedTestApiHandler.java
│   │   │   │   ├── SpeedTestSettingsService.java
│   │   │   │   ├── SpeedTestRateLimiter.java
│   │   │   │   └── SpeedTestPageRenderer.java
│   │   │   ├── support/
│   │   │   │   ├── RandomChunkFactory.java
│   │   │   │   ├── ClientIpResolver.java
│   │   │   │   └── PluginInfo.java
│   │   │   └── vo/
│   │   │       ├── RawSpeedTestSettings.java
│   │   │       ├── SpeedTestSettings.java
│   │   │       ├── SpeedTestPublicConfig.java
│   │   │       ├── SpeedTestLimits.java
│   │   │       ├── SpeedTestConsoleStatus.java
│   │   │       └── UploadResult.java
│   │   └── resources/
│   │       ├── plugin.yaml
│   │       ├── logo.svg
│   │       ├── extensions/
│   │       │   ├── settings.yaml
│   │       │   ├── roleTemplate.yaml
│   │       │   └── reverseProxy.yaml
│   │       └── static/speedtest/
│   │           ├── index.html
│   │           ├── app.js
│   │           ├── engine.js
│   │           └── styles.css
│   └── test/java/cn/litx/speedtest/
│       ├── endpoint/
│       │   ├── PublicSpeedTestEndpointTest.java
│       │   └── ConsoleSpeedTestEndpointTest.java
│       ├── service/
│       │   ├── SpeedTestRateLimiterTest.java
│       │   └── SpeedTestPageRendererTest.java
│       ├── support/
│       │   └── RandomChunkFactoryTest.java
│       └── vo/
│           └── SpeedTestSettingsTest.java
├── ui/
│   ├── package.json
│   ├── build.gradle
│   ├── vite.config.ts
│   └── src/
│       ├── index.ts
│       └── views/SpeedtestView.vue
```

### 3.1 `plugin.yaml`

```yaml
apiVersion: plugin.halo.run/v1alpha1
kind: Plugin
metadata:
  name: plugin-speedtest
spec:
  enabled: true
  requires: ">=2.27.0"
  author:
    name: Litx
    website: https://litx.cn
  logo: logo.svg
  configMapName: plugin-speedtest-configmap
  settingName: plugin-speedtest-settings
  homepage: https://github.com/litxiaoxi/halo-plugin-speedtest
  repo: https://github.com/litxiaoxi/halo-plugin-speedtest
  issues: https://github.com/litxiaoxi/halo-plugin-speedtest/issues
  displayName: "网络测速"
  description: "测量访客浏览器与 Halo 服务器之间的下载、上传、延迟和抖动。"
  license:
    - name: "GPL-3.0"
      url: "https://github.com/litxiaoxi/halo-plugin-speedtest/blob/main/LICENSE"
```

说明：

- `metadata.name` 必须是 lower-kebab-case。
- `spec.version` 由 Gradle 构建写入，不在源码中硬编码。
- `settingName` 与 `extensions/settings.yaml` 的 `metadata.name` 必须一致。

### 3.2 插件入口

```java
@Component
public class SpeedtestPlugin extends BasePlugin {

    public SpeedtestPlugin(PluginContext context) {
        super(context);
    }

    @Override
    public void start() {
        log.info("Speedtest plugin started, version={}", context.getVersion());
    }

    @Override
    public void stop() {
        log.info("Speedtest plugin stopped");
    }
}

@Configuration
public class SpeedTestPluginConfig {
    @Bean
    PluginInfo pluginInfo(SpeedtestPlugin plugin) {
        var context = plugin.getContext();
        return new PluginInfo(context.getName(), context.getVersion());
    }
}
```

`PluginContext` 只在插件入口构造函数中由 Halo 提供；其他组件通过 `PluginInfo` Bean 获取名称/版本，不假设 `PluginContext` 可直接注入。

## 4. 请求流程

### 4.1 打开公共页

```text
Browser                    Halo
  │ GET /speedtest            │
  ├──────────────────────────►│ SpeedTestPageRouter
  │                           │  ├─ settings.publicEnabled?
  │                           │  ├─ false → 404
  │                           │  └─ true  → cached HTML
  │◄──────────────────────────┤
  │ GET /plugins/.../app.js   │
  ├──────────────────────────►│ ReverseProxy
  │◄──────────────────────────┤
  │ GET /apis/api.../config   │
  ├──────────────────────────►│ PublicSpeedTestEndpoint
  │◄──────────────────────────┤
  │ 用户点击开始                │
```

要点：

- 页面路由不经过 Thymeleaf/主题渲染。
- 每次请求读取设置，开关变更无需重启插件。
- HTML 在插件启动时一次性读取并缓存，请求路径无阻塞 I/O。

### 4.2 下载测试

```text
Browser worker 1..N         Halo
  │ GET /download?bytes=64M   │
  ├──────────────────────────►│ 设置读取 → 限流检查
  │                           │ Content-Length + 随机块 Flux
  │◄──── 1 MiB chunks ────────┤
  │ 读取并丢弃，100ms 采样      │
  │ 达到时长后 AbortController │
  └──────────────────────────►│ Flux 取消
```

### 4.3 上传测试

```text
Browser worker 1..N         Halo
  │ POST /upload              │
  ├──────────────────────────►│ Content-Length 检查 → 限流
  │  16 MiB random Blob       │ bodyToFlux(DataBuffer)
  ├──────────────────────────►│ 计数 + release
  │                           │
  │◄──── JSON {bytes} ────────┤
  │ 达到时长后停止              │
```

### 4.4 控制台测速

```text
Console SPA                     Halo
  │ GET /console/speedtest        │
  ├──────────────────────────────►│ SpeedTestView.vue
  │                               │  <iframe src="/speedtest/console">
  │ GET /speedtest/console        │  console HTML variant
  │ GET  /apis/console.../config  │  console test API（session cookie）
  │ GET  /apis/console.../ping    │
  │ GET  /apis/console.../download│
  │ POST /apis/console.../upload  │
  │◄──────────────────────────────┤
```

控制台测速 API 不受 `publicEnabled` 影响，但需要登录且具备
`plugin:speedtest:view` 权限。

## 5. API 契约

### 5.1 通用约定

- 公共 API group：`api.speedtest.litx.cn`
- 控制台 API group：`console.api.speedtest.litx.cn`
- API 版本：`v1alpha1`
- 响应类型：JSON 使用 `application/json`；下载使用 `application/octet-stream`
- 错误以 HTTP 状态码为准，前端不依赖错误 JSON 的具体文案
- 所有测速端点响应带 `Cache-Control: no-store`
- 不设置 CORS 头；页面与 API 同源

### 5.2 `GET /ping`

```http
GET /apis/api.speedtest.litx.cn/v1alpha1/ping?ts=1700000000000
```

响应：

```http
HTTP/1.1 204 No Content
Cache-Control: no-store, no-cache, must-revalidate
```

说明：

- `ts` 仅用于避免缓存，服务端忽略。
- 客户端在 `fetch` 前后取 `performance.now()`，并等待响应体读空后计算 RTT。

### 5.3 `GET /config`

```json
{
  "enabled": true,
  "testDurationSeconds": 10,
  "connections": 4,
  "maxDownloadBytes": 67108864,
  "maxUploadBytes": 16777216,
  "chunkSizeBytes": 1048576,
  "pingSamples": 10,
  "version": "1.0.0"
}
```

- `publicEnabled=false` 时返回 404。
- 不返回限流细节，避免帮助滥用者规避。

### 5.4 `GET /download`

```http
GET /apis/api.speedtest.litx.cn/v1alpha1/download?bytes=67108864
```

请求参数：

| 参数 | 说明 |
|---|---|
| `bytes` | 期望字节数，服务端钳制到 `[1, maxDownloadBytes]`；非法值返回 400 |

响应头：

```http
HTTP/1.1 200 OK
Content-Type: application/octet-stream
Content-Length: 67108864
Cache-Control: no-store, no-cache, must-revalidate
Pragma: no-cache
Content-Encoding: identity
X-Accel-Buffering: no
```

状态码：

| 状态码 | 场景 |
|---|---|
| 200 | 正常流式响应 |
| 400 | `bytes` 非法 |
| 403 | 功能不可用（按实现选择 403 或 404） |
| 404 | `publicEnabled=false` |
| 429 | 限流命中，带 `Retry-After` |

### 5.5 `POST /upload`

```http
POST /apis/api.speedtest.litx.cn/v1alpha1/upload
Content-Type: application/octet-stream
Content-Length: 16777216
```

响应：

```json
{
  "bytes": 16777216,
  "durationMs": 132
}
```

状态码：

| 状态码 | 场景 |
|---|---|
| 200 | 接收完成 |
| 400 | 请求体为空或格式不支持 |
| 413 | `Content-Length` 或实际接收字节超过 `maxUploadBytes` |
| 404 | `publicEnabled=false` |
| 429 | 限流命中，带 `Retry-After` |

### 5.6 `GET /status`（控制台）

```json
{
  "enabled": true,
  "publicPath": "/speedtest",
  "publicUrl": "https://example.com/speedtest",
  "config": {
    "enabled": true,
    "testDurationSeconds": 10,
    "connections": 4,
    "maxDownloadBytes": 67108864,
    "maxUploadBytes": 16777216,
    "chunkSizeBytes": 1048576,
    "pingSamples": 10,
    "version": "1.0.0"
  },
  "limits": {
    "maxConcurrentPerIp": 8,
    "maxBytesPerMinutePerIp": 4294967296,
    "maxRequestsPerMinutePerIp": 1200,
    "globalMaxStreams": 64
  },
  "version": "1.0.0"
}
```

- `publicUrl` 通过 Halo `ExternalLinkProcessor.processLink("/speedtest")` 生成；未配置外部访问地址时回退为相对路径 `/speedtest`。
- 权限：`console.api.speedtest.litx.cn` 的 `status` `list`。

### 5.7 控制台测速端点

控制台页面嵌入的测速页使用以下端点，路径与公共 API 相同，但 group 为
`console.api.speedtest.litx.cn`：

| 方法/路径 | 说明 |
|---|---|
| `GET /config` | 返回测速参数；`enabled` 固定为 `true` |
| `GET /ping` | 返回 204 |
| `GET /download?bytes=` | 流式下载，响应头与公共 API 一致 |
| `POST /upload` | 流式上传并丢弃 |

- 这些端点不受 `publicEnabled` 影响，因此公共页关闭时管理员仍可测速。
- 仍受登录状态、RoleTemplate 权限、并发流与全站并发限制。
- 控制台端点不计量每 IP 请求与字节预算：已认证管理员的本机高速测试会发起数千次分块请求，不应被公共预算拦截；公共 API 的请求/字节预算不受影响。
- 控制台页面的 HTML 壳本身不含敏感数据；真正的权限边界在 API。

### 5.8 权限映射

Halo 从 `/apis/{group}/{version}/{resource}/...` 提取资源名，并根据 HTTP 方法映射动词：

| 路径 | resource | verb |
|---|---|---|
| `/ping` | `ping` | `list` |
| `/download` | `download` | `list` |
| `/config` | `config` | `list` |
| `/upload` | `upload` | `create` |
| `/status` | `status` | `list` |

> Halo 将“无资源名的 GET”映射为 `list`，而不是 `get`。因此集合型 GET 端点必须在 RoleTemplate 中授予 `list`；同时保留 `get` 便于未来增加单资源读取端点。

公共 group 与控制台 group 使用相同的 resource 名，但分别在各自的 RoleTemplate 规则中授权。

## 6. 流式实现

### 6.1 随机块

```java
@Component
public class RandomChunkFactory {
    public static final int CHUNK_SIZE = 1024 * 1024;

    private final byte[] chunk = new byte[CHUNK_SIZE];

    public RandomChunkFactory() {
        // 只需不可压缩，不要求密码学安全
        new java.util.Random().nextBytes(chunk);
    }

    public byte[] chunk() {
        return chunk;
    }

    public byte[] tail(int length) {
        return java.util.Arrays.copyOf(chunk, length);
    }
}
```

- 1 MiB 随机数据在启动时生成一次，后续复用。
- 随机数据避免 gzip 把零字节压缩成极小响应，导致测速虚高。
- 复用同一个 `byte[]` 包成多个 `DataBuffer` 是安全的：数组不被修改。

### 6.2 下载端点

```java
private Mono<ServerResponse> download(ServerRequest request) {
    return settingsService.current()
        .flatMap(settings -> {
            long bytes = parseDownloadBytes(request, settings);
            return rateLimiter.acquireDownload(request, bytes)
                .flatMap(permit -> {
                    DataBufferFactory factory =
                        request.exchange().getResponse().bufferFactory();
                    Flux<DataBuffer> body = randomBody(bytes, factory)
                        .doFinally(signal -> permit.release());

                    return ServerResponse.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .contentLength(bytes)
                        .header(HttpHeaders.CACHE_CONTROL,
                            "no-store, no-cache, must-revalidate")
                        .header(HttpHeaders.PRAGMA, "no-cache")
                        .header(HttpHeaders.CONTENT_ENCODING, "identity")
                        .header("X-Accel-Buffering", "no")
                        .body(body, DataBuffer.class);
                });
        });
}

private Flux<DataBuffer> randomBody(long bytes, DataBufferFactory factory) {
    long fullChunks = bytes / RandomChunkFactory.CHUNK_SIZE;
    int remainder = (int) (bytes % RandomChunkFactory.CHUNK_SIZE);

    Flux<DataBuffer> body = Flux.range(0, Math.toIntExact(fullChunks))
        .map(i -> factory.wrap(chunkFactory.chunk()));

    if (remainder > 0) {
        body = body.concatWith(Mono.just(factory.wrap(chunkFactory.tail(remainder))));
    }
    return body;
}
```

要点：

- `contentLength(bytes)` 让浏览器知道总大小，便于进度统计。
- `Flux.range` 按下游请求逐个产出，天然遵守背压。
- 客户端 `AbortController` 取消 → 订阅取消 → 不再产生新块。
- `factory.wrap(byte[])` 不复制数组；数组只读，复用安全。
- 响应结束或取消时 `permit.release()` 释放并发计数。

### 6.3 上传端点

```java
private Mono<ServerResponse> upload(ServerRequest request) {
    return settingsService.current()
        .flatMap(settings -> {
            long contentLength = request.headers().contentLength().orElse(-1L);
            if (contentLength > settings.maxUploadBytes()) {
                return Mono.error(new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE, "Upload exceeds limit"));
            }

            long reservation = contentLength > 0
                ? contentLength
                : settings.maxUploadBytes();

            return rateLimiter.acquireUpload(request, reservation)
                .flatMap(permit -> {
                    AtomicLong received = new AtomicLong();
                    long startedAt = System.nanoTime();

                    Mono<UploadResult> result = request.bodyToFlux(DataBuffer.class)
                        .doOnNext(buffer -> {
                            int size = buffer.readableByteCount();
                            try {
                                if (received.addAndGet(size)
                                        > settings.maxUploadBytes()) {
                                    throw new ResponseStatusException(
                                        HttpStatus.PAYLOAD_TOO_LARGE,
                                        "Upload exceeds limit");
                                }
                            } finally {
                                DataBufferUtils.release(buffer);
                            }
                        })
                        .then(Mono.fromSupplier(() -> new UploadResult(
                            received.get(),
                            Duration.ofNanos(System.nanoTime() - startedAt)
                                .toMillis())))
                        .doFinally(signal -> permit.release(received.get()));

                    return result.flatMap(r -> ServerResponse.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.CACHE_CONTROL, "no-store")
                        .bodyValue(r));
                });
        });
}
```

要点：

- 先看 `Content-Length`，能提前拒绝大部分超大请求。
- chunked 请求没有 `Content-Length` 时，按 `maxUploadBytes` 预留额度，结束后按实际字节结算。
- 每个 `DataBuffer` 必须 `release`，否则 Netty 池化内存泄漏。
- 接收超限时抛出 413；连接可能被关闭，客户端按 413 处理。
- 不把请求体写入磁盘或内存缓冲区，只计数。

### 6.4 头与代理配合

| 头/配置 | 作用 |
|---|---|
| `Cache-Control: no-store` | 防止浏览器/代理缓存测速响应 |
| `Content-Encoding: identity` | 禁止 gzip/br 压缩 |
| `X-Accel-Buffering: no` | 让 nginx 不缓冲响应 |
| `Content-Length` | 固定下载大小，便于进度统计 |
| 随机数据 | 即使被压缩也几乎不可压缩 |
| `proxy_request_buffering off` | nginx 不把上传请求先缓冲到磁盘 |
| `proxy_buffering off` | nginx 不缓冲下载响应 |

## 7. 设置与配置

### 7.1 Setting YAML

```yaml
apiVersion: v1alpha1
kind: Setting
metadata:
  name: plugin-speedtest-settings
spec:
  forms:
    - group: basic
      label: 测速设置
      formSchema:
        - $formkit: checkbox
          name: publicEnabled
          label: 启用公共测速页
          value: false
          help: 开启后访客可访问 /speedtest
        - $formkit: number
          name: testDurationSeconds
          label: 单次测试时长（秒）
          value: 10
          min: 5
          max: 30
          step: 1
        - $formkit: number
          name: connections
          label: 并发连接数
          value: 4
          min: 1
          max: 8
          step: 1
        - $formkit: number
          name: maxDownloadMiB
          label: 单请求下载上限（MiB）
          value: 64
          min: 1
          max: 512
          step: 1
        - $formkit: number
          name: maxUploadMiB
          label: 单请求上传上限（MiB）
          value: 16
          min: 1
          max: 128
          step: 1
        - $formkit: number
          name: maxConcurrentPerIp
          label: 每 IP 并发流上限
          value: 8
          min: 1
          max: 16
          step: 1
        - $formkit: number
          name: maxBytesPerMinuteMiB
          label: 每 IP 每分钟字节预算（MiB）
          value: 4096
          min: 256
          max: 20480
          step: 256
        - $formkit: number
          name: maxRequestsPerMinutePerIp
          label: 每 IP 每分钟请求上限
          value: 1200
          min: 120
          max: 6000
          step: 120
        - $formkit: number
          name: globalMaxStreams
          label: 全站并发流上限
          value: 64
          min: 8
          max: 256
          step: 8
```

### 7.2 值对象

```java
public record RawSpeedTestSettings(
    Boolean publicEnabled,
    Integer testDurationSeconds,
    Integer connections,
    Long maxDownloadMiB,
    Long maxUploadMiB,
    Integer maxConcurrentPerIp,
    Long maxBytesPerMinuteMiB,
    Integer maxRequestsPerMinutePerIp,
    Integer globalMaxStreams
) {}

public record SpeedTestSettings(
    boolean publicEnabled,
    int testDurationSeconds,
    int connections,
    long maxDownloadBytes,
    long maxUploadBytes,
    int maxConcurrentPerIp,
    long maxBytesPerMinutePerIp,
    int maxRequestsPerMinutePerIp,
    int globalMaxStreams
) {
    public static final String GROUP = "basic";
}
```

### 7.3 读取与校验

```java
@Service
@RequiredArgsConstructor
public class SpeedTestSettingsService {
    private final ReactiveSettingFetcher settingFetcher;

    public Mono<SpeedTestSettings> current() {
        return settingFetcher.fetch(SpeedTestSettings.GROUP, RawSpeedTestSettings.class)
            .map(SpeedTestSettings::from)
            .defaultIfEmpty(SpeedTestSettings.defaults())
            .onErrorResume(e -> {
                log.warn("Failed to read speedtest settings, using defaults", e);
                return Mono.just(SpeedTestSettings.defaults());
            });
    }
}
```

- `ReactiveSettingFetcher` 自带缓存和变更刷新，不需要自行缓存。
- 所有数值在 `SpeedTestSettings.from` 中钳制到合法范围。
- `maxConcurrentPerIp` 最终值至少为 `connections`，`globalMaxStreams` 至少为 `connections`，避免默认参数把一次正常测试卡住。
- 读取异常时回退默认值，且 `publicEnabled` 默认 `false`，保持关闭。
- `MiB` 在服务端转换为字节，对外 API 只暴露字节数。

## 8. 限流与防护

### 8.1 限流维度

| 维度 | 默认 | 作用 |
|---|---|---|
| 每 IP 并发流 | 8 | 防止单 IP 占满连接；必须 ≥ `connections` |
| 每 IP 每分钟字节 | 4 GiB | 控制带宽消耗；按 1Gbps 一次完整测试估算，仅公共 API 计量 |
| 每 IP 每分钟请求 | 1200 | 防止 ping 刷请求；覆盖 4 路下载+上传的分块请求 |
| 全站并发流 | 64 | 保护服务端整体 |

### 8.2 数据结构

```text
ConcurrentHashMap<String, IpWindow>
  IpWindow:
    windowStartMillis
    bytesInWindow
    requestsInWindow
    activeStreams

AtomicInteger globalActiveStreams
```

### 8.3 获取许可

```text
acquire(ip, estimatedBytes, stream, meterRequests, meterBytes):
  now = clock.millis()
  window = map.computeIfAbsent(ip)
  if now - window.windowStart >= 60_000:
      reset window counters

  if globalActiveStreams >= globalMaxStreams:
      reject 429

  if window.activeStreams >= maxConcurrentPerIp:
      reject 429

  if meterRequests
     and window.requestsInWindow + 1 > maxRequestsPerMinutePerIp:
      reject 429

  if meterBytes
     and window.bytesInWindow + estimatedBytes > maxBytesPerMinutePerIp:
      reject 429

  if meterRequests:
      window.requestsInWindow += 1
  if meterBytes:
      window.bytesInWindow += estimatedBytes
  window.activeStreams += 1
  globalActiveStreams += 1
  return Permit(window, estimatedBytes)

// 公共请求：meterRequests=true, meterBytes=true
// 控制台请求：meterRequests=false, meterBytes=false（流与全站并发仍限制）
```

### 8.4 释放许可

```text
permit.release(actualBytes):
  delta = actualBytes - estimatedBytes
  if meterBytes and delta != 0:
      window.bytesInWindow += delta   // 上传按实际字节校正
  window.activeStreams -= 1
  globalActiveStreams -= 1
```

- 并发计数在 `doFinally` 中释放，保证取消/异常也会释放。
- 上传按 `Content-Length` 或上限预留，完成后按实际接收字节校正。
- 下载按实际请求字节预留。
- 失败/拒绝的请求不增加计数；实现时先检查再原子累加，避免竞态。

### 8.5 清理

- 每 5 分钟清理一次：`activeStreams == 0` 且窗口已过期超过 2 分钟的条目。
- 使用 `Schedulers.parallel().schedulePeriodically` 或插件内受管调度器。
- 在 `@PreDestroy` / 插件 `stop` 中 dispose 调度任务并清空 map，避免热重载泄漏。
- 不使用 Halo 的 `RateLimiterRegistry`：本场景需要按字节计权和并发流计数，Resilience4j 的请求计数模型不匹配；请求频率维度后续可考虑替换。

### 8.6 IP 识别

```java
public final class ClientIpResolver {
    public static String resolve(ServerRequest request) {
        InetSocketAddress remote = request.remoteAddress()
            .orElse(InetSocketAddress.createUnresolved("0.0.0.0", 0));
        return remote.getAddress() != null
            ? remote.getAddress().getHostAddress()
            : remote.getHostString();
    }
}
```

- 默认不读取 `X-Forwarded-For`，避免伪造。
- 反代场景由 Halo/代理正确设置 forwarded headers，使 `remoteAddress` 为真实客户端 IP。
- 文档说明：未正确透传时，限流会按代理 IP 计算，可能误伤所有访客。
- 多实例部署时，内存限流不共享；建议在 nginx/WAF 层增加全局限流。

### 8.7 429 响应

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 30
Content-Type: application/json
Cache-Control: no-store

{"error":"rate_limited","retryAfterSeconds":30}
```

## 9. 公共页架构

### 9.1 HTML 壳

`src/main/resources/static/speedtest/index.html`：

```html
<!doctype html>
<html lang="zh-CN" data-theme="auto">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="color-scheme" content="light dark">
  <title>网络测速</title>
  <link rel="icon" type="image/svg+xml"
        href="/plugins/plugin-speedtest/assets/speedtest/favicon.svg?v=__ASSET_VERSION__">
  <link rel="stylesheet"
        href="/plugins/plugin-speedtest/assets/speedtest/styles.css?v=__ASSET_VERSION__">
</head>
<body>
  <div id="app" data-api-base="__API_BASE__"
       data-asset-version="__ASSET_VERSION__"></div>
  <noscript>需要启用 JavaScript 才能使用测速功能。</noscript>
  <script type="module"
          src="/plugins/plugin-speedtest/assets/speedtest/app.js?v=__ASSET_VERSION__"></script>
</body>
</html>
```

- `__ASSET_VERSION__` 在插件启动时替换为“插件版本-SHA-256 前 12 位”，哈希覆盖 `index.html`、`app.js`、`engine.js`、`styles.css`、`favicon.svg`。Halo 给插件静态资源设置一年缓存，只带插件版本会在同版本重新打包后继续使用旧 JS；内容哈希保证任何改动都会改变 URL。
- `app.js` 从 `#app` 的 `data-asset-version` 读取版本，以动态 `import(\`./engine.js?v=...\`)` 加载引擎，确保 `engine.js` 同样被缓存失效。
- `__API_BASE__` 由 `SpeedTestPageRenderer` 生成两个变体：
  - 公共页：`/apis/api.speedtest.litx.cn/v1alpha1`
  - 控制台测速页：`/apis/console.api.speedtest.litx.cn/v1alpha1`
- 不包含内联脚本/样式，兼容较严格的 CSP。
- 不引用主题资源、外部字体、统计脚本。
- 由 `SpeedTestPageRouter` 直接返回，不经过 Thymeleaf：
  - `GET /speedtest`：受 `publicEnabled` 控制
  - `GET /speedtest/console`：供控制台 iframe 使用，不受公共页开关影响

### 9.2 前端模块

| 文件 | 职责 |
|---|---|
| `app.js` | 启动、获取配置、事件绑定、渲染、状态机 |
| `engine.js` | 延迟/下载/上传测量，纯逻辑，不操作 DOM |
| `styles.css` | 设计 token、布局、组件、明暗模式、响应式 |

`engine.js` 对外接口：

```js
export async function runSpeedTest(config, callbacks, signal) {
  const ping = await measurePing(config.pingSamples, callbacks, signal);
  const download = await measureDownload(config, callbacks, signal);
  const upload = await measureUpload(config, callbacks, signal);
  return { ping, download, upload };
}
```

回调：

```js
{
  onPhase(phase),           // ping | download | upload | complete
  onProgress({phase, elapsedMs, totalBytes, instantMbps, progress}),
  onMetric({name, value, unit}),
  onError(error)
}
```

### 9.3 测量实现

**延迟**

```js
async function measurePing(samples, callbacks, signal) {
  const values = [];
  for (let i = 0; i < samples; i++) {
    const start = performance.now();
    const res = await fetch(
      `${API_BASE}/ping?ts=${Date.now()}`,
      { cache: "no-store", signal }
    );
    // 响应头到达即停表，读取空响应体不计入往返。
    const elapsed = performance.now() - start;
    await res.arrayBuffer(); // 确保响应体读空
    if (!res.ok) throw await toSpeedTestError(res);
    values.push(elapsed);
  }
  const usable = values.slice(2);
  return {
    latencyMs: median(usable),
    jitterMs: meanAbsoluteDiff(usable)
  };
}
```

**下载**

```js
async function downloadWorker(workerId, config, counters, signal) {
  while (!signal.aborted) {
    const res = await fetch(
      `${API_BASE}/download?bytes=${config.maxDownloadBytes}&w=${workerId}`,
      { cache: "no-store", signal }
    );
    if (!res.ok) throw await toSpeedTestError(res);
    const reader = res.body.getReader();
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      counters.bytes += value.byteLength;
    }
  }
}
```

- 4 个 worker 共享 `counters.bytes`。
- 100ms 采样器读取累计字节；下载展示速率取最近 2 秒滑动窗口的字节差商，上传取 4 秒（发送缓冲区成簇更明显）；窗口未填满时退化为“自开始以来的平均速率”，避免起步阶段暴露 100ms 突发。
- 峰值只记录窗口填满后的平滑值，排除起步突发。
- 客户端达到 `testDurationSeconds` 后 `AbortController.abort()`。
- 若浏览器不支持 `response.body`，回退到 XHR `onprogress`。

**上传**

```js
function uploadWorker(workerId, config, counters, signal) {
  const blob = buildRandomBlob(config.maxUploadBytes); // 每 worker 复用
  return new Promise((resolve, reject) => {
    const send = () => {
      if (signal.aborted) return resolve();
      const xhr = new XMLHttpRequest();
      xhr.open("POST", `${API_BASE}/upload?w=${workerId}`);
      xhr.setRequestHeader("Content-Type", "application/octet-stream");
      xhr.upload.onprogress = (e) => {
        counters.bytes = counters.base + e.loaded; // 多 worker 时按 worker 聚合
      };
      xhr.onload = () => {
        if (xhr.status === 200) {
          counters.base += blob.size;
          send();
        } else if (xhr.status === 413) {
          reject(new SpeedTestError("payload_too_large", xhr.status));
        } else if (xhr.status === 429) {
          reject(new SpeedTestError("rate_limited", xhr.status));
        } else {
          reject(new SpeedTestError("upload_failed", xhr.status));
        }
      };
      xhr.onerror = () => reject(new SpeedTestError("network_error", 0));
      xhr.onabort = () => resolve();
      signal.addEventListener("abort", () => xhr.abort(), { once: true });
      xhr.send(blob);
    };
    send();
  });
}
```

- 每个 worker 复用同一个随机 Blob，避免反复生成随机数据。
- 移动端可将并发降到 2，减少内存占用。
- 服务端返回的 `bytes` 可用于最终校验；实时进度以客户端 `onprogress` 为准。
- 上传进度事件常成簇到达（多 worker 同步、间隔约 1 秒）。实时速率记录每次事件的时间戳与累计字节，按事件时间戳计算最近 4 秒的窗口，而不是按 100ms 定时器读取计数器，否则窗口端点落在事件前后会造成锯齿。窗口不足 1 秒时返回 0，避免发送缓冲区起步突发被当成真实速率。

**结果计算**

```text
measurementWindow = [warmupMs, testDurationMs]
bytesInWindow = totalBytesAtEnd - totalBytesAtStart
mbps = bytesInWindow * 8 / (windowMs / 1000) / 1_000_000
```

- 下载/上传取稳定窗口；预热默认 1 秒。
- 结果保留 1 位小数。
- 若窗口内样本不足，使用整个测试窗口并标注“样本较少”。

### 9.4 页面状态机

```text
idle
  └─ click start → loading-config
       ├─ config error → error
       └─ ping → download → upload → complete
                         ↘ error（429/413/network/abort）
```

- 任意阶段可取消；取消进入 `idle` 或展示部分结果。
- 错误状态在主按钮上恢复“开始测速”，并根据状态码展示提示。
- `complete` 状态在指标区保留四项结果，主按钮变为“重新测速”；仪表盘停在下载结果。

### 9.5 视觉实现

视觉语言对齐 `litx.cn` 的监控页（mochi 主题）：纯色白底、1px 描边卡片、1rem 圆角、蓝色主色、等宽数字与英文小标签，但不引用主题任何 CSS 变量、字体或资源，全部由插件页面自带样式实现。

**设计 token**

```css
:root {
  --st-bg: #ffffff;
  --st-panel: #ffffff;
  --st-soft: #f8fafc;
  --st-grid: #f1f5f9;
  --st-text: #0f172a;
  --st-heading: #334155;
  --st-muted: #475569;
  --st-faint: #64748b;
  --st-border: rgba(226, 232, 240, 0.85);
  --st-accent: #2563eb;
  --st-accent-2: #4f46e5;
  --st-accent-3: #7c3aed;
  --st-accent-soft: rgba(37, 99, 235, 0.08);
  --st-success: #15803d;
  --st-warning: #b45309;
  --st-danger: #b91c1c;
  --st-radius: 1rem;
  --st-font: "Plus Jakarta Sans", "Segoe UI Variable", ui-sans-serif, system-ui,
             -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif;
  --st-mono: "JetBrains Mono", ui-monospace, Consolas, monospace;
}

html[data-theme="dark"] {
  --st-bg: #1e2735;
  --st-panel: #252e3f;
  --st-soft: #293343;
  --st-grid: #283347;
  --st-border: rgba(142, 163, 192, 0.14);
  --st-text: #e2e8f0;
  --st-heading: #cbd5e1;
  --st-muted: #94a3b8;
  --st-accent: #70aefb;
  --st-accent-2: #818cf8;
}
```

- 数字、标签和参数值使用等宽字体与 `font-variant-numeric: tabular-nums`。
- 不依赖主题变量；所有颜色由页面自己定义，浅色为默认，深色由 `data-theme="dark"` 覆盖。
- 明暗切换通过 `document.documentElement.dataset.theme`（`light`/`dark`），写入 `localStorage`；首次访问跟随系统。
- 背景为纯色底，不使用网格、纹理或装饰性渐变。

**布局**

- 顶栏：小尺寸品牌标识、等宽英文副标题与明暗切换；不显示“测速”“返回站点”胶囊按钮。
- 页面不设顶部大标题、说明文案或参数条，进入页面直接是“01 实时速率”。
- 仪表区（01）：左侧 240° 速度仪表盘卡片（模式、实时数字）；卡片头部右侧放阶段徽标与 `LIVE` 徽标，底部放开始/取消按钮和状态行。右侧“测试流程”卡片，三个步骤随阶段高亮。
- 指标区（02）：4 张等宽卡片，头部为中文标签 + 等宽大写英文 tag，大号等宽数字，底部细线分隔的流向说明与口径说明。
- 图表区（03）：分区标题“速率曲线”，右侧峰值徽标；Canvas 实时曲线保留 80 个采样点。
- 分区标题统一为 `01 / 02 / 03` 序号 + 中文标题 + 等宽英文辅助标签。
- 控制台 iframe 模式（`?embed=1`）隐藏品牌与公共页导航，仅保留右上角明暗切换，避免与 Halo 控制台头部重复，同时保留主题操作。
- 移动端：仪表盘、流程卡与指标卡单列堆叠；`≤1024px` 指标两列，`≤760px` 单列；按钮高度不小于 44px。

**速度仪表盘**

- SVG 240° 圆弧，`pathLength="100"` + `stroke-dasharray`/`stroke-dashoffset` 表示填充比例；刻度线与刻度标签由 JavaScript 生成。
- 圆弧长度映射当前平滑速率，而不是阶段进度：下载/上传阶段每 100ms 刷新一次，下载取 2 秒、上传取 4 秒滑动窗口。
- 刻度自适应：`20 / 40 / 100 / 200 / 400 / 1000 / 2000 / 4000 / 10000` Mbps，按峰值自动升档，避免高速率顶格、低速率不动。
- 比例使用 `(speed / scale) ^ 0.6` 压缩，低速段更易读，高速段仍保留区分度。
- 中央显示瞬时速率、单位与阶段提示；延迟阶段圆弧归零、中央显示毫秒数；完成后停在下载结果的刻度上。
- 启停时切换 `LIVE` 徽标与阶段胶囊的脉冲状态。

**实时曲线**

- Canvas 2D，DPR 适配；每 100ms 推入一个平滑后的采样点（下载 2 秒、上传 4 秒窗口），保留最近 80 个。
- 纵轴使用动态最大值（当前峰值的 1.15 倍），随峰值自适应。
- `prefers-reduced-motion: reduce` 时关闭非必要动画，只更新数字。

**无障碍**

- `aria-live="polite"` 播报阶段变化和最终结果。
- 按钮使用原生 `<button>`，保留焦点样式。
- 颜色对比度满足 WCAG AA。
- 图表 `aria-hidden="true"`，结果以文本卡片呈现。
- 键盘：空格/回车开始，Esc 取消。

### 9.6 错误处理

| 状态码 | 页面提示 |
|---|---|
| 403/404 | 测速功能未开启，请联系站点管理员 |
| 413 | 上传数据被服务器/代理拒绝；管理员需调整 `client_max_body_size` |
| 429 | 请求过于频繁，请稍后再试；显示 `Retry-After` |
| 网络错误 | 网络中断或跨域/代理异常，请检查连接后重试 |
| 取消 | 显示“已取消”，保留已完成阶段的结果 |

## 10. 控制台 UI

### 10.1 路由注册

```ts
import { definePlugin } from "@halo-dev/ui-shared";
import { markRaw } from "vue";
import SpeedtestIcon from "./icons/SpeedtestIcon.vue";

export default definePlugin({
  components: {},
  routes: [
    {
      parentName: "Root",
      route: {
        path: "/speedtest",
        name: "Speedtest",
        component: () => import("./views/SpeedtestView.vue"),
        meta: {
          title: "网络测速",
          searchable: true,
          permissions: ["plugin:speedtest:view"],
          menu: {
            name: "网络测速",
            group: "tool",
            icon: markRaw(SpeedtestIcon),
            priority: 0,
            mobile: true,
          },
        },
      },
    },
  ],
  extensionPoints: {},
});
```

> `menu.group` 使用 Halo 控制台的分组 ID，而不是显示名称。内置分组 ID 为 `dashboard`、`content`、`interface`、`system`、`tool`。本插件放在 `tool`（工具）分组；不要写成显示名 `工具`，Halo 会把它当成未知分组并生成重复菜单组。`priority: 0` 让“网络测速”排在工具组首位，`mobile: true` 让窄屏/折叠菜单也能显示入口。

### 10.2 页面内容

`SpeedtestView.vue` 只承载一个同源 iframe：

```vue
<template>
  <div class="speedtest-console">
    <iframe
      class="speedtest-frame"
      src="/speedtest/console?embed=1"
      title="网络测速"
    />
  </div>
</template>
```

- 页面不再展示公共页状态、URL、配置摘要或代理提示。
- iframe 内容与 `/speedtest` 使用同一套 HTML/CSS/JS，只是 API base 切换为控制台 group。
- 公共页关闭时，这个 iframe 仍可完成测速。
- 设置仍通过“插件 → 网络测速 → 设置”修改。

### 10.3 API 调用

- iframe 内的测速页使用原生 `fetch`/XHR 调用控制台 group 的 `config/ping/download/upload`。
- 同源 iframe 会携带 Halo 会话 Cookie，权限仍由 RoleTemplate 校验。
- `status` 端点保留给诊断或后续管理页使用，当前测速页不依赖它。
- 后续需要更多管理端点时，可改用 `SpringdocRouteBuilder` + `generateApiClient` 生成客户端。

### 10.4 权限

- 菜单与页面：`plugin:speedtest:view`。
- 设置修改：由 Halo 插件管理权限控制，不额外定义写接口。
- 匿名用户不加载控制台页面。

## 11. 安全与权限

### 11.1 RoleTemplate

```yaml
apiVersion: v1alpha1
kind: Role
metadata:
  name: role-template-speedtest-anonymous
  labels:
    halo.run/role-template: "true"
    halo.run/hidden: "true"
    rbac.authorization.halo.run/aggregate-to-anonymous: "true"
rules:
  - apiGroups: ["api.speedtest.litx.cn"]
    resources: ["ping", "download", "config"]
    verbs: ["get", "list"]
  - apiGroups: ["api.speedtest.litx.cn"]
    resources: ["upload"]
    verbs: ["create"]
---
apiVersion: v1alpha1
kind: Role
metadata:
  name: role-template-speedtest-view
  labels:
    halo.run/role-template: "true"
    # 让超级管理员默认看到控制台菜单并访问 status API
    rbac.authorization.halo.run/aggregate-to-super-role: "true"
  annotations:
    rbac.authorization.halo.run/module: "网络测速"
    rbac.authorization.halo.run/display-name: "网络测速查看"
    rbac.authorization.halo.run/ui-permissions: |
      ["plugin:speedtest:view"]
rules:
  - apiGroups: ["console.api.speedtest.litx.cn"]
    resources: ["status", "config", "ping", "download"]
    verbs: ["get", "list"]
  - apiGroups: ["console.api.speedtest.litx.cn"]
    resources: ["upload"]
    verbs: ["create"]
```

### 11.2 CSRF

- Halo 的 `CsrfConfigurer` 对 `/api/**`、`/apis/**` 关闭 CSRF。
- `/speedtest` 与控制台 iframe 都是 GET 页面，不涉及 CSRF。
- 控制台测速页的 HTML 壳不含敏感数据；真正权限边界在 console API。
- 公共上传是匿名 POST，不携带 Cookie 语义；安全依赖限流、限额、并发上限。
- 不因为接口用于前台而放开其他权限；匿名角色只授予上述资源。

### 11.3 其他安全措施

- 默认关闭公共页。
- 不发起外部请求，避免 SSRF。
- 不存储 IP/UA/结果。
- 静态资源只暴露 `static/speedtest` 目录。
- 公共页不使用内联脚本/样式，降低 CSP 风险。
- 不返回服务端内部路径、配置原文或异常堆栈。
- 日志只记录限流/异常，不记录请求头或客户端标识。

## 12. 构建与打包

### 12.1 Gradle

```groovy
plugins {
    id 'java'
    id "io.freefair.lombok" version "9.2.0"
    id "run.halo.plugin.devtools" version "0.9.0"
}

group 'cn.litx.speedtest'

dependencies {
    implementation platform('run.halo.tools.platform:plugin:2.27.0')
    compileOnly 'run.halo.app:api'

    testImplementation 'run.halo.app:api'
    testImplementation 'org.springframework.boot:spring-boot-starter-test'
    testImplementation 'org.springframework.boot:spring-boot-starter-webflux'
    testImplementation 'io.projectreactor:reactor-test'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.withType(JavaCompile).configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.register('processUiResources', Copy) {
    from project(':ui').layout.buildDirectory.dir('dist')
    into layout.buildDirectory.dir('resources/main/ui')
    dependsOn project(':ui').tasks.named('assemble')
    shouldRunAfter tasks.named('processResources')
}

tasks.named('classes') {
    dependsOn tasks.named('processUiResources')
}

halo {
    version = '2.27'
    port = 8098
    superAdminUsername = 'admin'
    superAdminPassword = 'admin123'
}
```

注意：

- `run.halo.tools.platform:plugin` 的具体版本以脚手架可用版本为准；`halo.version` 与目标 Halo 对齐。
- `processUiResources` 输出到 `resources/main/ui`，与 Halo 2.27 的 UI provider 约定一致。
- 公共页资源放在 `src/main/resources/static/speedtest`，随 JAR 打包。
- 控制台测速页通过同源 iframe 复用公共测速页；console API 提供独立测试端点，不生成 API Client。

### 12.2 静态资源

`src/main/resources/extensions/reverseProxy.yaml`：

```yaml
apiVersion: plugin.halo.run/v1alpha1
kind: ReverseProxy
metadata:
  name: plugin-speedtest-assets
rules:
  - path: /speedtest/**
    file:
      directory: static/speedtest
  - path: /ui/**
    file:
      directory: ui
```

对外路径：

```text
# 公共测速页资源
/plugins/plugin-speedtest/assets/speedtest/index.html
/plugins/plugin-speedtest/assets/speedtest/app.js
/plugins/plugin-speedtest/assets/speedtest/engine.js
/plugins/plugin-speedtest/assets/speedtest/styles.css

# Halo 控制台插件 UI 资源
/plugins/plugin-speedtest/assets/ui/ui-plugin.json
/plugins/plugin-speedtest/assets/ui/main.<hash>.js
/plugins/plugin-speedtest/assets/ui/chunks/...
```

- 页面路由只返回 `index.html` 内容；公共页资源通过 ReverseProxy 提供。
- 不能使用 `path: /**`，否则会遮蔽 Halo 控制台 UI 的 `/assets/ui/**`；公共页与控制台 UI 分别用独立前缀。
- `ui/` 规则必须保留，Halo 2.27 的 UI provider 通过 `/plugins/plugin-speedtest/assets/ui/` 加载控制台插件入口。
- `?v=__ASSET_VERSION__` 使用插件版本 + 内容哈希，同版本重新打包也会破坏公共页资源缓存；`engine.js` 通过带版本参数的动态导入加载。

### 12.3 构建与验证命令

```bash
./gradlew build
./gradlew haloServer          # DevTools 启动本地 Halo（端口 8098）
./gradlew reloadPlugin        # 重新加载插件
```

发布前检查：

- JAR 中包含 `plugin.yaml`、`extensions/*.yaml`、`static/speedtest/*`、`ui/*`。
- UI 构建产物已复制到插件资源目录。
- `plugin.yaml` 的 `requires`、`settingName`、`configMapName` 正确。
- 匿名角色模板的 `apiGroups/resources/verbs` 与端点一致；集合型 GET 使用 `list`。
- 公共页与控制台 UI 的 ReverseProxy 前缀分别为 `/speedtest/**`、`/ui/**`。

## 13. 部署与运维

### 13.1 nginx 示例

> 插件自身不监听端口，运行在 Halo 所在端口。下文的 `127.0.0.1:8098` 仅为示例，请替换为实际 Halo 端口。

```nginx
# 全局或 server 级别
client_max_body_size 32m;

location = /speedtest {
    proxy_pass http://127.0.0.1:8098;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_buffering off;
}

location /apis/api.speedtest.litx.cn/ {
    proxy_pass http://127.0.0.1:8098;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header Connection "";

    proxy_buffering off;
    proxy_request_buffering off;
    proxy_read_timeout 60s;
    proxy_send_timeout 60s;
    gzip off;
}

location /plugins/plugin-speedtest/assets/speedtest/ {
    proxy_pass http://127.0.0.1:8098;
    expires 1h;
    add_header Cache-Control "public, max-age=3600";
}
```

说明：

- `client_max_body_size` 必须大于 `maxUploadMiB`，建议留余量（16 MiB 配置对应 32m）。
- `proxy_request_buffering off` 避免 nginx 先把整个上传写入磁盘/内存。
- `proxy_buffering off` 避免下载被 nginx 缓冲，导致测速失真。
- `gzip off` 只作用于测速 API；随机数据本身也几乎不可压缩。
- `proxy_read_timeout`/`proxy_send_timeout` 要大于单次测试时长（默认 10s），建议 60s。
- 如果 Halo 使用其他端口，替换 `127.0.0.1:8098`。

### 13.2 CDN/Cloudflare

- 经过 CDN 时，测速对象是“客户端 → CDN 边缘”，不是“客户端 → 源站”。
- CDN 可能缓冲、压缩、限制上传大小或超时，导致结果失真。
- 若需要测源站，建议为测速使用 DNS-only（灰云）子域名，或直接访问源站。
- 文档需明确说明这一限制，避免用户误判服务器带宽。

### 13.3 多实例

- 内存限流按实例独立计算；多实例部署时总限额会放大。
- 建议在 nginx/WAF 层增加 `limit_req`/`limit_conn` 作为全局保护。
- 不需要粘性会话；测速请求可落在任意实例。

### 13.4 Halo 配置

- 确保 Halo 正确识别客户端 IP：配置 `server.forward-headers-strategy` 或反代传递 `X-Forwarded-For`，否则限流按代理 IP。
- 若开启 Halo/Spring 的响应压缩，测速端点仍通过 `Content-Encoding: identity` 和随机数据降低影响；建议对测速路径关闭压缩。
- 不建议在生产环境调大 Netty 内存来“提升测速”，先确认带宽、反代和客户端瓶颈。

## 14. 测试策略

### 14.1 单元测试

| 测试 | 内容 |
|---|---|
| `SpeedTestSettingsTest` | 默认值、缺失字段、越界钳制、MiB→字节、并发下限修正 |
| `SpeedTestRateLimiterTest` | 每 IP 并发、字节预算、请求频率、全站并发、释放、窗口重置 |
| `RandomChunkFactoryTest` | 块大小、tail 长度、内容非全零 |
| `SpeedTestPageRendererTest` | HTML 加载、版本占位符替换 |
| `PublicSpeedTestEndpointTest` | ping 204、download 长度/头、upload 计数、413、429、404 |
| `ConsoleSpeedTestEndpointTest` | 公共页关闭时 config/ping/download/upload 仍可用，status 反映公共页关闭 |

### 14.2 集成测试

- 使用 DevTools 启动 Halo 2.27.3，安装插件。
- 匿名访问 `/speedtest`、`/apis/api.../config`、`/ping`、`/download`、`/upload`。
- 验证匿名 RoleTemplate 聚合生效。
- 关闭 `publicEnabled`，确认页面与 API 返回 404。
- 修改设置，确认无需重启即可生效。
- 停用插件，确认路由消失、调度任务停止。

### 14.3 端到端与视觉测试

- Playwright 打开 `/speedtest`：
  - 桌面 1440×900、移动 390×844。
  - 明暗模式截图。
  - 点击开始，等待完成，断言四项指标非空/非负。
  - 断言无控制台错误、无外部域名请求。
  - 测试取消、重测、429/413 错误态（通过测试配置触发）。
- 使用 `prefers-reduced-motion` 模拟，确认动画降级。

### 14.4 性能与压力

- 4 个并发浏览器/脚本执行 30 秒下载+上传测试。
- 监控 Halo 进程内存、CPU、GC；确认无持续增长或 OOM。
- 在 1Gbps 环境记录实际吞吐，校准 `connections`、块大小、Netty 参数。
- 代理场景对比：`proxy_buffering on/off`、`gzip on/off`、默认/调优 `client_max_body_size`。

### 14.5 验收映射

| 验收项 | 测试 |
|---|---|
| AC-01 页面开关 | 集成测试 |
| AC-02 完整测速 | Playwright |
| AC-03 浏览器兼容 | 手动/Playwright 多浏览器 |
| AC-04 明暗模式 | Playwright 截图 |
| AC-05 无障碍 | 手动 + axe 扫描 |
| AC-06 匿名 API | 集成测试 |
| AC-07 429 | 单元 + 集成 |
| AC-08 413 | 单元 + nginx 实测 |
| AC-09 内存稳定 | 压力测试 |
| AC-10 响应头 | 单元/集成断言 |
| AC-11 控制台测速（含公共页关闭） | Playwright/手动 |
| AC-12 nginx 413 | 代理实测 |
| AC-13 停用清理 | 集成测试 |
| AC-14 无外部请求 | Playwright 网络断言 |

## 15. 风险与备选方案

| 风险 | 备选方案 |
|---|---|
| 顶层 `RouterFunction` 与主题路由冲突 | 使用更独特的路径；或在 Halo 后续版本改用 SinglePage/模板机制 |
| ReverseProxy 缓存头不可控 | 静态资源带 `?v=插件版本-内容哈希`，同版本更新也会失效；必要时在 nginx 为资源路径设置 `expires` |
| 严格 CSP 阻止页面资源 | 全部使用外部同源 JS/CSS，不使用内联；验证 Halo 默认安全头 |
| `fetch` 流式读取兼容性 | 回退到 XHR `onprogress`；移动端降低并发 |
| 上传进度不准确 | 实时展示客户端进度，最终结果用服务端字节数校验/修正 |
| Netty 吞吐不足 | 调整块大小、并发数、`reactor.netty.ioWorkerCount`；压测后给出配置建议 |
| 内存限流被多实例绕过 | 代理层 `limit_req`/`limit_conn`；后续可接 Redis |
| 代理未透传 IP | 文档指导配置 forwarded headers；必要时接受按代理 IP 限流 |
| 独立页面视觉成本 | 建立设计 token 与截图验收；M2 再做品牌色/Logo |

## 16. 后续扩展设计预留

| 扩展 | 预留方式 |
|---|---|
| 结果存储 | 新增 `SpeedTestResult` 自定义模型与 console results API，不影响现有公共 API |
| 结果分享 | 将结果编码进 URL 查询参数，无需服务端存储 |
| 稳定性长测 | 复用 `/ping`，前端增加长采样与 CSV 导出 |
| 控制台内嵌测速 | 将 `engine.js` 与 UI 抽成 Web Component，公共页与控制台共用 |
| 访问口令/登录 | 在公共访问守卫中增加模式判断；口令使用 Halo Secret |
| 可配置路径 | 路由层读取设置并匹配可配置路径；注意与主题路由冲突 |
| 品牌色/Logo | 公共页增加 CSS 变量与设置注入，不依赖主题 |
| 多节点 | 增加节点列表与选择 API，公共页支持切换目标 |

## 17. 实施顺序

1. 使用官方脚手架初始化 Gradle + `ui/` 结构。
2. 完成 `plugin.yaml`、`settings.yaml`、`roleTemplate.yaml`、`reverseProxy.yaml`。
3. 实现设置服务、随机块、限流器、公共 API。
4. 实现 `/speedtest` 页面路由与静态资源。
5. 实现公共页 UI 与测量引擎。
6. 实现控制台 iframe 测速页、console 测试 API 与权限。
7. 单元/集成测试、DevTools 联调。
8. nginx 代理实测、性能压测、视觉验收。
9. 编写 README、部署文档、发布检查。
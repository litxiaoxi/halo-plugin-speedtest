# 验证记录

| 项 | 内容 |
|---|---|
| 日期 | 2026-12-02 |
| 插件版本 | `1.0.2` |
| Halo | 2.27.3 |
| Java | 21.0.9 |
| 浏览器 | Playwright Chromium（桌面 1440×960，移动 390×844） |

## 1. 构建与单元测试

```bash
./gradlew clean build
```

结果：`BUILD SUCCESSFUL`。

覆盖：

- `SpeedTestSettingsTest`：默认值、越界钳制、并发上限不低于连接数
- `SpeedTestRateLimiterTest`：并发流、字节预算、请求预算、窗口重置、全局限流、额度校正
- `RandomChunkFactoryTest`：块大小、尾部长度、非全零
- `SpeedTestPageRendererTest`：页面加载、资源版本替换
- `PublicSpeedTestEndpointTest`：config/ping/download/upload、404、413、429

UI 侧 `vue-tsc` 类型检查与 Vite 构建通过。

## 2. 本地 Halo 验证

使用 Halo 2.27.3 JAR 直接启动，固定端口 `8098`：

```bash
java -jar halo-2.27.3.jar --server.port=8098 --halo.work-dir=<work-dir>
```

验证项：

| 验证项 | 结果 |
|---|---|
| 插件安装、启用 | 通过 |
| 公共页默认关闭时 `/speedtest` 与公共 API 返回 404 | 通过 |
| 开启后 `/speedtest` 返回独立 HTML | 通过 |
| `/plugins/plugin-speedtest/assets/speedtest/app.js` 可访问 | 通过 |
| 控制台 UI 资源 `/plugins/plugin-speedtest/assets/ui/ui-plugin.json` 可访问 | 通过 |
| 匿名访问 `config/ping/download/upload` | 通过 |
| 控制台菜单“系统 → 网络测速”可见 | 通过 |
| 控制台测速页与 `/speedtest` 使用同一套测速 UI | 通过 |
| 公共页关闭时，控制台测速页仍可完成完整测速 | 通过 |
| 公共页关闭时，匿名 `/speedtest` 与公共 API 返回 404 | 通过 |
| 控制台 `config/ping/download/upload` API 可用 | 通过 |
| 控制台状态 API 返回配置和公共 URL | 通过 |
| 桌面端完整测速（延迟/下载/上传） | 通过 |
| 移动端完整测速、无横向溢出 | 通过 |
| 明暗模式切换 | 通过 |
| 浏览器控制台无 JavaScript 错误 | 通过 |

本地回环测速结果示例（5 秒阶段、提高限流预算后）：

- 下载：约 3,381 Mbps
- 上传：约 4,244 Mbps
- 延迟：约 7.3 ms
- 抖动：约 0.5 ms

公共页关闭时，控制台 iframe 测速示例：

- 下载：约 3,411 Mbps
- 上传：约 2,919 Mbps
- 延迟：约 13.8 ms
- 抖动：约 1.2 ms

> 回环速度不代表真实网络性能，仅用于验证流程与 UI。

## 3. 发现并修复的问题

| 问题 | 原因 | 修复 |
|---|---|---|
| 匿名 GET 接口 302 到登录页 | Halo 将无资源名的 GET 映射为 `list`，RoleTemplate 只授予 `get` | 匿名与控制台 RoleTemplate 同时授予 `get` 和 `list` |
| 控制台插件 UI 404 | `ReverseProxy` 使用 `path: /**` 遮蔽了 `/assets/ui/**` | 公共页与控制台 UI 分别使用 `/speedtest/**`、`/ui/**` 两条规则 |
| 控制台菜单不显示 | `menu.group` 使用了显示名“工具”，且会新增重复分组 | 改用分组 ID `system`，测速页放入“系统” |
| 大数字溢出环形进度 | 5 位 Mbps 数值字号过大 | 缩小字号并增大环形尺寸 |
| 升级后新 ReverseProxy 规则未生效 | Halo 插件升级不刷新 ReverseProxy 路由缓存 | 文档提示升级后重启 Halo |

## 4. 未覆盖项

- **nginx / CDN 实测**：本机未启动 nginx 与 Docker，`client_max_body_size`、`proxy_buffering`、`gzip` 的行为需在目标环境按 README 配置后验证。
- **DevTools `haloServer`**：本机无 Docker，改用 Halo JAR 直接启动；`build.gradle` 已配置端口 `8098` 与 `admin/admin123`。
- **真实公网带宽**：回环测试只能验证流程；真实吞吐需在目标服务器压测。
- **多实例限流**：当前为单实例内存限流，多实例部署需在代理/WAF 层补充全局限流。
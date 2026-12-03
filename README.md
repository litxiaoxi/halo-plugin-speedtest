# Halo 网络测速插件

测量访客浏览器与 Halo 服务器之间的下载、上传、延迟和抖动。公共测速页是独立完整页面，不依赖站点主题，适配任意 Halo 主题。

## 功能

- 独立公共测速页 `/speedtest`，含品牌 favicon，视觉与 litx.cn 监控页一致，支持明暗模式与移动端
- 延迟、抖动、下载、上传四项指标
- 实时速度仪表盘（下载 2 秒 / 上传 4 秒平滑）、速率曲线、状态与结果提示
- 控制台测速页：与公共页相同的完整测速界面，右上角保留明暗切换，公共页关闭时管理员仍可测速
- 默认关闭公共页，开启后按 IP 限制并发、字节和请求数
- 不保存测速结果，不发起外部请求

## 环境要求

- Halo `>= 2.27.0`
- Java 21（Halo 运行环境）
- 浏览器：Chrome / Edge / Firefox / Safari 现代版本

## 安装

1. 执行 `./gradlew build`，在 `build/libs` 获取插件 JAR。
2. 在 Halo 控制台进入 **插件 → 安装**，上传 JAR。
3. 启用插件。
4. 进入 **插件 → 网络测速 → 设置**，按需开启“启用公共测速页”。
5. 公共页开启后访问 `/speedtest`；管理员也可以直接在控制台 **工具 → 网络测速** 页面测速，无需开启公共页。

> 公共页默认关闭。开启后匿名访客可以调用测速接口，请确认限流参数符合你的服务器带宽。

## 设置

| 设置 | 默认 | 说明 |
|---|---|---|
| 启用公共测速页 | 关闭 | 开启后访客可访问 `/speedtest` |
| 单次测试时长 | 10 秒 | 下载、上传阶段各持续的时间 |
| 并发连接数 | 4 | 浏览器同时发起的连接数 |
| 单请求下载上限 | 64 MiB | 单次下载请求的最大字节数 |
| 单请求上传上限 | 16 MiB | 单次上传请求的最大字节数 |
| 每 IP 并发流上限 | 8 | 服务端会保证不小于并发连接数 |
| 每 IP 每分钟字节预算 | 4096 MiB | 下载和上传共用 |
| 每 IP 每分钟请求上限 | 1200 | ping 与分块请求的总频率 |
| 全站并发流上限 | 64 | 保护服务端整体 |

修改设置后无需重启插件，下一次请求生效。

## 反向代理

上传返回 413 或测速明显偏低时，检查 nginx：

```nginx
client_max_body_size 32m;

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

location = /speedtest {
    proxy_pass http://127.0.0.1:8098;
    proxy_buffering off;
}
```

说明：

- `client_max_body_size` 必须大于“单请求上传上限”。
- 经过 Cloudflare/CDN 时，测的是客户端到 CDN 边缘，不是源站；需要测源站请使用 DNS-only 子域名或直接访问源站。
- 未正确透传客户端 IP 时，限流会按代理 IP 计算。

## 开发

```bash
# 确保 JAVA_HOME 指向 JDK 21（Windows Git Bash 示例）
export JAVA_HOME="D:/Develop/jdk/jdk-21"

# 启动开发用 Halo（需要 Docker），端口固定为 8098
./gradlew haloServer

# 重新加载插件
./gradlew reloadPlugin

# 构建（包含 Java 测试、UI 构建）
./gradlew build

# 仅构建 UI
cd ui
pnpm install
pnpm build
```

开发环境 Halo 访问地址：`http://localhost:8098`，管理员 `admin` / `admin123`。

- Java 包名：`cn.litx.speedtest`
- 插件名：`plugin-speedtest`
- 控制台菜单：工具 → 网络测速（与 `/speedtest` 相同的完整测速页）
- 公共 API：`/apis/api.speedtest.litx.cn/v1alpha1/...`
- 控制台 API：`/apis/console.api.speedtest.litx.cn/v1alpha1/...`（`status/config/ping/download/upload`）

> 如果升级的 JAR 修改了 `ReverseProxy` 规则，升级后重启 Halo，确保静态资源路由刷新。

## 项目结构

```text
src/main/java/cn/litx/speedtest/   Java 后端
src/main/resources/extensions/      Setting / Role / ReverseProxy
src/main/resources/static/speedtest 独立公共页 HTML/CSS/JS
ui/                                 Halo 控制台 Vue 插件
docs/requirements.md                需求文档
docs/architecture.md                技术架构
```

## 文档

- [需求文档](./docs/requirements.md)
- [技术架构](./docs/architecture.md)
- [验证记录](./docs/verification.md)

## 许可证

[GPL-3.0](./LICENSE) © Litx
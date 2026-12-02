package cn.litx.speedtest.endpoint;

import cn.litx.speedtest.service.SpeedTestApiHandler;
import cn.litx.speedtest.service.SpeedTestSettingsService;
import cn.litx.speedtest.support.PluginInfo;
import cn.litx.speedtest.vo.SpeedTestConsoleStatus;
import cn.litx.speedtest.vo.SpeedTestLimits;
import cn.litx.speedtest.vo.SpeedTestPublicConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.app.infra.ExternalLinkProcessor;

/**
 * Console speed test API. These endpoints stay available to authorized
 * administrators even when the public page is disabled.
 */
@Component
@RequiredArgsConstructor
public class ConsoleSpeedTestEndpoint implements CustomEndpoint {

    private static final GroupVersion GROUP_VERSION =
        GroupVersion.parseAPIVersion("console.api.speedtest.litx.cn/v1alpha1");

    private final SpeedTestSettingsService settingsService;
    private final SpeedTestApiHandler handler;
    private final ExternalLinkProcessor externalLinkProcessor;
    private final PluginInfo pluginInfo;

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .GET("/status", this::status)
            .GET("/config", request -> handler.config(request, false))
            .GET("/ping", request -> handler.ping(request, false))
            .GET("/download", request -> handler.download(request, false))
            .POST("/upload", request -> handler.upload(request, false))
            .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return GROUP_VERSION;
    }

    private Mono<ServerResponse> status(ServerRequest request) {
        return settingsService.current()
            .map(settings -> {
                String publicUrl = externalLinkProcessor.processLink("/speedtest");
                if (publicUrl == null || publicUrl.isBlank()) {
                    publicUrl = "/speedtest";
                }
                return new SpeedTestConsoleStatus(
                    settings.publicEnabled(),
                    "/speedtest",
                    publicUrl,
                    SpeedTestPublicConfig.from(settings, pluginInfo.version()),
                    SpeedTestLimits.from(settings),
                    pluginInfo.version()
                );
            })
            .flatMap(status -> ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(status));
    }
}
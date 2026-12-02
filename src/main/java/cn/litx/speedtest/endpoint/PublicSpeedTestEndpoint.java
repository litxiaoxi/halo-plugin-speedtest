package cn.litx.speedtest.endpoint;

import cn.litx.speedtest.service.SpeedTestApiHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;

/**
 * Anonymous speed test API. Only available when the public page is enabled.
 */
@Component
@RequiredArgsConstructor
public class PublicSpeedTestEndpoint implements CustomEndpoint {

    private static final GroupVersion GROUP_VERSION =
        GroupVersion.parseAPIVersion("api.speedtest.litx.cn/v1alpha1");

    private final SpeedTestApiHandler handler;

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .GET("/config", request -> handler.config(request, true))
            .GET("/ping", request -> handler.ping(request, true))
            .GET("/download", request -> handler.download(request, true))
            .POST("/upload", request -> handler.upload(request, true))
            .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return GROUP_VERSION;
    }
}
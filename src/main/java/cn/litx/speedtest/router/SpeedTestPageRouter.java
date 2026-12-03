package cn.litx.speedtest.router;

import cn.litx.speedtest.service.SpeedTestPageRenderer;
import cn.litx.speedtest.service.SpeedTestSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.resource.NoResourceFoundException;
import reactor.core.publisher.Mono;

/**
 * Public and console-facing standalone speed test pages. Both bypass Halo's
 * theme rendering so the page looks identical on every site.
 */
@Component
@RequiredArgsConstructor
public class SpeedTestPageRouter {

    private final SpeedTestSettingsService settingsService;
    private final SpeedTestPageRenderer pageRenderer;

    @Bean
    RouterFunction<ServerResponse> speedTestPageRouterFunction() {
        return RouterFunctions.route()
            .GET("/speedtest", this::publicPage)
            .GET("/speedtest/console", this::consolePage)
            .build();
    }

    private Mono<ServerResponse> publicPage(ServerRequest request) {
        return settingsService.current().flatMap(settings -> {
            if (!settings.publicEnabled()) {
                // Let Halo's error handler render the theme 404 page so the
                // disabled state matches any other unknown path on the site.
                return Mono.error(
                    new NoResourceFoundException(request.uri(), request.uri().getPath()));
            }
            return htmlResponse(pageRenderer.publicHtml());
        });
    }

    private Mono<ServerResponse> consolePage(ServerRequest request) {
        // The shell contains no sensitive data; the console API below it
        // enforces authentication and plugin permissions.
        return htmlResponse(pageRenderer.consoleHtml());
    }

    private Mono<ServerResponse> htmlResponse(String html) {
        return ServerResponse.ok()
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate")
            .header("X-Robots-Tag", "noindex")
            .bodyValue(html);
    }
}
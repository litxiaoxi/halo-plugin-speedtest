package cn.litx.speedtest.endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.litx.speedtest.service.SpeedTestApiHandler;
import cn.litx.speedtest.service.SpeedTestRateLimiter;
import cn.litx.speedtest.service.SpeedTestSettingsService;
import cn.litx.speedtest.support.PluginInfo;
import cn.litx.speedtest.support.RandomChunkFactory;
import cn.litx.speedtest.vo.RawSpeedTestSettings;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.infra.ExternalLinkProcessor;
import run.halo.app.plugin.ReactiveSettingFetcher;

class ConsoleSpeedTestEndpointTest {

    @Test
    void adminCanTestWhilePublicPageIsDisabled() {
        RawSpeedTestSettings raw = new RawSpeedTestSettings(
            false, 10, 2, 2L, 1L, 8, 1024L, 1200, 64
        );
        SpeedTestSettingsService settingsService =
            new SpeedTestSettingsService(new FakeSettingFetcher(raw));
        SpeedTestRateLimiter rateLimiter = new SpeedTestRateLimiter(
            Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)
        );
        PluginInfo pluginInfo = new PluginInfo("plugin-speedtest", "1.0.0");
        SpeedTestApiHandler handler = new SpeedTestApiHandler(
            settingsService,
            rateLimiter,
            new RandomChunkFactory(),
            pluginInfo
        );
        ConsoleSpeedTestEndpoint endpoint = new ConsoleSpeedTestEndpoint(
            settingsService,
            handler,
            new TestExternalLinkProcessor(),
            pluginInfo
        );

        RouterFunction<ServerResponse> router = endpoint.endpoint();
        WebTestClient client = WebTestClient.bindToRouterFunction(router)
            .configureClient()
            .codecs(configurer ->
                configurer.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
            .build();

        client.get().uri("/config")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.enabled").isEqualTo(true)
            .jsonPath("$.maxDownloadBytes").isEqualTo(2 * 1024 * 1024);

        client.get().uri("/ping")
            .exchange()
            .expectStatus().isNoContent();

        client.get().uri("/download?bytes=1048576")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .consumeWith(result ->
                assertEquals(1048576, result.getResponseBody().length));

        client.post().uri("/upload")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .bodyValue(new byte[1024])
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.bytes").isEqualTo(1024);

        client.get().uri("/status")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.enabled").isEqualTo(false)
            .jsonPath("$.publicUrl").isEqualTo("http://localhost:8098/speedtest");
    }

    private static final class TestExternalLinkProcessor implements ExternalLinkProcessor {

        @Override
        public String processLink(String link) {
            return "http://localhost:8098" + link;
        }

        @Override
        public Mono<URI> processLink(URI uri) {
            return Mono.just(uri);
        }
    }

    @SuppressWarnings("deprecation")
    private static final class FakeSettingFetcher implements ReactiveSettingFetcher {

        private final RawSpeedTestSettings raw;

        private FakeSettingFetcher(RawSpeedTestSettings raw) {
            this.raw = raw;
        }

        @Override
        public <T> Mono<T> fetch(String group, Class<T> clazz) {
            return Mono.just(clazz.cast(raw));
        }

        @Override
        public Mono<com.fasterxml.jackson.databind.JsonNode> get(String group) {
            return Mono.empty();
        }

        @Override
        public Mono<tools.jackson.databind.JsonNode> getSettingValue(String group) {
            return Mono.empty();
        }

        @Override
        public Mono<Map<String, com.fasterxml.jackson.databind.JsonNode>> getValues() {
            return Mono.empty();
        }

        @Override
        public Mono<Map<String, tools.jackson.databind.JsonNode>> getSettingValues() {
            return Mono.empty();
        }
    }
}
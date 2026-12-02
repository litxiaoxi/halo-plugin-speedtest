package cn.litx.speedtest.endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.litx.speedtest.service.SpeedTestApiHandler;
import cn.litx.speedtest.service.SpeedTestRateLimiter;
import cn.litx.speedtest.service.SpeedTestSettingsService;
import cn.litx.speedtest.support.PluginInfo;
import cn.litx.speedtest.support.RandomChunkFactory;
import cn.litx.speedtest.vo.RawSpeedTestSettings;
import cn.litx.speedtest.vo.SpeedTestSettings;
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
import run.halo.app.plugin.ReactiveSettingFetcher;

class PublicSpeedTestEndpointTest {

    @Test
    void servesConfigPingDownloadAndUpload() {
        WebTestClient client = client(enabledSettings());

        client.get().uri("/config")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.enabled").isEqualTo(true)
            .jsonPath("$.testDurationSeconds").isEqualTo(10)
            .jsonPath("$.connections").isEqualTo(2);

        client.get().uri("/ping")
            .exchange()
            .expectStatus().isNoContent();

        client.get().uri("/download?bytes=1048576")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().contentLength(1048576)
            .expectHeader().valueEquals("Content-Encoding", "identity")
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
    }

    @Test
    void returnsNotFoundWhenPublicPageIsDisabled() {
        WebTestClient client = client(disabledSettings());

        client.get().uri("/config").exchange().expectStatus().isNotFound();
        client.get().uri("/ping").exchange().expectStatus().isNotFound();
        client.get().uri("/download?bytes=1024").exchange().expectStatus().isNotFound();
        client.post().uri("/upload")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .bodyValue(new byte[16])
            .exchange()
            .expectStatus().isNotFound();
    }

    @Test
    void rejectsUploadLargerThanConfiguredLimit() {
        WebTestClient client = client(enabledSettings());

        client.post().uri("/upload")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .bodyValue(new byte[2 * 1024 * 1024])
            .exchange()
            .expectStatus().isEqualTo(413);
    }

    @Test
    void rateLimitsRepeatedPingRequests() {
        SpeedTestSettings limited = new SpeedTestSettings(
            true,
            10,
            2,
            2 * SpeedTestSettings.MIB,
            1 * SpeedTestSettings.MIB,
            8,
            1024 * SpeedTestSettings.MIB,
            1,
            64
        );
        SpeedTestSettingsService settingsService =
            new SpeedTestSettingsService(new FakeSettingFetcher(enabledSettings())) {
                @Override
                public Mono<SpeedTestSettings> current() {
                    return Mono.just(limited);
                }
            };
        WebTestClient client = client(settingsService);

        client.get().uri("/ping").exchange().expectStatus().isNoContent();
        client.get().uri("/ping")
            .exchange()
            .expectStatus().isEqualTo(429)
            .expectHeader().exists("Retry-After");
    }

    private static WebTestClient client(RawSpeedTestSettings raw) {
        return client(new SpeedTestSettingsService(new FakeSettingFetcher(raw)));
    }

    private static WebTestClient client(SpeedTestSettingsService settingsService) {
        SpeedTestRateLimiter rateLimiter = new SpeedTestRateLimiter(
            Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)
        );
        SpeedTestApiHandler handler = new SpeedTestApiHandler(
            settingsService,
            rateLimiter,
            new RandomChunkFactory(),
            new PluginInfo("plugin-speedtest", "1.0.0")
        );
        PublicSpeedTestEndpoint endpoint = new PublicSpeedTestEndpoint(handler);
        RouterFunction<ServerResponse> router = endpoint.endpoint();
        return WebTestClient.bindToRouterFunction(router)
            .configureClient()
            .codecs(configurer ->
                configurer.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
            .build();
    }

    private static RawSpeedTestSettings enabledSettings() {
        return new RawSpeedTestSettings(
            true, 10, 2, 2L, 1L, 8, 1024L, 1200, 64
        );
    }

    private static RawSpeedTestSettings disabledSettings() {
        return new RawSpeedTestSettings(
            false, 10, 2, 2L, 1L, 8, 1024L, 1200, 64
        );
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
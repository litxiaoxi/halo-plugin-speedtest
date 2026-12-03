package cn.litx.speedtest.service;

import cn.litx.speedtest.support.ClientIpResolver;
import cn.litx.speedtest.support.PluginInfo;
import cn.litx.speedtest.support.RandomChunkFactory;
import cn.litx.speedtest.support.SpeedTestPayloadTooLargeException;
import cn.litx.speedtest.support.SpeedTestRateLimitException;
import cn.litx.speedtest.vo.SpeedTestPublicConfig;
import cn.litx.speedtest.vo.SpeedTestSettings;
import cn.litx.speedtest.vo.UploadResult;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Shared request handling for public and console speed test APIs.
 *
 * <p>{@code publicOnly=true} keeps the anonymous behavior: when the public
 * page is disabled every endpoint returns 404. Console endpoints pass
 * {@code false} so a logged-in administrator can still run tests.</p>
 */
@Component
@RequiredArgsConstructor
public class SpeedTestApiHandler {

    private static final String NO_STORE = "no-store, no-cache, must-revalidate";
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    private final SpeedTestSettingsService settingsService;
    private final SpeedTestRateLimiter rateLimiter;
    private final RandomChunkFactory chunkFactory;
    private final PluginInfo pluginInfo;

    public Mono<ServerResponse> config(ServerRequest request, boolean publicOnly) {
        return settingsService.current().flatMap(settings -> {
            if (publicOnly && !settings.publicEnabled()) {
                return notFound();
            }
            return ServerResponse.ok()
                .contentType(JSON)
                .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .bodyValue(SpeedTestPublicConfig.from(
                    settings,
                    pluginInfo.version(),
                    true
                ));
        });
    }

    public Mono<ServerResponse> ping(ServerRequest request, boolean publicOnly) {
        return settingsService.current().flatMap(settings -> {
            if (publicOnly && !settings.publicEnabled()) {
                return notFound();
            }
            String ip = ClientIpResolver.resolve(request);
            return acquirePermit(ip, 0, false, settings, publicOnly)
                .then(ServerResponse.noContent()
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .build())
                .onErrorResume(SpeedTestRateLimitException.class, this::rateLimited);
        });
    }

    public Mono<ServerResponse> download(ServerRequest request, boolean publicOnly) {
        return settingsService.current().flatMap(settings -> {
            if (publicOnly && !settings.publicEnabled()) {
                return notFound();
            }

            long bytes;
            try {
                bytes = parseDownloadBytes(request, settings);
            } catch (IllegalArgumentException error) {
                return badRequest(error.getMessage());
            }

            String ip = ClientIpResolver.resolve(request);
            return acquirePermit(ip, bytes, true, settings, publicOnly)
                .flatMap(permit -> {
                    DataBufferFactory factory =
                        request.exchange().getResponse().bufferFactory();
                    AtomicLong sent = new AtomicLong();
                    Flux<DataBuffer> body = randomBody(bytes, factory)
                        .doOnNext(buffer -> sent.addAndGet(buffer.readableByteCount()))
                        .doFinally(signal -> permit.release(sent.get()));

                    return ServerResponse.ok()
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .contentLength(bytes)
                        .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                        .header(HttpHeaders.PRAGMA, "no-cache")
                        .header(HttpHeaders.CONTENT_ENCODING, "identity")
                        .header("X-Accel-Buffering", "no")
                        .body(body, DataBuffer.class);
                })
                .onErrorResume(SpeedTestRateLimitException.class, this::rateLimited);
        });
    }

    public Mono<ServerResponse> upload(ServerRequest request, boolean publicOnly) {
        return settingsService.current().flatMap(settings -> {
            if (publicOnly && !settings.publicEnabled()) {
                return notFound();
            }

            long contentLength = request.headers().contentLength().orElse(-1L);
            if (contentLength > settings.maxUploadBytes()) {
                return payloadTooLarge();
            }

            long reservation = contentLength > 0
                ? contentLength
                : settings.maxUploadBytes();
            String ip = ClientIpResolver.resolve(request);

            return acquirePermit(ip, reservation, true, settings, publicOnly)
                .flatMap(permit -> {
                    AtomicLong received = new AtomicLong();
                    long startedAt = System.nanoTime();

                    Mono<UploadResult> result = request.bodyToFlux(DataBuffer.class)
                        .doOnNext(buffer -> {
                            int size = buffer.readableByteCount();
                            try {
                                if (received.addAndGet(size)
                                    > settings.maxUploadBytes()) {
                                    throw new SpeedTestPayloadTooLargeException();
                                }
                            } finally {
                                DataBufferUtils.release(buffer);
                            }
                        })
                        .then(Mono.fromSupplier(() -> new UploadResult(
                            received.get(),
                            Duration.ofNanos(System.nanoTime() - startedAt).toMillis()
                        )))
                        .doFinally(signal -> permit.release(received.get()));

                    return result.flatMap(body -> {
                        if (body.bytes() == 0) {
                            return badRequest("Empty upload body");
                        }
                        return ServerResponse.ok()
                            .contentType(JSON)
                            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                            .bodyValue(body);
                    });
                })
                .onErrorResume(SpeedTestRateLimitException.class, this::rateLimited)
                .onErrorResume(SpeedTestPayloadTooLargeException.class,
                    error -> payloadTooLarge());
        });
    }

    /**
     * Public requests consume request and byte budgets. Console requests come
     * from an authenticated administrator and only share stream limits.
     */
    private Mono<SpeedTestRateLimiter.Permit> acquirePermit(
        String ip,
        long estimatedBytes,
        boolean stream,
        SpeedTestSettings settings,
        boolean publicOnly
    ) {
        return publicOnly
            ? rateLimiter.acquire(ip, estimatedBytes, stream, settings)
            : rateLimiter.acquireConsole(ip, estimatedBytes, stream, settings);
    }

    private long parseDownloadBytes(
        ServerRequest request,
        SpeedTestSettings settings
    ) {
        String raw = request.queryParam("bytes").orElse(null);
        if (raw == null || raw.isBlank()) {
            return settings.maxDownloadBytes();
        }
        long requested;
        try {
            requested = Long.parseLong(raw);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Invalid bytes parameter");
        }
        if (requested <= 0 || requested > settings.maxDownloadBytes()) {
            throw new IllegalArgumentException(
                "bytes must be between 1 and " + settings.maxDownloadBytes());
        }
        return requested;
    }

    private Flux<DataBuffer> randomBody(long bytes, DataBufferFactory factory) {
        long fullChunks = bytes / RandomChunkFactory.CHUNK_SIZE;
        int remainder = (int) (bytes % RandomChunkFactory.CHUNK_SIZE);

        Flux<DataBuffer> body = Flux.range(0, Math.toIntExact(fullChunks))
            .map(index -> factory.wrap(chunkFactory.chunk()));

        if (remainder > 0) {
            body = body.concatWith(
                Mono.just(factory.wrap(chunkFactory.tail(remainder))));
        }
        return body;
    }

    private Mono<ServerResponse> notFound() {
        return ServerResponse.notFound().build();
    }

    private Mono<ServerResponse> badRequest(String message) {
        return ServerResponse.badRequest()
            .contentType(JSON)
            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
            .bodyValue(Map.of("error", "bad_request", "message", message));
    }

    private Mono<ServerResponse> payloadTooLarge() {
        return ServerResponse.status(HttpStatus.CONTENT_TOO_LARGE)
            .contentType(JSON)
            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
            .bodyValue(Map.of(
                "error", "payload_too_large",
                "message", "Upload exceeds the configured limit"
            ));
    }

    private Mono<ServerResponse> rateLimited(SpeedTestRateLimitException error) {
        long retryAfter = error.retryAfterSeconds();
        return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
            .contentType(JSON)
            .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
            .bodyValue(Map.of(
                "error", "rate_limited",
                "retryAfterSeconds", retryAfter
            ));
    }
}
package cn.litx.speedtest.service;

import cn.litx.speedtest.support.SpeedTestRateLimitException;
import cn.litx.speedtest.vo.SpeedTestSettings;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * In-memory rate limiter for public speed test endpoints.
 *
 * <p>Three dimensions are enforced for public traffic: concurrent streams per
 * IP, bytes per minute per IP and requests per minute per IP. A global stream
 * cap protects the whole instance. Authenticated console traffic only shares
 * the stream caps, so an administrator's own high-bandwidth test cannot rate
 * limit itself. This state is intentionally local to one Halo instance;
 * multi-instance deployments should add proxy/WAF level limiting.</p>
 */
@Slf4j
@Component
public class SpeedTestRateLimiter {

    private static final long WINDOW_MS = 60_000L;
    private static final long CLEANUP_PERIOD_MINUTES = 5L;

    private final ConcurrentHashMap<String, IpWindow> windows = new ConcurrentHashMap<>();
    private final AtomicInteger globalStreams = new AtomicInteger();
    private final Clock clock;

    private volatile Disposable cleanupTask;

    public SpeedTestRateLimiter() {
        this(Clock.systemUTC());
    }

    public SpeedTestRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @PostConstruct
    void startCleanup() {
        cleanupTask = Schedulers.parallel().schedulePeriodically(
            this::cleanup,
            CLEANUP_PERIOD_MINUTES,
            CLEANUP_PERIOD_MINUTES,
            TimeUnit.MINUTES
        );
    }

    @PreDestroy
    void stopCleanup() {
        Disposable task = cleanupTask;
        if (task != null) {
            task.dispose();
        }
        windows.clear();
        globalStreams.set(0);
    }

    public Mono<Permit> acquire(
        String ip,
        long estimatedBytes,
        boolean stream,
        SpeedTestSettings settings
    ) {
        return Mono.fromSupplier(
            () -> acquireInternal(ip, estimatedBytes, stream, settings, true, true));
    }

    /**
     * Acquires a permit for authenticated console traffic. Both the per-IP
     * request budget and byte budget are skipped, because a single fast test
     * can legitimately issue thousands of chunk requests. Concurrency limits
     * and the global stream cap still apply.
     */
    public Mono<Permit> acquireConsole(
        String ip,
        long estimatedBytes,
        boolean stream,
        SpeedTestSettings settings
    ) {
        return Mono.fromSupplier(
            () -> acquireInternal(ip, estimatedBytes, stream, settings, false, false));
    }

    private Permit acquireInternal(
        String ip,
        long estimatedBytes,
        boolean stream,
        SpeedTestSettings settings,
        boolean meterRequests,
        boolean meterBytes
    ) {
        long now = clock.millis();
        IpWindow window = windows.computeIfAbsent(ip, key -> new IpWindow(now));

        synchronized (window) {
            window.refresh(now);

            if (stream && globalStreams.get() >= settings.globalMaxStreams()) {
                throw new SpeedTestRateLimitException(1);
            }
            if (stream && window.activeStreams >= settings.maxConcurrentPerIp()) {
                throw new SpeedTestRateLimitException(1);
            }
            if (meterRequests
                && window.requests + 1 > settings.maxRequestsPerMinutePerIp()) {
                throw new SpeedTestRateLimitException(retryAfterSeconds(window, now));
            }
            if (meterBytes
                && window.bytes + estimatedBytes > settings.maxBytesPerMinutePerIp()) {
                throw new SpeedTestRateLimitException(retryAfterSeconds(window, now));
            }

            if (meterRequests) {
                window.requests++;
            }
            if (meterBytes) {
                window.bytes += estimatedBytes;
            }
            if (stream) {
                window.activeStreams++;
                globalStreams.incrementAndGet();
            }
            return new Permit(window, estimatedBytes, stream, meterBytes);
        }
    }

    private long retryAfterSeconds(IpWindow window, long now) {
        long remaining = Math.max(1L, WINDOW_MS - (now - window.windowStart));
        return Math.max(1L, (remaining + 999L) / 1000L);
    }

    private void cleanup() {
        long now = clock.millis();
        windows.entrySet().removeIf(entry -> {
            IpWindow window = entry.getValue();
            synchronized (window) {
                return window.activeStreams == 0
                    && now - window.windowStart > WINDOW_MS * 2;
            }
        });
    }

    private static final class IpWindow {

        private long windowStart;
        private long bytes;
        private int requests;
        private int activeStreams;

        private IpWindow(long now) {
            this.windowStart = now;
        }

        private void refresh(long now) {
            if (now - windowStart >= WINDOW_MS) {
                windowStart = now;
                bytes = 0;
                requests = 0;
            }
        }
    }

    /**
     * A granted permit. Call {@link #release(long)} exactly once when the
     * stream ends; repeated calls are ignored.
     */
    public final class Permit {

        private final IpWindow window;
        private final long reservedBytes;
        private final boolean stream;
        private final boolean meterBytes;
        private final AtomicBoolean released = new AtomicBoolean();

        private Permit(
            IpWindow window,
            long reservedBytes,
            boolean stream,
            boolean meterBytes
        ) {
            this.window = window;
            this.reservedBytes = reservedBytes;
            this.stream = stream;
            this.meterBytes = meterBytes;
        }

        public void release() {
            release(reservedBytes);
        }

        public void release(long actualBytes) {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            synchronized (window) {
                if (meterBytes && actualBytes != reservedBytes) {
                    window.bytes += actualBytes - reservedBytes;
                }
                if (stream) {
                    window.activeStreams = Math.max(0, window.activeStreams - 1);
                    globalStreams.decrementAndGet();
                }
            }
        }
    }
}
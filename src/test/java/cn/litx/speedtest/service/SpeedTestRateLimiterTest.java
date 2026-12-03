package cn.litx.speedtest.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cn.litx.speedtest.support.SpeedTestRateLimitException;
import cn.litx.speedtest.vo.SpeedTestSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SpeedTestRateLimiterTest {

    @Test
    void enforcesConcurrentStreamLimitAndReleasesPermit() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(2, 1000, 100, 10);

        SpeedTestRateLimiter.Permit first = limiter.acquire("1.1.1.1", 10, true, settings).block();
        SpeedTestRateLimiter.Permit second = limiter.acquire("1.1.1.1", 10, true, settings).block();

        assertNotNull(first);
        assertNotNull(second);
        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("1.1.1.1", 10, true, settings).block());

        first.release(10);

        assertNotNull(limiter.acquire("1.1.1.1", 10, true, settings).block());
    }

    @Test
    void enforcesByteBudget() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(10, 100, 100, 10);

        SpeedTestRateLimiter.Permit permit = limiter.acquire("2.2.2.2", 60, true, settings).block();
        assertNotNull(permit);

        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("2.2.2.2", 60, false, settings).block());

        // The request only consumed 10 bytes; the other 50 are refunded.
        permit.release(10);
        assertNotNull(limiter.acquire("2.2.2.2", 60, false, settings).block());
    }

    @Test
    void consolePermitsSkipByteBudgetWithoutAffectingPublicWindow() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(10, 1000, 100, 10);

        SpeedTestRateLimiter.Permit download =
            limiter.acquire("6.6.6.6", 900, true, settings).block();
        assertNotNull(download);
        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("6.6.6.6", 200, false, settings).block());

        SpeedTestRateLimiter.Permit consoleDownload =
            limiter.acquireConsole("6.6.6.6", 50_000, true, settings).block();
        assertNotNull(consoleDownload);

        consoleDownload.release(50_000);
        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("6.6.6.6", 200, false, settings).block());
    }

    @Test
    void consolePermitsSkipRequestBudget() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(10, 1000, 1, 10);

        assertNotNull(limiter.acquire("7.7.7.7", 0, false, settings).block());
        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("7.7.7.7", 0, false, settings).block());

        // A fast console test issues thousands of chunk requests; none of them
        // may consume the public request budget or be rejected by it.
        assertNotNull(
            limiter.acquireConsole("7.7.7.7", 50_000, false, settings).block());
        assertNotNull(
            limiter.acquireConsole("7.7.7.7", 50_000, true, settings).block());

        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("7.7.7.7", 0, false, settings).block());
    }

    @Test
    void enforcesRequestBudgetAndResetsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(10, 1000, 1, 10);

        assertNotNull(limiter.acquire("3.3.3.3", 0, false, settings).block());
        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("3.3.3.3", 0, false, settings).block());

        clock.advance(Duration.ofSeconds(61));

        assertNotNull(limiter.acquire("3.3.3.3", 0, false, settings).block());
    }

    @Test
    void enforcesGlobalStreamLimit() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        SpeedTestRateLimiter limiter = new SpeedTestRateLimiter(clock);
        SpeedTestSettings settings = settings(10, 1000, 100, 1);

        SpeedTestRateLimiter.Permit permit = limiter.acquire("4.4.4.4", 10, true, settings).block();
        assertNotNull(permit);

        assertThrows(SpeedTestRateLimitException.class,
            () -> limiter.acquire("5.5.5.5", 10, true, settings).block());

        permit.release(10);
        assertNotNull(limiter.acquire("5.5.5.5", 10, true, settings).block());
    }

    private static SpeedTestSettings settings(
        int maxConcurrentPerIp,
        long maxBytesPerMinute,
        int maxRequestsPerMinute,
        int globalMaxStreams
    ) {
        return new SpeedTestSettings(
            true,
            10,
            4,
            64 * SpeedTestSettings.MIB,
            16 * SpeedTestSettings.MIB,
            maxConcurrentPerIp,
            maxBytesPerMinute,
            maxRequestsPerMinute,
            globalMaxStreams
        );
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
package cn.litx.speedtest.support;

/**
 * Thrown when a public speed test request exceeds a rate limit.
 */
public class SpeedTestRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    public SpeedTestRateLimitException(long retryAfterSeconds) {
        super("Too many speed test requests");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
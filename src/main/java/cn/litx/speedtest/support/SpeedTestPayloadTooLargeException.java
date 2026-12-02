package cn.litx.speedtest.support;

/**
 * Thrown when an upload exceeds the configured single-request limit.
 */
public class SpeedTestPayloadTooLargeException extends RuntimeException {

    public SpeedTestPayloadTooLargeException() {
        super("Upload exceeds the configured limit");
    }
}
package cn.litx.speedtest.vo;

/**
 * Normalized and bounded speed test settings used by the runtime.
 */
public record SpeedTestSettings(
    boolean publicEnabled,
    int testDurationSeconds,
    int connections,
    long maxDownloadBytes,
    long maxUploadBytes,
    int maxConcurrentPerIp,
    long maxBytesPerMinutePerIp,
    int maxRequestsPerMinutePerIp,
    int globalMaxStreams
) {

    public static final String GROUP = "basic";
    public static final long MIB = 1024L * 1024L;

    public static SpeedTestSettings defaults() {
        return new SpeedTestSettings(
            false,
            10,
            4,
            64 * MIB,
            16 * MIB,
            8,
            4096 * MIB,
            1200,
            64
        );
    }

    public static SpeedTestSettings from(RawSpeedTestSettings raw) {
        if (raw == null) {
            return defaults();
        }

        int connections = clamp(raw.connections(), 4, 1, 8);
        int maxConcurrentPerIp = Math.max(
            clamp(raw.maxConcurrentPerIp(), 8, 1, 16),
            connections
        );
        int globalMaxStreams = Math.max(
            clamp(raw.globalMaxStreams(), 64, 8, 256),
            connections
        );

        return new SpeedTestSettings(
            Boolean.TRUE.equals(raw.publicEnabled()),
            clamp(raw.testDurationSeconds(), 10, 5, 30),
            connections,
            clamp(raw.maxDownloadMiB(), 64, 1, 512) * MIB,
            clamp(raw.maxUploadMiB(), 16, 1, 128) * MIB,
            maxConcurrentPerIp,
            clamp(raw.maxBytesPerMinuteMiB(), 4096, 256, 20480) * MIB,
            clamp(raw.maxRequestsPerMinutePerIp(), 1200, 120, 6000),
            globalMaxStreams
        );
    }

    private static int clamp(Integer value, int defaultValue, int min, int max) {
        int actual = value == null ? defaultValue : value;
        return Math.max(min, Math.min(max, actual));
    }

    private static long clamp(Long value, long defaultValue, long min, long max) {
        long actual = value == null ? defaultValue : value;
        return Math.max(min, Math.min(max, actual));
    }
}
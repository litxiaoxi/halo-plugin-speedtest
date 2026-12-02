package cn.litx.speedtest.vo;

/**
 * Effective rate limit values shown in the console.
 */
public record SpeedTestLimits(
    int maxConcurrentPerIp,
    long maxBytesPerMinutePerIp,
    int maxRequestsPerMinutePerIp,
    int globalMaxStreams
) {

    public static SpeedTestLimits from(SpeedTestSettings settings) {
        return new SpeedTestLimits(
            settings.maxConcurrentPerIp(),
            settings.maxBytesPerMinutePerIp(),
            settings.maxRequestsPerMinutePerIp(),
            settings.globalMaxStreams()
        );
    }
}
package cn.litx.speedtest.vo;

/**
 * Raw settings read from the plugin Setting form. Fields are boxed so that
 * missing values can fall back to defaults instead of silently becoming zero.
 */
public record RawSpeedTestSettings(
    Boolean publicEnabled,
    Integer testDurationSeconds,
    Integer connections,
    Long maxDownloadMiB,
    Long maxUploadMiB,
    Integer maxConcurrentPerIp,
    Long maxBytesPerMinuteMiB,
    Integer maxRequestsPerMinutePerIp,
    Integer globalMaxStreams
) {
}
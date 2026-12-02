package cn.litx.speedtest.vo;

/**
 * Status payload for the console management page.
 */
public record SpeedTestConsoleStatus(
    boolean enabled,
    String publicPath,
    String publicUrl,
    SpeedTestPublicConfig config,
    SpeedTestLimits limits,
    String version
) {
}
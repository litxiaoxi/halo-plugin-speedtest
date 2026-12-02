package cn.litx.speedtest.vo;

/**
 * Public configuration consumed by the standalone speed test page.
 */
public record SpeedTestPublicConfig(
    boolean enabled,
    int testDurationSeconds,
    int connections,
    long maxDownloadBytes,
    long maxUploadBytes,
    int chunkSizeBytes,
    int pingSamples,
    String version
) {

    public static final int CHUNK_SIZE_BYTES = 1024 * 1024;
    public static final int PING_SAMPLES = 10;

    public static SpeedTestPublicConfig from(SpeedTestSettings settings, String version) {
        return from(settings, version, settings.publicEnabled());
    }

    public static SpeedTestPublicConfig from(
        SpeedTestSettings settings,
        String version,
        boolean enabled
    ) {
        return new SpeedTestPublicConfig(
            enabled,
            settings.testDurationSeconds(),
            settings.connections(),
            settings.maxDownloadBytes(),
            settings.maxUploadBytes(),
            CHUNK_SIZE_BYTES,
            PING_SAMPLES,
            version
        );
    }
}
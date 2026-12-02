package cn.litx.speedtest.vo;

/**
 * Result returned by the upload sink.
 */
public record UploadResult(long bytes, long durationMs) {
}
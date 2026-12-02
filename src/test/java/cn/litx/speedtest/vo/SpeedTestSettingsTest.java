package cn.litx.speedtest.vo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpeedTestSettingsTest {

    @Test
    void usesDefaultsWhenRawIsNull() {
        SpeedTestSettings settings = SpeedTestSettings.from(null);

        assertFalse(settings.publicEnabled());
        assertEquals(10, settings.testDurationSeconds());
        assertEquals(4, settings.connections());
        assertEquals(64 * SpeedTestSettings.MIB, settings.maxDownloadBytes());
        assertEquals(16 * SpeedTestSettings.MIB, settings.maxUploadBytes());
        assertEquals(8, settings.maxConcurrentPerIp());
        assertEquals(4096 * SpeedTestSettings.MIB, settings.maxBytesPerMinutePerIp());
        assertEquals(1200, settings.maxRequestsPerMinutePerIp());
        assertEquals(64, settings.globalMaxStreams());
    }

    @Test
    void clampsAndKeepsStreamLimitsAboveConnections() {
        RawSpeedTestSettings raw = new RawSpeedTestSettings(
            true,
            1,
            8,
            0L,
            999L,
            1,
            1L,
            1,
            1
        );

        SpeedTestSettings settings = SpeedTestSettings.from(raw);

        assertTrue(settings.publicEnabled());
        assertEquals(5, settings.testDurationSeconds());
        assertEquals(8, settings.connections());
        assertEquals(1 * SpeedTestSettings.MIB, settings.maxDownloadBytes());
        assertEquals(128 * SpeedTestSettings.MIB, settings.maxUploadBytes());
        assertEquals(8, settings.maxConcurrentPerIp());
        assertEquals(256 * SpeedTestSettings.MIB, settings.maxBytesPerMinutePerIp());
        assertEquals(120, settings.maxRequestsPerMinutePerIp());
        assertEquals(8, settings.globalMaxStreams());
    }
}
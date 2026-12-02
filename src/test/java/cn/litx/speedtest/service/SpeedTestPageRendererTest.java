package cn.litx.speedtest.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.litx.speedtest.support.PluginInfo;
import org.junit.jupiter.api.Test;

class SpeedTestPageRendererTest {

    @Test
    void rendersPublicAndConsoleVariants() {
        SpeedTestPageRenderer renderer =
            new SpeedTestPageRenderer(new PluginInfo("plugin-speedtest", "9.9.9"));

        renderer.load();
        String publicHtml = renderer.publicHtml();
        String consoleHtml = renderer.consoleHtml();

        assertTrue(publicHtml.contains(
            "data-api-base=\"/apis/api.speedtest.litx.cn/v1alpha1\""));
        assertTrue(publicHtml.contains("data-mode=\"public\""));
        assertTrue(publicHtml.contains("app.js?v=9.9.9"));
        assertTrue(publicHtml.contains("styles.css?v=9.9.9"));

        assertTrue(consoleHtml.contains(
            "data-api-base=\"/apis/console.api.speedtest.litx.cn/v1alpha1\""));
        assertTrue(consoleHtml.contains("data-mode=\"console\""));
        assertFalse(consoleHtml.contains("__ASSET_VERSION__"));
        assertFalse(consoleHtml.contains("__API_BASE__"));
        assertFalse(consoleHtml.contains("__PAGE_MODE__"));
    }
}
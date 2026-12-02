package cn.litx.speedtest.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.litx.speedtest.support.PluginInfo;
import org.junit.jupiter.api.Test;

class SpeedTestPageRendererTest {

    @Test
    void loadsStandalonePageAndReplacesAssetVersion() {
        SpeedTestPageRenderer renderer =
            new SpeedTestPageRenderer(new PluginInfo("plugin-speedtest", "9.9.9"));

        renderer.load();
        String html = renderer.html();

        assertTrue(html.contains("data-api-base=\"/apis/api.speedtest.litx.cn/v1alpha1\""));
        assertTrue(html.contains("app.js?v=9.9.9"));
        assertTrue(html.contains("styles.css?v=9.9.9"));
        assertFalse(html.contains("__ASSET_VERSION__"));
    }
}
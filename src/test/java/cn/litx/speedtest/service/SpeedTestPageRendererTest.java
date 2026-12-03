package cn.litx.speedtest.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.litx.speedtest.support.PluginInfo;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SpeedTestPageRendererTest {

    private static final Pattern ASSET_VERSION =
        Pattern.compile("app\\.js\\?v=(9\\.9\\.9-[0-9a-f]{12})");

    @Test
    void rendersPublicAndConsoleVariants() {
        SpeedTestPageRenderer renderer =
            new SpeedTestPageRenderer(new PluginInfo("plugin-speedtest", "9.9.9"));

        renderer.load();
        String publicHtml = renderer.publicHtml();
        String consoleHtml = renderer.consoleHtml();

        assertTrue(publicHtml.contains(
            "data-api-base=\"/apis/api.speedtest.litx.cn/v1alpha1\""));

        Matcher matcher = ASSET_VERSION.matcher(publicHtml);
        assertTrue(matcher.find());
        String assetVersion = matcher.group(1);
        assertTrue(publicHtml.contains("styles.css?v=" + assetVersion));
        assertTrue(publicHtml.contains("favicon.svg?v=" + assetVersion));
        assertTrue(publicHtml.contains(
            "data-asset-version=\"" + assetVersion + "\""));

        assertTrue(consoleHtml.contains(
            "data-api-base=\"/apis/console.api.speedtest.litx.cn/v1alpha1\""));
        assertTrue(consoleHtml.contains("app.js?v=" + assetVersion));
        assertFalse(consoleHtml.contains("__ASSET_VERSION__"));
        assertFalse(consoleHtml.contains("__API_BASE__"));
    }
}
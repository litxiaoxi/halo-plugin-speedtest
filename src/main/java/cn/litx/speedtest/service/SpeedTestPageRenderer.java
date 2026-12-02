package cn.litx.speedtest.service;

import cn.litx.speedtest.support.PluginInfo;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Loads the standalone public page once at plugin startup and replaces the
 * asset version placeholder. Request handling therefore performs no file I/O.
 */
@Component
@RequiredArgsConstructor
public class SpeedTestPageRenderer {

    private static final String PAGE_PATH = "/static/speedtest/index.html";
    private static final String ASSET_VERSION_PLACEHOLDER = "__ASSET_VERSION__";

    private final PluginInfo pluginInfo;

    private volatile String cachedHtml;

    @PostConstruct
    void load() {
        try (InputStream input = getClass().getResourceAsStream(PAGE_PATH)) {
            if (input == null) {
                throw new IllegalStateException("Speed test page not found: " + PAGE_PATH);
            }
            String html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            cachedHtml = html.replace(ASSET_VERSION_PLACEHOLDER, pluginInfo.version());
        } catch (IOException error) {
            throw new IllegalStateException("Failed to load speed test page", error);
        }
    }

    public String html() {
        String html = cachedHtml;
        if (html == null) {
            throw new IllegalStateException("Speed test page has not been loaded");
        }
        return html;
    }
}
package cn.litx.speedtest.service;

import cn.litx.speedtest.support.PluginInfo;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Loads the standalone page once and renders the public and console variants.
 * Request handling therefore performs no file I/O.
 */
@Component
@RequiredArgsConstructor
public class SpeedTestPageRenderer {

    private static final String PAGE_PATH = "/static/speedtest/index.html";
    private static final String ASSET_VERSION_PLACEHOLDER = "__ASSET_VERSION__";
    private static final String PAGE_MODE_PLACEHOLDER = "__PAGE_MODE__";
    private static final String API_BASE_PLACEHOLDER = "__API_BASE__";
    private static final String PUBLIC_API_BASE =
        "/apis/api.speedtest.litx.cn/v1alpha1";
    private static final String CONSOLE_API_BASE =
        "/apis/console.api.speedtest.litx.cn/v1alpha1";

    private final PluginInfo pluginInfo;

    private volatile String publicHtml;
    private volatile String consoleHtml;

    @PostConstruct
    void load() {
        try (InputStream input = getClass().getResourceAsStream(PAGE_PATH)) {
            if (input == null) {
                throw new IllegalStateException("Speed test page not found: " + PAGE_PATH);
            }
            String html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            publicHtml = render(html, "public", PUBLIC_API_BASE);
            consoleHtml = render(html, "console", CONSOLE_API_BASE);
        } catch (IOException error) {
            throw new IllegalStateException("Failed to load speed test page", error);
        }
    }

    public String publicHtml() {
        String html = publicHtml;
        if (html == null) {
            throw new IllegalStateException("Speed test page has not been loaded");
        }
        return html;
    }

    public String consoleHtml() {
        String html = consoleHtml;
        if (html == null) {
            throw new IllegalStateException("Speed test page has not been loaded");
        }
        return html;
    }

    private String render(String html, String mode, String apiBase) {
        return html
            .replace(ASSET_VERSION_PLACEHOLDER, pluginInfo.version())
            .replace(PAGE_MODE_PLACEHOLDER, mode)
            .replace(API_BASE_PLACEHOLDER, apiBase);
    }
}
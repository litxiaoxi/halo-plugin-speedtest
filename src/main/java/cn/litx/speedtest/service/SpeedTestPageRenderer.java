package cn.litx.speedtest.service;

import cn.litx.speedtest.support.PluginInfo;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Loads the standalone page once and renders the public and console variants.
 * Request handling therefore performs no file I/O.
 *
 * <p>The asset version combines the plugin version with a hash of the static
 * files. Plugin static assets are served with a one-year cache lifetime, so a
 * same-version redeploy would otherwise keep serving stale JavaScript.</p>
 */
@Component
@RequiredArgsConstructor
public class SpeedTestPageRenderer {

    private static final String PAGE_PATH = "/static/speedtest/index.html";
    private static final List<String> ASSET_PATHS = List.of(
        PAGE_PATH,
        "/static/speedtest/app.js",
        "/static/speedtest/engine.js",
        "/static/speedtest/styles.css",
        "/static/speedtest/favicon.svg"
    );
    private static final int HASH_LENGTH = 12;
    private static final String ASSET_VERSION_PLACEHOLDER = "__ASSET_VERSION__";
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
            String assetVersion = assetVersion();
            publicHtml = render(html, PUBLIC_API_BASE, assetVersion);
            consoleHtml = render(html, CONSOLE_API_BASE, assetVersion);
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

    private String render(String html, String apiBase, String assetVersion) {
        return html
            .replace(ASSET_VERSION_PLACEHOLDER, assetVersion)
            .replace(API_BASE_PLACEHOLDER, apiBase);
    }

    private String assetVersion() throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is not available", error);
        }

        for (String path : ASSET_PATHS) {
            try (InputStream input = getClass().getResourceAsStream(path)) {
                if (input == null) {
                    throw new IllegalStateException("Speed test asset not found: " + path);
                }
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    digest.update(buffer, 0, read);
                }
            }
        }

        String hash = HexFormat.of().formatHex(digest.digest()).substring(0, HASH_LENGTH);
        return pluginInfo.version() + "-" + hash;
    }
}
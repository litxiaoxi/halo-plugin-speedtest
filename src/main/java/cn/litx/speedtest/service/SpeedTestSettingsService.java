package cn.litx.speedtest.service;

import cn.litx.speedtest.vo.RawSpeedTestSettings;
import cn.litx.speedtest.vo.SpeedTestSettings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;

/**
 * Reads and normalizes plugin settings. Halo caches the underlying setting
 * values and refreshes them when the form is saved.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpeedTestSettingsService {

    private final ReactiveSettingFetcher settingFetcher;

    public Mono<SpeedTestSettings> current() {
        return settingFetcher.fetch(SpeedTestSettings.GROUP, RawSpeedTestSettings.class)
            .map(SpeedTestSettings::from)
            .defaultIfEmpty(SpeedTestSettings.defaults())
            .onErrorResume(error -> {
                log.warn("Failed to read speed test settings, using safe defaults", error);
                return Mono.just(SpeedTestSettings.defaults());
            });
    }
}
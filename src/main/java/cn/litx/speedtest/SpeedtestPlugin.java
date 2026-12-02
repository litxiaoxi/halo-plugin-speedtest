package cn.litx.speedtest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;

/**
 * Speed test plugin entry point.
 */
@Slf4j
@Component
public class SpeedtestPlugin extends BasePlugin {

    public SpeedtestPlugin(PluginContext pluginContext) {
        super(pluginContext);
    }

    @Override
    public void start() {
        log.info("Speedtest plugin started, version={}", context.getVersion());
    }

    @Override
    public void stop() {
        log.info("Speedtest plugin stopped");
    }
}
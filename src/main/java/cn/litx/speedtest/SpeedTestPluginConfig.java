package cn.litx.speedtest;

import cn.litx.speedtest.support.PluginInfo;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes plugin metadata to components that cannot receive {@code PluginContext}
 * through their own constructors.
 */
@Configuration
public class SpeedTestPluginConfig {

    @Bean
    PluginInfo pluginInfo(SpeedtestPlugin plugin) {
        var context = plugin.getContext();
        return new PluginInfo(context.getName(), context.getVersion());
    }
}
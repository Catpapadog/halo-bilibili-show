package run.halo.plugin.bilibili;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;
import run.halo.plugin.bilibili.service.BilibiliService;

@Slf4j
@Component
public class BilibiliPlugin extends BasePlugin {

    private final BilibiliService bilibiliService;

    public BilibiliPlugin(PluginContext pluginContext, BilibiliService bilibiliService) {
        super(pluginContext);
        this.bilibiliService = bilibiliService;
    }

    @Override
    public void stop() {
        bilibiliService.clearCache();
        log.info("PluginBilibili stopped and cache cleared.");
    }
}

package irden.space.proxy.plugin.launcher;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "launcher")
public record LauncherConfig(
        boolean enabled,
        String bearerToken,
        @DefaultValue Mods mods
) {


    public record Mods(
            @DefaultValue("config/plugins/launcher/mods") String path,
            @DefaultValue("config/plugins/launcher/mods-test") String betaPath,
            @DefaultValue("15s") Duration indexTtl
    ) {
    }
}

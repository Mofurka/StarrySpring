package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PluginDefinition;
import irden.space.proxy.plugin.api.ProxyPlugin;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;


@PluginDefinition(
        id = "session-watchdog",
        name = "Session Watchdog",
        version = "1.0.0",
        author = "https://github.com/Mofurka",
        description = "Закрывает залипшие сессии, клиент которых перестал отвечать, чтобы персонаж не оставался на нативном сервере"
)
@Component
@EnableConfigurationProperties(SessionWatchdogConfiguration.class)
public final class SessionWatchdogPlugin implements ProxyPlugin {
}

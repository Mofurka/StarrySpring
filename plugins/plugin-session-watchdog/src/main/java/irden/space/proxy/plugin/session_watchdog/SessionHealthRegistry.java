package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PluginSessionContext;
import irden.space.proxy.plugin.api.annotations.OnConnectionSuccess;
import irden.space.proxy.plugin.api.annotations.OnDisconnected;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


@Slf4j
@Component
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class SessionHealthRegistry {

    private final Map<String, SessionHealth> sessions = new ConcurrentHashMap<>();

    @OnConnectionSuccess
    public void onConnectionSuccess(PluginSessionContext context) {
        sessions.put(context.sessionId(), new SessionHealth(context));
        log.debug("Watching session {} from {}", context.sessionId(), context.clientIp());
    }

    @OnDisconnected
    public void onDisconnected(PluginSessionContext context) {
        SessionHealth removed = sessions.remove(context.sessionId());
        if (removed != null) {
            log.debug("Stopped watching session {} ({} ms alive)", removed.sessionId(), removed.sessionAgeMillis());
        }
    }

    public SessionHealth find(String sessionId) {
        return sessionId == null ? null : sessions.get(sessionId);
    }

    public Collection<SessionHealth> all() {
        return sessions.values();
    }


    public List<SessionHealth> findByPlayerUuid(String playerUuid, String excludedSessionId) {
        if (playerUuid == null) {
            return List.of();
        }

        List<SessionHealth> matches = new ArrayList<>(1);
        for (SessionHealth health : sessions.values()) {
            if (playerUuid.equals(health.playerUuid()) && !playerUuid.isBlank()
                    && !health.sessionId().equals(excludedSessionId)) {
                matches.add(health);
            }
        }
        return matches;
    }

    public int size() {
        return sessions.size();
    }
}

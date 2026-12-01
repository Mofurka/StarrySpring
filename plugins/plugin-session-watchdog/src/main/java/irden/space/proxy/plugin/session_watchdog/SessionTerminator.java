package irden.space.proxy.plugin.session_watchdog;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class SessionTerminator {

    private final SessionWatchdogConfiguration configuration;
    private final AtomicLong terminatedSessions = new AtomicLong();


    public boolean terminate(SessionHealth health, String reason) {
        if (!health.tryReap()) {
            return false;
        }

        if (configuration.dryRun()) {
            log.warn("[dry-run] Session would be closed: {} - {}", health.describe(), reason);
            return false;
        }

        health.markClosing();
        try {
            health.session().close();
        } catch (Exception e) {
            log.warn("Failed to close session {} - {}", health.sessionId(), reason, e);
            return false;
        }

        log.warn(
                "Closed session: {} - {} (total closed by watchdog: {})",
                health.describe(),
                reason,
                terminatedSessions.incrementAndGet()
        );
        return true;
    }

    public long terminatedSessions() {
        return terminatedSessions.get();
    }
}

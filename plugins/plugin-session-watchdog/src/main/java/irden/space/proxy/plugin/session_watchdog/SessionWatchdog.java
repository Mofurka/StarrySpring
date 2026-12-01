package irden.space.proxy.plugin.session_watchdog;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class SessionWatchdog {

    private final SessionHealthRegistry registry;
    private final SessionSilencePolicy silencePolicy;
    private final SessionTerminator terminator;
    private final SessionWatchdogConfiguration configuration;

    @Scheduled(fixedDelayString = "${session-watchdog.sweep-interval-millis:1000}")
    public void sweep() {
        for (SessionHealth health : registry.all()) {
            try {
                inspect(health);
            } catch (Exception e) {
                log.warn("Watchdog check failed for session {}", health.sessionId(), e);
            }
        }
    }

    private void inspect(SessionHealth health) {
        if (health.isClosing()) {
            return;
        }

        long budgetMillis = silencePolicy.budgetMillis(health.phase());
        long silenceMillis = health.clientSilenceMillis();

        if (silenceMillis < budgetMillis) {
            health.clearSuspect();
            return;
        }

        if (health.markSuspect()) {
            log.warn(
                    "Session looks dead: {} - no client packet for {} ms (budget {} ms, last ping {} ms ago, last pong {} ms ago)",
                    health.describe(),
                    silenceMillis,
                    budgetMillis,
                    health.pingSilenceMillis(),
                    health.pongSilenceMillis()
            );
            return;
        }

        if (health.suspectForMillis() < configuration.confirmDelayMillis()) {
            return;
        }

        terminator.terminate(
                health,
                "client is silent for %d ms in phase %s".formatted(silenceMillis, health.phase())
        );
    }
}

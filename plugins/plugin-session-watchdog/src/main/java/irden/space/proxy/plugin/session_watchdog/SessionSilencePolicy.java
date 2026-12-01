package irden.space.proxy.plugin.session_watchdog;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;


@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class SessionSilencePolicy {

    private final SessionWatchdogConfiguration configuration;

    public long budgetMillis(SessionPhase phase) {
        return switch (phase) {
            case IN_WORLD -> configuration.inWorldSilenceMillis();
            case LOADING -> configuration.loadingSilenceMillis();
            case HANDSHAKE -> configuration.handshakeSilenceMillis();
            case CLOSING -> Long.MAX_VALUE;
        };
    }


    public boolean isOverBudget(SessionHealth health) {
        return !health.isClosing() && health.clientSilenceMillis() >= budgetMillis(health.phase());
    }
}

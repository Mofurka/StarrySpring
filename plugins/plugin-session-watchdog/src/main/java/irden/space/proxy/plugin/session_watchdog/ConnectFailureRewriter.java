package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.plugin.api.annotations.PacketHandler;
import irden.space.proxy.plugin.utils.messages.MessageUtils;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.packet.connect.ConnectFailure;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.Locale;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class ConnectFailureRewriter {

    private static final String DUPLICATE_UUID_MARKER = "duplicate player uuid";

    private final SessionWatchdogConfiguration configuration;
    private final MessageUtils messageUtils;

    @PacketHandler(value = PacketType.CONNECT_FAILURE, direction = PacketDirection.TO_CLIENT)
    public PacketDecision onConnectFailure(PacketInterceptionContext context) {
        if (!configuration.rewriteDuplicateUuidMessage()) {
            return null;
        }

        String reason = readReason(context);
        if (reason == null || !reason.toLowerCase(Locale.ROOT).contains(DUPLICATE_UUID_MARKER)) {
            return null;
        }

        log.info(
                "Session {} was rejected by the native server with '{}', showing the player an explanation instead",
                context.session().sessionId(),
                reason
        );
        return context.replaceWithPayload(new ConnectFailure(messageUtils.get("session_watchdog.duplicate_uuid")));
    }

    private String readReason(PacketInterceptionContext context) {
        try {
            ConnectFailure failure = context.parsedPayload(ConnectFailure.class);
            return failure == null ? null : failure.reason();
        } catch (RuntimeException e) {
            log.debug("Could not read CONNECT_FAILURE of session {}: {}", context.session().sessionId(), e.getMessage());
            return null;
        }
    }
}

package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.plugin.api.annotations.PacketHandler;
import irden.space.proxy.plugin.utils.messages.MessageUtils;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.packet.client_connect.ClientConnect;
import irden.space.proxy.protocol.payload.packet.connect.ConnectFailure;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.List;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class DuplicateUuidGuard {

    private final SessionHealthRegistry registry;
    private final SessionSilencePolicy silencePolicy;
    private final SessionTerminator terminator;
    private final SessionWatchdogConfiguration configuration;
    private final MessageUtils messageUtils;

    @PacketHandler(value = PacketType.CLIENT_CONNECT, direction = PacketDirection.TO_SERVER)
    public PacketDecision onClientConnect(PacketInterceptionContext context) {
        if (!configuration.reclaimOnReconnect()) {
            return null;
        }

        ClientConnect clientConnect = ClientConnects.read(context);
        String playerUuid = ClientConnects.playerUuid(clientConnect);
        if (playerUuid == null) {
            return null;
        }

        List<SessionHealth> staleSessions = registry.findByPlayerUuid(playerUuid, context.session().sessionId())
                .stream()
                .filter(silencePolicy::isOverBudget)
                .toList();
        if (staleSessions.isEmpty()) {
            return null;
        }

        boolean closedAny = false;
        for (SessionHealth staleSession : staleSessions) {
            closedAny |= terminator.terminate(
                    staleSession,
                    "reclaimed by a reconnect of the same player from " + context.session().clientIp()
            );
        }

        if (!closedAny || !configuration.notifyReclaimedPlayer()) {
            return null;
        }

        String message = messageUtils.get("session_watchdog.reclaim.retry");
        log.info(
                "Reclaimed a stuck session of uuid={} for a reconnect from {}, asking the player to retry",
                playerUuid,
                context.session().clientIp()
        );
        return PacketDecision.cancel(
                () -> context.session().sendToClient(PacketType.CONNECT_FAILURE, new ConnectFailure(message))
        );
    }
}

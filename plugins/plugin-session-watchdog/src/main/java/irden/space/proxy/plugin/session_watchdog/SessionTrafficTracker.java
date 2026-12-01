package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.plugin.api.PluginContext;
import irden.space.proxy.plugin.api.annotations.OnLoad;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.packet.client_connect.ClientConnect;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;


@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(value = "session-watchdog.enabled", matchIfMissing = true)
public class SessionTrafficTracker {

    private static final Set<PacketType> SERVER_SIGNALS = EnumSet.of(
            PacketType.CONNECT_SUCCESS,
            PacketType.WORLD_START,
            PacketType.WORLD_STOP,
            PacketType.PONG,
            PacketType.SERVER_DISCONNECT
    );

    private final SessionHealthRegistry registry;

    @OnLoad
    public void registerInterceptors(PluginContext context) {
        context.packetInterceptorRegistry().register(
                EnumSet.allOf(PacketType.class),
                PacketDirection.TO_SERVER,
                this::onClientPacket
        );
        context.packetInterceptorRegistry().register(
                SERVER_SIGNALS,
                PacketDirection.TO_CLIENT,
                this::onServerPacket
        );
        log.info("Session watchdog is tracking client liveness");
    }

    private PacketDecision onClientPacket(PacketInterceptionContext context) {
        SessionHealth health = registry.find(context.session().sessionId());
        if (health == null) {
            return null;
        }

        health.recordClientPacket();

        PacketType packetType = context.envelope().packetType();
        if (packetType == null) {
            return null;
        }

        switch (packetType) {
            case PING -> health.recordPing();
            case CLIENT_CONNECT -> identifyPlayer(health, context);
            case WORLD_START_ACKNOWLEDGE -> health.enterPhase(SessionPhase.IN_WORLD);
            case PLAYER_WARP, FLY_SHIP -> health.enterPhase(SessionPhase.LOADING);
            case CLIENT_DISCONNECT_REQUEST -> health.markClosing();
            default -> {
                // остатки уже показывают
            }
        }
        return null;
    }

    private PacketDecision onServerPacket(PacketInterceptionContext context) {
        SessionHealth health = registry.find(context.session().sessionId());
        if (health == null) {
            return null;
        }

        PacketType packetType = context.envelope().packetType();
        if (packetType == null) {
            return null;
        }

        switch (packetType) {
            case PONG -> health.recordPong();
            // Хендшейк пройден, но мира ещё нет; WORLD_STOP - варп; WORLD_START - клиент грузит мир
            case CONNECT_SUCCESS, WORLD_START, WORLD_STOP -> health.enterPhase(SessionPhase.LOADING);
            case SERVER_DISCONNECT -> health.markClosing();
            default -> {
                // В SERVER_SIGNALS других типов нет.
            }
        }
        return null;
    }

    private void identifyPlayer(SessionHealth health, PacketInterceptionContext context) {
        ClientConnect clientConnect = ClientConnects.read(context);
        if (clientConnect == null) {
            log.debug("Could not read CLIENT_CONNECT of session {}", health.sessionId());
            return;
        }
        health.identifyPlayer(ClientConnects.playerUuid(clientConnect), clientConnect.playerName());
    }
}

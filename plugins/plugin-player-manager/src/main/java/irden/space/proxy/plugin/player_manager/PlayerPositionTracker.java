package irden.space.proxy.plugin.player_manager;

import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.plugin.api.PluginSessionContext;
import irden.space.proxy.plugin.api.annotations.OnDisconnected;
import irden.space.proxy.plugin.api.annotations.PacketHandler;
import irden.space.proxy.plugin.command_handler.entity_message.EntityMessageService;
import irden.space.proxy.plugin.player_manager.api.PlayerManagerApi;
import irden.space.proxy.plugin.player_manager.events.PlayerMovedEvent;
import irden.space.proxy.plugin.player_manager.model.Player;
import irden.space.proxy.plugin.player_manager.model.player_position.*;
import irden.space.proxy.protocol.codec.variant.IntVariantValue;
import irden.space.proxy.protocol.codec.variant.MapVariantValue;
import irden.space.proxy.protocol.codec.variant.VariantValue;
import irden.space.proxy.protocol.codec.variant.Variants;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.common.vectors.StarVec2F;
import irden.space.proxy.protocol.payload.common.vectors.StarVec3I;
import irden.space.proxy.protocol.payload.common.warp.action.ToAliasWarpAction;
import irden.space.proxy.protocol.payload.common.warp.action.ToAliasWarpAction.WarpAliasType;
import irden.space.proxy.protocol.payload.common.warp.action.ToPlayerWarpAction;
import irden.space.proxy.protocol.payload.common.warp.action.ToWorldWarpAction;
import irden.space.proxy.protocol.payload.common.warp.action.WarpAction;
import irden.space.proxy.protocol.payload.common.warp.target.*;
import irden.space.proxy.protocol.payload.packet.entity.type.player.PlayerNetState;
import irden.space.proxy.protocol.payload.packet.warp.player_warp.PlayerWarp;
import irden.space.proxy.protocol.payload.packet.warp.player_warp_result.PlayerWarpResult;
import irden.space.proxy.protocol.payload.packet.world_start.WorldStart;
import irden.space.proxy.protocol.util.MapVariantUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;


@Component
@Slf4j
@RequiredArgsConstructor
public class PlayerPositionTracker {
    private static final Map<String, PlayerPosition> playerPositionMap = new ConcurrentHashMap<>();
    private static final float MAX_GUESSED_JUMP = 200;
    private static final Map<String, String> playerUuids = new ConcurrentHashMap<>();
    private final PlayerManagerApi playerManagerApi;
    private final EntityMessageService entityMessageService;
    private final ApplicationEventPublisher eventPublisher;

    @PacketHandler(value = PacketType.PLAYER_WARP_RESULT, direction = PacketDirection.TO_CLIENT)
    public PacketDecision onPlayerWarpResult(PacketInterceptionContext ctx) {
        PlayerWarpResult result = ctx.parsedPayload(PlayerWarpResult.class);
        if (result == null || !result.warpSuccess()) {
            return PacketDecision.forward();
        }

        Optional<Player> maybePlayer = playerManagerApi.findPlayerBySessionId(ctx.session().sessionId());
        if (maybePlayer.isEmpty()) {
            return PacketDecision.forward();
        }
        Player player = maybePlayer.get();
        PlayerPosition position = positionOf(ctx.session().sessionId(), player);

        applyWarp(position, player, result.warpAction());
        return PacketDecision.forward();
    }

    // Определяем новую локацию по типу варпа. Для RETURN просто меняем местами current/previous.
    // Для ORBITED и CELESTIAL_WORLD координаты придут из world_start - здесь оставляем current как есть,
    // сдвигая только previous (world_start перезапишет current на CelestialWorld).
    private void applyWarp(PlayerPosition position, Player player, WarpAction warpAction) {
        PlayerLocation current = position.getCurrentLocation();

        // RETURN - возврат в предыдущую локацию: swap.
        if (warpAction instanceof ToAliasWarpAction(WarpAliasType aliasId) && aliasId == WarpAliasType.RETURN) {
            position.setCurrentLocation(position.getPreviousLocation());
            position.setPreviousLocation(current);
            return;
        }

        PlayerLocation next = resolveLocation(player, warpAction);
        position.setPreviousLocation(current);
        if (next != null) {
            position.setCurrentLocation(next);
        }
    }

    // Возвращает новую локацию, либо null если её должен доопределить world_start (celestial-миры без координат в варпе).
    private PlayerLocation resolveLocation(Player player, WarpAction warpAction) {
        return switch (warpAction) {
            case ToAliasWarpAction(WarpAliasType aliasId) -> switch (aliasId) {
                case SHIP -> new PlayerShip(player.uuid());
                case ORBITED -> null; // спуск на орбитируемую планету - координаты из world_start
                case RETURN -> null;  // обработано в applyWarp
            };
            case ToPlayerWarpAction(var playerIdHex) -> playerManagerApi.findPlayerByUuid(playerIdHex.toHex(), true)
                    .map(target -> target.position().getCurrentLocation())
                    .orElse(null);
            case ToWorldWarpAction(WorldTarget target) -> switch (target) {
                case CelestialWorldTarget(var coordinates, _) ->
                        new CelestialWorld(coordinates.location(), coordinates.worldPlanetId(), coordinates.worldSatelliteId());
                case PlayerWorldTarget(var shipUuid, _) -> new PlayerShip(shipUuid);
                case UniqueWorldTarget(var worldName, var instanceUuid, _, _) ->
                        new InstanceWorld(worldName, instanceUuid);
                case MissionWorldTarget(var worldName) -> new InstanceWorld(worldName, null);
            };
        };
    }

    // Если при старте мира отсутствуют celestialParameters, то это скорее всего какой-нибудь инстанс или корабль игрока
    // celestialParameters есть только у celestial world, у всех остальных его нет, ибо это инстансы не расположенные в системе
    @PacketHandler(value = PacketType.WORLD_START, direction = PacketDirection.TO_CLIENT)
    public PacketDecision onWorldStart(PacketInterceptionContext ctx) {
        WorldStart worldStart = ctx.parsedPayload(WorldStart.class);
        Optional<Player> maybePlayer = playerManagerApi.findPlayerBySessionId(ctx.session().sessionId());
        if (maybePlayer.isEmpty()) {
            return PacketDecision.cancel();
        }

        Player player = maybePlayer.get();
        PlayerPosition position = positionOf(ctx.session().sessionId(), player);

        PlayerLocation fromWorld = position.getPreviousLocation();
        Float fromX = position.getX();
        Float fromY = position.getY();
        StarVec2F playerStart = worldStart.playerStart();
        position.setX(playerStart.x());
        position.setY(playerStart.y());

        readCelestialWorld(worldStart.templateData()).ifPresent(position::setCurrentLocation);
        publish(PlayerMovedEvent.Kind.WORLD_STARTED, ctx.session().sessionId(), fromWorld, fromX, fromY, position);

        return PacketDecision.forward();
    }

    private static boolean fitsInt(long value) {
        return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE;
    }

    private Optional<CelestialWorld> readCelestialWorld(VariantValue templateData) {
        if (!(templateData instanceof MapVariantValue template)) {
            return Optional.empty();
        }

        VariantValue[] location = MapVariantUtils.getList(template, "celestialParameters", "coordinate", "location");
        Integer planet = MapVariantUtils.getInt(template, "celestialParameters", "coordinate", "planet");
        Integer satellite = MapVariantUtils.getInt(template, "celestialParameters", "coordinate", "satellite");

        if (location == null || location.length != 3 || planet == null || satellite == null) {
            return Optional.empty();
        }
        if (!(location[0] instanceof IntVariantValue(long x)
                && location[1] instanceof IntVariantValue(long y)
                && location[2] instanceof IntVariantValue(long z))) {
            return Optional.empty();
        }
        if (!fitsInt(x) || !fitsInt(y) || !fitsInt(z)) {
            return Optional.empty();
        }

        return Optional.of(new CelestialWorld(new StarVec3I((int) x, (int) y, (int) z), planet, satellite));
    }

    private static boolean tooFar(Float from, Float to) {
        return from != null && to != null && Math.abs(to - from) > MAX_GUESSED_JUMP;
    }

    @PacketHandler(value = PacketType.ENTITY_UPDATE, direction = PacketDirection.TO_SERVER)
    public PacketDecision onEntityUpdate(PacketInterceptionContext ctx) {
        PlayerNetState playerNetState = ctx.parsedPayload(PlayerNetState.class);
        if (playerNetState == null || playerNetState.movementController() == null) {
            return PacketDecision.forward();
        }

        PlayerPosition position = playerPositionMap.get(ctx.session().sessionId());
        if (position == null) {
            return PacketDecision.forward();
        }

        Float fromX = position.getX();
        Float fromY = position.getY();

        if (Boolean.TRUE.equals(playerNetState.movementGuessed())
                && (tooFar(fromX, playerNetState.movementController().xPosition()) || tooFar(fromY, playerNetState.movementController().yPosition()))) {
            log.debug("Ignoring a guessed movement of session {}: ({}, {}) -> ({}, {})", ctx.session().sessionId(), fromX, fromY,
                    playerNetState.movementController().xPosition(), playerNetState.movementController().yPosition());
            return PacketDecision.forward();
        }

        if (playerNetState.movementController().xPosition() != null) {
            position.setX(playerNetState.movementController().xPosition());
        }
        if (playerNetState.movementController().yPosition() != null) {
            position.setY(playerNetState.movementController().yPosition());
        }

        if (!Objects.equals(fromX, position.getX()) || !Objects.equals(fromY, position.getY())) {
            publish(PlayerMovedEvent.Kind.MOVED, ctx.session().sessionId(), position.getCurrentLocation(), fromX, fromY, position);
        }

        return PacketDecision.forward();
    }

    @PacketHandler(value = PacketType.PLAYER_WARP, direction = PacketDirection.TO_SERVER)
    public PacketDecision onPlayerWarp(PacketInterceptionContext ctx) {
        PlayerWarp playerWarp = ctx.parsedPayload(PlayerWarp.class);
        if (playerWarp.warpAction() instanceof ToPlayerWarpAction(var uuid)) {
            Optional<Player> optionalPlayer = playerManagerApi.findPlayer(uuid.toString(), false);
            if (optionalPlayer.isPresent()) {
                var optionalFrom = playerManagerApi.findPlayerBySessionId(ctx.session().sessionId());
                if (optionalFrom.isPresent()) {
                    Player from = optionalFrom.get();
                    Player to = optionalPlayer.get();
                    if (from.position().getCurrentLocation().equals(to.position().getCurrentLocation())) {
                        PlayerPosition position = to.position();
                        entityMessageService.sendToEntity(from.sessionContext(), from.entityId(), "warp", Variants.of("Nowhere=%s.%s".formatted(position.getX().intValue(), position.getY().intValue())));
                        return PacketDecision.cancel();
                    }
                }
            }
        }
        return PacketDecision.forward();
    }


    @OnDisconnected
    public void onDisconnectingSession(PluginSessionContext session) {
        PlayerPosition position = playerPositionMap.remove(session.sessionId());

        if (position != null) {
            publish(PlayerMovedEvent.Kind.LEFT, session.sessionId(), position.getCurrentLocation(), position.getX(), position.getY(), position);
        }

        playerUuids.remove(session.sessionId());
    }

    private PlayerPosition positionOf(String sessionId, Player player) {
        if (player.uuid() != null) {
            playerUuids.put(sessionId, player.uuid().toString());
        }

        return playerPositionMap.computeIfAbsent(sessionId, k -> player.position());
    }

    private void publish(PlayerMovedEvent.Kind kind, String sessionId, PlayerLocation fromWorld, Float fromX, Float fromY, PlayerPosition position) {
        try {
            eventPublisher.publishEvent(new PlayerMovedEvent(
                    kind,
                    sessionId,
                    playerUuids.get(sessionId),
                    fromWorld,
                    fromX,
                    fromY,
                    position.getCurrentLocation(),
                    position.getX(),
                    position.getY()
            ));
        } catch (RuntimeException exception) {
            log.warn("Player movement listener failed for session {}", sessionId, exception);
        }
    }
}

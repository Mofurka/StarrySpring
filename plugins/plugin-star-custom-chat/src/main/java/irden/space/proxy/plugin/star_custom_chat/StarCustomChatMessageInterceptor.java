package irden.space.proxy.plugin.star_custom_chat;

import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.plugin.api.annotations.PacketHandler;
import irden.space.proxy.plugin.general.events.ChatMessageEvent;
import irden.space.proxy.plugin.general.permissions.ChatPermissions;
import irden.space.proxy.plugin.player_manager.api.PlayerManagerApi;
import irden.space.proxy.plugin.player_manager.model.Player;
import irden.space.proxy.plugin.star_custom_chat.constants.SCCConstants;
import irden.space.proxy.plugin.star_custom_chat.model.IrdenCustomChatFightData;
import irden.space.proxy.plugin.star_custom_chat.model.IrdenCustomChatProximityData;
import irden.space.proxy.plugin.star_custom_chat.model.IrdenCustomChatSH;
import irden.space.proxy.plugin.star_custom_chat.model.StarCustomChatEntityMessage;
import irden.space.proxy.plugin.utils.messages.MessageUtils;
import irden.space.proxy.protocol.codec.variant.MapVariantValue;
import irden.space.proxy.protocol.codec.variant.VariantValue;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.packet.entity.type.Entity;
import irden.space.proxy.protocol.payload.packet.entity.type.StageHandEntity;
import irden.space.proxy.protocol.payload.packet.entity_message.EntityMessage;
import irden.space.proxy.protocol.util.MapVariantUtils;
import irden.space.proxy.protocol.util.VariantObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class StarCustomChatMessageInterceptor {
    private final JsonMapper jsonMapper;
    private final PlayerManagerApi playerManagerApi;
    private final ApplicationEventPublisher eventPublisher;
    private final MessageUtils messageUtils;
    private final VariantObjectMapper variantObjectMapper;


    @PacketHandler(
            value = PacketType.SPAWN_ENTITY,
            direction = PacketDirection.TO_SERVER
    )
    private PacketDecision onSpawnEntity(PacketInterceptionContext ctx) {
        Entity entity = ctx.parsedPayload(Entity.class);

        if (!(entity instanceof StageHandEntity(VariantValue payload))) {
            return PacketDecision.forward();
        }

        JsonNode jsonNode = MapVariantUtils.variantToJsonNode(payload);
        JsonNode typeNode = jsonNode.get("type");

        if (typeNode == null
                || !SCCConstants.IRDEN_CUSTOM_CHAT.equals(typeNode.asString())) {
            return PacketDecision.forward();
        }

        var messageNode = jsonNode.get("message");

        if (messageNode == null
                || (!SCCConstants.SEND_PROXY_MESSAGE.equals(messageNode.asString()))
                && !SCCConstants.SCC_ADD_MESSAGE.equals(messageNode.asString())) {
            return PacketDecision.forward();
        }

        try {
            IrdenCustomChatSH customChat =
                    jsonMapper.treeToValue(jsonNode, IrdenCustomChatSH.class);
            Optional<Player> playerBySessionId = playerManagerApi.findPlayerBySessionId(ctx.session().sessionId());
            if (playerBySessionId.isPresent()) {
                var player = playerBySessionId.get();
                ChatMessageEvent chatMessageEvent = null;
                if (!player.permissions().has(ChatPermissions.SEND_MESSAGE)) {
                    String message = messageUtils.get("chat.blocked");
                    player.sendMessage(message);
                    return PacketDecision.cancel();
                }
                if (customChat.data() instanceof IrdenCustomChatProximityData proximityData) {
                    chatMessageEvent = new ChatMessageEvent(player, proximityData.getMode().toString(), proximityData.getText(),
                            metadata(payload, "proximityRadius", proximityData.getProximityRadius()));
                } else if (customChat.data() instanceof IrdenCustomChatFightData fightData) {
                    chatMessageEvent = new ChatMessageEvent(player, fightData.getMode().toString(), fightData.getText(),
                            metadata(payload, "fightName", fightData.getFight()));
                }
                if (chatMessageEvent != null) {
                    eventPublisher.publishEvent(chatMessageEvent);
                }
            }


        } catch (Exception e) {
            log.warn(
                    "Не удалось преобразовать StageHand payload: {}. Причина: {}",
                    jsonNode,
                    e.getMessage(),
                    e
            );
        }

        return PacketDecision.forward();
    }

    /**
     * Метаданные события: известное поле (если задано) и исходный объект сообщения целиком,
     * чтобы получатели события могли переслать его без потери неизвестных прокси полей.
     */
    private static Map<String, Object> metadata(VariantValue stagehandPayload, String key, Object value) {
        Map<String, Object> metadata = new HashMap<>();
        if (value != null) {
            metadata.put(key, value);
        }
        if (stagehandPayload instanceof MapVariantValue payloadMap) {
            Map<String, VariantValue> original = MapVariantUtils.getMap(payloadMap, "data");
            if (original != null) {
                metadata.put(SCCConstants.ORIGINAL_MESSAGE_METADATA, Collections.unmodifiableMap(new LinkedHashMap<>(original)));
            }
        }
        return metadata;
    }


    //    @EntityMessageHandler(SCCConstants.SCC_ADD_MESSAGE)
//    public VariantValue onChatMessage(EntityMessageContext context) {
//        VariantValue arg = context.arg(0);
//        log.info("Received chat message: {}", arg);
//        return
//    }
    @PacketHandler(value = PacketType.ENTITY_MESSAGE, direction = PacketDirection.TO_SERVER)
    public PacketDecision onEntityMessage(PacketInterceptionContext context) {
        EntityMessage entityMessage = context.parsedPayload(EntityMessage.class);
        if (entityMessage.message().equals(SCCConstants.SCC_ADD_MESSAGE)) {
            var starCustomChatEntityMessage = variantObjectMapper.fromVariant(entityMessage.args()[0], StarCustomChatEntityMessage.class);
            Optional<Player> playerBySessionId = playerManagerApi.findPlayerBySessionId(context.session().sessionId());
            if (playerBySessionId.isPresent()) {
                var player = playerBySessionId.get();
                ChatMessageEvent chatMessageEvent = new ChatMessageEvent(
                        player,
                        starCustomChatEntityMessage.mode(),
                        starCustomChatEntityMessage.text(),
                        true, null
                );
                eventPublisher.publishEvent(chatMessageEvent);
            }
        }
        return PacketDecision.forward();
    }

}

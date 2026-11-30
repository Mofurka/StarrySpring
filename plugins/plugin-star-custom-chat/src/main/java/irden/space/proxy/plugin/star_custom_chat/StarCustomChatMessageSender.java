package irden.space.proxy.plugin.star_custom_chat;

import irden.space.proxy.plugin.command_handler.entity_message.EntityMessageService;
import irden.space.proxy.plugin.player_manager.api.PlayerManagerApi;
import irden.space.proxy.plugin.player_manager.model.Player;
import irden.space.proxy.plugin.star_custom_chat.constants.ChatMode;
import irden.space.proxy.plugin.star_custom_chat.constants.SCCConstants;
import irden.space.proxy.protocol.codec.variant.MapVariantValue;
import irden.space.proxy.protocol.codec.variant.VariantValue;
import irden.space.proxy.protocol.codec.variant.Variants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StarCustomChatMessageSender {
    private final EntityMessageService entityMessageService;
    private final PlayerManagerApi playerManagerApi;

    public void sendMessageToSCC(Player target, String nickname, String message, ChatMode chatMode) {
        entityMessageService.sendToEntity(target.sessionContext(),
                target.entityId(),
                SCCConstants.SCC_ADD_MESSAGE,
                Variants.mapOf(
                        Map.of(
                                "connection", 0,
                                "mode", chatMode.getMode(),
                                "nickname", nickname,
                                "text", chatMode.getPrefix() + " " + message,
                                "proximityRadius", 100
                        )
                )
        );
    }

    public void broadcastMessage(String nickname, String message, ChatMode chatMode) {
        playerManagerApi.onlinePlayers().forEach(player -> this.sendMessageToSCC(player, nickname, message, chatMode));
    }

    public void broadcastMessageToUuids(Collection<String> uuids, String message, ChatMode chatMode) {
        if (uuids.isEmpty()) return;
        uuids.forEach(uuid -> playerManagerApi.findPlayerByUuid(uuid, true)
                .ifPresent(player -> this.sendMessageToSCC(player, "Server", message, chatMode)));
    }

    public void broadcastMessageToClientIds(Collection<Integer> clientIds, String message, ChatMode chatMode) {
        if (clientIds.isEmpty()) return;
        clientIds.forEach(
                clientId -> playerManagerApi.findByClientId(clientId).ifPresent(
                        player -> this.sendMessageToSCC(player, "Server", message, chatMode)));
    }

    public void broadcastMessageToClientIds(Collection<Integer> clientIds, MessageData messageData) {
        if (clientIds.isEmpty()) return;
        clientIds.forEach(
                clientId -> playerManagerApi.findByClientId(clientId).ifPresent(
                        player -> this.sendMessageToSCC(player, messageData)));
    }

    public void broadcastMessageToUuids(Collection<String> uuids, MessageData messageData) {
        if (uuids.isEmpty()) return;
        uuids.forEach(uuid -> playerManagerApi.findPlayerByUuid(uuid, true)
                .ifPresent(player -> this.sendMessageToSCC(player, messageData)));
    }

    public void sendMessageToSCC(Player target, MessageData messageData) {
        entityMessageService.sendToEntity(target.sessionContext(),
                target.entityId(),
                SCCConstants.SCC_ADD_MESSAGE,
                payload(messageData)
        );
    }

    /**
     * Тело scc_add_message: исходные поля сообщения (если есть) + известные прокси поля поверх них.
     * Так сохраняются язык (data.SCCRPLanguageCode/Name), uuid, portrait и всё, что добавят моды.
     */
    static MapVariantValue payload(MessageData messageData) {
        Map<String, Object> fields = new LinkedHashMap<>(messageData.passthrough());
        putIfPresent(fields, "connection", messageData.connectionId());
        putIfPresent(fields, "mode", messageData.chatMode());
        putIfPresent(fields, "nickname", messageData.nickname());
        putIfPresent(fields, "text", messageData.message());
        putIfPresent(fields, "proximityRadius", messageData.proximityRadius());
        return Variants.mapOf(fields);
    }

    private static void putIfPresent(Map<String, Object> fields, String key, Object value) {
        if (value != null) {
            fields.put(key, value);
        }
    }

    /**
     * @param passthrough исходные поля сообщения SCC, которые нужно отдать клиенту как есть;
     *                    известные поля из этой записи их перекрывают
     */
    public record MessageData(Integer connectionId, String nickname, String message, String chatMode,
                              Integer proximityRadius, Map<String, VariantValue> passthrough) {

        public MessageData {
            passthrough = passthrough == null ? Map.of() : passthrough;
        }

        public MessageData(Integer connectionId, String nickname, String message, String chatMode,
                           Integer proximityRadius) {
            this(connectionId, nickname, message, chatMode, proximityRadius, Map.of());
        }
    }
}

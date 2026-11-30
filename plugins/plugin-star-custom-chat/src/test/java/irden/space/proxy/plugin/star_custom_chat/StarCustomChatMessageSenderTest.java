package irden.space.proxy.plugin.star_custom_chat;

import irden.space.proxy.plugin.star_custom_chat.StarCustomChatMessageSender.MessageData;
import irden.space.proxy.protocol.codec.variant.MapVariantValue;
import irden.space.proxy.protocol.codec.variant.VariantValue;
import irden.space.proxy.protocol.codec.variant.Variants;
import irden.space.proxy.protocol.util.MapVariantUtils;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StarCustomChatMessageSenderTest {

    @Test
    void fightMessageKeepsFieldsUnknownToProxy() {
        Map<String, VariantValue> original = Map.of(
                "mode", Variants.of("Fight"),
                "connection", Variants.of(3),
                "nickname", Variants.of("^#ff0000;Spoofed"),
                "text", Variants.of("\"Hello\" he said"),
                "fight", Variants.of("Arena"),
                "uuid", Variants.of("123456"),
                "portrait", Variants.of("/portrait.png"),
                "data", Variants.mapOf(Map.of(
                        "SCCRPLanguageCode", "elvish",
                        "SCCRPLanguageName", "Elvish"))
        );

        MapVariantValue payload = StarCustomChatMessageSender.payload(new MessageData(
                3, "Hero", "[F][Arena] \"Hello\" he said", "Fight", 100, original));

        assertEquals("elvish", MapVariantUtils.getString(payload, "data", "SCCRPLanguageCode"));
        assertEquals("Elvish", MapVariantUtils.getString(payload, "data", "SCCRPLanguageName"));
        assertEquals("123456", MapVariantUtils.getString(payload, "uuid"));
        assertEquals("/portrait.png", MapVariantUtils.getString(payload, "portrait"));
        assertEquals("Arena", MapVariantUtils.getString(payload, "fight"));

        // Известные поля задаёт прокси.
        assertEquals("[F][Arena] \"Hello\" he said", MapVariantUtils.getString(payload, "text"));
        assertEquals("Hero", MapVariantUtils.getString(payload, "nickname"));
        assertEquals(3, MapVariantUtils.getInt(payload, "connection"));
        assertEquals(100, MapVariantUtils.getInt(payload, "proximityRadius"));
    }

    @Test
    void serverMessageWithoutOriginalHasOnlyKnownFields() {
        MapVariantValue payload = StarCustomChatMessageSender.payload(
                new MessageData(0, "Server", "text", "Fight", 100));

        assertEquals(5, payload.value().size());
    }

    @Test
    void missingKnownFieldDoesNotBreakSending() {
        MapVariantValue payload = StarCustomChatMessageSender.payload(
                new MessageData(0, null, "text", "Fight", null));

        assertFalse(MapVariantUtils.contains(payload, "nickname"));
        assertEquals("text", MapVariantUtils.getString(payload, "text"));
    }
}

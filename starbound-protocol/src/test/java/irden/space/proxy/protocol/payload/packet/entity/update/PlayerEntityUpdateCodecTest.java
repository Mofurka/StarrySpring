package irden.space.proxy.protocol.payload.packet.entity.update;

import irden.space.proxy.protocol.codec.*;
import irden.space.proxy.protocol.codec.variant.Variants;
import irden.space.proxy.protocol.payload.common.star_item.StarItemDescriptor;
import irden.space.proxy.protocol.payload.common.star_item.StarItemDescriptorCodec;
import irden.space.proxy.protocol.payload.packet.entity.type.player.PlayerNetState;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class PlayerEntityUpdateCodecTest {

    private static final int OPEN_PROTOCOL = 13;

    private static void vlqu(BinaryWriter writer, long value) {
        VlqUnsignedCodec.INSTANCE.write(writer, value);
    }

    private static void vlqi(BinaryWriter writer, long value) {
        VlqCodec.INSTANCE.write(writer, value);
    }

    private static void item(BinaryWriter writer, String name) {
        StarItemDescriptorCodec.INSTANCE.write(writer, new StarItemDescriptor(name, 1, Variants.nul()));
    }


    private static void movement(BinaryWriter writer, float x, float y) {
        vlqu(writer, 15);
        vlqu(writer, 3);
        vlqi(writer, Math.round(x / 0.0125f));
        vlqu(writer, 4);
        vlqi(writer, Math.round(y / 0.0125f));
        vlqu(writer, 12);
        writer.writeBoolean(true);
        vlqu(writer, 0);
    }

    private static void status(BinaryWriter writer) {
        vlqu(writer, 18);
        writer.writeBytes(new byte[]{3, 0x7f, 0x0f, 2, 9, 0x40, 0x11});
    }

    private static PlayerNetState read(Consumer<BinaryWriter> fields) {
        BinaryWriter writer = new BinaryWriter(OPEN_PROTOCOL);
        writer.writeBoolean(false);
        fields.accept(writer);
        vlqu(writer, 0);
        return PlayerEntityUpdateCodec.INSTANCE.read(new BinaryReader(writer.toByteArray(), OPEN_PROTOCOL), PlayerNetState.builder());
    }

    private static void assertAt(PlayerNetState state, float x, float y) {
        assertNotNull(state.movementController(), "the position is read");
        assertEquals(x, state.movementController().xPosition(), 0.0125f);
        assertEquals(y, state.movementController().yPosition(), 0.0125f);
    }

    @Test
    void diggingKeepsThePosition() {
        PlayerNetState state = read(writer -> {
            vlqu(writer, 3);
            vlqi(writer, 32_000);
            vlqu(writer, 12);
            vlqu(writer, 3);
            vlqi(writer, 30);
            vlqu(writer, 5);
            vlqi(writer, 120);
            vlqu(writer, 7);
            writer.writeBoolean(true);
            vlqu(writer, 0);
            movement(writer, 1000.5f, 612.25f);
            status(writer);
        });

        assertAt(state, 1000.5f, 612.25f);
        assertNull(state.movementGuessed(), "read in order, not guessed");
    }

    @Test
    void itemsInHandsArmorAndSongbookAreRead() {
        PlayerNetState state = read(writer -> {
            vlqu(writer, 12);
            vlqu(writer, 1);
            writer.writeByte(1);
            item(writer, "beamaxe");
            writer.writeByte(0);
            vlqu(writer, 2);
            writer.writeByte(1);
            item(writer, "");
            writer.writeByte(0);
            vlqu(writer, 0);
            vlqu(writer, 13);
            vlqu(writer, 1);
            item(writer, "ironhead");
            vlqu(writer, 9);
            item(writer, "cosmetichat");
            vlqu(writer, 0);
            vlqu(writer, 14);
            vlqu(writer, 1);
            VariantCodec.INSTANCE.write(writer, Variants.of("song"));
            vlqu(writer, 2);
            vlqi(writer, 1_700_000_000L);
            vlqu(writer, 4);
            writer.writeBoolean(true);
            vlqu(writer, 5);
            StarStringCodec.INSTANCE.write(writer, "lute");
            vlqu(writer, 0);
            movement(writer, 20.0f, 30.0f);
        });

        assertAt(state, 20.0f, 30.0f);
        assertNull(state.movementGuessed());
    }

    @Test
    void activeItemInHandIsSkippedByFindingTheMovement() {
        PlayerNetState state = read(writer -> {
            vlqu(writer, 12);
            vlqu(writer, 1);
            writer.writeByte(3);
            writer.writeBytes(new byte[]{1, 4, 15, 3, 8, 2, 7, 15, 0x7f, 0, 5, 2, 0x22});
            writer.writeByte(0);
            vlqu(writer, 7);
            writer.writeBoolean(true);
            vlqu(writer, 0);
            movement(writer, 512.0f, 288.5f);
            status(writer);
        });

        assertAt(state, 512.0f, 288.5f);
        assertTrue(state.movementGuessed(), "found by searching");
    }

    @Test
    void noMovementNoGuess() {
        PlayerNetState state = read(writer -> {
            vlqu(writer, 12);
            vlqu(writer, 1);
            writer.writeByte(3);
            writer.writeBytes(new byte[]{1, 4, 15, 3, 8, 2, 7, 15, 0x7f, 0, 5, 2, 0x22});
            writer.writeByte(0);
            vlqu(writer, 0);
            status(writer);
        });

        assertNull(state.movementController(), "nothing plausible - no position");
    }

    @Test
    void aBrokenFieldAfterTheMovementKeepsIt() {
        PlayerNetState state = read(writer -> {
            movement(writer, 7.5f, 9.0f);
            vlqu(writer, 16);
            vlqu(writer, 2);
            StarStringCodec.INSTANCE.write(writer, "a");
        });

        assertAt(state, 7.5f, 9.0f);
    }

    @Test
    void entityUpdatePacketFindsThePlayer() {
        BinaryWriter delta = new BinaryWriter(OPEN_PROTOCOL);
        delta.writeBoolean(false);
        vlqu(delta, 12);
        vlqu(delta, 4);
        vlqi(delta, 60);
        vlqu(delta, 0);
        movement(delta, 100.0f, 200.0f);
        vlqu(delta, 0);

        BinaryWriter packet = new BinaryWriter(OPEN_PROTOCOL);
        vlqu(packet, 2);
        vlqu(packet, 2);
        vlqi(packet, 12345);
        StarByteArrayCodec.INSTANCE.write(packet, new byte[]{0, 1, 2});
        vlqi(packet, 2 * -65536);
        StarByteArrayCodec.INSTANCE.write(packet, delta.toByteArray());

        PlayerNetState state = new EntityUpdateParser().parse(new BinaryReader(packet.toByteArray(), OPEN_PROTOCOL));
        assertAt(state, 100.0f, 200.0f);
    }
}

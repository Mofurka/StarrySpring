package irden.space.proxy.protocol.payload.packet.entity.update;

import irden.space.proxy.protocol.codec.BinaryReader;
import irden.space.proxy.protocol.codec.VlqCodec;
import irden.space.proxy.protocol.codec.VlqUnsignedCodec;
import irden.space.proxy.protocol.payload.common.star_pair.StarPair;
import irden.space.proxy.protocol.payload.common.star_poly.StarPolyF;
import irden.space.proxy.protocol.payload.common.vectors.StarVec2F;
import irden.space.proxy.protocol.payload.packet.entity.type.player.MovementController;

import java.util.Optional;


final class MovementResync {

    static final int MOVEMENT_FIELD = 15;
    private static final int LAST_MOVEMENT_FIELD = 16;
    private static final int MAX_POLY_VERTICES = 64;
    private static final float MIN_X = 0;
    private static final float MAX_X = 1_000_000;
    private static final float MIN_Y = -1_000;
    private static final float MAX_Y = 100_000;
    private static final float MAX_SPEED = 2_000;
    private static final int LAST_PLAYER_FIELD = 32;

    private MovementResync() {
    }


    static Optional<MovementController> find(BinaryReader reader, int from) {
        for (int at = Math.max(0, from); at < reader.length(); at++) {
            if (reader.byteAt(at) != MOVEMENT_FIELD) {
                continue;
            }

            Optional<MovementController> found = tryAt(reader, at + 1);

            if (found.isPresent()) {
                return found;
            }
        }

        return Optional.empty();
    }

    private static Optional<MovementController> tryAt(BinaryReader base, int at) {
        try {
            BinaryReader reader = base.at(at);
            MovementController.MovementControllerBuilder movement = MovementController.builder();
            boolean position = false;
            int last = 0;

            while (true) {
                int field = VlqUnsignedCodec.INSTANCE.readInt(reader);

                if (field == 0) {
                    break;
                }

                if (field <= last || field > LAST_MOVEMENT_FIELD) {
                    return Optional.empty();
                }

                last = field;

                switch (field) {
                    case 1 -> movement.collisionPoly(poly(reader));
                    case 2 -> movement.mass(within(reader.readFloat32BE(), 0, 10_000));
                    case 3 -> {
                        movement.xPosition(within(VlqCodec.INSTANCE.readInt(reader) * 0.0125f, MIN_X, MAX_X));
                        position = true;
                    }
                    case 4 -> {
                        movement.yPosition(within(VlqCodec.INSTANCE.readInt(reader) * 0.0125f, MIN_Y, MAX_Y));
                        position = true;
                    }
                    case 5 -> movement.xVelocity(within(VlqCodec.INSTANCE.readInt(reader) * 0.00625f, -MAX_SPEED, MAX_SPEED));
                    case 6 -> movement.yVelocity(within(VlqCodec.INSTANCE.readInt(reader) * 0.00625f, -MAX_SPEED, MAX_SPEED));
                    case 7 -> movement.rotation(VlqCodec.INSTANCE.readInt(reader) * 0.01f);
                    case 8 -> movement.colliding(bool(reader));
                    case 9 -> movement.collisionStuck(bool(reader));
                    case 10 -> movement.nullColliding(bool(reader));
                    case 11 -> movement.stickingDirection(bool(reader) ? Optional.of(within(reader.readFloat32BE(), -10, 10)) : Optional.empty());
                    case 12 -> movement.onGround(bool(reader));
                    case 13 -> movement.zeroG(bool(reader));
                    case 14 -> movement.surfaceMovingCollision(bool(reader)
                            ? Optional.of(new StarPair<>(reader.readInt32BE(), VlqUnsignedCodec.INSTANCE.readInt(reader)))
                            : Optional.empty());
                    case 15 -> movement.xRelativeSurfaceMovingCollisionPosition(VlqCodec.INSTANCE.readInt(reader) * 0.0125f);
                    case 16 -> movement.yRelativeSurfaceMovingCollisionPosition(VlqCodec.INSTANCE.readInt(reader) * 0.0125f);
                    default -> {
                        return Optional.empty();
                    }
                }
            }

            if (!position) {
                return Optional.empty();
            }

            int next = VlqUnsignedCodec.INSTANCE.readInt(reader);

            if (next == 0 ? reader.hasRemaining() : next <= MOVEMENT_FIELD || next > LAST_PLAYER_FIELD) {
                return Optional.empty();
            }

            return Optional.of(movement.build());
        } catch (RuntimeException notMovement) {
            return Optional.empty();
        }
    }

    private static StarPolyF poly(BinaryReader reader) {
        int count = VlqUnsignedCodec.INSTANCE.readInt(reader);

        if (count < 0 || count > MAX_POLY_VERTICES || reader.remaining() < count * 8) {
            throw new IllegalStateException("not a collision poly");
        }

        StarVec2F[] vertices = new StarVec2F[count];

        for (int index = 0; index < count; index++) {
            vertices[index] = new StarVec2F(within(reader.readFloat32BE(), -100, 100), within(reader.readFloat32BE(), -100, 100));
        }

        return new StarPolyF(vertices);
    }

    private static boolean bool(BinaryReader reader) {
        int value = reader.readUnsignedByte();

        if (value > 1) {
            throw new IllegalStateException("not a bool");
        }

        return value == 1;
    }

    private static float within(float value, float min, float max) {
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalStateException("out of range");
        }

        return value;
    }
}

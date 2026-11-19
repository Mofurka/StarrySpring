package irden.space.proxy.plugin.player_manager.events;

import irden.space.proxy.plugin.player_manager.model.player_position.PlayerLocation;


public record PlayerMovedEvent(
        Kind kind,
        String sessionId,
        String playerUuid,
        PlayerLocation fromWorld,
        Float fromX,
        Float fromY,
        PlayerLocation toWorld,
        Float toX,
        Float toY
) {

    public boolean hasTarget() {
        return toWorld != null && toX != null && toY != null;
    }

    public enum Kind {

        MOVED,

        WORLD_STARTED,

        LEFT
    }
}

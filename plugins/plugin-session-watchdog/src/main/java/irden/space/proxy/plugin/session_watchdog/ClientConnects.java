package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PacketInterceptionContext;
import irden.space.proxy.protocol.payload.packet.client_connect.ClientConnect;


final class ClientConnects {

    private ClientConnects() {
    }

    static ClientConnect read(PacketInterceptionContext context) {
        try {
            return context.parsedPayload(ClientConnect.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String playerUuid(ClientConnect clientConnect) {
        if (clientConnect == null || clientConnect.playerUuid() == null) {
            return null;
        }
        String uuid = clientConnect.playerUuid().toString();
        return uuid.isBlank() ? null : uuid;
    }
}

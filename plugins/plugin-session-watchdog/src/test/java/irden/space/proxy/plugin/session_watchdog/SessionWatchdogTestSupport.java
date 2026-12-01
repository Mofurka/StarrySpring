package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.*;
import irden.space.proxy.plugin.utils.messages.MessageUtils;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketEnvelope;
import irden.space.proxy.protocol.packet.PacketType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;


final class SessionWatchdogTestSupport {

    private SessionWatchdogTestSupport() {
    }

    static SessionWatchdogConfiguration configuration(
            boolean dryRun,
            long handshakeSilenceMillis,
            long confirmDelayMillis
    ) {
        return new SessionWatchdogConfiguration(
                true,
                dryRun,
                1_000L,
                null,
                null,
                handshakeSilenceMillis,
                confirmDelayMillis,
                true,
                true,
                true
        );
    }

    static PacketInterceptionContext context(
            PluginSessionContext session,
            PacketType packetType,
            PacketDirection direction,
            Object parsedPayload
    ) {
        PacketEnvelope envelope = PacketEnvelope.of(
                packetType.id(),
                packetType,
                0,
                false,
                new byte[0],
                new byte[0],
                direction
        );
        return new PacketInterceptionContext(session, envelope, parsedPayload, direction);
    }

    static MessageUtils messages() {
        return new MessageUtils() {
            @Override
            public String get(String code, Object... args) {
                return code;
            }

            @Override
            public String get(String code, Locale locale, Object... args) {
                return code;
            }
        };
    }


    static final class FakeSession implements PluginSessionContext {

        private final String sessionId;
        private final String clientIp;
        private final Map<String, Object> attributes = new ConcurrentHashMap<>();
        private final AtomicInteger closeCalls = new AtomicInteger();
        private final List<PacketType> sentToClient = new ArrayList<>();

        FakeSession(String sessionId, String clientIp) {
            this.sessionId = sessionId;
            this.clientIp = clientIp;
        }

        @Override
        public String sessionId() {
            return sessionId;
        }

        @Override
        public String clientIp() {
            return clientIp;
        }

        @Override
        public Map<String, Object> attributes() {
            return attributes;
        }

        @Override
        public boolean clientZstdEnabled() {
            return false;
        }

        @Override
        public boolean upstreamZstdEnabled() {
            return false;
        }

        @Override
        public void close() {
            closeCalls.incrementAndGet();
        }

        @Override
        public void send(PacketDirection direction, PacketEnvelope envelope) {
            if (direction == PacketDirection.TO_CLIENT) {
                sentToClient.add(envelope.packetType());
            }
        }

        int closeCalls() {
            return closeCalls.get();
        }

        List<PacketType> sentToClient() {
            return List.copyOf(sentToClient);
        }
    }


    static final class CapturingRegistry implements PacketInterceptorRegistry {

        private final List<PacketInterceptor> interceptors = new ArrayList<>();

        @Override
        public void register(PacketInterceptor interceptor) {
            interceptors.add(interceptor);
        }

        @Override
        public List<PacketInterceptor> getAll() {
            return List.copyOf(interceptors);
        }

        void dispatch(PacketInterceptionContext context) {
            for (PacketInterceptor interceptor : interceptors) {
                if (interceptor.supports(context)) {
                    interceptor.intercept(context);
                }
            }
        }

        PluginContext asPluginContext() {
            return () -> this;
        }
    }
}

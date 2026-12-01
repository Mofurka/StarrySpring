package irden.space.proxy.domain.session;

import lombok.Getter;
import lombok.ToString;

import java.util.Objects;

@Getter
@ToString
public final class ProxySession {
    private static final int UNSET_OPEN_PROTOCOL_VERSION = -1;

    private final ProxySessionId id;
    private final String clientIp;
    private volatile SessionState state;
    private volatile SessionTransportMode clientCompression;
    private volatile SessionTransportMode upstreamCompression;
    private volatile int openProtocolVersion;

    private volatile long lastClientActivityAt;
    private volatile long lastUpstreamActivityAt;


    public ProxySession(ProxySessionId id, String clientIp) {
        this.id = Objects.requireNonNull(id, "Session ID cannot be null");
        this.clientIp = Objects.requireNonNull(clientIp, "Client IP cannot be null");
        this.state = SessionState.NEW;
        long now = System.nanoTime();
        this.lastClientActivityAt = now;
        this.lastUpstreamActivityAt = now;
        this.clientCompression = SessionTransportMode.PLAIN;
        this.upstreamCompression = SessionTransportMode.PLAIN;
        this.openProtocolVersion = UNSET_OPEN_PROTOCOL_VERSION;
    }

    public void makeUpstreamConnecting() {
        ensureNotDisconnected();
        this.state = SessionState.UPSTREAM_CONNECTING;
    }

    public void activate() {
        ensureNotDisconnected();
        this.state = SessionState.ACTIVE;
    }


    public void markDisconnecting() {
        ensureNotDisconnected();
        this.state = SessionState.DISCONNECTING;
    }

    public void markDisconnected() {
        this.state = SessionState.DISCONNECTED;
    }

    public void enableClientZstd() {
        setClientTransportMode(SessionTransportMode.ZSTD);
    }

    public void enableUpstreamZstd() {
        setUpstreamTransportMode(SessionTransportMode.ZSTD);
    }

    public void setClientTransportMode(SessionTransportMode transportMode) {
        this.clientCompression = Objects.requireNonNull(transportMode, "Client transport mode cannot be null");
    }

    public void setUpstreamTransportMode(SessionTransportMode transportMode) {
        this.upstreamCompression = Objects.requireNonNull(transportMode, "Upstream transport mode cannot be null");
    }

    public void setOpenProtocolVersion(int openProtocolVersion) {
        this.openProtocolVersion = openProtocolVersion;
    }

    public int resolveOpenProtocolVersion() {
        return openProtocolVersion;
    }


    public void recordClientActivity() {
        this.lastClientActivityAt = System.nanoTime();
    }


    public void recordUpstreamActivity() {
        this.lastUpstreamActivityAt = System.nanoTime();
    }


    public long clientIdleMillis() {
        return millisSince(lastClientActivityAt);
    }


    public long upstreamIdleMillis() {
        return millisSince(lastUpstreamActivityAt);
    }


    public long idleMillis() {
        return Math.min(clientIdleMillis(), upstreamIdleMillis());
    }

    private static long millisSince(long timestampNanos) {
        return (System.nanoTime() - timestampNanos) / 1_000_000L;
    }

    private void ensureNotDisconnected() {
        if (this.state == SessionState.DISCONNECTED) {
            throw new IllegalStateException("Session is already disconnected");
        }
    }

}

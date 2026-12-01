package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.PluginSessionContext;

import java.util.concurrent.atomic.AtomicBoolean;


public final class SessionHealth {

    private static final long NEVER = Long.MIN_VALUE;

    private final PluginSessionContext session;
    private final long connectedAtNanos;
    private final AtomicBoolean reaped = new AtomicBoolean();

    private volatile long lastClientPacketAtNanos;
    private volatile long lastPingAtNanos = NEVER;
    private volatile long lastPongAtNanos = NEVER;
    private volatile SessionPhase phase = SessionPhase.HANDSHAKE;
    private volatile long phaseSinceNanos;
    private volatile boolean suspect;
    private volatile long suspectSinceNanos;
    private volatile String playerUuid;
    private volatile String playerName;

    SessionHealth(PluginSessionContext session) {
        this.session = session;
        long now = System.nanoTime();
        this.connectedAtNanos = now;
        this.lastClientPacketAtNanos = now;
        this.phaseSinceNanos = now;
    }

    private static long millisSince(long timestampNanos) {
        return (System.nanoTime() - timestampNanos) / 1_000_000L;
    }

    private static long millisSinceOrUnknown(long timestampNanos) {
        return timestampNanos == NEVER ? -1L : millisSince(timestampNanos);
    }

    public PluginSessionContext session() {
        return session;
    }

    public String sessionId() {
        return session.sessionId();
    }

    public String clientIp() {
        return session.clientIp();
    }

    public SessionPhase phase() {
        return phase;
    }

    public String playerUuid() {
        return playerUuid;
    }

    public String playerName() {
        return playerName;
    }

    public boolean isClosing() {
        return phase == SessionPhase.CLOSING;
    }

    public boolean isSuspect() {
        return suspect;
    }

    void recordClientPacket() {
        lastClientPacketAtNanos = System.nanoTime();
    }

    void recordPing() {
        lastPingAtNanos = System.nanoTime();
    }

    void recordPong() {
        lastPongAtNanos = System.nanoTime();
    }

    void identifyPlayer(String playerUuid, String playerName) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
    }

    void enterPhase(SessionPhase newPhase) {
        if (phase == SessionPhase.CLOSING || phase == newPhase) {
            return;
        }
        phase = newPhase;
        phaseSinceNanos = System.nanoTime();
        clearSuspect();
    }

    void markClosing() {
        phase = SessionPhase.CLOSING;
    }

    public long clientSilenceMillis() {
        return millisSince(lastClientPacketAtNanos);
    }

    public long pingSilenceMillis() {
        return millisSinceOrUnknown(lastPingAtNanos);
    }

    public long pongSilenceMillis() {
        return millisSinceOrUnknown(lastPongAtNanos);
    }

    public long phaseAgeMillis() {
        return millisSince(phaseSinceNanos);
    }

    public long sessionAgeMillis() {
        return millisSince(connectedAtNanos);
    }

    boolean markSuspect() {
        if (suspect) {
            return false;
        }
        suspectSinceNanos = System.nanoTime();
        suspect = true;
        return true;
    }

    void clearSuspect() {
        suspect = false;
    }

    public long suspectForMillis() {
        return suspect ? millisSince(suspectSinceNanos) : 0L;
    }

    boolean tryReap() {
        return reaped.compareAndSet(false, true);
    }

    public String describe() {
        return "session=%s player=%s uuid=%s ip=%s phase=%s age=%dms".formatted(
                sessionId(),
                playerName == null ? "?" : playerName,
                playerUuid == null ? "?" : playerUuid,
                clientIp(),
                phase,
                sessionAgeMillis()
        );
    }

    @Override
    public String toString() {
        return "SessionHealth{" + describe() + "}";
    }
}

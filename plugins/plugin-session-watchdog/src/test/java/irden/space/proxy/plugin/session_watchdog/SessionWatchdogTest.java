package irden.space.proxy.plugin.session_watchdog;

import irden.space.proxy.plugin.api.DropPacketDecision;
import irden.space.proxy.plugin.api.PacketDecision;
import irden.space.proxy.protocol.packet.PacketDirection;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.common.star_uuid.StarUuid;
import irden.space.proxy.protocol.payload.packet.client_connect.ClientConnect;
import irden.space.proxy.protocol.payload.packet.connect.ConnectFailure;
import org.junit.jupiter.api.Test;

import static irden.space.proxy.plugin.session_watchdog.SessionWatchdogTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class SessionWatchdogTest {

    private static final String PLAYER_UUID = "0123456789abcdef0123456789abcdef";

    private static SessionWatchdog watchdog(
            SessionHealthRegistry registry,
            SessionWatchdogConfiguration configuration
    ) {
        return new SessionWatchdog(
                registry,
                new SessionSilencePolicy(configuration),
                new SessionTerminator(configuration),
                configuration
        );
    }

    private static DuplicateUuidGuard guard(
            SessionHealthRegistry registry,
            SessionWatchdogConfiguration configuration
    ) {
        return new DuplicateUuidGuard(
                registry,
                new SessionSilencePolicy(configuration),
                new SessionTerminator(configuration),
                configuration,
                messages()
        );
    }

    private static ClientConnect clientConnect() {
        return ClientConnect.builder()
                .playerUuid(StarUuid.fromHex(PLAYER_UUID))
                .playerName("Nyan")
                .account("nyan")
                .build();
    }

    @Test
    void keepsSessionThatKeepsTalking() {
        SessionWatchdogConfiguration configuration = configuration(false, 50L, 0L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        SessionWatchdog watchdog = watchdog(registry, configuration);

        FakeSession session = new FakeSession("alive", "10.0.0.1");
        registry.onConnectionSuccess(session);
        SessionHealth health = registry.find("alive");

        health.recordClientPacket();
        watchdog.sweep();

        assertFalse(health.isSuspect());
        assertEquals(0, session.closeCalls());
    }

    @Test
    void closesSilentSessionOnlyAfterConfirmationDelay() throws InterruptedException {
        SessionWatchdogConfiguration configuration = configuration(false, 1L, 80L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        SessionWatchdog watchdog = watchdog(registry, configuration);

        FakeSession session = new FakeSession("zombie", "10.0.0.2");
        registry.onConnectionSuccess(session);
        SessionHealth health = registry.find("zombie");

        Thread.sleep(20L);

        watchdog.sweep();
        assertTrue(health.isSuspect(), "первый проход только помечает сессию подозрительной");
        assertEquals(0, session.closeCalls());

        watchdog.sweep();
        assertEquals(0, session.closeCalls(), "подтверждение ещё не истекло");

        Thread.sleep(100L);
        watchdog.sweep();
        assertEquals(1, session.closeCalls());
        assertTrue(health.isClosing());

        watchdog.sweep();
        assertEquals(1, session.closeCalls(), "повторно закрывать нечего");
    }

    @Test
    void packetFromClientClearsSuspicion() throws InterruptedException {
        SessionWatchdogConfiguration configuration = configuration(false, 1L, 80L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        SessionWatchdog watchdog = watchdog(registry, configuration);

        FakeSession session = new FakeSession("lagging", "10.0.0.3");
        registry.onConnectionSuccess(session);
        SessionHealth health = registry.find("lagging");

        Thread.sleep(20L);
        watchdog.sweep();
        assertTrue(health.isSuspect());

        health.recordClientPacket();
        watchdog.sweep();

        assertFalse(health.isSuspect());
        assertEquals(0, session.closeCalls());
    }

    @Test
    void dryRunReportsButNeverCloses() throws InterruptedException {
        SessionWatchdogConfiguration configuration = configuration(true, 1L, 0L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        SessionWatchdog watchdog = watchdog(registry, configuration);

        FakeSession session = new FakeSession("dry", "10.0.0.4");
        registry.onConnectionSuccess(session);

        Thread.sleep(20L);
        watchdog.sweep();
        watchdog.sweep();
        watchdog.sweep();

        assertEquals(0, session.closeCalls());
    }

    @Test
    void closingSessionIsLeftAlone() throws InterruptedException {
        SessionWatchdogConfiguration configuration = configuration(false, 1L, 0L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        SessionWatchdog watchdog = watchdog(registry, configuration);

        FakeSession session = new FakeSession("leaving", "10.0.0.5");
        registry.onConnectionSuccess(session);
        registry.find("leaving").markClosing();

        Thread.sleep(20L);
        watchdog.sweep();
        watchdog.sweep();

        assertEquals(0, session.closeCalls(), "штатное отключение сторож не трогает");
    }

    @Test
    void inWorldBudgetNeverDropsBelowNativeConnectionTimeout() {
        SessionWatchdogConfiguration configuration = new SessionWatchdogConfiguration(
                null, null, null, 2_000L, null, null, null, null, null, null
        );

        assertEquals(
                SessionWatchdogConfiguration.NATIVE_CONNECTION_TIMEOUT_MILLIS,
                new SessionSilencePolicy(configuration).budgetMillis(SessionPhase.IN_WORLD)
        );
    }

    @Test
    void trackerFollowsLivenessAndPhases() {
        SessionHealthRegistry registry = new SessionHealthRegistry();
        CapturingRegistry interceptors = new CapturingRegistry();
        new SessionTrafficTracker(registry).registerInterceptors(interceptors.asPluginContext());

        FakeSession session = new FakeSession("tracked", "10.0.0.6");
        registry.onConnectionSuccess(session);
        SessionHealth health = registry.find("tracked");

        interceptors.dispatch(context(session, PacketType.CLIENT_CONNECT, PacketDirection.TO_SERVER, clientConnect()));
        assertEquals(PLAYER_UUID, health.playerUuid());
        assertEquals("Nyan", health.playerName());

        interceptors.dispatch(context(session, PacketType.CONNECT_SUCCESS, PacketDirection.TO_CLIENT, null));
        assertEquals(SessionPhase.LOADING, health.phase(), "мира ещё нет - бюджет тишины длинный");

        interceptors.dispatch(context(session, PacketType.WORLD_START_ACKNOWLEDGE, PacketDirection.TO_SERVER, null));
        assertEquals(SessionPhase.IN_WORLD, health.phase(), "клиент подтвердил мир - пошли пинги");

        assertEquals(-1L, health.pingSilenceMillis(), "пингов ещё не было");
        interceptors.dispatch(context(session, PacketType.PING, PacketDirection.TO_SERVER, null));
        assertTrue(health.pingSilenceMillis() >= 0L);

        interceptors.dispatch(context(session, PacketType.WORLD_STOP, PacketDirection.TO_CLIENT, null));
        assertEquals(SessionPhase.LOADING, health.phase(), "варп: клиент имеет право замолчать");

        long silenceBeforeServerTraffic = health.clientSilenceMillis();
        interceptors.dispatch(context(session, PacketType.PONG, PacketDirection.TO_CLIENT, null));
        assertTrue(health.clientSilenceMillis() >= silenceBeforeServerTraffic);

        interceptors.dispatch(context(session, PacketType.SERVER_DISCONNECT, PacketDirection.TO_CLIENT, null));
        assertTrue(health.isClosing());
    }

    @Test
    void reconnectDoesNotTouchHealthySessionWithTheSameUuid() {
        SessionWatchdogConfiguration configuration = configuration(false, 60_000L, 0L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        DuplicateUuidGuard guard = guard(registry, configuration);

        FakeSession victim = new FakeSession("victim", "10.0.0.7");
        registry.onConnectionSuccess(victim);
        SessionHealth victimHealth = registry.find("victim");
        victimHealth.identifyPlayer(PLAYER_UUID, "Nyan");
        victimHealth.enterPhase(SessionPhase.IN_WORLD);
        victimHealth.recordClientPacket();

        FakeSession attacker = new FakeSession("attacker", "10.0.0.8");
        registry.onConnectionSuccess(attacker);

        PacketDecision decision = guard.onClientConnect(
                context(attacker, PacketType.CLIENT_CONNECT, PacketDirection.TO_SERVER, clientConnect())
        );

        assertNull(decision, "живую сессию знание uuid не трогает");
        assertEquals(0, victim.closeCalls());
        assertFalse(victimHealth.isClosing());
    }

    @Test
    void reconnectReclaimsStuckSessionWithTheSameUuid() throws InterruptedException {
        SessionWatchdogConfiguration configuration = configuration(false, 1L, 0L);
        SessionHealthRegistry registry = new SessionHealthRegistry();
        DuplicateUuidGuard guard = guard(registry, configuration);

        FakeSession stuck = new FakeSession("stuck", "10.0.0.9");
        registry.onConnectionSuccess(stuck);
        registry.find("stuck").identifyPlayer(PLAYER_UUID, "Nyan");

        FakeSession reconnect = new FakeSession("reconnect", "10.0.0.10");
        registry.onConnectionSuccess(reconnect);

        Thread.sleep(20L);

        PacketDecision decision = guard.onClientConnect(
                context(reconnect, PacketType.CLIENT_CONNECT, PacketDirection.TO_SERVER, clientConnect())
        );

        assertEquals(1, stuck.closeCalls(), "залипшая сессия закрыта");
        assertInstanceOf(DropPacketDecision.class, decision, "коннект не пропускаем на натив");

        // Игроку объясняем, что надо зайти снова, вместо сырого "Duplicate player UUID" от натива.
        ((DropPacketDecision) decision).afterDrop().run();
        assertEquals(1, reconnect.sentToClient().size());
        assertSame(PacketType.CONNECT_FAILURE, reconnect.sentToClient().getFirst());
    }

    @Test
    void duplicateUuidFailureIsRewrittenForThePlayer() {
        SessionWatchdogConfiguration configuration = configuration(false, 1L, 0L);
        ConnectFailureRewriter rewriter = new ConnectFailureRewriter(configuration, messages());

        FakeSession session = new FakeSession("rejected", "10.0.0.11");

        PacketDecision rewritten = rewriter.onConnectFailure(context(
                session,
                PacketType.CONNECT_FAILURE,
                PacketDirection.TO_CLIENT,
                new ConnectFailure("Duplicate player UUID")
        ));
        assertTrue(rewritten != null && rewritten.isReplace());

        PacketDecision untouched = rewriter.onConnectFailure(context(
                session,
                PacketType.CONNECT_FAILURE,
                PacketDirection.TO_CLIENT,
                new ConnectFailure("You are banned: cheating")
        ));
        assertNull(untouched, "остальные отказы остаются как есть");
    }
}

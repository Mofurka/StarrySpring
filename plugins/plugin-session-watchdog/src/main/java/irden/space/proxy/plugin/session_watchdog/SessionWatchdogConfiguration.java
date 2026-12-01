package irden.space.proxy.plugin.session_watchdog;

import org.springframework.boot.context.properties.ConfigurationProperties;


@ConfigurationProperties("session-watchdog")
public record SessionWatchdogConfiguration(
        Boolean enabled,
        Boolean dryRun,
        Long sweepIntervalMillis,
        Long inWorldSilenceMillis,
        Long loadingSilenceMillis,
        Long handshakeSilenceMillis,
        Long confirmDelayMillis,
        Boolean reclaimOnReconnect,
        Boolean notifyReclaimedPlayer,
        Boolean rewriteDuplicateUuidMessage
) {


    public static final long NATIVE_CONNECTION_TIMEOUT_MILLIS = 10_000L;

    public SessionWatchdogConfiguration {
        enabled = enabled == null || enabled;
        dryRun = dryRun != null && dryRun;
        sweepIntervalMillis = positiveOrDefault(sweepIntervalMillis, 1_000L);
        inWorldSilenceMillis = Math.max(
                positiveOrDefault(inWorldSilenceMillis, 12_000L),
                NATIVE_CONNECTION_TIMEOUT_MILLIS
        );
        loadingSilenceMillis = positiveOrDefault(loadingSilenceMillis, 60_000L);
        handshakeSilenceMillis = positiveOrDefault(handshakeSilenceMillis, 30_000L);
        confirmDelayMillis = positiveOrDefault(confirmDelayMillis, 3_000L);
        reclaimOnReconnect = reclaimOnReconnect == null || reclaimOnReconnect;
        notifyReclaimedPlayer = notifyReclaimedPlayer == null || notifyReclaimedPlayer;
        rewriteDuplicateUuidMessage = rewriteDuplicateUuidMessage == null || rewriteDuplicateUuidMessage;
    }

    private static long positiveOrDefault(Long value, long defaultValue) {
        return value == null || value <= 0L ? defaultValue : value;
    }
}

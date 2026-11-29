package irden.space.proxy.plugin.command_handler.entity_message;

import irden.space.proxy.plugin.api.PluginSessionContext;
import irden.space.proxy.protocol.codec.variant.VariantValue;
import irden.space.proxy.protocol.packet.PacketType;
import irden.space.proxy.protocol.payload.common.star_uuid.StarUuid;
import irden.space.proxy.protocol.payload.packet.entity_message.EntityIdTarget;
import irden.space.proxy.protocol.payload.packet.entity_message.EntityMessage;
import irden.space.proxy.protocol.payload.packet.entity_message.EntityMessageTarget;
import irden.space.proxy.protocol.payload.packet.entity_message.UniqueEntityIdTarget;
import irden.space.proxy.protocol.payload.packet.entity_message_response.EntityMessageRsponseValue;
import irden.space.proxy.protocol.payload.packet.entity_message_response.FailedEntityMessageResponse;
import irden.space.proxy.protocol.payload.packet.entity_message_response.SuccessEntityMessageResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.*;

@Component
@Slf4j
public class EntityMessageService implements DisposableBean {

    public static final int SERVER_CONNECTION_ID = 0;

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    public static final Duration MAX_WAIT_FOR_WORLD = Duration.ofMinutes(5);

    private final Map<StarUuid, PendingRequest> pending = new ConcurrentHashMap<>();

    private final Map<String, SessionOutbox> outboxes = new ConcurrentHashMap<>();

    private final ExecutorService executor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
            .name("entity-message-", 0)
            .uncaughtExceptionHandler((thread, failure) ->
                    log.error("EntityMessage thread {} failed", thread.getName(), failure))
            .factory());

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "entity-message-timeout");
        thread.setDaemon(true);
        return thread;
    });


    /**
     * Отправить сообщение на entityId игрока (от имени сервера, с таймаутом по умолчанию).
     */
    public CompletableFuture<VariantValue> sendToEntity(
            PluginSessionContext session, int entityId, String message, VariantValue... args) {
        return send(session, new EntityIdTarget(entityId), message, args);
    }

    /**
     * Отправить сообщение на unique entity uuid (от имени сервера, с таймаутом по умолчанию).
     */
    public CompletableFuture<VariantValue> sendToUuid(
            PluginSessionContext session, String entityUuid, String message, VariantValue... args) {
        return send(session, new UniqueEntityIdTarget(entityUuid), message, args);
    }

    public CompletableFuture<VariantValue> send(
            PluginSessionContext session, EntityMessageTarget target, String message, VariantValue... args) {
        return send(session, target, message, args, SERVER_CONNECTION_ID, DEFAULT_TIMEOUT);
    }

    /**
     * Полная форма: можно задать id соединения-отправителя и таймаут ожидания ответа.
     *
     * @return future с телом успешного ответа; падает с {@link EntityMessageFailedException}
     * или {@link EntityMessageTimeoutException}
     */
    public CompletableFuture<VariantValue> send(
            PluginSessionContext session,
            EntityMessageTarget target,
            String message,
            VariantValue[] args,
            int fromConnection,
            Duration timeout
    ) {
        StarUuid uuid = StarUuid.fromJavaUuid(UUID.randomUUID());
        CompletableFuture<VariantValue> future = new CompletableFuture<>();
        PendingRequest request = new PendingRequest(session.sessionId(), message, future, timeout);
        pending.put(uuid, request);

        EntityMessage packet = new EntityMessage(
                target, message, args == null ? new VariantValue[0] : args, uuid, fromConnection);
        try {
            enqueue(new Outgoing(uuid, request, session, packet));
        } catch (RejectedExecutionException e) {
            fail(uuid, e);
        }

        return future;
    }


    boolean complete(StarUuid uuid, EntityMessageRsponseValue value) {
        PendingRequest request = pending.remove(uuid);
        if (request == null) {
            return false; // не наш запрос - пусть идёт своим путём
        }

        request.cancelTimeout();

        completeAsync(() -> {
            switch (value) {
                case SuccessEntityMessageResponse(VariantValue response) -> request.future().complete(response);
                case FailedEntityMessageResponse(String error) -> request.future()
                        .completeExceptionally(new EntityMessageFailedException(request.message(), error));
            }
        });

        return true;
    }

    void worldLeft(String sessionId) {
        outboxes.compute(sessionId, (id, current) -> {
            SessionOutbox target = current != null ? current : new SessionOutbox(id);
            if (target.inWorld) {
                target.inWorld = false;
                for (Outgoing item : target.writes) {
                    rearm(item, true);
                }
            }
            return target;
        });
    }

    void worldEntered(String sessionId) {
        boolean[] startDrain = new boolean[1];

        SessionOutbox outbox = outboxes.compute(sessionId, (id, current) -> {
            if (current == null) {
                return null;
            }
            if (!current.inWorld) {
                current.inWorld = true;
                for (Outgoing item : current.writes) {
                    rearm(item, false);
                }
            }
            if (current.writes.isEmpty()) {
                return current.draining ? current : null;
            }
            if (!current.draining) {
                current.draining = true;
                startDrain[0] = true;
            }
            return current;
        });

        if (startDrain[0]) {
            try {
                startDrain(outbox);
            } catch (RejectedExecutionException e) {
                log.debug("EntityMessage service is stopped, dropping queued messages of session {}", sessionId);
            }
        }
    }

    void purgeSession(String sessionId) {
        outboxes.remove(sessionId);

        pending.entrySet().removeIf(entry -> {
            PendingRequest request = entry.getValue();
            if (!request.sessionId().equals(sessionId)) {
                return false;
            }
            request.cancelTimeout();
            completeAsync(() -> request.future().completeExceptionally(
                    new EntityMessageSessionClosedException(request.message(), "session closed")));
            return true;
        });
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
        executor.shutdown();
    }

    private void timeout(StarUuid uuid, String message, Duration timeout) {
        PendingRequest request = pending.remove(uuid);
        if (request == null) {
            return;
        }
        log.debug("EntityMessage '{}' timed out after {}", message, timeout);
        completeAsync(() -> request.future().completeExceptionally(new EntityMessageTimeoutException(message, timeout)));
    }

    private void arm(Outgoing item, boolean waitingForWorld) {
        PendingRequest request = item.request();
        Duration limit = waitingForWorld && MAX_WAIT_FOR_WORLD.compareTo(request.timeout()) > 0
                ? MAX_WAIT_FOR_WORLD
                : request.timeout();
        ScheduledFuture<?> task = scheduler.schedule(
                () -> timeout(item.uuid(), request.message(), limit),
                limit.toMillis(),
                TimeUnit.MILLISECONDS
        );
        request.replaceTimeout(task);
    }

    private void rearm(Outgoing item, boolean waitingForWorld) {
        if (!pending.containsKey(item.uuid())) {
            return;
        }
        try {
            arm(item, waitingForWorld);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void write(Outgoing item) {
        if (!pending.containsKey(item.uuid())) {
            return;
        }

        try {
            item.session().sendToClient(PacketType.ENTITY_MESSAGE, item.packet());
        } catch (RuntimeException e) {
            fail(item.uuid(), e);
        }
    }

    private void fail(StarUuid uuid, Throwable failure) {
        PendingRequest request = pending.remove(uuid);
        if (request == null) {
            return;
        }
        request.cancelTimeout();
        completeAsync(() -> request.future().completeExceptionally(failure));
    }

    private void completeAsync(Runnable completion) {
        try {
            executor.execute(completion);
        } catch (RejectedExecutionException e) {
            completion.run();
        }
    }

    private void enqueue(Outgoing item) {
        boolean[] startDrain = new boolean[1];
        String sessionId = item.request().sessionId();

        SessionOutbox outbox = outboxes.compute(sessionId, (id, current) -> {
            SessionOutbox target = current != null ? current : new SessionOutbox(id);
            arm(item, !target.inWorld);
            target.writes.add(item);
            if (target.inWorld && !target.draining) {
                target.draining = true;
                startDrain[0] = true;
            }
            return target;
        });

        if (startDrain[0]) {
            startDrain(outbox);
        }
    }

    private void startDrain(SessionOutbox outbox) {
        try {
            executor.execute(outbox::drain);
        } catch (RejectedExecutionException e) {
            outboxes.remove(outbox.sessionId, outbox);
            throw e;
        }
    }

    private record Outgoing(
            StarUuid uuid,
            PendingRequest request,
            PluginSessionContext session,
            EntityMessage packet
    ) {
    }

    private static final class PendingRequest {
        private final String sessionId;
        private final String message;
        private final CompletableFuture<VariantValue> future;
        private final Duration timeout;
        private ScheduledFuture<?> timeoutTask;
        private boolean finished;

        private PendingRequest(String sessionId, String message, CompletableFuture<VariantValue> future, Duration timeout) {
            this.sessionId = sessionId;
            this.message = message;
            this.future = future;
            this.timeout = timeout;
        }

        String sessionId() {
            return sessionId;
        }

        String message() {
            return message;
        }

        CompletableFuture<VariantValue> future() {
            return future;
        }

        Duration timeout() {
            return timeout;
        }

        synchronized void replaceTimeout(ScheduledFuture<?> task) {
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
            }
            if (finished) {
                task.cancel(false);
            }
            timeoutTask = task;
        }

        synchronized void cancelTimeout() {
            finished = true;
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
            }
        }
    }

    private final class SessionOutbox {
        private final String sessionId;
        private final Queue<Outgoing> writes = new ArrayDeque<>();
        private boolean draining;
        private boolean inWorld = true;

        private SessionOutbox(String sessionId) {
            this.sessionId = sessionId;
        }

        private void drain() {
            Outgoing item;
            while ((item = next()) != null) {
                write(item);
            }
        }

        private Outgoing next() {
            Outgoing[] next = new Outgoing[1];

            outboxes.compute(sessionId, (ignored, current) -> {
                if (current != this) {
                    return current;
                }
                if (!inWorld) {
                    draining = false;
                    return current;
                }
                next[0] = writes.poll();
                if (next[0] != null) {
                    return current;
                }
                draining = false;
                return null;
            });

            return next[0];
        }
    }
}

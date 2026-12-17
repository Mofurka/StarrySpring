package irden.space.proxy.plugin.general;

import irden.space.proxy.plugin.command_handler.CommandContext;
import irden.space.proxy.plugin.command_handler.color.Color;
import irden.space.proxy.plugin.general.permissions.ChatPermissions;
import irden.space.proxy.plugin.player_manager.api.PlayerManagerApi;
import irden.space.proxy.plugin.player_manager.events.PlayerConnectedEvent;
import irden.space.proxy.plugin.player_manager.model.Player;
import irden.space.proxy.plugin.utils.messages.MessageUtils;
import irden.space.proxy.protocol.payload.packet.chat.ChatReceive;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static java.lang.Thread.sleep;

@Component
@Slf4j
@RequiredArgsConstructor
public class GeneralUtils {
    private final PlayerManagerApi playerManagerApi;
    private final MessageUtils messageUtils;

    @Async
    @SneakyThrows
    public void shutdownServer(String name, Integer time) {
        log.info("{} has called for a server to shutdown", name);
        if (time == null) {
            time = 5;
        }
        String code = "chat.shutdown";
        broadcastMessage(messageUtils.get(code, time));
        sleep(1_000);
        if (time != 0) {
            time = time - 1;
        }
        for (int i = time; i > 0; i--) {
            if (i < 10 || i % 10 == 0) {
                String message = messageUtils.get(code, i);
                broadcastMessage(message);
            }
            sleep(1_000);
        }
        String message = messageUtils.get("chat.shutdown_notify");
        kickAll(message);
        sleep(1_000);
        System.exit(0);
    }

    public void broadcastMessage(@NotBlank String message) {
        playerManagerApi.onlinePlayers().forEach(player -> player.sendMessage(message));
    }

    public void broadcastMessage(@NotNull ChatReceive message) {
        playerManagerApi.onlinePlayers().forEach(player -> player.sendMessage(message));
    }

    public void kickAll(String message) {
        playerManagerApi.onlinePlayers().forEach(p -> p.kick(message));
    }

    public void handleWhoCommand(CommandContext ctx) {
        ctx.sender(Player.class).ifPresent(
                player -> {
                    String message = prepareOnlineListMessage(player);

                    player.sendMessage(message);
                }
        );
    }

    public String prepareOnlineListMessage(Player player) {
        List<Player> players = playerManagerApi.onlinePlayers();

        var size = players.size();
        var message = messageUtils.get("chat.who", size);

        if (size > 0) {
            boolean hasInvisibleBypass = player.permissions()
                    .has(ChatPermissions.INVISIBLE_BYPASS.permission());
            String collect = players.stream()
                    .filter(p ->
                            hasInvisibleBypass
                                    || p.permissions().has(ChatPermissions.JOIN_ANNOUNCE.permission())
                    )
                    .sorted(Comparator.comparingInt(Player::clientId))
                    .map(p -> "[%s] %s".formatted(
                            Color.RED.colorString(String.valueOf(p.clientId())),
                            Color.colorString(
                                    p.namePrefix(),
                                    p.nickname(),
                                    true
                            )
                    ))
                    .collect(Collectors.joining(", "));

            message += System.lineSeparator() + collect;
        }
        return message;
    }

    @EventListener
    @Async
    @Order(3)
    public void notifyConnectedPlayerWithOnlineList(PlayerConnectedEvent event) {
        Player player = event.player();
        String message = prepareOnlineListMessage(player);
        player.sendMessage(message);
    }
}
package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.command.CommandSource;
import com.larpsmp.moneyevent.command.MessageKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * The command source for a web actor. Hand-built, never derived from {@code CommandSources.of}:
 * {@code isConsole()} is always false and {@code playerId()} is always empty, so no "here"-style
 * command can read an admin's in-game position and nothing inherits console power.
 *
 * <p>Privileges are the actor's live account flags, looked up by the processor off the main thread
 * immediately before dispatch. Messages are captured, with their kind, as the command result.
 */
public final class WebActorSource implements CommandSource {

    public record CapturedMessage(MessageKind kind, String text) {
    }

    private final UUID accountId;
    private final String username;
    private final boolean pluginAdmin;
    private final boolean serverOperator;
    private final List<CapturedMessage> messages = new ArrayList<>();

    public WebActorSource(UUID accountId, String username, boolean pluginAdmin, boolean serverOperator) {
        this.accountId = accountId;
        this.username = username;
        this.pluginAdmin = pluginAdmin || serverOperator;
        this.serverOperator = serverOperator;
    }

    @Override
    public boolean isConsole() {
        return false;
    }

    @Override
    public Optional<UUID> playerId() {
        return Optional.empty();
    }

    @Override
    public String name() {
        return username + " (web)";
    }

    @Override
    public boolean isOperator() {
        return pluginAdmin;
    }

    @Override
    public boolean isPluginAdmin() {
        return pluginAdmin;
    }

    @Override
    public boolean isServerOperator() {
        return serverOperator;
    }

    @Override
    public synchronized void send(String message, MessageKind kind) {
        messages.add(new CapturedMessage(kind, message));
    }

    /**
     * Rich messages (auctions, standings) carry no {@link MessageKind}; red text is how the game
     * marks a failure there, so it is classified as an error.
     */
    @Override
    public synchronized void send(Component message) {
        String text = PlainTextComponentSerializer.plainText().serialize(message);
        messages.add(new CapturedMessage(containsErrorColor(message) ? MessageKind.ERROR : MessageKind.INFO, text));
    }

    static boolean containsErrorColor(Component component) {
        TextColor color = component.color();
        if (NamedTextColor.RED.equals(color) || NamedTextColor.DARK_RED.equals(color)) {
            return true;
        }
        for (Component child : component.children()) {
            if (containsErrorColor(child)) {
                return true;
            }
        }
        return false;
    }

    public UUID accountId() {
        return accountId;
    }

    public String username() {
        return username;
    }

    public synchronized List<CapturedMessage> capturedMessages() {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    public synchronized boolean hasError() {
        return messages.stream().anyMatch(m -> m.kind() == MessageKind.ERROR);
    }

    public synchronized String firstErrorOr(String fallback) {
        return messages.stream()
                .filter(m -> m.kind() == MessageKind.ERROR)
                .map(CapturedMessage::text)
                .findFirst()
                .orElse(fallback);
    }
}

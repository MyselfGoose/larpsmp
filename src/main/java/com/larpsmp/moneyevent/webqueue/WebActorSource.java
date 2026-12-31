package com.larpsmp.moneyevent.webqueue;

import com.larpsmp.moneyevent.command.CommandSource;
import com.larpsmp.moneyevent.command.MessageKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A command source representing a web actor. Hand-built to never have console
 * powers or a player position: {@code isConsole()} is always false, and
 * {@code playerId()} is always empty. Messages are captured for the command result.
 */
public final class WebActorSource implements CommandSource {

    private final UUID accountId;
    private final String username;
    private final boolean admin;
    private final boolean operator;
    private final List<String> messages = new ArrayList<>();

    public WebActorSource(UUID accountId, String username, boolean admin, boolean operator) {
        this.accountId = accountId;
        this.username = username;
        this.admin = admin;
        this.operator = operator;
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
        return admin || operator;
    }

    @Override
    public boolean isPluginAdmin() {
        return admin;
    }

    @Override
    public boolean isServerOperator() {
        return operator;
    }

    @Override
    public void send(String message, MessageKind kind) {
        messages.add(message);
    }

    public UUID accountId() {
        return accountId;
    }

    public String username() {
        return username;
    }

    public List<String> capturedMessages() {
        return Collections.unmodifiableList(messages);
    }
}

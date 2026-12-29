package com.larpsmp.moneyevent.finale;

import com.larpsmp.moneyevent.command.CommandSource;
import com.larpsmp.moneyevent.command.MessageKind;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Player command {@code /finale kit} — buys the finale kit for the current life (FN-B-R9).
 */
public final class FinalePlayerCommandController {

    private final FinaleService service;
    private final Function<CommandSource, Optional<UUID>> accountResolver;

    public FinalePlayerCommandController(
            FinaleService service, Function<CommandSource, Optional<UUID>> accountResolver) {
        this.service = Objects.requireNonNull(service, "service");
        this.accountResolver = Objects.requireNonNull(accountResolver, "accountResolver");
    }

    public void handle(CommandSource source, String[] arguments) {
        if (arguments.length < 1 || !arguments[0].equalsIgnoreCase("kit")) {
            source.send("Usage: /finale kit", MessageKind.INFO);
            return;
        }
        Optional<UUID> accountId = accountResolver.apply(source);
        if (accountId.isEmpty()) {
            source.send("Only an in-game authenticated player can buy the finale kit.", MessageKind.ERROR);
            return;
        }
        FinaleService.KitPurchaseOutcome outcome = service.purchaseKit(accountId.get());
        source.send(outcome.message(), outcome.success() ? MessageKind.SUCCESS : MessageKind.ERROR);
    }

    public List<String> tabComplete(String[] arguments) {
        if (arguments.length == 1) {
            String needle = arguments[0].toLowerCase(Locale.ROOT);
            return "kit".startsWith(needle) ? List.of("kit") : List.of();
        }
        return List.of();
    }
}

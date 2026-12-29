package com.larpsmp.moneyevent.command;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the corner of an admin-defined region: typed {@code <x> <y> <z> [world]} coordinates
 * when present, otherwise the block the admin is standing in.
 */
public final class RegionCorners {

    /** Usage suffix shared by every {@code pos1|pos2} command. */
    public static final String USAGE_SUFFIX = "[x y z] [world]";

    private RegionCorners() {
    }

    /**
     * @param from index of the first argument after {@code pos1|pos2}
     * @return the corner, or null after telling the sender what was wrong
     */
    public static @Nullable Location resolve(CommandSource source, String[] arguments, int from) {
        Location standing = playerLocation(source);
        int extra = arguments.length - from;
        if (extra <= 0) {
            if (standing == null || standing.getWorld() == null) {
                source.send("Stand in the world, or type the position: <x> <y> <z> [world].",
                        MessageKind.ERROR);
                return null;
            }
            return standing;
        }
        if (extra != 3 && extra != 4) {
            source.send("Type all three coordinates: <x> <y> <z> [world].", MessageKind.ERROR);
            return null;
        }
        OptionalInt x = parse(arguments[from], standing == null ? null : standing.getBlockX());
        OptionalInt y = parse(arguments[from + 1], standing == null ? null : standing.getBlockY());
        OptionalInt z = parse(arguments[from + 2], standing == null ? null : standing.getBlockZ());
        if (x.isEmpty() || y.isEmpty() || z.isEmpty()) {
            source.send("Coordinates must be numbers, like 120 64 -35 (or ~ for your own position).",
                    MessageKind.ERROR);
            return null;
        }
        World world;
        if (extra == 4) {
            world = Bukkit.getWorld(arguments[from + 3]);
            if (world == null) {
                source.send("Unknown world '" + arguments[from + 3] + "'.", MessageKind.ERROR);
                return null;
            }
        } else if (standing != null && standing.getWorld() != null) {
            world = standing.getWorld();
        } else {
            source.send("Add the world name after the coordinates.", MessageKind.ERROR);
            return null;
        }
        if (y.getAsInt() < world.getMinHeight() || y.getAsInt() >= world.getMaxHeight()) {
            source.send("Y must be between " + world.getMinHeight() + " and "
                    + (world.getMaxHeight() - 1) + ".", MessageKind.ERROR);
            return null;
        }
        return new Location(world, x.getAsInt(), y.getAsInt(), z.getAsInt());
    }

    /** Suggests the sender's own block coordinate for the argument being typed. */
    public static List<String> suggestions(CommandSource source, String[] arguments, int from) {
        Location standing = playerLocation(source);
        int index = arguments.length - 1 - from;
        String typed = arguments[arguments.length - 1].toLowerCase(Locale.ROOT);
        if (index == 3) {
            return Bukkit.getWorlds().stream()
                    .map(World::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(typed))
                    .toList();
        }
        if (standing == null || index < 0 || index > 3) {
            return List.of();
        }
        int value = switch (index) {
            case 0 -> standing.getBlockX();
            case 1 -> standing.getBlockY();
            default -> standing.getBlockZ();
        };
        String suggestion = Integer.toString(value);
        return suggestion.startsWith(typed) ? List.of(suggestion) : List.of();
    }

    /** Parses {@code 12}, {@code 12.7} (block 12), {@code ~} and {@code ~-3}. */
    static OptionalInt parse(String token, @Nullable Integer base) {
        String value = token.trim();
        long offset = 0;
        if (value.startsWith("~")) {
            if (base == null) {
                return OptionalInt.empty();
            }
            offset = base;
            value = value.substring(1);
            if (value.isEmpty()) {
                return OptionalInt.of(base);
            }
        }
        if (!value.matches("[+-]?\\d{1,8}(\\.\\d+)?")) {
            return OptionalInt.empty();
        }
        long block = offset + (long) Math.floor(Double.parseDouble(value));
        if (Math.abs(block) > 30_000_000L) {
            return OptionalInt.empty();
        }
        return OptionalInt.of((int) block);
    }

    private static @Nullable Location playerLocation(CommandSource source) {
        return source.playerId()
                .map(Bukkit::getPlayer)
                .filter(Player::isOnline)
                .map(Player::getLocation)
                .orElse(null);
    }
}

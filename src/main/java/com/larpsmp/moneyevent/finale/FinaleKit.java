package com.larpsmp.moneyevent.finale;

import java.time.Instant;
import java.util.Objects;

/**
 * Saved finale kit contents (inventory + armor + offhand), granted on purchase. Mirrors the
 * Gladiators kit storage so a restart keeps the configured kit.
 */
public record FinaleKit(
        byte[] inventoryData,
        byte[] armorData,
        byte[] offhandData,
        Instant updatedAt
) {
    public FinaleKit {
        inventoryData = inventoryData == null ? new byte[0] : inventoryData.clone();
        armorData = armorData == null ? new byte[0] : armorData.clone();
        offhandData = offhandData == null ? new byte[0] : offhandData.clone();
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /** True when every slot group is empty — such a kit is never sold. */
    public boolean isEmpty() {
        return inventoryData.length == 0 && armorData.length == 0 && offhandData.length == 0;
    }

    @Override
    public byte[] inventoryData() {
        return inventoryData.clone();
    }

    @Override
    public byte[] armorData() {
        return armorData.clone();
    }

    @Override
    public byte[] offhandData() {
        return offhandData.clone();
    }
}

package com.larpsmp.moneyevent.wallet;

import org.jetbrains.annotations.Nullable;

/**
 * Outcome of an idempotent finale kit purchase ({@link MoneyService#processFinaleKitPurchase}).
 */
public record FinaleKitPurchaseResult(Status status, long balanceAfter, @Nullable String message) {

    public enum Status {
        /** Wallet debited this call; kit should be granted. */
        PURCHASED,
        /** This life already bought the kit; no new debit. */
        ALREADY_PURCHASED,
        INSUFFICIENT_FUNDS,
        WALLET_NOT_FOUND,
        INVALID,
        /** The bank is closed: no money moves any more. */
        FROZEN,
        STORAGE_FAILURE
    }

    public boolean purchased() {
        return status == Status.PURCHASED;
    }

    public static FinaleKitPurchaseResult purchased(long balanceAfter) {
        return new FinaleKitPurchaseResult(Status.PURCHASED, balanceAfter, null);
    }

    public static FinaleKitPurchaseResult alreadyPurchased() {
        return new FinaleKitPurchaseResult(Status.ALREADY_PURCHASED, 0, "Kit already bought this life.");
    }

    public static FinaleKitPurchaseResult insufficientFunds(long balance, long price) {
        return new FinaleKitPurchaseResult(Status.INSUFFICIENT_FUNDS, balance,
                "Need $" + price + " (you have $" + balance + ").");
    }

    public static FinaleKitPurchaseResult walletNotFound() {
        return new FinaleKitPurchaseResult(Status.WALLET_NOT_FOUND, 0, "Wallet not found.");
    }

    public static FinaleKitPurchaseResult frozen() {
        return new FinaleKitPurchaseResult(Status.FROZEN, 0, "The competition is frozen; nothing can be bought.");
    }

    public static FinaleKitPurchaseResult invalid(String message) {
        return new FinaleKitPurchaseResult(Status.INVALID, 0, message);
    }

    public static FinaleKitPurchaseResult storageFailure(String message) {
        return new FinaleKitPurchaseResult(Status.STORAGE_FAILURE, 0, message);
    }
}

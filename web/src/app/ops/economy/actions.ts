"use server";

import { requireCapability, requireValidOrigin } from "@/lib/dal";
import { submitCommand } from "@/lib/commands";
import { z } from "zod";
import { randomUUID } from "node:crypto";

const moneyActionSchema = z.object({
  action: z.enum(["give", "take", "set"]),
  targetAccountId: z.string().uuid(),
  amount: z.coerce.number().int().min(0),
  reason: z.string().min(1).max(500),
});

export interface MoneyActionResult {
  ok: boolean;
  commandId?: string;
  status?: string;
  error?: string;
}

export async function submitMoneyAction(
  formData: FormData,
): Promise<MoneyActionResult> {
  await requireValidOrigin();
  const session = await requireCapability("admin_elevated");

  const parsed = moneyActionSchema.safeParse({
    action: formData.get("action"),
    targetAccountId: formData.get("targetAccountId"),
    amount: formData.get("amount"),
    reason: formData.get("reason"),
  });

  if (!parsed.success) {
    return { ok: false, error: parsed.error.issues[0]?.message ?? "Invalid input" };
  }

  const { action, targetAccountId, amount, reason } = parsed.data;

  try {
    const cmd = await submitCommand({
      type: `money.${action}`,
      payload: {
        targetAccountId,
        amount: amount.toString(),
        actorUsername: session.username,
      },
      reason,
      idempotencyKey: randomUUID(),
      actorAccountId: session.accountId,
      actorSessionId: session.id,
      requestedTtlSeconds: 300,
    });

    return { ok: true, commandId: cmd.id, status: cmd.status };
  } catch (e) {
    const msg = e instanceof Error ? e.message : "Command submission failed";
    return { ok: false, error: msg };
  }
}

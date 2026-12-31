"use server";

import { requireCapability, requireValidOrigin } from "@/lib/dal";
import { submitCommand } from "@/lib/commands";
import { z } from "zod";
import { randomUUID } from "node:crypto";

const eventCommandSchema = z.object({
  commandType: z.string().min(1).max(100),
  reason: z.string().min(1).max(500),
  payload: z.string().optional(),
});

export interface EventCommandResult {
  ok: boolean;
  commandId?: string;
  status?: string;
  error?: string;
}

export async function submitEventCommand(
  formData: FormData,
): Promise<EventCommandResult> {
  await requireValidOrigin();
  const session = await requireCapability("admin_elevated");

  const parsed = eventCommandSchema.safeParse({
    commandType: formData.get("commandType"),
    reason: formData.get("reason"),
    payload: formData.get("payload"),
  });

  if (!parsed.success) {
    return { ok: false, error: parsed.error.issues[0]?.message ?? "Invalid input" };
  }

  const { commandType, reason } = parsed.data;
  let payload: Record<string, unknown> = {};
  if (parsed.data.payload) {
    try {
      payload = JSON.parse(parsed.data.payload) as Record<string, unknown>;
    } catch {
      return { ok: false, error: "Invalid payload JSON" };
    }
  }

  try {
    const cmd = await submitCommand({
      type: commandType,
      payload: { ...payload, actorUsername: session.username },
      reason,
      idempotencyKey: randomUUID(),
      actorAccountId: session.accountId,
      actorSessionId: session.id,
      requestedTtlSeconds: 60,
    });

    return { ok: true, commandId: cmd.id, status: cmd.status };
  } catch (e) {
    const msg = e instanceof Error ? e.message : "Command submission failed";
    return { ok: false, error: msg };
  }
}

"use server";

import { requireValidOrigin } from "@/lib/dal";
import { runCommand, type CommandView } from "@/lib/run-command";
import { revalidatePath } from "next/cache";
import { getSession } from "@/lib/session";
import { requestCommandCancel } from "@/lib/private/ops";

const RESERVED = new Set(["__type", "__key", "__reason", "__revalidate"]);

/**
 * Generic Server Action for every manifest command. The manifest decides which fields are
 * allowed and who may submit; the plugin re-validates and re-authorises against live tables.
 */
export async function executeCommandAction(_prev: CommandView | null, formData: FormData): Promise<CommandView> {
  try {
    await requireValidOrigin();
  } catch {
    return { ok: false, errorCode: "bad_origin", message: "Request rejected (origin check)." };
  }
  const type = String(formData.get("__type") ?? "");
  const payload: Record<string, unknown> = {};
  for (const [key, value] of formData.entries()) {
    if (RESERVED.has(key) || key.startsWith("$ACTION")) continue;
    if (typeof value === "string" && value !== "") payload[key] = value;
  }
  const view = await runCommand({
    type,
    payload,
    reason: (formData.get("__reason") as string | null) ?? null,
    idempotencyKey: (formData.get("__key") as string | null) ?? null,
  });
  const path = formData.get("__revalidate");
  if (view.ok && typeof path === "string" && path.startsWith("/")) revalidatePath(path);
  return view;
}

/** Request a step-up email code bound to this browser session. */
export async function requestMfaCodeAction(purpose: "step_up", key: string): Promise<CommandView> {
  try {
    await requireValidOrigin();
  } catch {
    return { ok: false, errorCode: "bad_origin", message: "Request rejected (origin check)." };
  }
  return runCommand({ type: "auth.mfa.request", payload: { purpose }, idempotencyKey: key });
}

/** Verify the emailed code. The code travels only in the secret column, which the plugin clears. */
export async function verifyMfaCodeAction(purpose: "step_up", code: string, key: string): Promise<CommandView> {
  try {
    await requireValidOrigin();
  } catch {
    return { ok: false, errorCode: "bad_origin", message: "Request rejected (origin check)." };
  }
  const digits = code.replace(/\s+/g, "");
  if (!/^\d{4,10}$/.test(digits)) return { ok: false, errorCode: "invalid_code", message: "Enter the digits from the email." };
  const view = await runCommand({
    type: "auth.mfa.verify",
    payload: { purpose },
    secret: { code: digits },
    idempotencyKey: key,
  });
  if (view.ok) revalidatePath("/ops", "layout");
  return view;
}

/** Cancel a queued command (one the plugin has not started). Admins only; the plugin does the cancelling. */
export async function cancelCommandAction(formData: FormData): Promise<void> {
  try {
    await requireValidOrigin();
  } catch {
    return;
  }
  const session = await getSession();
  const id = String(formData.get("id") ?? "");
  if (!session?.isAdmin || !/^[0-9a-f-]{36}$/i.test(id)) return;
  await requestCommandCancel(id);
  revalidatePath("/ops/commands");
}

"use server";

import { redirect } from "next/navigation";
import { requireValidOrigin } from "@/lib/dal";
import { revokeCurrentSession, revokeSessionById, getSession } from "@/lib/session";

export async function logoutAction(): Promise<void> {
  await requireValidOrigin();
  await revokeCurrentSession();
  redirect("/login");
}

export async function revokeSessionAction(
  _prev: { error?: string; success?: boolean },
  formData: FormData,
): Promise<{ error?: string; success?: boolean }> {
  try {
    await requireValidOrigin();
  } catch {
    return { error: "Invalid request." };
  }

  const session = await getSession();
  if (!session) return { error: "Not signed in." };

  const sessionId = formData.get("sessionId");
  if (typeof sessionId !== "string" || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(sessionId)) {
    return { error: "Session not found or already revoked." };
  }

  const revoked = await revokeSessionById(sessionId, session.accountId);
  if (!revoked) {
    return { error: "Session not found or already revoked." };
  }

  return { success: true };
}

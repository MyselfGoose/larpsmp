"use server";

import { redirect } from "next/navigation";
import { headers } from "next/headers";
import { z } from "zod";
import { authenticateUser, beginAttempt, canonicalIdentifier, checkRateLimit, recordAttempt, hashIp, VerifierBusyError } from "@/lib/auth";
import { clientIpFrom, trustedProxyHops } from "@/lib/client-ip";
import { createSession } from "@/lib/session";
import { requireValidOrigin } from "@/lib/dal";

const loginSchema = z.object({
  identifier: z.string().min(1).max(200),
  password: z.string().min(1).max(200),
});

export type LoginState = {
  error?: string;
};

export async function loginAction(
  _prev: LoginState,
  formData: FormData,
): Promise<LoginState> {
  try {
    await requireValidOrigin();
  } catch {
    return { error: "Invalid request origin." };
  }

  const parsed = loginSchema.safeParse({
    identifier: formData.get("identifier"),
    password: formData.get("password"),
  });

  if (!parsed.success) {
    return { error: "Username/email and password are required." };
  }

  const { identifier, password } = parsed.data;
  const hdrs = await headers();
  const ip = clientIpFrom(hdrs.get("x-forwarded-for"), hdrs.get("x-real-ip"), trustedProxyHops());
  const ipHashed = hashIp(ip);

  // Reserve a slot before anything is awaited: failures are only recorded after the slow password
  // check, so a burst of parallel requests must be able to see each other while they are in flight.
  // Attempts are counted per account, whichever way it was typed (username, email, capitalisation).
  let attemptKey: string;
  try {
    attemptKey = await canonicalIdentifier(identifier);
  } catch {
    return { error: "Login is not available right now. The auth database may not be configured." };
  }
  const release = beginAttempt(attemptKey, ipHashed);
  let user;
  try {
    let rateLimit;
    try {
      rateLimit = await checkRateLimit(attemptKey, ipHashed);
    } catch {
      return { error: "Login is not available right now. The auth database may not be configured." };
    }
    if (!rateLimit.allowed) {
      return { error: "Too many login attempts. Please try again later." };
    }

    try {
      user = await authenticateUser(identifier, password);
    } catch (e) {
      if (e instanceof VerifierBusyError) return { error: "Sign-in is busy right now. Try again in a few seconds." };
      throw e;
    }

    await recordAttempt(attemptKey, ipHashed, !!user);
    if (!user) return { error: "Username/email or password is incorrect." };
  } finally {
    release();
  }

  const ua = hdrs.get("user-agent") ?? "";
  await createSession(user.id, user.isAdmin, ua, ip);

  redirect(user.isAdmin ? "/ops" : "/me");
}

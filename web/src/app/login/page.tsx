import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { getSession } from "@/lib/session";
import { isAuthAvailable } from "@/lib/db-auth";
import { LoginForm } from "./LoginForm";

export const metadata: Metadata = {
  title: "Sign in",
};

export default async function LoginPage() {
  const session = await getSession();
  if (session) {
    redirect(session.isAdmin ? "/ops" : "/me");
  }

  const authReady = isAuthAvailable();

  return (
    <div className="login-page">
      <h1>Sign in to LarpSMP</h1>
      {!authReady ? (
        <p className="login-hint" style={{ color: "var(--warning, #E9B53A)" }}>
          Web login is not available yet. The auth database is not configured.
          Use in-game commands for now.
        </p>
      ) : (
        <>
          <p className="login-hint">
            Use your in-game LarpSMP account. If you haven&apos;t set up an account yet,
            register in Minecraft first.
          </p>
          <LoginForm />
        </>
      )}
    </div>
  );
}

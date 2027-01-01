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
    <div className="container">
      <div className="auth">
        <h1 className="page-title">Sign in</h1>
        {!authReady ? (
          <p className="callout callout--warn" style={{ marginTop: 16 }}>Web sign-in isn’t available right now. You can still use every command in-game.</p>
        ) : (
          <>
            <p className="page-sub">Use your LarpSMP account from the server. No account yet? Join the server and run <code>/register</code> first.</p>
            <LoginForm />
            <p className="muted" style={{ marginTop: 16 }}>Forgot your password? Join the server and choose <strong>Forgot password</strong> on the sign-in screen; the reset code goes to your account email.</p>
          </>
        )}
      </div>
    </div>
  );
}

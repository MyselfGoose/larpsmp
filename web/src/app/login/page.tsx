import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { getSession } from "@/lib/session";
import { LoginForm } from "./LoginForm";

export const metadata: Metadata = {
  title: "Sign in",
};

export default async function LoginPage() {
  const session = await getSession();
  if (session) {
    redirect(session.isAdmin ? "/ops" : "/me");
  }

  return (
    <div className="login-page">
      <h1>Sign in to LarpSMP</h1>
      <p className="login-hint">
        Use your in-game LarpSMP account. If you haven&apos;t set up an account yet,
        register in Minecraft first.
      </p>
      <LoginForm />
    </div>
  );
}

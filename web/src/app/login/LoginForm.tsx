"use client";

import { useActionState } from "react";
import { loginAction, type LoginState } from "./actions";

const initialState: LoginState = {};

export function LoginForm() {
  const [state, formAction, isPending] = useActionState(loginAction, initialState);

  return (
    <form action={formAction}>
      {state.error && (
        <div className="callout callout--error" role="alert">
          {state.error}
        </div>
      )}

      <div className="field">
      <label htmlFor="identifier">Username or email</label>
      <input
        id="identifier"
        name="identifier"
        type="text"
        autoComplete="username"
        required
        autoFocus
        disabled={isPending}
      />
      </div>

      <div className="field">
      <label htmlFor="password">Password</label>
      <input
        id="password"
        name="password"
        type="password"
        autoComplete="current-password"
        required
        disabled={isPending}
      />
      </div>

      <button type="submit" className="button button--primary" disabled={isPending}>
        {isPending ? "Signing in…" : "Sign in"}
      </button>
    </form>
  );
}

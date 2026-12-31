"use client";

import { useActionState } from "react";
import { loginAction, type LoginState } from "./actions";

const initialState: LoginState = {};

export function LoginForm() {
  const [state, formAction, isPending] = useActionState(loginAction, initialState);

  return (
    <form action={formAction} className="login-form">
      {state.error && (
        <div className="form-error" role="alert">
          {state.error}
        </div>
      )}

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

      <label htmlFor="password">Password</label>
      <input
        id="password"
        name="password"
        type="password"
        autoComplete="current-password"
        required
        disabled={isPending}
      />

      <button type="submit" disabled={isPending}>
        {isPending ? "Signing in…" : "Sign in"}
      </button>
    </form>
  );
}

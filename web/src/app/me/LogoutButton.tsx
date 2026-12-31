"use client";

import { logoutAction } from "./actions";

export function LogoutButton() {
  return (
    <form action={logoutAction}>
      <button type="submit" className="button button--ghost button--sm">Sign out</button>
    </form>
  );
}

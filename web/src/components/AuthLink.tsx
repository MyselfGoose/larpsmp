import Link from "next/link";
import { getSession } from "@/lib/session";

export async function AuthLink() {
  const session = await getSession();
  return session ? (
    <Link href="/me" className="account-link" aria-label={`Your portal (${session.username})`}>{session.username}</Link>
  ) : (
    <Link href="/login" className="account-link">Sign in</Link>
  );
}

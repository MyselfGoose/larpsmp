import Link from "next/link";
import { getSession } from "@/lib/session";

export async function AuthLink() {
  const session = await getSession();

  if (session) {
    return (
      <Link href="/me" className="auth-link">
        {session.username}
      </Link>
    );
  }

  return (
    <Link href="/login" className="auth-link">
      Sign in
    </Link>
  );
}

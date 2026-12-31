import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { redirect } from "next/navigation";

export const metadata: Metadata = {
  title: "Admin Elevation",
};

export default async function ElevatePage() {
  const session = await requireCapability("admin");

  if (session.mfaVerifiedAt) {
    const mfaAge = new Date().getTime() - session.mfaVerifiedAt.getTime();
    if (mfaAge < 12 * 3600_000) {
      redirect("/ops");
    }
  }

  return (
    <div className="elevate-page">
      <h1>Admin Elevation Required</h1>
      <p>
        Admin operations require a verified email code from the plugin.
        This feature will be available in Phase 3 when the command queue is built.
      </p>
      <p>
        Until then, use in-game <code>/larp</code> commands for admin actions.
      </p>
    </div>
  );
}

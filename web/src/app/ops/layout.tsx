import { OpsRail } from "@/components/ops/OpsRail";
import { StatusBar } from "@/components/ops/StatusBar";
import { requireCapability } from "@/lib/dal";
import { getOpsStatus } from "@/lib/private/ops";

export const dynamic = "force-dynamic";

/** Console shell. Not the security boundary: every page and every command re-checks capability. */
export default async function OpsLayout({ children }: { children: React.ReactNode }) {
  const session = await requireCapability("admin");
  const status = await getOpsStatus();
  return (
    <div className="backoffice" style={{ background: "var(--ground)" }}>
      <StatusBar status={status} session={session} />
      <div className="console">
        <OpsRail operator={session.isOperator} />
        <div className="console__main">{children}</div>
      </div>
    </div>
  );
}

import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getHeartbeat } from "@/lib/commands";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Operations Centre",
};

function HeartbeatStatus({
  heartbeat,
  stale,
  ageSeconds,
}: {
  heartbeat: Awaited<ReturnType<typeof getHeartbeat>>;
  stale: boolean;
  ageSeconds: number;
}) {
  if (!heartbeat) {
    return (
      <div className="ops-heartbeat ops-heartbeat--offline">
        <span className="ops-heartbeat__dot" />
        <span>Server offline — no heartbeat received</span>
      </div>
    );
  }

  return (
    <div className={`ops-heartbeat ${stale ? "ops-heartbeat--stale" : "ops-heartbeat--online"}`}>
      <span className="ops-heartbeat__dot" />
      <dl className="ops-heartbeat__stats">
        <div>
          <dt>Instance</dt>
          <dd>{heartbeat.instanceId}</dd>
        </div>
        <div>
          <dt>Processor</dt>
          <dd>{heartbeat.processorState}</dd>
        </div>
        {heartbeat.tps != null && (
          <div>
            <dt>TPS</dt>
            <dd>{heartbeat.tps.toFixed(1)}</dd>
          </div>
        )}
        <div>
          <dt>Online</dt>
          <dd>{heartbeat.onlineCount}</dd>
        </div>
        <div>
          <dt>Queue</dt>
          <dd>{heartbeat.queueDepth}</dd>
        </div>
        {heartbeat.pluginVersion && (
          <div>
            <dt>Version</dt>
            <dd>{heartbeat.pluginVersion}</dd>
          </div>
        )}
        <div>
          <dt>Beat age</dt>
          <dd>{stale ? `${ageSeconds}s (stale)` : `${ageSeconds}s`}</dd>
        </div>
      </dl>
    </div>
  );
}

export default async function OpsPage() {
  const session = await requireCapability("admin");
  const heartbeat = await getHeartbeat();

  const now = new Date();
  const ageMs = heartbeat ? now.getTime() - heartbeat.beatAt.getTime() : 0;
  const stale = heartbeat ? ageMs > 15_000 : true;

  return (
    <div className="ops-page">
      <h1>Operations Centre</h1>
      <p>Welcome, {session.username}.</p>

      <section className="ops-section">
        <h2>Server Status</h2>
        <HeartbeatStatus heartbeat={heartbeat} stale={stale} ageSeconds={Math.round(ageMs / 1000)} />
      </section>

      <nav className="ops-section">
        <h2>Modules</h2>
        <ul className="ops-nav">
          <li><Link href="/ops/accounts">Accounts</Link></li>
          <li><Link href="/ops/teams">Teams</Link></li>
          <li><Link href="/ops/economy">Economy</Link></li>
          <li><Link href="/ops/events">Events</Link></li>
          <li><Link href="/ops/schedule">Schedule</Link></li>
          <li><Link href="/ops/audit">Audit Log</Link></li>
        </ul>
      </nav>

      <section className="ops-section">
        <h2>Admin Session</h2>
        {session.mfaVerifiedAt ? (
          <p className="ops-status ops-status--elevated">
            Session elevated. Full command access available.
          </p>
        ) : (
          <div>
            <p className="ops-status">
              Session not elevated. Sensitive operations require admin MFA.
            </p>
            <Link href="/ops/elevate" className="button button--secondary">
              Elevate session
            </Link>
          </div>
        )}
      </section>
    </div>
  );
}

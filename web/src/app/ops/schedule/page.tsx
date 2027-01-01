import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatWhen, zoneLabel } from "@/lib/format";
import { getCompetitionState, listSchedule } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Schedule — Ops" };
export const dynamic = "force-dynamic";

const KINDS = ["day", "capture", "auction", "acehunt", "gladiators", "finale", "cutoff", "other"].map((k) => ({ value: k, label: k === "acehunt" ? "Ace Hunt" : k[0]!.toUpperCase() + k.slice(1) }));

export default async function ScheduleOpsPage() {
  const session = await requireCapability("admin");
  const [rows, comp] = await Promise.all([listSchedule(), getCompetitionState()]);
  const tz = comp.timezone;
  const rv = "/ops/schedule";
  return (
    <>
      <OpsHead title="Schedule & cutoff">The schedule is informational and shows on the public Events page. The final cutoff closes the bank: money freezes and the result is computed.</OpsHead>
      <div className="grid grid--2">
        <section className="panel">
          <div className="panel__title">Competition state</div>
          <dl className="kv">
            <div><dt>Time zone</dt><dd>{tz}</dd></div>
            <div><dt>Final cutoff</dt><dd>{comp.finalCutoffAt ? `${formatWhen(comp.finalCutoffAt, tz)} ${zoneLabel(comp.finalCutoffAt, tz)}` : <span className="muted">Not set</span>}</dd></div>
            <div><dt>Bank closed</dt><dd>{comp.frozenAt ? formatWhen(comp.frozenAt, tz) : <span className="muted">Open</span>}</dd></div>
            <div><dt>Results</dt><dd>{comp.resultsPublishedAt ? `Published ${formatWhen(comp.resultsPublishedAt, tz)}` : <span className="muted">Not published</span>}</dd></div>
          </dl>
        </section>
        <CommandForm type="competition.timezone" title="Time zone" description="IANA name, e.g. Europe/London. Used for all public times." submitLabel="Set time zone" revalidate={rv} fields={{ timezone: { placeholder: tz } }} />
      </div>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Schedule</h2>
      <div className="table-wrap" tabIndex={0} style={{ marginBottom: 16 }}>
        <table className="data-table">
          <thead><tr><th scope="col">Starts</th><th scope="col">Ends</th><th scope="col">Kind</th><th scope="col">Label</th><th scope="col">Notes</th><th scope="col"><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>
            {rows.length === 0 ? <tr><td className="empty" colSpan={6}>Nothing scheduled yet.</td></tr> : rows.map((r) => (
              <tr key={r.id}>
                <td className="num" style={{ textAlign: "left" }}>{r.startsAt ? formatWhen(r.startsAt, tz) : "—"}</td>
                <td className="num" style={{ textAlign: "left" }}>{r.endsAt ? formatWhen(r.endsAt, tz) : "—"}</td>
                <td>{r.kind}</td>
                <td>{r.label}</td>
                <td>{r.notes || <span className="muted">—</span>}</td>
                <td>
                  <details className="row-edit">
                    <summary className="button button--ghost">Edit</summary>
                    <CommandForm type="competition.schedule_upsert" title={`Edit “${r.label}”`} description="Changes this entry in place. Times are entered in your browser’s time zone." submitLabel="Save changes" revalidate={rv}
                      fields={{ id: { value: r.id }, kind: { options: KINDS, selected: r.kind }, label: { label: "Label", defaultValue: r.label }, startsAt: { label: "Starts", defaultValue: r.startsAt?.toISOString() }, endsAt: { label: "Ends", defaultValue: r.endsAt?.toISOString() }, notes: { label: "Notes", defaultValue: r.notes } }} />
                  </details>
                  <CommandForm type="competition.schedule_delete" submitLabel="Delete" revalidate={rv} fields={{ id: { value: r.id } }} bare danger confirm={`Delete “${r.label}”?`} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <CommandForm type="competition.schedule_upsert" title="Add to schedule" description="Times are entered in your browser’s time zone and stored as exact instants." submitLabel="Add" revalidate={rv}
        fields={{ id: { value: "" }, kind: { options: KINDS }, label: { label: "Label" }, startsAt: { label: "Starts" }, endsAt: { label: "Ends" }, notes: { label: "Notes" } }} />

      {session.isOperator ? (
        <>
          <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Final cutoff (operators only)</h2>
          <div className="grid grid--3">
            <CommandForm type="competition.cutoff_set" title="Schedule the cutoff" description="Leave empty to clear a scheduled cutoff." submitLabel="Save cutoff" revalidate={rv} fields={{ at: { label: "Cutoff at" } }} />
            <CommandForm type="competition.cutoff_now" title="Close the bank now" description="Freezes all money immediately and records the result." submitLabel="Close the bank" revalidate={rv} danger confirm="Money freezes for everyone right now. This ends the competition." />
            <CommandForm type="competition.results_publish" title="Publish results" description="Shows the final result on the public site." submitLabel="Publish" revalidate={rv}
              fields={{ revealHidden: { label: "Reveal hidden balances", options: [{ value: "no", label: "No, keep them hidden" }, { value: "yes", label: "Yes, reveal everything" }] } }} danger confirm="The result goes public." />
          </div>
        </>
      ) : null}
    </>
  );
}

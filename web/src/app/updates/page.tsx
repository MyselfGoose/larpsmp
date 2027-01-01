import type { Metadata } from "next";
import { PageHead, Section } from "@/components/ui";
import { HistoryControls } from "@/components/updates/HistoryControls";
import { LatestRelease, ReleaseRow } from "@/components/updates/Release";
import { CHANGELOG, groupByEra } from "@/lib/updates";
import "./updates.css";

export const metadata: Metadata = {
  title: "Updates",
  description: "Patch notes and version history for LarpSMP: every milestone in building the money competition, newest first.",
};

export default function UpdatesPage() {
  const [latest, ...older] = CHANGELOG.entries;
  const eras = groupByEra({ eras: CHANGELOG.eras, entries: older });
  return (
    <div className="container page updates">
      <PageHead title="Updates" sub="How the money war was built: what changed, in plain words, newest first." />
      <p className="updates__note">
        {CHANGELOG.entries.some((e) => e.status === "release")
          ? <>Versions marked Released are tagged in Git and were deployed; the rest are development milestones reconstructed from the project&rsquo;s history.</>
          : <>These versions are development milestones reconstructed from the project&rsquo;s history. None has been released or tagged yet.</>}
        {" "}Each is dated by the day its work was finished (UTC), so several can share a day.
      </p>

      <Section title="Latest update">
        <LatestRelease entry={latest!} />
      </Section>

      <div className="updates__bar">
        <nav className="updates__jump" aria-label="Jump to an era">
          <span className="muted">Jump to</span>
          {eras.map(({ era }) => <a key={era.major} href={`#era-${era.major}`}>{era.major}.x</a>)}
        </nav>
        <HistoryControls />
      </div>

      {eras.map(({ era, entries }) => (
        <Section key={era.major} id={`era-${era.major}`} title={era.title}>
          <p className="updates__era muted">{era.summary}</p>
          <div className="releases">
            {entries.map((e) => <ReleaseRow key={e.version} entry={e} />)}
          </div>
        </Section>
      ))}
    </div>
  );
}

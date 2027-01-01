import { anchorOf, categoriesOf, formatUpdateDate, formatUpdateDateShort, type UpdateEntry } from "@/lib/updates";

/** Categorised notes of one entry. Only categories that have notes are rendered. */
export function ReleaseNotes({ entry }: { entry: UpdateEntry }) {
  return (
    <div className="notes">
      {categoriesOf(entry).map((c) => (
        <div className="notes__group" key={c.id}>
          <h4 className="notes__label">{c.label}</h4>
          <ul className="notes__list">
            {c.notes.map((n) => <li key={n}>{n}</li>)}
          </ul>
        </div>
      ))}
    </div>
  );
}

function StatusChip({ entry }: { entry: UpdateEntry }) {
  return entry.status === "release"
    ? <span className="chip chip--ok">Released{entry.tag ? ` · ${entry.tag}` : ""}</span>
    : <span className="chip chip--neutral">Development milestone</span>;
}

const Chevron = () => (
  <svg className="release__chev" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
    <path d="M6 9l6 6 6-6" />
  </svg>
);

/** The featured, fully expanded newest entry. */
export function LatestRelease({ entry }: { entry: UpdateEntry }) {
  const id = anchorOf(entry.version);
  return (
    <article className="latest" id={id} aria-labelledby={`${id}-title`}>
      <div className="latest__id">
        <p className="latest__version"><span className="sr-only">Version </span>{entry.version}</p>
        <time className="latest__date" dateTime={entry.date}>{formatUpdateDate(entry.date)}</time>
        <StatusChip entry={entry} />
      </div>
      <div className="latest__body">
        <h3 className="latest__title" id={`${id}-title`}>{entry.title}</h3>
        <p className="latest__summary">{entry.summary}</p>
        <ReleaseNotes entry={entry} />
        <a className="release__perma" href={`#${id}`}>Link to version {entry.version}</a>
      </div>
    </article>
  );
}

/** A collapsed history row. Native <details>, so it works without JavaScript; HistoryControls opens the row a #hash points at. */
export function ReleaseRow({ entry }: { entry: UpdateEntry }) {
  const id = anchorOf(entry.version);
  return (
    <details className="release" id={id}>
      <summary>
        <span className="release__version"><span className="sr-only">Version </span>{entry.version}</span>
        <time className="release__date" dateTime={entry.date}>{formatUpdateDateShort(entry.date)}</time>
        <span className="release__head">
          <h3 className="release__title">{entry.title}</h3>
          <span className="release__summary">{entry.summary}</span>
          {entry.status === "release" ? <StatusChip entry={entry} /> : null}
        </span>
        <Chevron />
      </summary>
      <div className="release__body">
        <ReleaseNotes entry={entry} />
        <a className="release__perma" href={`#${id}`}>Link to version {entry.version}</a>
      </div>
    </details>
  );
}

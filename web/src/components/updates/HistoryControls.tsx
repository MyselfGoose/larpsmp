"use client";

import { useEffect } from "react";

const rows = () => Array.from(document.querySelectorAll<HTMLDetailsElement>("details.release"));

/** Opens the history row a #hash points at, so /updates#v1.0.0 lands on an expanded entry. */
function openTarget() {
  const id = decodeURIComponent(window.location.hash.slice(1));
  if (!id) return;
  const el = document.getElementById(id);
  if (el instanceof HTMLDetailsElement) {
    el.open = true;
    el.scrollIntoView({ block: "start" });
  }
}

export function HistoryControls() {
  useEffect(() => {
    openTarget();
    window.addEventListener("hashchange", openTarget);
    return () => window.removeEventListener("hashchange", openTarget);
  }, []);
  const setAll = (open: boolean) => rows().forEach((r) => { r.open = open; });
  return (
    <div className="updates__controls">
      <button type="button" className="button button--sm button--ghost" onClick={() => setAll(true)}>Expand all</button>
      <button type="button" className="button button--sm button--ghost" onClick={() => setAll(false)}>Collapse all</button>
    </div>
  );
}

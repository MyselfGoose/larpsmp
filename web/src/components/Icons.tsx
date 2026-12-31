/** Inline 1.5px-stroke icons (DESIGN.md: no emoji or glyph icons). Decorative: aria-hidden. */
const base = { width: 20, height: 20, viewBox: "0 0 24 24", fill: "none", stroke: "currentColor", strokeWidth: 1.5, strokeLinecap: "round" as const, strokeLinejoin: "round" as const, "aria-hidden": true, focusable: false };

export const IconBoard = () => <svg {...base}><path d="M4 20V10M10 20V4M16 20v-7M22 20H2" /></svg>;
export const IconTeams = () => <svg {...base}><circle cx="8" cy="9" r="3" /><circle cx="17" cy="10" r="2.5" /><path d="M3 19c.8-3 2.8-4.5 5-4.5s4.2 1.5 5 4.5M14 18.5c.5-2 1.6-3 3-3s2.5 1 3 3" /></svg>;
export const IconPlayers = () => <svg {...base}><circle cx="12" cy="8" r="3.5" /><path d="M5 20c1-3.6 3.6-5.5 7-5.5s6 1.9 7 5.5" /></svg>;
export const IconEvents = () => <svg {...base}><rect x="3.5" y="5" width="17" height="15" rx="1" /><path d="M3.5 10h17M8 3v4M16 3v4" /></svg>;
export const IconLedger = () => <svg {...base}><path d="M6 4h12v16H6zM9 8h6M9 12h6M9 16h3" /></svg>;
export const IconArrow = () => <svg {...base} width={16} height={16}><path d="M5 12h14M13 6l6 6-6 6" /></svg>;

"use client";

export function ReloadButton({ label = "Try again" }: { label?: string }) {
  return (
    <button type="button" className="btn" onClick={() => window.location.reload()}>
      {label}
    </button>
  );
}

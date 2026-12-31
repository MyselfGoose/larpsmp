"use client";

export function ReloadButton({ label = "Try again" }: { label?: string }) {
  return (
    <button type="button" className="button" onClick={() => window.location.reload()}>
      {label}
    </button>
  );
}

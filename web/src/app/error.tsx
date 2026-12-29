"use client";

export default function Error({ reset }: { error: Error; reset: () => void }) {
  return (
    <div className="notice error" role="alert" style={{ marginTop: 40 }}>
      <h3>Something went wrong</h3>
      <p>The page hit an unexpected error. You can try again.</p>
      <button type="button" className="btn" onClick={() => reset()}>
        Try again
      </button>
    </div>
  );
}

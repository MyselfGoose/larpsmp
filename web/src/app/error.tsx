"use client";

export default function Error({ reset }: { error: Error; reset: () => void }) {
  return (
    <div className="container page"><div className="notice notice--error" role="alert" style={{ maxWidth: 560 }}>
      <h3>Something went wrong</h3>
      <p>The page hit an unexpected error. You can try again.</p>
      <button type="button" className="button" onClick={() => reset()}>
        Try again
      </button>
    </div></div>
  );
}

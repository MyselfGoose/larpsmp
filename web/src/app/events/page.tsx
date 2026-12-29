import Link from "next/link";

export const metadata = { title: "Events" };

export default function EventsStubPage() {
  return (
    <>
      <h1 className="page-title">Events</h1>
      <p className="page-sub">Capture history, Ace Hunt, Gladiators, auctions, and the activity feed.</p>
      <div className="notice">
        <h3>Coming soon</h3>
        <p>
          Event history is being built. For now, follow the live standings on the home page and the
          leaderboards.
        </p>
        <Link className="btn" href="/">
          Back to standings
        </Link>
      </div>
    </>
  );
}

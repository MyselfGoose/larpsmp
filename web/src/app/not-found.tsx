import Link from "next/link";

export default function NotFound() {
  return (
    <div className="notice" style={{ marginTop: 40 }}>
      <h3>Not found</h3>
      <p>We couldn’t find that page, team, or player.</p>
      <Link className="btn" href="/">
        Back to standings
      </Link>
    </div>
  );
}

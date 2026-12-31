import Link from "next/link";

export default function NotFound() {
  return (
    <div className="container page">
      <div className="notice" style={{ maxWidth: 560 }}>
        <h3>That page isn’t on the books</h3>
        <p>No page, team or player matches this address. Names are case-sensitive in links.</p>
        <Link className="button" href="/">Back to the board</Link>
      </div>
    </div>
  );
}

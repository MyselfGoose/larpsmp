export function OpsHead({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="ops-head">
      <h1>{title}</h1>
      {children ? <p>{children}</p> : null}
    </div>
  );
}

import { ApiError, errorMessage } from "@/lib/api/problem";
import { GlassCard } from "./GlassCard";

export function EmptyState({ title, children }: { title: string; children?: React.ReactNode }) {
  return <div className="empty-state"><h3>{title}</h3>{children && <p className="small muted mt-1">{children}</p>}</div>;
}
export function LoadingCard({ label = "Loading your journal" }: { label?: string }) {
  return <GlassCard role="status" className="stack"><span className="eyebrow">{label}…</span><div aria-hidden className="skeleton" /></GlassCard>;
}
export function ErrorCard({ error, retry, missing }: { error: unknown; retry: () => void; missing?: string }) {
  const absent = missing && error instanceof ApiError && error.status === 404;
  return <GlassCard className="stack"><h2>{absent ? missing : "Couldn’t load this section"}</h2>
    <p className="muted">{absent ? "This entry isn’t in your journal." : errorMessage(error)}</p>
    <button className="button justify-self-start" onClick={retry}>Try again</button></GlassCard>;
}

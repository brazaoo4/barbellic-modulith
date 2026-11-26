export function GlassCard({ children, className = "", amber = false, ...rest }: React.ComponentProps<"section"> & { amber?: boolean }) {
  return <section {...rest} className={`${amber ? "glass-panel-amber" : "glass-panel"} panel ${className}`}>{children}</section>;
}

import { WifiOff } from "lucide-react";

export default function OfflinePage() {
  return <main className="center-page"><section className="glass-panel auth-sheet stack">
    <span className="wordmark">Barbellic</span><WifiOff aria-hidden className="text-teal" />
    <h1>You’re offline</h1>
    <p className="muted">Reconnect to see your training journal. Your workouts are saved on your server.</p>
    <form action="/" method="get"><button className="button primary">Try again</button></form>
  </section></main>;
}

import type { Metadata, Viewport } from "next";
import { Instrument_Sans } from "next/font/google";
import { ServiceWorkerRegistrar } from "@/components/layout/ServiceWorkerRegistrar";
import { SessionBoundary } from "@/providers/SessionBoundary";
import "./globals.css";

const instrument = Instrument_Sans({ subsets: ["latin"], weight: ["400", "500", "600", "700"], variable: "--font-instrument-sans", display: "swap" });
export const metadata: Metadata = {
  title: { default: "Barbellic", template: "%s · Barbellic" },
  description: "Your lifting journal. Review training load, follow your lifts and plan your next session.",
  appleWebApp: { capable: true, title: "Barbellic", statusBarStyle: "default" },
  icons: { icon: "/icons/icon-192.png", apple: "/icons/apple-touch-icon.png" },
};
export const viewport: Viewport = { themeColor: "#F1F4F8", viewportFit: "cover" };

export default function Layout({ children }: { children: React.ReactNode }) {
  return <html lang="en" className={instrument.variable}><body>
    <div aria-hidden className="ambient-field" />
    <SessionBoundary>{children}</SessionBoundary>
    <ServiceWorkerRegistrar />
  </body></html>;
}

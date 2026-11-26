"use client";

import { useEffect, useId, useRef, useState } from "react";

export type PlotPoint = {
  time: number; label: string; detail: string; value: number | null; secondary?: number | null; flagged?: boolean;
};
type Coord = { x: number; y: number };
// Monotone cubic Hermite interpolation: flatten at turning points and never overshoot a lift.
function spline(points: Coord[]) {
  if (!points.length) return "";
  const slopes = points.slice(1).map((b, i) => b.x === points[i].x ? 0 : (b.y - points[i].y) / (b.x - points[i].x));
  const tangent = (i: number) => {
    const before = slopes[i - 1] ?? slopes[i], after = slopes[i] ?? before;
    return before * after > 0 ? 2 / (1 / before + 1 / after) : 0;
  };
  let path = `M ${points[0].x} ${points[0].y}`;
  for (let i = 1; i < points.length; i++) {
    const a = points[i - 1], b = points[i];
    const third = (b.x - a.x) / 3;
    path += ` C ${a.x + third} ${a.y + third * tangent(i - 1)}, ${b.x - third} ${b.y - third * tangent(i)}, ${b.x} ${b.y}`;
  }
  return path;
}
function scale(values: (number | null | undefined)[], zero: boolean, top: number, bottom: number) {
  const numbers = values.filter((value): value is number => value != null);
  const min = zero ? 0 : Math.min(...numbers);
  const max = Math.max(min, ...numbers);
  return (value: number) => max === min ? (zero ? bottom : (top + bottom) / 2) : bottom - (value - min) / (max - min) * (bottom - top);
}

export function SeriesPlot({ points, label, zero = false }: { points: PlotPoint[]; label: string; zero?: boolean }) {
  const id = useId().replace(/:/g, "");
  const svg = useRef<SVGSVGElement>(null);
  const [size, setSize] = useState({ width: 440, height: 170 });
  const [selection, setSelection] = useState<number | null>(null);
  const hasPoints = points.length > 0;
  useEffect(() => {
    if (!svg.current || typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(([{ contentRect }]) => {
      if (contentRect.width && contentRect.height) setSize({ width: contentRect.width, height: contentRect.height });
    });
    observer.observe(svg.current);
    return () => observer.disconnect();
  }, [hasPoints]);
  if (!hasPoints) return <p className="empty-state small muted">No entries in this range yet.</p>;
  const left = 7, right = size.width - 7, top = 38, bottom = size.height - 9;
  const index = Math.min(selection ?? points.length - 1, points.length - 1);
  const active = points[index];
  const first = points[0].time, last = points.at(-1)!.time;
  const x = (point: PlotPoint, i: number) => left + (right - left) * (last === first ? (points.length === 1 ? .5 : i / (points.length - 1)) : (point.time - first) / (last - first));
  const y = scale(points.map((p) => p.value), zero, top, bottom);
  const secondY = scale(points.map((p) => p.secondary), false, top, bottom);
  const clean: Coord[] = [], flagged: Coord[] = [], secondary: Coord[] = [];
  points.forEach((p, i) => {
    if (p.value !== null) (p.flagged ? flagged : clean).push({ x: x(p, i), y: y(p.value) });
    if (p.secondary != null) secondary.push({ x: x(p, i), y: secondY(p.secondary) });
  });
  const path = spline(clean);
  const activeX = x(active, index);
  const activeY = active.value !== null ? y(active.value) : secondY(active.secondary ?? 0);
  const xPercent = 100 * activeX / size.width;
  function inspect(event: React.PointerEvent<SVGSVGElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    const position = (event.clientX - box.left) / box.width * size.width;
    let nearest = 0;
    points.forEach((p, i) => { if (Math.abs(x(p, i) - position) < Math.abs(x(points[nearest], nearest) - position)) nearest = i; });
    setSelection(nearest);
  }
  return <div className="plot">
    <div className="relative"><div className="plot-pill" style={{ left: `${xPercent}%`, top: `${100 * (activeY - 9) / size.height}%`, transform: `translate(-${xPercent}%, -100%)` }}>{active.detail}</div>
    <svg ref={svg} viewBox={`0 0 ${size.width} ${size.height}`} preserveAspectRatio="none" role="img" aria-label={label} onPointerMove={inspect} onPointerDown={inspect}>
      <defs>
        <linearGradient id={`${id}-line`}><stop stopColor="#0F766E" /><stop offset="100%" stopColor="#4F46E5" /></linearGradient>
        <linearGradient id={`${id}-area`} x2="0" y2="1" gradientUnits="objectBoundingBox"><stop stopColor="#6366F1" stopOpacity=".23" /><stop offset="1" stopColor="#14B8A6" stopOpacity=".015" /></linearGradient>
      </defs>
      {[top, (top + bottom) / 2, bottom].map((at) => <line key={at} x1={left} x2={right} y1={at} y2={at} stroke="var(--color-hairline)" strokeDasharray="3 6" />)}
      {clean.length > 0 && <>
        <path d={`${path} L ${clean.at(-1)!.x} ${bottom} L ${clean[0].x} ${bottom} Z`} fill={`url(#${id}-area)`} />
        <path data-series="clean" d={path} fill="none" stroke={`url(#${id}-line)`} strokeWidth="3" vectorEffect="non-scaling-stroke" />
        {clean.length === 1 && <circle cx={clean[0].x} cy={clean[0].y} r="4" fill="var(--color-teal)" />}
      </>}
      {secondary.length > 0 && <g fill="var(--color-amber)"><path d={spline(secondary)} fill="none" stroke="currentColor" className="text-amber" strokeDasharray="5 4" strokeWidth="2" vectorEffect="non-scaling-stroke" />
        {secondary.map((p, i) => <circle key={i} cx={p.x} cy={p.y} r="3" />)}</g>}
      {flagged.map((p, i) => <circle data-series="flagged" key={i} cx={p.x} cy={p.y} r="6" fill="#D97706" stroke="white" strokeWidth="2" />)}
      {active.value !== null && <circle cx={activeX} cy={y(active.value)} r="5.2" fill="white" stroke={active.flagged ? "#D97706" : "var(--color-indigo)"} strokeWidth="2.5" vectorEffect="non-scaling-stroke" />}
    </svg></div>
    <input className="sr-only" type="range" aria-label={`Inspect ${label}`} aria-valuetext={`${active.label}, ${active.detail}`}
      min={0} max={points.length - 1} value={index} onChange={(e) => setSelection(Number(e.target.value))} />
    <div className="plot-axis"><span>{points[0].label}</span>{points.length > 2 && <span>{points[Math.floor(points.length / 2)].label}</span>}
      {points.length > 1 && <span>{points.at(-1)!.label}</span>}</div>
  </div>;
}

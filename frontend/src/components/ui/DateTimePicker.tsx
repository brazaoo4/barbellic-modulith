"use client";

import { useId, useState } from "react";
import { Calendar, ChevronDown, ChevronLeft, ChevronRight, Clock } from "lucide-react";

const WEEKDAYS = ["Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"];
const MONTHS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

function pad(n: number) {
  return String(n).padStart(2, "0");
}

function sameDay(a: Date, b: Date) {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

function buildCalendarDays(year: number, month: number) {
  const first = new Date(year, month, 1);
  const startDay = first.getDay();
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const prevMonthDays = new Date(year, month, 0).getDate();
  const cells: { date: Date; outside: boolean }[] = [];

  for (let i = startDay - 1; i >= 0; i--) {
    cells.push({ date: new Date(year, month - 1, prevMonthDays - i), outside: true });
  }
  for (let d = 1; d <= daysInMonth; d++) {
    cells.push({ date: new Date(year, month, d), outside: false });
  }
  const remainder = (7 - (cells.length % 7)) % 7;
  for (let d = 1; d <= remainder; d++) {
    cells.push({ date: new Date(year, month + 1, d), outside: true });
  }
  return cells;
}

export function DateTimePicker({
  label,
  value,
  onChange,
}: {
  label: string;
  value: Date | null;
  onChange: (next: Date | null) => void;
}) {
  const id = useId();
  const [open, setOpen] = useState(false);
  const now = new Date();
  const active = value ?? now;
  const [view, setView] = useState({ year: active.getFullYear(), month: active.getMonth() });

  const cells = buildCalendarDays(view.year, view.month);
  const formatted = `${MONTHS[active.getMonth()].slice(0, 3)} ${active.getDate()}, ${active.getFullYear()} · ${pad(active.getHours())}:${pad(active.getMinutes())}`;

  function pickDay(day: Date) {
    const next = new Date(day.getFullYear(), day.getMonth(), day.getDate(), active.getHours(), active.getMinutes());
    onChange(next);
    setView({ year: day.getFullYear(), month: day.getMonth() });
  }

  function shiftMonth(delta: number) {
    const d = new Date(view.year, view.month + delta, 1);
    setView({ year: d.getFullYear(), month: d.getMonth() });
  }

  function updateTime(hours: number, minutes: number) {
    const clampedH = Math.max(0, Math.min(23, Number.isFinite(hours) ? hours : 0));
    const clampedM = Math.max(0, Math.min(59, Number.isFinite(minutes) ? minutes : 0));
    onChange(new Date(active.getFullYear(), active.getMonth(), active.getDate(), clampedH, clampedM));
  }

  return (
    <div className="field">
      <div className="spread">
        <label htmlFor={id}>
          {label} <span className="small muted">(defaults to now)</span>
        </label>
        {value !== null && (
          <button
            type="button"
            className="text-link small"
            onClick={() => {
              const fresh = new Date();
              onChange(null);
              setView({ year: fresh.getFullYear(), month: fresh.getMonth() });
            }}
          >
            Use now
          </button>
        )}
      </div>

      <button
        id={id}
        type="button"
        className="dt-trigger"
        aria-expanded={open}
        onClick={() => setOpen((prev) => !prev)}
      >
        <span className="row min-w-0">
          <Calendar size={17} className="text-teal shrink-0" aria-hidden />
          <span className="truncate">
            {value === null ? `Now · ${formatted}` : formatted}
          </span>
        </span>
        <ChevronDown
          size={17}
          className={`text-muted shrink-0 transition-transform ${open ? "rotate-180" : ""}`}
          aria-hidden
        />
      </button>

      {open && (
        <div className="dt-popover stack" role="group" aria-label="Select date and time">
          <div className="spread">
            <button
              type="button"
              className="icon-button dt-nav-btn"
              aria-label="Previous month"
              onClick={() => shiftMonth(-1)}
            >
              <ChevronLeft size={16} />
            </button>
            <strong className="small">
              {MONTHS[view.month]} {view.year}
            </strong>
            <button
              type="button"
              className="icon-button dt-nav-btn"
              aria-label="Next month"
              onClick={() => shiftMonth(1)}
            >
              <ChevronRight size={16} />
            </button>
          </div>

          <div className="dt-grid" role="grid" aria-label={`${MONTHS[view.month]} ${view.year}`}>
            {WEEKDAYS.map((day) => (
              <span key={day} className="dt-weekday" aria-hidden>
                {day}
              </span>
            ))}
            {cells.map(({ date, outside }) => {
              const selected = sameDay(date, active);
              const isToday = sameDay(date, now);
              return (
                <button
                  key={date.toISOString()}
                  type="button"
                  aria-label={date.toLocaleDateString("en", { month: "long", day: "numeric", year: "numeric" })}
                  aria-pressed={selected}
                  className={`dt-day ${selected ? "selected" : ""} ${isToday ? "today" : ""} ${outside ? "outside" : ""}`}
                  onClick={() => pickDay(date)}
                >
                  {date.getDate()}
                </button>
              );
            })}
          </div>

          <div className="dt-footer spread">
            <div className="row">
              <Clock size={15} className="text-muted shrink-0" aria-hidden />
              <label className="sr-only" htmlFor={`${id}-hour`}>Hour</label>
              <input
                id={`${id}-hour`}
                type="number"
                inputMode="numeric"
                min={0}
                max={23}
                className="dt-time-input"
                value={pad(active.getHours())}
                onChange={(e) => updateTime(Number(e.target.value), active.getMinutes())}
              />
              <span className="muted font-semibold">:</span>
              <label className="sr-only" htmlFor={`${id}-min`}>Minute</label>
              <input
                id={`${id}-min`}
                type="number"
                inputMode="numeric"
                min={0}
                max={59}
                className="dt-time-input"
                value={pad(active.getMinutes())}
                onChange={(e) => updateTime(active.getHours(), Number(e.target.value))}
              />
            </div>
            <div className="row">
              <button
                type="button"
                className="dt-pill"
                onClick={() => {
                  const fresh = new Date();
                  onChange(null);
                  setView({ year: fresh.getFullYear(), month: fresh.getMonth() });
                }}
              >
                Now
              </button>
              <button type="button" className="dt-pill primary" onClick={() => setOpen(false)}>
                Done
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

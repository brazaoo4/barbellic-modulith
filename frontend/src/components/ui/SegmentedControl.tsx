"use client";

import { useId } from "react";

export function SegmentedControl<T extends string>({ label, value, options, onChange, disabled = false, compact = false }: {
  label: string; value: T; options: readonly { value: T; label: string }[]; onChange: (value: T) => void; disabled?: boolean; compact?: boolean;
}) {
  const id = useId();
  return <div className={`segment${compact ? " compact" : ""}`} role="radiogroup" aria-label={label}>
    {options.map((option) => <label key={option.value}>
      <input className="absolute inset-0 h-full w-full cursor-pointer opacity-0" type="radio" name={id} value={option.value} disabled={disabled}
        checked={value === option.value} onChange={() => onChange(option.value)} />{option.label}
    </label>)}
  </div>;
}

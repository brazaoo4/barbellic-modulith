"use client";

import { useId, useState } from "react";
import { Eye, EyeOff } from "lucide-react";

export function SecretField({ label, name, autoComplete = "off", required = true, placeholder }: {
  label: string; name: string; autoComplete?: string; required?: boolean; placeholder?: string;
}) {
  const [visible, setVisible] = useState(false);
  const id = useId();
  return <div className="field">
    <label htmlFor={id}>{label}</label>
    <div className="relative"><input id={id} name={name} type={visible ? "text" : "password"} autoComplete={autoComplete}
      required={required} placeholder={placeholder} spellCheck={false} autoCapitalize="none" autoCorrect="off" style={{ paddingRight: "3.25rem" }} />
      <button className="absolute top-0 right-1 grid h-full w-11 place-items-center" type="button" aria-label={`Show ${label.toLowerCase()}`}
        aria-pressed={visible} onClick={() => setVisible(!visible)}>{visible ? <EyeOff size={18} /> : <Eye size={18} />}</button>
    </div>
  </div>;
}

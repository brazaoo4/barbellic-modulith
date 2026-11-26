"use client";

import { useRef, useState } from "react";
import { Copy } from "lucide-react";
import { ModalDialog } from "@/components/ui/ModalDialog";
import { useToast } from "@/components/ui/ToastProvider";
import type { PromptPackResponse } from "@/lib/api/types";

export function PromptPackDialog({ pack, onClose }: { pack: PromptPackResponse | null; onClose: () => void }) {
  const text = useRef<HTMLTextAreaElement>(null);
  const [manual, setManual] = useState(false);
  const toast = useToast();
  async function copy() {
    if (!pack) return;
    try { await navigator.clipboard.writeText(pack.markdown); toast("Prompt Pack copied."); onClose(); }
    catch { text.current?.focus(); text.current?.select(); setManual(true); }
  }
  return <ModalDialog title="Your Prompt Pack" open={!!pack} onClose={() => { setManual(false); onClose(); }}>
    {pack && <div className="stack"><p className="muted">Copy this Markdown into your chat AI. About {pack.estimatedTokens.toLocaleString()} tokens.</p>
      <div className="field"><label htmlFor="prompt-preview">Prompt Pack preview</label><textarea ref={text} id="prompt-preview" rows={10} readOnly value={pack.markdown} /></div>
      {manual && <p role="status" className="small muted">Text selected. Use your device’s Copy command.</p>}
      <button className="button primary" onClick={copy}><Copy size={17} />Copy text</button></div>}
  </ModalDialog>;
}

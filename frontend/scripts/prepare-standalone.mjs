import { cp } from "node:fs/promises";

// Next traces the server only. Include the PWA and hashed client assets in the runnable bundle.
await Promise.all([
  cp("public", ".next/standalone/public", { recursive: true }),
  cp(".next/static", ".next/standalone/.next/static", { recursive: true }),
]);

// Copies the app's built-in FAQs next to the panel so the owner can start editing from them.
import { cpSync, mkdirSync, readdirSync } from "node:fs";

const from = new URL("../../app/src/main/assets/", import.meta.url);
const to = new URL("../public/admin/faqs/", import.meta.url);
mkdirSync(to, { recursive: true });
for (const f of readdirSync(from).filter((f) => /^faqs.*\.json$/.test(f))) cpSync(new URL(f, from), new URL(f, to));

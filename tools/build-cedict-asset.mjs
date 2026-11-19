#!/usr/bin/env node
// Builds the offline dictionary asset from CC-CEDICT.
//
//   node tools/build-cedict-asset.mjs [--src ../hsk/data/cedict_ts.u8]
//
// Output: app/src/main/assets/cedict.tsv.gz
//   simp \t pinyin_num \t glosses      (one entry per line, UTF-8, gzipped)
//
// Pinyin is canonicalized at build time so the app never has to think about
// CC-CEDICT's `u:` spelling: 女儿 [nu:3 er2] → nü3 er2.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

const args = process.argv.slice(2);
const srcIndex = args.indexOf("--src");
const candidates = [
  srcIndex >= 0 ? args[srcIndex + 1] : null,
  path.join(root, "data", "cedict_ts.u8"),
  path.join(root, "..", "hsk", "data", "cedict_ts.u8"),
].filter(Boolean);

const src = candidates.find((p) => fs.existsSync(p));
if (!src) {
  console.error(
    `CC-CEDICT not found. Looked in:\n  ${candidates.join("\n  ")}\n` +
      `Download: https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.txt.gz`,
  );
  process.exit(1);
}

const LINE = /^(\S+)\s+(\S+)\s+\[([^\]]+)\]\s+\/(.*)\/$/;

const canon = (pinyin) =>
  pinyin
    .trim()
    .toLowerCase()
    .replace(/u:/g, "ü")
    .replace(/\b0\b/g, "5")
    .replace(/'/g, "")
    .split(/\s+/)
    .filter(Boolean)
    .join(" ");

const lines = fs.readFileSync(src, "utf8").split(/\r?\n/);
const out = [];
let skipped = 0;

for (const raw of lines) {
  const line = raw.trim();
  if (!line || line.startsWith("#")) continue;
  const m = LINE.exec(line);
  if (!m) {
    skipped++;
    continue;
  }
  const [, , simp, pinyin, glosses] = m;
  out.push(`${simp}\t${canon(pinyin)}\t${glosses.replace(/\t/g, " ")}`);
}

const dest = path.join(root, "app", "src", "main", "assets", "cedict.tsv");
fs.mkdirSync(path.dirname(dest), { recursive: true });
// Plain text on purpose: Android's asset merger transparently gunzips `.gz`
// assets (so the app would ask for a file that no longer exists), and the APK
// is a zip anyway — it compresses this back down to ~3.4 MB.
fs.writeFileSync(dest, out.join("\n"));

const bytes = fs.statSync(dest).size;
console.log(`source   ${src}`);
console.log(`entries  ${out.length} (${skipped} unparseable)`);
console.log(`asset    ${path.relative(root, dest)}  ${(bytes / 1048576).toFixed(1)} MB`);
console.log(`sample   ${out.find((l) => l.startsWith("学生\t"))?.replace(/\t/g, " | ")}`);

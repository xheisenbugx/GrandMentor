#!/usr/bin/env node
// Export the web UI strings (web/locales/<lang>/index.js) as flat JSON for the Android app:
//   node tools/android/export-locales.mjs <out-dir>   →  <out-dir>/<lang>.json
// Each file maps "<namespace>.<key>" (nested keys joined with ".") to a string, or to a plural
// object { one, other, ... } exactly as in the web files. The app's i18n mirrors web/js/i18n.js,
// so both apps share one set of translations (docs/I18N.md).
import { mkdirSync, writeFileSync, readdirSync, statSync } from 'node:fs';
import { join, resolve, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const out = process.argv[2];
if (!out) {
  console.error('usage: export-locales.mjs <out-dir>');
  process.exit(2);
}
const PLURAL_KEYS = new Set(['zero', 'one', 'two', 'few', 'many', 'other']);
const isPlural = (v) => v && typeof v === 'object' && Object.keys(v).length > 0 && Object.keys(v).every((k) => PLURAL_KEYS.has(k));

function flatten(obj, prefix, into) {
  for (const [k, v] of Object.entries(obj)) {
    const key = prefix ? `${prefix}.${k}` : k;
    if (typeof v === 'string' || isPlural(v)) into[key] = v;
    else if (v && typeof v === 'object') flatten(v, key, into);
    else throw new Error(`${key}: unsupported value ${typeof v}`);
  }
  return into;
}

mkdirSync(out, { recursive: true });
const localesDir = join(root, 'web/locales');
const langs = readdirSync(localesDir).filter((d) => statSync(join(localesDir, d)).isDirectory()).sort();
for (const lang of langs) {
  const mod = await import(pathToFileURL(join(localesDir, lang, 'index.js')).href);
  const flat = flatten(mod.default, '', {});
  writeFileSync(join(out, `${lang}.json`), JSON.stringify(flat));
  console.log(`i18n ${lang}: ${Object.keys(flat).length} strings`);
}

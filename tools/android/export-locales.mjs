#!/usr/bin/env node
// Export the web UI strings (web/locales/<lang>/index.js) as flat JSON for the Android app:
//   node tools/android/export-locales.mjs <out-dir>   →  <out-dir>/<lang>.json
// Each file maps "<namespace>.<key>" (nested keys joined with ".") to a string, or to a plural
// object { one, other, ... } exactly as in the web files. The app's i18n mirrors web/js/i18n.js,
// so both apps share one set of translations (docs/I18N.md).
//
// Strings that only the Android app needs (e.g. "Clear data on this device") live in
// android/i18n/<lang>.json under the `android.` namespace and are merged in; every language must
// have the same Android keys as English, and they may not shadow a web key.
import { mkdirSync, writeFileSync, readdirSync, statSync, readFileSync, existsSync } from 'node:fs';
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
const androidDir = join(root, 'android/i18n');
const readAndroid = (lang) => {
  const f = join(androidDir, `${lang}.json`);
  return existsSync(f) ? JSON.parse(readFileSync(f, 'utf8')) : {};
};
const androidEn = Object.keys(readAndroid('en')).sort();
for (const lang of langs) {
  const mod = await import(pathToFileURL(join(localesDir, lang, 'index.js')).href);
  const flat = flatten(mod.default, '', {});
  const extra = readAndroid(lang);
  const keys = Object.keys(extra).sort();
  if (JSON.stringify(keys) !== JSON.stringify(androidEn)) {
    throw new Error(`android/i18n/${lang}.json must have exactly the keys of en.json`);
  }
  for (const [k, v] of Object.entries(extra)) {
    if (!k.startsWith('android.')) throw new Error(`android/i18n/${lang}.json: ${k} must start with "android."`);
    if (k in flat) throw new Error(`android/i18n/${lang}.json: ${k} shadows a web string`);
    if (typeof v !== 'string' && !isPlural(v)) throw new Error(`android/i18n/${lang}.json: ${k} is not a string or plural`);
    flat[k] = v;
  }
  writeFileSync(join(out, `${lang}.json`), JSON.stringify(flat));
  console.log(`i18n ${lang}: ${Object.keys(flat).length} strings`);
}

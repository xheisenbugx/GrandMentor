#!/usr/bin/env node
// Export the web icon set (the ICONS object in web/js/ui.js) as Compose ImageVectors:
//   node tools/android/export-icons.mjs <out>   →  <out> = .../ui/icons/GmIcons.kt
// ui.js is read as text (never imported: it touches the DOM). Every SVG element is converted to
// plain path data (circle/ellipse → two arcs, rect → lines + optional corner arcs, line/polyline/
// polygon → M/L(/Z)) and drawn with the same defaults as icon(): fill none, stroke currentColor,
// stroke-width 2, round caps and joins. Output is deterministic and follows the web's order.
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const out = process.argv[2];
if (!out) {
  console.error('usage: export-icons.mjs <out.kt>');
  process.exit(2);
}
const SRC = 'web/js/ui.js';
const src = readFileSync(resolve(root, SRC), 'utf8');

// ---- Wrapper defaults, read from icon() so a change on the web is not silently missed. --------
const iconFn = src.slice(src.indexOf('export function icon('));
const fallbackMatch = /ICONS\[name\]\s*\|\|\s*'([^']*)'/.exec(iconFn);
const svgMatch = /<svg [^`]*?>/.exec(iconFn);
if (!fallbackMatch || !svgMatch) throw new Error(`${SRC}: cannot find icon() wrapper`);
const wrapper = svgMatch[0];
const expectAttr = (re, what) => {
  const m = re.exec(wrapper);
  if (!m) throw new Error(`${SRC}: icon() wrapper changed (${what}): ${wrapper}`);
  return m;
};
expectAttr(/viewBox="0 0 24 24"/, 'viewBox');
expectAttr(/ fill="none"/, 'fill');
expectAttr(/ stroke="currentColor"/, 'stroke');
expectAttr(/stroke-linecap="round"/, 'linecap');
expectAttr(/stroke-linejoin="round"/, 'linejoin');
expectAttr(/stroke-width="\$\{sw\}"/, 'stroke-width');
const swMatch = /const sw = Number\(opts\.strokeWidth\) \|\| (\d+(?:\.\d+)?);/.exec(iconFn);
if (!swMatch) throw new Error(`${SRC}: cannot find default stroke width`);
const DEFAULT_STROKE = Number(swMatch[1]);

// ---- Tokenizer for the ICONS object literal. ---------------------------------------------------
function readString(text, i) {
  const q = text[i];
  let s = '';
  for (i++; i < text.length; i++) {
    const c = text[i];
    if (c === q) return { value: s, end: i + 1 };
    if (q === '`' && c === '$' && text[i + 1] === '{') throw new Error('template literal with ${} is not supported');
    if (c === '\\') {
      const n = text[++i];
      const esc = { n: '\n', t: '\t', r: '\r', '0': '\0' };
      if (n === 'u' || n === 'x') throw new Error('unicode escapes in icon bodies are not supported');
      s += esc[n] ?? n;
    } else {
      if (c === '\n' && q !== '`') throw new Error('unterminated string');
      s += c;
    }
  }
  throw new Error('unterminated string');
}

function tokenize(text) {
  const toks = [];
  let i = 0;
  while (i < text.length) {
    const c = text[i];
    if (/\s/.test(c)) { i++; continue; }
    if (c === '/' && text[i + 1] === '/') { i = text.indexOf('\n', i); if (i < 0) break; continue; }
    if (c === '/' && text[i + 1] === '*') { i = text.indexOf('*/', i) + 2; if (i < 2) throw new Error('unterminated comment'); continue; }
    if (c === "'" || c === '"' || c === '`') {
      const { value, end } = readString(text, i);
      toks.push({ t: 'str', v: value });
      i = end;
      continue;
    }
    const id = /^[A-Za-z_$][\w$]*/.exec(text.slice(i));
    if (id) { toks.push({ t: 'id', v: id[0] }); i += id[0].length; continue; }
    if ('{}():,+'.includes(c)) { toks.push({ t: c }); i++; continue; }
    throw new Error(`unexpected character ${JSON.stringify(c)} in ICONS at offset ${i}`);
  }
  return toks;
}

/** Returns [[name, body], ...] in declaration order. */
function extractIcons(text) {
  const start = /const ICONS = \{/.exec(text);
  if (!start) throw new Error(`${SRC}: cannot find "const ICONS = {"`);
  const toks = tokenize(text.slice(start.index + start[0].length - 1, findObjectEnd(text, start.index + start[0].length - 1)));
  let p = 0;
  const expect = (t) => {
    if (toks[p]?.t !== t) throw new Error(`ICONS: expected "${t}" but got ${JSON.stringify(toks[p])}`);
    return toks[p++];
  };
  // value := term ('+' term)* ; term := str | S '(' value ')' | '(' value ')'
  const value = () => {
    let s = term();
    while (toks[p]?.t === '+') { p++; s += term(); }
    return s;
  };
  const term = () => {
    const tk = toks[p];
    if (tk?.t === 'str') { p++; return tk.v; }
    if (tk?.t === 'id' && tk.v === 'S' && toks[p + 1]?.t === '(') { p += 2; const v = value(); expect(')'); return v; }
    if (tk?.t === '(') { p++; const v = value(); expect(')'); return v; }
    throw new Error(`ICONS: unsupported value token ${JSON.stringify(tk)}`);
  };
  const entries = [];
  const seen = new Set();
  expect('{');
  while (toks[p]?.t !== '}') {
    const k = toks[p++];
    if (k?.t !== 'id' && k?.t !== 'str') throw new Error(`ICONS: bad key ${JSON.stringify(k)}`);
    expect(':');
    const body = value();
    if (seen.has(k.v)) throw new Error(`ICONS: duplicate key ${k.v}`);
    seen.add(k.v);
    entries.push([k.v, body]);
    if (toks[p]?.t === ',') p++;
    else if (toks[p]?.t !== '}') throw new Error(`ICONS: expected "," after ${k.v}`);
  }
  expect('}');
  if (p !== toks.length) throw new Error('ICONS: trailing tokens');
  return entries;
}

/** Index just past the "}" that closes the object starting at text[open] === "{". */
function findObjectEnd(text, open) {
  let depth = 0;
  for (let i = open; i < text.length; i++) {
    const c = text[i];
    if (c === "'" || c === '"' || c === '`') { i = readString(text, i).end - 1; continue; }
    if (c === '/' && text[i + 1] === '/') { i = text.indexOf('\n', i); continue; }
    if (c === '/' && text[i + 1] === '*') { i = text.indexOf('*/', i) + 1; continue; }
    if (c === '{') depth++;
    else if (c === '}' && --depth === 0) return i + 1;
  }
  throw new Error('ICONS: unbalanced braces');
}

// ---- SVG body → [{ d, fill, fillAlpha, stroke, strokeWidth }] ----------------------------------
const fmt = (n) => {
  if (!Number.isFinite(n)) throw new Error(`bad number ${n}`);
  const s = String(Number(n.toFixed(4)));
  return s === '-0' ? '0' : s;
};
const num = (attrs, k, def) => {
  if (attrs[k] === undefined) {
    if (def === undefined) throw new Error(`missing attribute ${k}`);
    return def;
  }
  const v = Number(attrs[k]);
  if (!Number.isFinite(v)) throw new Error(`attribute ${k}="${attrs[k]}" is not a number`);
  return v;
};
const ellipseD = (cx, cy, rx, ry) =>
  `M${fmt(cx - rx)} ${fmt(cy)}A${fmt(rx)} ${fmt(ry)} 0 1 0 ${fmt(cx + rx)} ${fmt(cy)}A${fmt(rx)} ${fmt(ry)} 0 1 0 ${fmt(cx - rx)} ${fmt(cy)}Z`;
const pointsD = (pts, close) => {
  const n = pts.trim().split(/[\s,]+/).map(Number);
  if (n.length < 4 || n.length % 2 || n.some((v) => !Number.isFinite(v))) throw new Error(`bad points "${pts}"`);
  let d = `M${fmt(n[0])} ${fmt(n[1])}`;
  for (let i = 2; i < n.length; i += 2) d += `L${fmt(n[i])} ${fmt(n[i + 1])}`;
  return close ? `${d}Z` : d;
};

const GEOMETRY = {
  path: { attrs: ['d'], d: (a) => { if (!a.d?.trim()) throw new Error('empty d'); return a.d.trim(); } },
  circle: { attrs: ['cx', 'cy', 'r'], d: (a) => { const r = num(a, 'r'); return ellipseD(num(a, 'cx', 0), num(a, 'cy', 0), r, r); } },
  ellipse: { attrs: ['cx', 'cy', 'rx', 'ry'], d: (a) => ellipseD(num(a, 'cx', 0), num(a, 'cy', 0), num(a, 'rx'), num(a, 'ry')) },
  line: { attrs: ['x1', 'y1', 'x2', 'y2'], d: (a) => `M${fmt(num(a, 'x1', 0))} ${fmt(num(a, 'y1', 0))}L${fmt(num(a, 'x2', 0))} ${fmt(num(a, 'y2', 0))}` },
  polyline: { attrs: ['points'], d: (a) => pointsD(a.points, false) },
  polygon: { attrs: ['points'], d: (a) => pointsD(a.points, true) },
  rect: {
    attrs: ['x', 'y', 'width', 'height', 'rx', 'ry'],
    d: (a) => {
      const x = num(a, 'x', 0), y = num(a, 'y', 0), w = num(a, 'width'), h = num(a, 'height');
      // SVG: a missing rx/ry takes the other's value; both are clamped to half the side.
      let rx = a.rx !== undefined ? num(a, 'rx') : a.ry !== undefined ? num(a, 'ry') : 0;
      let ry = a.ry !== undefined ? num(a, 'ry') : rx;
      rx = Math.min(Math.max(rx, 0), w / 2);
      ry = Math.min(Math.max(ry, 0), h / 2);
      if (rx === 0 || ry === 0) return `M${fmt(x)} ${fmt(y)}H${fmt(x + w)}V${fmt(y + h)}H${fmt(x)}Z`;
      const arc = (ex, ey) => `A${fmt(rx)} ${fmt(ry)} 0 0 1 ${fmt(ex)} ${fmt(ey)}`;
      return `M${fmt(x + rx)} ${fmt(y)}H${fmt(x + w - rx)}${arc(x + w, y + ry)}V${fmt(y + h - ry)}${arc(x + w - rx, y + h)}` +
        `H${fmt(x + rx)}${arc(x, y + h - ry)}V${fmt(y + ry)}${arc(x + rx, y)}Z`;
    },
  },
};
const STYLE_ATTRS = new Set(['fill', 'fill-opacity', 'stroke', 'stroke-width']);

function convertBody(name, body) {
  const els = [];
  const re = /<([a-z]+)((?:\s+[a-z-]+="[^"]*")*)\s*\/>/gy;
  let m;
  let last = 0;
  while ((m = re.exec(body))) {
    last = re.lastIndex;
    const [, tag, attrText] = m;
    const geom = GEOMETRY[tag];
    if (!geom) throw new Error(`${name}: unsupported element <${tag}>`);
    const attrs = {};
    for (const [, k, v] of attrText.matchAll(/([a-z-]+)="([^"]*)"/g)) {
      if (k in attrs) throw new Error(`${name}: duplicate attribute ${k}`);
      if (!geom.attrs.includes(k) && !STYLE_ATTRS.has(k)) throw new Error(`${name}: unsupported attribute ${k} on <${tag}>`);
      attrs[k] = v;
    }
    const color = (k, def) => {
      const v = attrs[k] ?? def;
      if (v !== 'none' && v !== 'currentColor') throw new Error(`${name}: unsupported ${k}="${v}" (only none/currentColor)`);
      return v === 'currentColor';
    };
    const fill = color('fill', 'none');
    const stroke = color('stroke', 'currentColor');
    const fillAlpha = num(attrs, 'fill-opacity', 1);
    const strokeWidth = num(attrs, 'stroke-width', DEFAULT_STROKE);
    if (!fill && !stroke) throw new Error(`${name}: element draws nothing`);
    els.push({ d: geom.d(attrs), fill, fillAlpha: fill ? fillAlpha : 1, stroke, strokeWidth: stroke ? strokeWidth : DEFAULT_STROKE });
  }
  if (last !== body.length || !els.length) throw new Error(`${name}: cannot parse body near ${JSON.stringify(body.slice(last, last + 40))}`);
  return els;
}

// ---- Kotlin output -------------------------------------------------------------------------------
const KOTLIN_KEYWORDS = new Set(['as', 'break', 'class', 'continue', 'do', 'else', 'false', 'for', 'fun', 'if', 'in', 'interface', 'is', 'null', 'object', 'package', 'return', 'super', 'this', 'throw', 'true', 'try', 'typealias', 'typeof', 'val', 'var', 'when', 'while']);
const RESERVED = new Set(['fallback', 'names', 'byName', 'icon', 'all']);
const camel = (key) => {
  const id = key.replace(/[^A-Za-z0-9]+(.)?/g, (_, c) => (c ? c.toUpperCase() : '')).replace(/^[A-Z]/, (c) => c.toLowerCase());
  if (!/^[a-z][A-Za-z0-9]*$/.test(id)) throw new Error(`cannot make a Kotlin name from "${key}"`);
  if (RESERVED.has(id)) throw new Error(`icon "${key}" clashes with a GmIcons member`);
  return KOTLIN_KEYWORDS.has(id) ? `\`${id}\`` : id;
};
const ktString = (s) => `"${s.replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\$/g, '\\$')}"`;
const ktFloat = (n) => `${fmt(n)}f`;

function pathCall({ d, fill, fillAlpha, stroke, strokeWidth }) {
  const args = [ktString(d)];
  if (fill) args.push('fill = true');
  if (fillAlpha !== 1) args.push(`fillAlpha = ${ktFloat(fillAlpha)}`);
  if (!stroke) args.push('stroke = false');
  if (strokeWidth !== DEFAULT_STROKE) args.push(`strokeWidth = ${ktFloat(strokeWidth)}`);
  return `p(${args.join(', ')})`;
}

const icons = extractIcons(src).map(([key, body]) => ({ key, id: camel(key), paths: convertBody(key, body) }));
const ids = new Set();
for (const ic of icons) {
  if (ids.has(ic.id)) throw new Error(`two icons map to the Kotlin name ${ic.id}`);
  ids.add(ic.id);
}
const fallback = convertBody('<fallback>', fallbackMatch[1]);

const defLine = (id, label, paths) => {
  const calls = paths.map(pathCall);
  const oneLine = `    val ${id}: ImageVector by lazy { build(${ktString(label)}) { ${calls.join('; ')} } }`;
  if (oneLine.length <= 140 && calls.length === 1) return oneLine;
  return [`    val ${id}: ImageVector by lazy {`, `        build(${ktString(label)}) {`, ...calls.map((c) => `            ${c}`), '        }', '    }'].join('\n');
};

const kt = `// GENERATED FILE, DO NOT EDIT BY HAND.
// Generated by \`node tools/android/export-icons.mjs <out>\` from ${SRC} (the ICONS object and icon()).
// Change the icons on the web and re-run the script instead.
package io.github.xheisenbugx.grandmentor.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The web icon set (${icons.length} icons, 24x24 strokes) as ImageVectors. Paths are opaque black, so
 * \`Icon(GmIcons.home, contentDescription, tint = ...)\` recolours them like currentColor on the web.
 */
object GmIcons {
${icons.map((ic) => defLine(ic.id, ic.key, ic.paths)).join('\n')}

    /** What the web draws for an unknown name. */
${defLine('fallback', 'fallback', fallback)}

    private val registry: Map<String, () -> ImageVector> = linkedMapOf(
${icons.map((ic) => `        ${ktString(ic.key)} to { ${ic.id} },`).join('\n')}
    )

    /** Web icon names, in the web's declaration order (ICON_NAMES). */
    val names: List<String> = registry.keys.toList()

    /** The icon with this web name (e.g. "x-circle"), or null if the web has no such icon. */
    fun byName(name: String): ImageVector? = registry[name]?.invoke()

    /** Like the web's icon(name): unknown names give [fallback]. */
    fun icon(name: String): ImageVector = byName(name) ?: fallback
}

private val Black = SolidColor(Color.Black)

private inline fun build(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = "GmIcons.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

private fun ImageVector.Builder.p(
    d: String,
    fill: Boolean = false,
    fillAlpha: Float = 1f,
    stroke: Boolean = true,
    strokeWidth: Float = ${ktFloat(DEFAULT_STROKE)},
) {
    addPath(
        pathData = PathParser().parsePathString(d).toNodes(),
        fill = if (fill) Black else null,
        fillAlpha = fillAlpha,
        stroke = if (stroke) Black else null,
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}
`;

mkdirSync(dirname(resolve(out)), { recursive: true });
writeFileSync(out, kt);
console.log(`icons: ${icons.length} -> ${out}`);

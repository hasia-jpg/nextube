// Checks that the Content-Security-Policy in vercel.json allows the page's one inline script (by hash) and
// nothing else inline. Run after `pnpm build`. If this fails, index.html's inline script changed: copy the
// hash printed below into the script-src of the policy in vercel.json.
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';

// Browsers turn CRLF into LF before they hash a script, so a Windows checkout has to be read the same way.
const html = readFileSync('dist/index.html', 'utf8').replace(/\r\n/g, '\n');
const vercel = JSON.parse(readFileSync('vercel.json', 'utf8'));
const csp = vercel.headers.flatMap((h) => h.headers).find((h) => h.key === 'Content-Security-Policy')?.value;
if (!csp) throw new Error('vercel.json has no Content-Security-Policy header');

const scriptSrc = csp.split(';').map((d) => d.trim()).find((d) => d.startsWith('script-src ')) ?? '';
if (/'unsafe-inline'|'unsafe-eval'/.test(scriptSrc)) throw new Error('script-src must not allow unsafe-inline or unsafe-eval');

const inline = [...html.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
let bad = 0;
for (const code of inline) {
  const hash = `'sha256-${createHash('sha256').update(code).digest('base64')}'`;
  if (!scriptSrc.includes(hash)) {
    console.error(`The inline script in dist/index.html is not allowed by the policy. Add ${hash} to script-src in vercel.json.`);
    bad++;
  }
}
// Fonts are bundled, and the policy does not allow a font host: a leftover link would be blocked, so fail early.
import { readdirSync } from 'node:fs';
const built = [['dist/index.html', html]];
for (const f of readdirSync('dist/assets')) if (f.endsWith('.css') || f.endsWith('.js')) built.push([`dist/assets/${f}`, readFileSync(`dist/assets/${f}`, 'utf8')]);
for (const [name, text] of built) {
  if (/images\.unsplash\.com/.test(text)) {
    console.error(`${name} still loads an image from Unsplash; the policy does not allow it.`);
    bad++;
  }
  if (/fonts\.(googleapis|gstatic)\.com/.test(text)) {
    console.error(`${name} still loads fonts from Google; bundle them with @fontsource instead.`);
    bad++;
  }
}
if (bad) process.exit(1);
console.log(`CSP OK (${inline.length} inline script${inline.length === 1 ? '' : 's'} covered by hash)`);

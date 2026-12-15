import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const file = path => fileURLToPath(new URL('../' + path, import.meta.url))
const [date, ...sections] = readFileSync(file('app/src/main/assets/privacy.txt'), 'utf8')
  .trim().replaceAll('\r\n', '\n').split('\n\n')
const escape = text => text.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')
const mail = 'mail@vladische.ru'
const mailLink = `<a href="mailto:${mail}">${mail}</a>`
const parts = sections.map((entry,i) => {
  const [title,...lines] = entry.split('\n')
  if (!title || !lines.length) throw Error('Empty section ' + (i+1))
  const id = 'part-' + (i+1)
  const paragraphs = lines.map(text => '<p>' + escape(text).replaceAll(mail, mailLink) + '</p>').join('\n')
  return `<section aria-labelledby="${id}"><h2 id="${id}"><span aria-hidden="true">${String(i+1).padStart(2,'0')}</span>${escape(title)}</h2>\n${paragraphs}</section>`
})
const html = `<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="theme-color" content="#1646ac">
<meta name="referrer" content="no-referrer">
<meta name="description" content="Как приложение «Городские истории» хранит избранное, что получает редакция и как удалить письмо.">
<title>Политика конфиденциальности · Городские истории</title>
<style>
*{box-sizing:border-box}
:root{--ink:#0c1c32;--paper:#f6f4ed;--blue:#1646ac;--orange:#ff632b;--muted:#495b72;--line:#c7cdd3}
body{margin:0;color:var(--ink);background:var(--paper);font:1.13rem/1.6 system-ui, sans-serif}
main,header div,footer{margin:auto;max-width:49rem;padding-inline:clamp(1rem,5vw,2.1rem)}
header{background:#1646ac;color:#f6f4ed}
header div{display:flex;align-items:center;gap:.8rem;min-height:5rem;font-size:1.15rem;font-weight:680;letter-spacing:-.02em}
svg{width:3.1rem;height:3.1rem;flex:none}
header small{margin-left:auto;border:1px solid currentColor;border-radius:3px;padding:.18em .55em;font-weight:500;letter-spacing:.03em}
h1,h2{line-height:1.12;text-wrap:balance;letter-spacing:-.04em}
h1{font-size:clamp(1.45rem,6.65vw,3.55rem);margin:clamp(2rem,7vw,4rem) 0 1.1rem;overflow-wrap:anywhere}
main>p{margin:0 0 2.2rem;color:var(--muted);font-size:.98rem}
h2{font-size:clamp(1.3rem,4vw,1.65rem);display:flex;gap:.9rem;align-items:baseline;line-height:1.25;margin:0 0 1.2rem}
h2 span{background:var(--blue);color:var(--paper);font:600 .94rem/1.85rem system-ui;min-width:2.24rem;text-align:center;letter-spacing:0;border-radius:.2rem}
section{padding:1.9rem 0;border-top:1px solid var(--line)}
section p{margin:.85em 0 0}
a{color:var(--blue);text-decoration-thickness:1px;text-underline-offset:.2em;overflow-wrap:anywhere}
a:focus-visible{outline:3px solid var(--orange);outline-offset:3px}
footer{padding-block:1.25rem 3rem;border-top:4px solid var(--orange);display:flex;justify-content:space-between;gap:1em;flex-wrap:wrap;font-size:1rem}
@media(max-width:500px){body{font-size:1.02rem}header div{font-size:1rem;gap:.5rem}header small{font-size:.77rem}h2{gap:.65rem}}
@media(prefers-color-scheme:dark){:root{--ink:#f6f4ed;--paper:#0c1c32;--muted:#becfe5;--blue:#a9c5ff;--line:#455368}}
@media print{body{background:white;color:black;font:11pt/1.42 sans-serif}h2{break-after:avoid}header div,header small{color:black}footer a:last-child{display:none}section{padding:1em 0}}
</style>
</head>
<body id="top">
<header><div>
<svg viewBox="0 0 96 96" fill="#f6f4ed" aria-hidden="true"><path fill-rule="evenodd" d="M14 18H82V74H56L48 84L40 74H14Z M18 22V70H42L48 78L54 70H78V22Z"/><path d="M25 62V30H48V37H33V62Z"/><path fill="#ff632b" d="M46 62V40H53V51L64 30H71V62H64V43L54 62Z"/></svg>
Городские истории <small>СПб</small></div></header>
<main>
<h1>Политика конфиденциальности</h1>
<p>Редакция от ${escape(date)}</p>
${parts.join('\n')}
</main>
<footer>${mailLink}<a href="#top">Наверх ↑</a></footer>
</body>
</html>
`
const target = file('docs/index.html')
if (process.argv.includes('--check')) {
  if (readFileSync(target, 'utf8').replaceAll('\r\n','\n') !== html) throw Error('Regenerate docs/index.html')
} else {
  mkdirSync(file('docs'), {recursive:true})
  writeFileSync(target,html)
}

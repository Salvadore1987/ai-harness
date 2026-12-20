import subprocess, html, re
import os
SRC = os.path.dirname(os.path.abspath(__file__))
# Working folder of build.sh: fixtures, terminal recordings (cli/), screenshots, build/.
D = os.path.realpath(os.environ['HARNESS_DOCS_WORK'])
PATHS = [(f'{D}/cli-fx/calc', '~/projects/calc'), (f'{D}/cli-fx/home', '~/.harness'),
         (f'{D}/cli-fx/handbook', '~/Documents/handbook'),
         (os.path.expanduser('~'), '~')]
# The demo model's random port reads as the usual address of LM Studio.
if os.path.exists(f'{D}/port.txt'):
    PATHS.append((open(f'{D}/port.txt').read().strip(), 'http://localhost:1234'))

def term(scene, title='zsh — harness', drop_banner=False, cmd=None):
    out = subprocess.run(['python3', f'{SRC}/ansi2html.py', f'{D}/cli/{scene}.bin'], capture_output=True, text=True).stdout
    for a, b in PATHS:
        out = out.replace(a, b)
    lines = out.split('\n')
    if drop_banner and lines and 'harness ·' in re.sub('<[^>]+>', '', lines[0]):
        lines = lines[1:]
    if cmd:
        lines.insert(0, f'<span style="color:#a6d189">$</span> {html.escape(cmd)}')
    body = '\n'.join(lines)
    return f'''<figure class="term"><div class="bar"><i></i><i></i><i></i><span>{html.escape(title)}</span></div><pre>{body}</pre></figure>'''

def shot(name, caption, width=None):
    style = f' style="width:{width};margin:0 auto"' if width else ''
    return f'<figure class="shot"><img src="img/{name}.jpg"{style}><figcaption>{caption}</figcaption></figure>'

CSS = '''
@page { size: A4; margin: 18mm 16mm 20mm 16mm; }
* { box-sizing: border-box; }
body { font-family: -apple-system, "SF Pro Text", "Helvetica Neue", Arial, sans-serif; color: #1d1d1f; font-size: 10.5pt; line-height: 1.55; margin: 0; }
h1, h2, h3 { line-height: 1.25; color: #111; }
h2 { font-size: 17pt; margin: 0 0 10pt; padding-bottom: 5pt; border-bottom: 2px solid #e5a65a; break-before: page; break-after: avoid; }
h2.first { break-before: auto; }
h3 { font-size: 12.5pt; margin: 16pt 0 6pt; break-after: avoid; }
p { margin: 0 0 8pt; }
ul, ol { margin: 0 0 8pt; padding-left: 18pt; }
li { margin-bottom: 2pt; }
code { font-family: "SF Mono", Menlo, monospace; font-size: 9pt; background: #f3f1ee; border-radius: 3px; padding: 0 3px; }
pre.code { font-family: "SF Mono", Menlo, monospace; font-size: 8.6pt; background: #f6f5f3; border: 1px solid #e6e2dc; border-radius: 6px; padding: 9pt 11pt; white-space: pre-wrap; break-inside: avoid; margin: 0 0 10pt; }
table { width: 100%; border-collapse: collapse; margin: 4pt 0 12pt; font-size: 9.5pt; break-inside: avoid; }
th { text-align: left; background: #f3f1ee; font-weight: 600; }
th, td { border: 1px solid #e3dfd8; padding: 4pt 7pt; vertical-align: top; }
tr { break-inside: avoid; }
figure { margin: 6pt 0 14pt; break-inside: avoid; }
figure.shot img { width: 100%; border-radius: 6px; border: 1px solid #d0ccc5; display: block; }
figcaption { font-size: 8.8pt; color: #6b6660; margin-top: 4pt; text-align: center; }
figure.term { background: #1b1b1b; border-radius: 8px; overflow: hidden; border: 1px solid #333; }
figure.term .bar { background: #2b2b2b; padding: 5pt 9pt; display: flex; align-items: center; gap: 5pt; }
figure.term .bar i { width: 8pt; height: 8pt; border-radius: 50%; background: #ff5f57; display: inline-block; }
figure.term .bar i:nth-child(2) { background: #febc2e; } figure.term .bar i:nth-child(3) { background: #28c840; }
figure.term .bar span { color: #9a9a9a; font-size: 8pt; margin-left: 6pt; font-family: "SF Mono", Menlo, monospace; }
figure.term pre { margin: 0; padding: 9pt 11pt; color: #d4d4d4; font-family: "SF Mono", Menlo, monospace; font-size: 8.2pt; line-height: 1.45; white-space: pre-wrap; word-break: break-word; }
.note { background: #fbf4ea; border-left: 3px solid #e5a65a; padding: 7pt 10pt; margin: 6pt 0 12pt; border-radius: 0 6px 6px 0; break-inside: avoid; }
.warn { background: #fdf0ee; border-left: 3px solid #d9674f; padding: 7pt 10pt; margin: 6pt 0 12pt; border-radius: 0 6px 6px 0; break-inside: avoid; }
.cover { height: 245mm; display: flex; flex-direction: column; justify-content: center; }
.cover .mark { font-size: 40pt; color: #e5a65a; font-weight: 700; letter-spacing: -1px; }
.cover h1 { font-size: 30pt; margin: 6pt 0 10pt; }
.cover .sub { font-size: 13pt; color: #5d5852; max-width: 140mm; }
.cover .meta { margin-top: 30pt; font-size: 9.5pt; color: #8a847c; }
.toc { columns: 1; font-size: 10.5pt; }
.toc li { margin-bottom: 4pt; }
.flow { display: flex; gap: 6pt; align-items: stretch; margin: 8pt 0 14pt; break-inside: avoid; }
.flow div { flex: 1; border: 1px solid #e3dfd8; border-radius: 6px; padding: 6pt 8pt; font-size: 8.8pt; background: #faf9f7; }
.flow div b { display: block; font-size: 9.5pt; margin-bottom: 2pt; }
.flow .arrow { flex: 0 0 auto; border: none; background: none; align-self: center; color: #e5a65a; font-size: 14pt; padding: 0; }
.stack { margin: 8pt 0 14pt; break-inside: avoid; }
.stack div { border: 1px solid #e3dfd8; border-radius: 5px; padding: 5pt 9pt; margin-bottom: 4pt; font-size: 9.2pt; display: flex; justify-content: space-between; }
.stack div span { color: #8a847c; }
'''

def page(title, body):
    return f'<!DOCTYPE html><html lang="ru"><head><meta charset="utf-8"><title>{html.escape(title)}</title><style>{CSS}</style></head><body>{body}</body></html>'

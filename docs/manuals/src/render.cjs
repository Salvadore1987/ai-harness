// Prints build/*.html of the working folder to PDF with headless Chromium.
// Usage: node render.cjs <work-dir> <out-dir>
const { existsSync, readdirSync } = require('node:fs');
const { homedir } = require('node:os');
const { join, resolve } = require('node:path');
const { chromium } = require(resolve(__dirname, '../../../harness-desktop/node_modules/@playwright/test'));

const [work, out] = process.argv.slice(2);
const DOCS = [
  ['harness-desktop', 'Harness Desktop — руководство'],
  ['harness-cli', 'Harness CLI — INIT.md, память, база знаний, skills и MCP'],
];

/** Chromium of this Playwright version, or else any headless shell already downloaded. */
async function launch() {
  try {
    return await chromium.launch();
  } catch (error) {
    const cache = join(homedir(), 'Library/Caches/ms-playwright');
    const shells = existsSync(cache)
      ? readdirSync(cache).filter((name) => name.startsWith('chromium_headless_shell-')).sort().reverse()
      : [];
    for (const shell of shells) {
      for (const dir of readdirSync(join(cache, shell))) {
        const executablePath = join(cache, shell, dir, 'chrome-headless-shell');
        if (existsSync(executablePath)) {
          return chromium.launch({ executablePath });
        }
      }
    }
    throw error;
  }
}

(async () => {
  const browser = await launch();
  for (const [file, title] of DOCS) {
    const page = await browser.newPage();
    await page.goto(`file://${join(work, 'build', `${file}.html`)}`, { waitUntil: 'networkidle' });
    const style = 'font-size:7.5pt;color:#9a948c;width:100%;padding:0 16mm;font-family:-apple-system,sans-serif';
    await page.pdf({
      path: join(out, `${file}.pdf`),
      format: 'A4',
      printBackground: true,
      preferCSSPageSize: true,
      displayHeaderFooter: true,
      headerTemplate: `<div style="${style}">${title}</div>`,
      footerTemplate: `<div style="${style};text-align:right"><span class="pageNumber"></span> / <span class="totalPages"></span></div>`,
    });
    console.log(`  ${join(out, `${file}.pdf`)}`);
  }
  await browser.close();
})();

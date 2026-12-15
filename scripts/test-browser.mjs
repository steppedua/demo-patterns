// Optional layout QA: install playwright-core outside the app and set PLAYWRIGHT_MODULE.
const {chromium} = await import(process.env.PLAYWRIGHT_MODULE || 'playwright-core');
import {fileURLToPath} from 'node:url';
import assert from 'node:assert/strict';
import {mkdir, writeFile} from 'node:fs/promises';

const root = new URL('../', import.meta.url);
const output = fileURLToPath(new URL('build/verification/', root));
await mkdir(output, {recursive: true});
const browser = await chromium.launch({
  executablePath: process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  headless: true,
});
const results = [];
try {
  for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
    const page = await browser.newPage({viewport});
    const errors = [];
    page.on('pageerror', error => errors.push(String(error)));
    await page.goto(new URL('docs/index.html', root).href);
    assert.equal(await page.locator('main > section').count(), 10);
    assert.equal(await page.locator('script').count(), 0);
    assert.equal(await page.locator('a, button, input, select').count(), 0);
    assert.equal(await page.locator('h1').innerText(), 'Когда паттерн окупает свою сложность');
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    assert.deepEqual(errors, []);
    await page.screenshot({path: `${output}/talk-${viewport.width}.png`, fullPage: true});
    results.push(`PASS ${viewport.width}x${viewport.height}: static content, no clickable controls, overflow or JS errors`);
    await page.close();
  }
} finally {
  await browser.close();
}
await writeFile(output + '/browser.log', results.join('\n') + '\n');
console.log(results.join('\n'));

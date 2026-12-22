/**
 * Headless UI Smoke — open /test/runner.html, click RUN TESTING, wait SERVICE COMPLETED.
 * Template: eos-minimal/templates/docs/demo-ready/
 */
import puppeteer from 'puppeteer';

const argUrl = process.argv.find((a) => a.startsWith('--baseUrl='))?.split('=')[1];
const baseUrl = (argUrl || process.env.SMOKE_BASE_URL || 'http://localhost:8109').replace(/\/$/, '');
const timeoutMs = Number(process.env.SMOKE_TIMEOUT_MS || '120000');
const runnerPath = '/test/runner.html';

const headed = process.argv.includes('--headed') || process.env.SMOKE_HEADED === '1' || process.env.SMOKE_HEADED === 'true';

const browser = await puppeteer.launch({
    headless: !headed,
    args: ['--no-sandbox', '--disable-setuid-sandbox'],
    slowMo: headed ? 80 : 0
});

try {
    const page = await browser.newPage();
    page.on('console', (msg) => {
        if (msg.type() === 'error') console.error('BROWSER:', msg.text());
    });

    const runnerUrl = `${baseUrl}${runnerPath}`;
    console.log('Navigating to', runnerUrl);
    const resp = await page.goto(runnerUrl, { waitUntil: 'networkidle0', timeout: 30000 });
    if (!resp || resp.status() !== 200) {
        throw new Error('runner HTTP ' + (resp?.status() ?? 'no response'));
    }

    await (await page.waitForSelector('[data-testid="run-l1-smoke"]', { timeout: 10000 })).click();

    await page.waitForFunction(
        () => document.querySelector('[data-testid="smoke-status"]')?.dataset.value === 'completed',
        { timeout: timeoutMs }
    );

    const label = await page.$eval('.btn-run', (el) => el.textContent.trim());
    if (!label.includes('SERVICE COMPLETED')) {
        throw new Error('expected SERVICE COMPLETED, got: ' + label);
    }

    const failures = await page.$$eval('.fail', (nodes) => nodes.length);
    if (failures > 0) throw new Error('fail count ' + failures);

    const rows = await page.$$eval('.case', (nodes) => nodes.map((n) =>
        n.dataset.caseId + '=' + n.querySelector('.status').textContent.trim() + ' | ' + n.querySelector('.result').textContent.trim()));
    console.log('ALL_UI_SMOKE_OK');
    rows.forEach((r) => console.log('  ' + r));
} catch (err) {
    console.error('UI_SMOKE_FAILED:', err.message || err);
    process.exitCode = 1;
} finally {
    await browser.close();
}

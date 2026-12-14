import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE ? pathToFileURL(process.env.PLAYWRIGHT_MODULE).href : 'playwright');
const url = process.env.APP_URL || 'http://127.0.0.1:5173';
const label = process.env.LOAD_LABEL || 'lan';
const browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH || undefined });
const samples = [];
try {
  for (let i = 0; i < 3; i++) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const page = await context.newPage();
    const client = await context.newCDPSession(page);
    await client.send('Network.enable');
    await client.send('Network.setCacheDisabled', { cacheDisabled: true });
    await client.send('Network.emulateNetworkConditions', {
      offline: false, latency: 75, downloadThroughput: 200000, uploadThroughput: 75000,
    });
    await client.send('Emulation.setCPUThrottlingRate', { rate: 4 });
    let bytes = 0, requests = 0;
    const external = new Set();
    client.on('Network.loadingFinished', event => { bytes += event.encodedDataLength; });
    page.on('request', request => {
      requests++;
      if (new URL(request.url()).origin !== new URL(url).origin) external.add(new URL(request.url()).hostname);
    });
    const start = Date.now();
    await page.goto(url, { waitUntil: 'domcontentloaded' });
    await page.getByRole('heading', { name: 'Bienvenue parmi nous.' }).waitFor();
    const readyMs = Date.now() - start;
    await page.evaluate(() => document.fonts.ready);
    await page.waitForLoadState('networkidle');
    const firstPaint = await page.evaluate(() => Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0));
    if (label === 'lan') assert.equal(external.size, 0, 'Optimized page must load without external services');
    samples.push({ readyMs, firstContentfulPaintMs: firstPaint, bytes, requests, external: [...external] });
    await context.close();
  }
  const result = { label, url, conditions: 'Cold cache, 1.6 Mbps, 75 ms latency, 4x CPU slowdown', samples,
    medianReadyMs: [...samples].sort((a, b) => a.readyMs - b.readyMs)[1].readyMs,
    averageBytes: Math.round(samples.reduce((total, item) => total + item.bytes, 0) / samples.length) };
  await mkdir(new URL('../.verification/', import.meta.url), { recursive: true });
  await writeFile(new URL('../.verification/load-' + label + '.json', import.meta.url), JSON.stringify(result, null, 2));
  console.log(JSON.stringify(result, null, 2));
} finally { await browser.close(); }

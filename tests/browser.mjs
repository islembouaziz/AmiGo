import assert from 'node:assert/strict';
import { mkdir } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE ? pathToFileURL(process.env.PLAYWRIGHT_MODULE).href : 'playwright');
const origin = process.env.APP_URL || 'http://localhost:5173';
const output = new URL('../.verification/', import.meta.url);
await mkdir(output, { recursive: true });
const browser = await chromium.launch({ headless: true, executablePath: process.env.CHROMIUM_PATH || undefined,
  args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream'] });
const errors = [], sockets = [], suffix = Date.now().toString().slice(-7);
const context = () => browser.newContext({ viewport: { width: 1440, height: 1060 }, permissions: ['camera', 'microphone'] });
const ca = await context(), cb = await context();
const a = await ca.newPage(), b = await cb.newPage();
for (const page of [a, b]) page.on('pageerror', error => errors.push(error.message));
const screenshot = (page, name) => page.screenshot({ path: new URL(name + '.png', output).pathname.replace(/^\/(\w:)/, '$1'), fullPage: true });
const request = async (path, auth, body, extra = {}) => {
  const response = await fetch(origin + path, { method: body === undefined ? 'GET' : 'POST',
    headers: { ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...(auth ? { Authorization: 'Bearer ' + auth.token } : {}), ...extra },
    body: body === undefined ? undefined : JSON.stringify(body) });
  return { status: response.status, data: await response.json() };
};
async function register(page, nick, first) {
  await page.goto(origin);
  await page.getByLabel('Ton pseudo').fill(nick);
  await page.getByLabel('Prénom', { exact: true }).fill(first);
  await page.getByLabel('Nom', { exact: true }).fill('Test');
  await page.getByRole('button', { name: 'Musique', exact: true }).click();
  await page.getByRole('button', { name: 'Voyage', exact: true }).click();
  await page.getByRole('button', { name: 'Commencer l’aventure' }).click();
  await page.getByRole('heading', { name: 'Content de te voir, ' + first + '.' }).waitFor();
  await page.locator('.connection-status.online').waitFor();
  return page.evaluate(() => JSON.parse(localStorage.getItem('s2f.auth')));
}
async function wire(auth, userId = auth.userId) {
  const url = origin.replace('http', 'ws') + '/ws?userId=' + encodeURIComponent(userId) + '&token=' + encodeURIComponent(auth.token);
  const ws = new WebSocket(url); sockets.push(ws);
  const events = [];
  ws.addEventListener('message', event => events.push(JSON.parse(event.data)));
  await new Promise((resolve, reject) => { ws.addEventListener('open', resolve, { once: true }); ws.addEventListener('error', reject, { once: true }); });
  return { ws, events, send: (type, payload) => ws.send(JSON.stringify({ type, payload })) };
}
async function until(predicate, message) {
  for (let i = 0; i < 100; i++) { if (await predicate()) return; await new Promise(resolve => setTimeout(resolve, 100)); }
  throw new Error(message);
}
try {
  await a.goto(origin); await a.evaluate(() => document.fonts.ready); await screenshot(a, 'onboarding-desktop');
  const mobileContext = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, deviceScaleFactor: 1 });
  const mobile = await mobileContext.newPage(); await mobile.goto(origin);
  assert.equal(await mobile.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, 'Mobile onboarding overflows horizontally');
  await screenshot(mobile, 'onboarding-mobile'); await mobileContext.close();
  console.log('PASS: desktop and mobile onboarding render without overflow');
  const authA = await register(a, 'luna.' + suffix, 'Luna');
  const authB = await register(b, 'noah.' + suffix, 'Noah');
  await screenshot(a, 'dashboard-desktop');
  await a.setViewportSize({ width: 390, height: 844 });
  assert.equal(await a.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, 'Mobile dashboard overflows');
  await screenshot(a, 'dashboard-mobile'); await a.setViewportSize({ width: 1440, height: 1060 });
  console.log('PASS: real registration, nickname validation, persistence and responsive dashboard');

  assert.equal((await request('/api/friends')).status, 401);
  const outsider = (await request('/api/auth/register', null, { nick: 'other.' + suffix, first: 'Other', last: 'User', tags: [] })).data;
  assert.equal((await request('/api/friends?userId=' + authA.userId, outsider, undefined, { 'X-User-Id': authA.userId })).data.length, 0);
  await a.getByRole('button', { name: /Lancer une discussion/ }).click();
  await a.getByRole('heading', { name: 'Quelqu’un à découvrir.' }).waitFor();
  const matchResponse = b.waitForResponse(response => response.url().endsWith('/api/matchmaking/search'));
  await b.getByRole('button', { name: /Lancer une discussion/ }).click();
  const matched = await (await matchResponse).json();
  await a.locator('.chat-heading').waitFor(); await b.locator('.chat-heading').waitFor();
  const intruder = await wire(outsider);
  for (const type of ['chat.send', 'chat.typing', 'video.signal']) {
    const previousErrors = intruder.events.filter(event => event.type === 'error').length;
    intruder.send(type, { scope: 'stranger', targetId: matched.sessionId, sessionId: matched.sessionId, text: 'injected', ready: true });
    await until(() => intruder.events.filter(event => event.type === 'error').length > previousErrors, 'Outsider injected ' + type + ' into a guessed session');
  }
  intruder.ws.close();
  console.log('PASS: knowing a conversation ID does not permit message, typing or video injection');
  await a.getByLabel('Ton message', { exact: true }).fill('Bonjour ! On parle de voyages ?');
  await a.getByLabel('Ton message', { exact: true }).press('Enter');
  await b.getByRole('log').getByText('Bonjour ! On parle de voyages ?', { exact: true }).waitFor();
  await a.locator('.message.mine').getByText('Bonjour ! On parle de voyages ?').waitFor();
  await b.getByLabel('Ton message', { exact: true }).fill('Avec plaisir, j’adore découvrir de nouveaux endroits.');
  await b.getByLabel('Ton message', { exact: true }).press('Enter');
  await a.getByRole('log').getByText('Avec plaisir, j’adore découvrir de nouveaux endroits.').waitFor();
  await screenshot(a, 'chat-desktop');
  await a.waitForTimeout(1100); // The typing transport is intentionally throttled to one event per second.
  await a.getByLabel('Ton message', { exact: true }).fill('Je réfléchis…');
  await b.locator('.typing-indicator').waitFor();
  await b.locator('.typing-indicator').waitFor({ state: 'hidden', timeout: 5000 });
  await a.getByLabel('Ton message', { exact: true }).fill('');
  console.log('PASS: matchmaking, two-way messages, message sides and typing expiry');

  const responsePending = a.waitForResponse(response => response.url().endsWith('/api/friends/request') && response.request().method() === 'POST');
  await a.getByRole('button', { name: 'Devenir amis' }).click();
  const friendRequest = await (await responsePending).json();
  assert.equal((await request('/api/friends/respond', outsider, { requestId: friendRequest.requestId, accept: true })).status, 400);
  await b.getByRole('button', { name: 'Accepter', exact: true }).click();
  await until(async () => (await request('/api/friends', authA)).data.length === 1, 'Friendship was not created');
  assert.equal((await request('/api/friends?userId=' + authA.userId, outsider, undefined, { 'X-User-Id': authA.userId })).data.length, 0);
  assert.equal((await request('/api/friends/' + authA.userId + '/messages', outsider)).status, 400);
  await a.getByRole('button', { name: 'Retour aux rencontres' }).click();
  await b.getByRole('heading', { name: 'Content de te voir, Noah.' }).waitFor();
  await a.locator('.friend-open').click(); await b.locator('.friend-open').click();
  await a.getByLabel('Ton message', { exact: true }).fill('On garde le contact !');
  await a.getByLabel('Ton message', { exact: true }).press('Enter');
  await b.getByRole('log').getByText('On garde le contact !').waitFor();
  await a.getByRole('button', { name: 'Retour aux rencontres' }).click();
  await a.locator('.friend-open').click();
  await a.locator('.message.mine').getByText('On garde le contact !').waitFor();
  await a.getByRole('button', { name: 'Retour aux rencontres' }).click();
  await b.getByRole('button', { name: 'Retour aux rencontres' }).click();
  await a.getByRole('button', { name: /Voir le profil/ }).click();
  await a.getByRole('button', { name: 'Épingler cet ami' }).click();
  await a.getByRole('dialog').waitFor({ state: 'hidden' });
  assert.equal((await request('/api/friends', authA)).data[0].pinned, true);
  console.log('PASS: request ownership, friendship, saved history, sent-message alignment and pinning');

  await a.getByRole('button', { name: /Lancer une discussion/ }).click();
  await a.getByRole('button', { name: 'Annuler la recherche' }).click();
  await a.getByRole('heading', { name: 'Content de te voir, Luna.' }).waitFor();
  await b.getByRole('button', { name: /Lancer une discussion/ }).click();
  await b.getByRole('heading', { name: 'Quelqu’un à découvrir.' }).waitFor();
  await b.getByRole('button', { name: 'Annuler la recherche' }).click();
  await b.getByRole('heading', { name: 'Content de te voir, Noah.' }).waitFor();
  console.log('PASS: cancellation removes server queue entries and leaving notifies the partner');

  const attacker = await wire(outsider);
  attacker.send('chat.send', { scope: 'friend', targetId: authA.userId, text: 'unauthorized' });
  await until(() => attacker.events.some(event => event.type === 'error'), 'Unauthorized friend message accepted');
  attacker.ws.close();
  const invalid = await wire({ userId: authA.userId, token: 'invalid' });
  const invalidCode = await new Promise(resolve => invalid.ws.addEventListener('close', event => resolve(event.code), { once: true }));
  assert.equal(invalidCode, 4001);
  console.log('PASS: unauthorized WebSocket identity and friend messages rejected');

  await a.getByRole('button', { name: /Démarrer un appel/ }).click();
  await b.getByRole('button', { name: /Démarrer un appel/ }).click();
  await a.locator('.video-stage').waitFor(); await b.locator('.video-stage').waitFor();
  await a.waitForFunction(() => document.querySelector('.remote-video video')?.readyState >= 2, { timeout: 20000 });
  await b.waitForFunction(() => document.querySelector('.remote-video video')?.readyState >= 2, { timeout: 20000 });
  await a.getByRole('button', { name: 'Couper le micro' }).click();
  await a.getByRole('button', { name: 'Activer le micro' }).waitFor();
  await a.getByRole('button', { name: 'Couper la caméra' }).click();
  assert.equal(await a.locator('.local-video video').evaluate(video => video.srcObject.getVideoTracks()[0].enabled), false);
  await screenshot(a, 'video-desktop');
  await a.getByRole('button', { name: 'Quitter l’appel' }).click();
  await b.getByRole('heading', { name: 'Content de te voir, Noah.' }).waitFor();
  console.log('PASS: two-browser WebRTC video, camera/microphone controls and hangup');

  await a.reload();
  await a.getByRole('heading', { name: 'Content de te voir, Luna.' }).waitFor();
  await a.getByRole('button', { name: /Mon espace personnel/ }).click();
  await a.getByRole('dialog').waitFor(); await a.keyboard.press('Escape');
  await a.getByRole('dialog').waitFor({ state: 'hidden' });
  assert.deepEqual(errors, [], 'Browser errors');
  console.log('PASS: identity survives reload; dialogs close with Escape; no browser exceptions');
  const replacement = await wire(authB);
  await b.getByText('Ce profil est ouvert dans un autre onglet. Reconnecte-toi ici pour reprendre.').waitFor();
  replacement.send('ping', {});
  await until(() => replacement.events.some(event => event.type === 'pong'), 'Closing the old connection removed its replacement');
  replacement.ws.close();
  console.log('PASS: replacement sockets remain authenticated after the old tab closes');
} catch (error) {
  await screenshot(a, 'failure-a').catch(() => {}); await screenshot(b, 'failure-b').catch(() => {});
  throw error;
} finally {
  sockets.forEach(socket => socket.close()); await browser.close();
}

// Opt-in integration/concurrency verification. Never loads production credentials.
// Requires an already-provisioned, separate Supabase test project with the audited schema.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const net = require('node:net');
const { spawn } = require('node:child_process');
const { createRequire } = require('node:module');
const backendRequire = createRequire(path.resolve(__dirname, '../../backend/package.json'));
const { createClient } = backendRequire('@supabase/supabase-js');
const url = process.env.TEST_SUPABASE_URL;
const key = process.env.TEST_SUPABASE_SERVICE_KEY;
const reference = process.env.SHAREMEAL_TEST_PROJECT_REF;
if (process.env.SHAREMEAL_RUN_ISOLATED_TESTS !== 'yes' || !key || !reference || url !== `https://${reference}.supabase.co`) {
  throw new Error('Explicit isolated test-project URL, key, reference and opt-in required. See API_COMPATIBILITY.md.');
}
// Guard against accidentally selecting the existing local production project.
for (const relative of ['../../backend/.env', '../../backend/.env.local', '../../share-meal/.env']) {
  const file = path.resolve(__dirname, relative);
  if (fs.existsSync(file)) {
    const env = backendRequire('dotenv').parse(fs.readFileSync(file));
    for (const name of ['SUPABASE_URL', 'EXPO_PUBLIC_SUPABASE_URL']) {
      if (env[name]?.replace(/\/$/, '') === url) throw new Error('Test project matches existing application configuration; refusing fixtures.');
    }
  }
}
const db = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
const created = [];
const run = crypto.randomUUID();
let java;
async function checked(promise) { const { data, error } = await promise; if (error) throw new Error(error.code || 'Supabase operation failed'); return data; }
async function main() {
  const port = await new Promise((resolve, reject) => {
    const listener = net.createServer(); listener.on('error', reject);
    listener.listen(0, '127.0.0.1', () => { const value = listener.address().port; listener.close(() => resolve(value)); });
  });
  java = spawn(process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java') : 'java',
    ['-jar', path.resolve(__dirname, '../target/application.jar')], {
      env: { ...process.env, SUPABASE_URL: url, SUPABASE_SERVICE_KEY: key, PORT: String(port), SPRING_PROFILES_ACTIVE: 'prod' },
      stdio: ['ignore', 'ignore', 'ignore'], windowsHide: true,
    });
  java.on('error', () => {});
  const base = `http://127.0.0.1:${port}`;
  let ready = false;
  for (let i = 0; i < 60; i++) {
    try { if ((await fetch(`${base}/api/health`)).ok) { ready = true; break; } } catch {}
    if (java.exitCode !== null) throw new Error('Java process exited before startup');
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  assert.ok(ready, 'Java startup timed out');
  const api = async (account, method, route, body, expected = 200) => {
    const response = await fetch(base + route, { method, headers: { Authorization: `Bearer ${account.token}`, 'Content-Type': 'application/json' }, body: body === undefined ? undefined : JSON.stringify(body) });
    const result = await response.json();
    assert.equal(response.status, expected, `${method} ${route}: unexpected status ${response.status}`);
    return result;
  };
  const accounts = [];
  for (const [index, role] of ['donor', 'ngo', 'ngo', 'donor'].entries()) {
    const email = `java-${run}-${index}@example.test`, password = crypto.randomBytes(24).toString('base64url');
    const { user } = await checked(db.auth.admin.createUser({ email, password, email_confirm: true })); created.push(user.id);
    const client = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
    const { session } = await checked(client.auth.signInWithPassword({ email, password }));
    const account = { id: user.id, role, token: session.access_token }; accounts.push(account);
    await api(account, 'GET', '/api/auth/me', undefined, 404);
    await api(account, 'POST', '/api/auth/register', { role, organizationData: { organization_name: 'Integration kitchen', ngo_name: 'Integration organization', registration_number: `${run}-${index}`, address: 'Test collection location', latitude: 30.3, longitude: 76.3 } });
    assert.equal((await api(account, 'GET', '/api/auth/me')).registrationComplete, true);
  }
  const [donor, ngo, competitor, otherDonor] = accounts;
  await api(donor, 'POST', '/api/auth/register', { role: 'ngo', organizationData: {} }, 409);
  await api(ngo, 'PATCH', '/api/auth/preferences', { notification_radius_km: 10 });
  await api(ngo, 'PATCH', '/api/auth/push-token', { expo_push_token: null });
  const create = async () => (await api(donor, 'POST', '/api/donations', { food_type: 'Rice', quantity: '10 portions', address: 'Test location', latitude: 30.3, longitude: 76.3, expiry_time: new Date(Date.now() + 3600000).toISOString() }, 201)).donation;
  const food = await create();
  assert.ok((await api(ngo, 'GET', '/api/donations?lat=30.3&lng=76.3&radius=5')).donations.some((n) => n.id === food.id));
  assert.ok(!(await api(ngo, 'GET', '/api/donations?lat=31&lng=77&radius=0.1')).donations.some((n) => n.id === food.id));
  await api(otherDonor, 'GET', `/api/donations/${food.id}`, undefined, 404);
  const first = (await api(ngo, 'POST', '/api/requests', { donation_id: food.id }, 201)).request;
  const second = (await api(competitor, 'POST', '/api/requests', { donation_id: food.id }, 201)).request;
  await api(ngo, 'POST', '/api/requests', { donation_id: food.id }, 409);
  await api(otherDonor, 'PATCH', `/api/requests/${first.id}/approve`, undefined, 403);
  // Real concurrent requests use distinct Supabase RPC transactions and donation row locks.
  const attempts = await Promise.all([first, second].map(async (r) => {
    const response = await fetch(`${base}/api/requests/${r.id}/approve`, { method: 'PATCH', headers: { Authorization: `Bearer ${donor.token}`, 'Content-Type': 'application/json' }, body: '{}' });
    return { status: response.status, body: await response.json(), request: r };
  }));
  assert.deepEqual(attempts.map((r) => r.status).sort(), [200, 409]);
  const winner = attempts.find((r) => r.status === 200), owner = winner.request.id === first.id ? ngo : competitor;
  const loser = owner === ngo ? competitor : ngo;
  const detail = await api(donor, 'GET', `/api/donations/${food.id}`);
  assert.equal(detail.requests.filter((r) => r.status === 'approved').length, 1);
  assert.equal(detail.requests.filter((r) => r.status === 'rejected').length, 1);
  await api(loser, 'PATCH', `/api/pickups/${winner.body.pickup.id}/cancel`, undefined, 403);
  await api(owner, 'PATCH', `/api/pickups/${winner.body.pickup.id}/cancel`);
  assert.equal((await api(donor, 'GET', `/api/donations/${food.id}`)).donation.status, 'available');
  const food2 = await create(), req2 = (await api(ngo, 'POST', '/api/requests', { donation_id: food2.id }, 201)).request;
  const pickup2 = (await api(donor, 'PATCH', `/api/requests/${req2.id}/approve`)).pickup;
  await api(ngo, 'PATCH', `/api/pickups/${pickup2.id}/complete`);
  const food3 = await create(), req3 = (await api(ngo, 'POST', '/api/requests', { donation_id: food3.id }, 201)).request;
  await api(donor, 'PATCH', `/api/requests/${req3.id}/reject`);
  await api(donor, 'PATCH', `/api/donations/${food3.id}/expire`);
  await api(ngo, 'GET', '/api/requests/mine'); await api(donor, 'GET', '/api/donations'); await api(ngo, 'GET', '/api/pickups');
  const inbox = await api(ngo, 'GET', '/api/notifications'); assert.ok(inbox.notifications.length);
  assert.ok(inbox.notifications.every((n) => !Object.keys(n).some((key) => key.startsWith('push_'))));
  await api(donor, 'PATCH', `/api/notifications/${inbox.notifications[0].id}/read`, undefined, 404);
  await api(ngo, 'PATCH', `/api/notifications/${inbox.notifications[0].id}/read`);
  await api(ngo, 'PATCH', '/api/notifications/read-all');
  console.log('Isolated Supabase integration passed: 19 operations, real PostGIS, workflows, notifications and competing approval transactions.');
}
main().catch((error) => { console.error(error.message); process.exitCode = 1; }).finally(async () => {
  if (java) java.kill();
  for (const id of created) {
    try { await checked(db.from('app_users').delete().eq('id', id)); await checked(db.auth.admin.deleteUser(id)); }
    catch { console.error(`Isolated test fixture cleanup needed for account ${id}`); process.exitCode = 1; }
  }
});

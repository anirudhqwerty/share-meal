// Runs the existing TypeScript transport/wrappers unchanged against the isolated Java test server.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '../../share-meal');
const frontendRequire = createRequire(path.join(root, 'package.json'));
const ts = frontendRequire('typescript');
const base = process.argv[2];
if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(base || '')) throw new Error('Only the isolated loopback Java test server is supported');
const cache = new Map();
const session = { access_token: 'donor-access', user: { id: '10000000-0000-0000-0000-000000000001' } };
function load(name) {
  if (cache.has(name)) return cache.get(name);
  const file = path.join(root, 'services', `${name}.ts`);
  const module = { exports: {} };
  const compiled = ts.transpileModule(fs.readFileSync(file, 'utf8'), { compilerOptions: { module: ts.ModuleKind.CommonJS, esModuleInterop: true, target: ts.ScriptTarget.ES2022 } }).outputText;
  const localRequire = (id) => {
    if (id === '@/lib/supabase') return { getSupabase: () => ({ auth: { getSession: async () => ({ data: { session } }) } }) };
    if (id === '@/constants/config') return { API_BASE_URL: base };
    if (id === './api') return load('api');
    return frontendRequire(id);
  };
  vm.runInThisContext(`(function(require,module,exports){${compiled}\n})`, { filename: file })(localRequire, module, module.exports);
  cache.set(name, module.exports);
  return module.exports;
}
async function main() {
  const api = load('api').default;
  assert.equal(api.defaults.timeout, 15000);
  const { authService } = load('auth.service');
  const { donationsService } = load('donations.service');
  const { requestsService } = load('requests.service');
  const { pickupsService } = load('pickups.service');
  const { notificationsService } = load('notifications.service');
  const id = '30000000-0000-0000-0000-000000000001';
  assert.equal((await authService.getMe()).registrationComplete, true);
  await authService.updatePushToken(null);
  assert.ok(Array.isArray(await donationsService.getMyDonations()));
  assert.equal((await donationsService.getById(id)).donation.id, id);
  assert.equal((await donationsService.create({ food_type: 'Rice', quantity: '10 portions', latitude: 30.3, longitude: 76.3, expiry_time: '2099-01-01T00:00:00Z' })).id, id);
  await donationsService.expire(id);
  await requestsService.approve(id);
  await requestsService.reject(id);
  assert.equal((await pickupsService.complete(id)).success, true);
  await pickupsService.cancel(id);
  assert.equal((await notificationsService.getPage()).nextCursor, null);
  await notificationsService.markRead(id);
  await notificationsService.markAllRead();
  await assert.rejects(authService.updateRadius(5), (error) => error.name === 'ApiError' && error.status === 403 && error.message === 'NGOs only');
  console.log('Frontend wrappers passed against Java HTTP with isolated Supabase dependencies.');
}
main().catch((error) => { console.error(error.message); process.exitCode = 1; });

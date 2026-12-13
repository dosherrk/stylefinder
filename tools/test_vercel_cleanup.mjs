// Offline test for the Vercel Cron cleanup proxy. No network or secrets used.
import assert from 'node:assert/strict';
import handler from '../api/tryon-cleanup.js';

const oldSecret = process.env.CRON_SECRET;
process.env.CRON_SECRET = 'offline-test-secret';
let fetchCalls = 0;
const originalFetch = globalThis.fetch;
let result;
function mockResponse() {
  return {
    status(code) { this.code = code; return this; },
    setHeader() {},
    json(body) { result = { status: this.code, body }; return this; },
  };
}

try {
  let res = mockResponse();
  await handler({ method: 'GET', headers: {} }, res);
  assert.equal(result.status, 401, 'unauthenticated cron route is closed');

  res = mockResponse();
  await handler({ method: 'POST', headers: { authorization: 'Bearer offline-test-secret' } }, res);
  assert.equal(result.status, 405, 'only Vercel Cron GET requests are accepted');

  globalThis.fetch = async (url, options) => {
    fetchCalls++;
    assert.match(String(url), /\/functions\/v1\/tryon-gpt-image$/);
    assert.equal(options.method, 'POST');
    assert.equal(options.headers['x-tryon-cleanup-secret'], 'offline-test-secret');
    assert.deepEqual(JSON.parse(options.body), { action: 'cleanup' });
    return new Response(JSON.stringify({ ok: true, expiredJobs: 0, deletedObjects: 0 }), { status: 200 });
  };
  res = mockResponse();
  await handler({ method: 'GET', headers: { authorization: 'Bearer offline-test-secret' } }, res);
  assert.equal(result.status, 200, 'authenticated cron call relays only fixed cleanup action');
  assert.equal(fetchCalls, 1, 'only the mocked Supabase cleanup request ran');
  console.log('Vercel cleanup offline tests passed (auth guard, fixed action, no external request)');
} finally {
  globalThis.fetch = originalFetch;
  if (oldSecret === undefined) delete process.env.CRON_SECRET;
  else process.env.CRON_SECRET = oldSecret;
}

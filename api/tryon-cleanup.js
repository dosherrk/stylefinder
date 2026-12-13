const crypto = require('node:crypto');

const SUPABASE_URL = 'https://sckvvierunssukuhmivv.supabase.co';
const SUPABASE_PUBLISHABLE_KEY = 'sb_publishable_3cJQ-Pi_B5Pq9cA0QMEFUA_rHNlUzEb';

function safeEqual(left, right) {
  if (typeof left !== 'string' || typeof right !== 'string' || left.length !== right.length) return false;
  return crypto.timingSafeEqual(Buffer.from(left), Buffer.from(right));
}

module.exports = async function handler(req, res) {
  if (req.method !== 'GET') {
    res.setHeader('Allow', 'GET');
    return res.status(405).json({ error: 'method_not_allowed' });
  }

  const cronSecret = process.env.CRON_SECRET || '';
  const supplied = String(req.headers.authorization || '').replace(/^Bearer\s+/i, '');
  if (!cronSecret || !safeEqual(cronSecret, supplied)) {
    return res.status(401).json({ error: 'unauthorized' });
  }

  const endpoint = `${SUPABASE_URL}/functions/v1/tryon-gpt-image`;
  try {
    const response = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'apikey': SUPABASE_PUBLISHABLE_KEY,
        'x-tryon-cleanup-secret': cronSecret,
      },
      body: JSON.stringify({ action: 'cleanup' }),
      signal: AbortSignal.timeout(25_000),
    });
    if (!response.ok) return res.status(502).json({ error: 'cleanup_failed' });
    const result = await response.json();
    if (result?.ok !== true) return res.status(502).json({ error: 'cleanup_failed' });
    return res.status(200).json({ ok: true, expiredJobs: result.expiredJobs, deletedObjects: result.deletedObjects });
  } catch (_) {
    return res.status(502).json({ error: 'cleanup_unavailable' });
  }
};

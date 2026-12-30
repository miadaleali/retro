'use strict';

function bearer(headers) {
  const value = headers.authorization;
  return typeof value === 'string' && /^Bearer [^\s]{1,8192}$/.test(value) ? value.slice(7) : '';
}

function googleIdentity(payload) {
  if (!payload || payload.email_verified !== true || typeof payload.sub !== 'string' ||
      !payload.sub || typeof payload.email !== 'string' || !payload.email.trim()) return null;
  const email = payload.email.trim().toLowerCase();
  return { email, sub: payload.sub, authoritative: email.endsWith('@gmail.com') || Boolean(payload.hd),
    name: typeof payload.name === 'string' ? payload.name.slice(0,100) : '',
    picture: typeof payload.picture === 'string' && payload.picture.startsWith('https://') ? payload.picture : '' };
}

// Bound memory even under churn. Keys are never persisted or logged.
function budget(limit, period, capacity = 8192) {
  const buckets = new Map();
  return (key, now = Date.now()) => {
    let b = buckets.get(key);
    if (!b || b.until <= now) {
      buckets.delete(key);
      if (buckets.size >= capacity) {
        const first = buckets.keys().next().value;
        if (buckets.get(first).until > now) return false;
        buckets.delete(first);
      }
      b = {until:now+period,count:0};
      buckets.set(key,b);
    }
    return ++b.count <= limit;
  };
}

function throttle(limit, period) {
  const allowed = budget(limit,period);
  return (req,res,next) => {
    if (allowed(req.ip)) return next();
    res.set('Retry-After',String(Math.ceil(period/1000)));
    return res.status(429).json({message:'کمی بعد دوباره تلاش کنید.'});
  };
}

function flatBody(req,res,next) {
  if (!['POST','PUT','PATCH','DELETE'].includes(req.method) || req.body == null) return next();
  if (typeof req.body !== 'object' || Array.isArray(req.body) ||
      Object.entries(req.body).some(([k,v]) => ['constructor','prototype','__proto__'].includes(k) ||
        (v !== null && !['string','number','boolean'].includes(typeof v)))) {
    return res.status(400).json({message:'اطلاعات نامعتبر است.'});
  }
  next();
}
module.exports = {bearer,googleIdentity,budget,throttle,flatBody};

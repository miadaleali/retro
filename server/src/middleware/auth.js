const jwt = require('jsonwebtoken');
const User = require('../models/User');

const JWT_SECRET = process.env.JWT_SECRET;
if (!JWT_SECRET) throw new Error('Set JWT_SECRET before starting the game server.');

function signToken(userId, version = 0) {
  return jwt.sign({ uid: userId, version }, JWT_SECRET, { expiresIn: process.env.JWT_EXPIRES_IN || '30d' });
}

function verifyToken(token) {
  const claims = jwt.verify(token, JWT_SECRET, {algorithms:['HS256']});
  if (typeof claims.uid !== 'string' || !Number.isSafeInteger(claims.exp)) throw new Error('Invalid session');
  return claims;
}

async function requireAuth(req, res, next) {
  try {
    const token = require('./policy').bearer(req.headers);
    if (!token) {
      return res.status(401).json({ message: 'لطفا وارد حساب کاربری خود شوید' });
    }
    const decoded = verifyToken(token);
    const user = await User.findById(decoded.uid);
    if (!user || (decoded.version ?? 0) !== user.sessionVersion) {
      return res.status(401).json({ message: 'کاربر یافت نشد' });
    }
    req.user = user;
    next();
  } catch (err) {
    return res.status(401).json({ message: 'توکن نامعتبر یا منقضی شده است' });
  }
}

module.exports = { signToken, verifyToken, requireAuth };

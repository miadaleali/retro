const jwt = require('jsonwebtoken');
const User = require('../models/User');

const JWT_SECRET = process.env.JWT_SECRET;
if (!JWT_SECRET) throw new Error('Set JWT_SECRET before starting the game server.');

function signToken(userId) {
  return jwt.sign({ uid: userId }, JWT_SECRET, { expiresIn: process.env.JWT_EXPIRES_IN || '30d' });
}

function verifyToken(token) {
  return jwt.verify(token, JWT_SECRET);
}

async function requireAuth(req, res, next) {
  try {
    const authHeader = req.headers.authorization || '';
    const token = authHeader.startsWith('Bearer ') ? authHeader.slice(7) : (req.query.token || '');
    if (!token) {
      return res.status(401).json({ message: 'لطفا وارد حساب کاربری خود شوید' });
    }
    const decoded = verifyToken(token);
    const user = await User.findById(decoded.uid);
    if (!user) {
      return res.status(401).json({ message: 'کاربر یافت نشد' });
    }
    req.user = user;
    next();
  } catch (err) {
    return res.status(401).json({ message: 'توکن نامعتبر یا منقضی شده است' });
  }
}

module.exports = { signToken, verifyToken, requireAuth };

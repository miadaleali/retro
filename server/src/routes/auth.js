const router = require('express').Router();
const bcrypt = require('bcryptjs');
const { randomUUID } = require('node:crypto');
const User = require('../models/User');
const { requireAuth, signToken } = require('../middleware/auth');
const { sendVerificationEmail } = require('../config/mailer');

const AVATAR_COLORS = ['#FF5722', '#E91E63', '#9C27B0', '#3F51B5', '#2196F3', '#00BCD4', '#009688', '#4CAF50', '#FFC107', '#FF9800'];
function randomColor() {
  return AVATAR_COLORS[Math.floor(Math.random() * AVATAR_COLORS.length)];
}
function generateOtp() {
  return require('node:crypto').randomInt(100000,1000000).toString();
}

// POST /sega-api/auth/register
router.post('/register', async (req, res) => {
  try {
    const { email, password, username, displayName } = req.body;
    if (![email,password,username].every(v => typeof v === 'string' && v.trim()) || email.length>254 || username.length>64 || (displayName!=null && (typeof displayName!=='string' || displayName.length>100))) {
      return res.status(400).json({ message: 'ایمیل، نام کاربری و رمز عبور الزامی هستند' });
    }
    if (password.length < 8 || Buffer.byteLength(password)>72) {
      return res.status(400).json({ message: 'رمز عبور باید حداقل ۸ کاراکتر و حداکثر ۷۲ بایت باشد' });
    }
    const cleanEmail = email.toLowerCase().trim();
    if (!/^[^\s@,;<>]+@[^\s@,;<>]+\.[^\s@,;<>]+$/.test(cleanEmail)) return res.sendStatus(400);
    const cleanUsername = username.trim();
    const cleanDisplay = (displayName || cleanUsername).trim();

    const exists = await User.findOne({
      $or: [{ email: cleanEmail }, { username: cleanUsername }],
    });
    if (exists) {
      if (exists.email === cleanEmail) {
        return res.status(409).json({ message: 'این ایمیل قبلاً ثبت شده است' });
      }
      return res.status(409).json({ message: 'این نام کاربری قبلاً انتخاب شده است' });
    }

    const passwordHash = await bcrypt.hash(password, 10);
    const emailVerifyToken = randomUUID();
    const otpCode = generateOtp();

    const user = await User.create({
      email: cleanEmail,
      username: cleanUsername,
      displayName: cleanDisplay,
      passwordHash,
      avatarColor: randomColor(),
      emailVerifyToken,
      otpCode,
      otpExpires: new Date(Date.now() + 15 * 60 * 1000),
      emailVerified: false,
    });

    sendVerificationEmail(user.email, user.displayName, emailVerifyToken, otpCode).catch(err => {
      require('../log')('error','mailer_error');
    });

    const token = signToken(user._id.toString(),user.sessionVersion);
    res.status(201).json({
      token,
      user: user.toSafeJSON(),
      message: 'ثبت‌نام انجام شد! لینک فعال‌سازی به ایمیل شما ارسال گردید.',
    });
  } catch (err) {
    require('../log')('error','register_error');
    res.status(500).json({ message: 'خطای سرور در ثبت‌نام' });
  }
});

// POST /sega-api/auth/login
router.post('/login', async (req, res) => {
  try {
    const { email, password } = req.body;
    if (typeof email !== 'string' || !email || email.length>254 || typeof password !== 'string' || !password) {
      return res.status(400).json({ message: 'ایمیل/نام‌کاربری و رمز عبور الزامی است' });
    }
    const cleanIdent = email.toLowerCase().trim();
    const user = await User.findOne({
      $or: [{ email: cleanIdent }, { username: email.trim() }],
    });
    if (!user) {
      return res.status(401).json({ message: 'مشخصات ورود نادرست است' });
    }
    const ok = await user.comparePassword(password);
    if (!ok) {
      return res.status(401).json({ message: 'مشخصات ورود نادرست است' });
    }
    user.lastSeen = new Date();
    await user.save();
    const token = signToken(user._id.toString(),user.sessionVersion);
    res.json({ token, user: user.toSafeJSON() });
  } catch (err) {
    require('../log')('error','login_error');
    res.status(500).json({ message: 'خطای سرور در ورود' });
  }
});

// GET /sega-api/auth/verify-email
router.get('/verify-email', async (req, res) => {
  try {
    const { token } = req.query;
    if (typeof token !== 'string' || !/^[0-9a-f-]{36}$/i.test(token)) return res.sendStatus(400);
    const user = await User.findOneAndUpdate({emailVerifyToken:token,otpExpires:{$gt:new Date()}},
      {$set:{emailVerified:true},$unset:{emailVerifyToken:1,otpCode:1,otpExpires:1}},{new:true});
    if (!user) {
      return res.send(`
        <html dir="rtl" lang="fa"><head><meta charset="utf-8"><title>خطا</title></head>
        <body style="background:#0d1117;color:#ff7b72;font-family:Tahoma,sans-serif;text-align:center;padding:50px;">
          <h2>❌ لینک فعال‌سازی نامعتبر یا منقضی شده است</h2>
        </body></html>
      `);
    }
    res.send(`
      <!DOCTYPE html>
      <html dir="rtl" lang="fa">
      <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>تایید ایمیل</title></head>
      <body style="background:#0d1117;color:#f0f6fc;font-family:Tahoma,sans-serif;text-align:center;padding:40px;">
        <div style="max-width:440px;margin:0 auto;background:#161b22;border:2px solid #2ea043;border-radius:18px;padding:32px;">
          <h2 style="color:#3fb950;">✅ ایمیل شما با موفقیت فعال شد!</h2>
          <p>برای ادامه به برنامه برگردید.</p>
        </div>
      </body>
      </html>
    `);
  } catch (err) {
    res.status(500).send('خطای سرور');
  }
});

// POST /sega-api/auth/verify-otp
router.post('/verify-otp', requireAuth, async (req, res) => {
  try {
    const { otpCode } = req.body;
    if (typeof otpCode !== 'string' || !/^\d{6}$/.test(otpCode.trim())) return res.sendStatus(400);
    const verified = await User.findOneAndUpdate({_id:req.user._id,otpCode:otpCode.trim(),otpExpires:{$gt:new Date()}},
      {$set:{emailVerified:true},$unset:{emailVerifyToken:1,otpCode:1,otpExpires:1}},{new:true});
    if (!verified) return res.status(400).json({message:'کد نادرست یا منقضی شده است.'});
    res.json({ user: verified.toSafeJSON(), message: 'حساب شما با موفقیت فعال شد!' });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/auth/resend-verification
router.post('/resend-verification', requireAuth, async (req, res) => {
  try {
    const token = randomUUID();
    const otpCode = generateOtp();
    req.user.emailVerifyToken = token;
    req.user.otpCode = otpCode;
    req.user.otpExpires = new Date(Date.now()+15*60*1000);
    await req.user.save();
    await sendVerificationEmail(req.user.email, req.user.displayName, token, otpCode);
    res.json({ message: 'لینک فعال‌سازی و کد تایید مجدداً به ایمیل شما ارسال شد' });
  } catch (err) {
    res.status(500).json({ message: 'خطا در ارسال ایمیل' });
  }
});

// The app signs in with a Google ID token. Never deliver a session via a custom URI.
router.get(['/google/login','/google/callback'], (_req,res) => res.sendStatus(410));
const {OAuth2Client} = require('google-auth-library');
const {googleIdentity} = require('../middleware/policy');
const google = new OAuth2Client();
router.post('/google', async (req, res) => {
  const idToken = req.body?.idToken;
  if (typeof idToken !== 'string' || !idToken || idToken.length > 8192) return res.sendStatus(401);
  const audience = process.env.GOOGLE_WEB_CLIENT_ID || process.env.GOOGLE_CLIENT_ID;
  if (!audience) return res.status(503).json({message:'ورود گوگل موقتاً فعال نیست.'});
  let identity;
  try {
    const ticket = await google.verifyIdToken({idToken,audience});
    identity = googleIdentity(ticket.getPayload());
  } catch {
    return res.sendStatus(401);
  }
  if (!identity) return res.sendStatus(401);
  const {email:verifiedEmail,sub:verifiedSub,name:verifiedName,picture:verifiedPic} = identity;
  try {
    let user = await User.findOne({email:verifiedEmail});
    if (user && user.googleId !== verifiedSub) {
      const legacy = user.googleId === 'google_' + verifiedEmail;
      if (!identity.authoritative || (user.googleId && !legacy)) return res.sendStatus(403);
      user.googleId = verifiedSub;
    }
    if (!user && await User.exists({googleId:verifiedSub})) return res.sendStatus(409);
    if (user) {
      if (verifiedPic && !user.photoUrl) user.photoUrl = verifiedPic;
      user.emailVerified = true;
      user.lastSeen = new Date();
      await user.save();
    } else {
      let baseUsername = (verifiedEmail.split('@')[0] || 'sega_user').replace(/[^a-zA-Z0-9_]/g, '_').toLowerCase();
      if (baseUsername.length < 3) baseUsername = 'sega_' + Math.floor(1000 + Math.random() * 9000);
      const exists = await User.findOne({ username: baseUsername });
      if (exists) baseUsername += '_' + Math.floor(100 + Math.random() * 900);

      user = await User.create({
        email: verifiedEmail,
        username: baseUsername,
        displayName: verifiedName || baseUsername,
        googleId: verifiedSub,
        photoUrl: verifiedPic,
        avatarColor: randomColor(),
        emailVerified: true,
        lastSeen: new Date(),
      });
    }

    const token = signToken(user._id.toString(),user.sessionVersion);
    res.json({ token, user: user.toSafeJSON() });
  } catch (err) {
    require('../log')('error','native_google_auth_error');
    res.status(500).json({ message: 'خطای سرور در ورود با گوگل' });
  }
});

// GET /sega-api/auth/me
router.get('/me', requireAuth, (req, res) => {
  res.json({ user: req.user.toSafeJSON() });
});

module.exports = router;

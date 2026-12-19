const router = require('express').Router();
const bcrypt = require('bcryptjs');
const { v4: uuidv4 } = require('uuid');
const User = require('../models/User');
const { requireAuth, signToken } = require('../middleware/auth');
const { sendVerificationEmail } = require('../config/mailer');

const AVATAR_COLORS = ['#FF5722', '#E91E63', '#9C27B0', '#3F51B5', '#2196F3', '#00BCD4', '#009688', '#4CAF50', '#FFC107', '#FF9800'];
function randomColor() {
  return AVATAR_COLORS[Math.floor(Math.random() * AVATAR_COLORS.length)];
}
function generateOtp() {
  return Math.floor(100000 + Math.random() * 900000).toString();
}

// POST /sega-api/auth/register
router.post('/register', async (req, res) => {
  try {
    const { email, password, username, displayName } = req.body;
    if (!email || !password || !username) {
      return res.status(400).json({ message: 'ایمیل، نام کاربری و رمز عبور الزامی هستند' });
    }
    if (password.length < 6) {
      return res.status(400).json({ message: 'رمز عبور باید حداقل ۶ کاراکتر باشد' });
    }
    const cleanEmail = email.toLowerCase().trim();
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
    const emailVerifyToken = uuidv4();
    const otpCode = generateOtp();

    const user = await User.create({
      email: cleanEmail,
      username: cleanUsername,
      displayName: cleanDisplay,
      passwordHash,
      avatarColor: randomColor(),
      emailVerifyToken,
      otpCode,
      otpExpires: new Date(Date.now() + 24 * 60 * 60 * 1000),
      emailVerified: false,
    });

    sendVerificationEmail(user.email, user.displayName, emailVerifyToken, otpCode).catch(err => {
      console.error('[Mailer Error]:', err.message);
    });

    const token = signToken(user._id.toString());
    res.status(201).json({
      token,
      user: user.toSafeJSON(),
      message: 'ثبت‌نام انجام شد! لینک فعال‌سازی به ایمیل شما ارسال گردید.',
    });
  } catch (err) {
    console.error('Register error:', err);
    res.status(500).json({ message: 'خطای سرور در ثبت‌نام' });
  }
});

// POST /sega-api/auth/login
router.post('/login', async (req, res) => {
  try {
    const { email, password } = req.body;
    if (!email || !password) {
      return res.status(400).json({ message: 'ایمیل/نام‌کاربری و رمز عبور الزامی است' });
    }
    const cleanIdent = email.toLowerCase().trim();
    const user = await User.findOne({
      $or: [{ email: cleanIdent }, { username: email.trim() }],
    });
    if (!user) {
      return res.status(401).json({ message: 'کاربری با این مشخصات یافت نشد' });
    }
    const ok = await user.comparePassword(password);
    if (!ok) {
      return res.status(401).json({ message: 'رمز عبور اشتباه است' });
    }
    user.lastSeen = new Date();
    await user.save();
    const token = signToken(user._id.toString());
    res.json({ token, user: user.toSafeJSON() });
  } catch (err) {
    console.error('Login error:', err);
    res.status(500).json({ message: 'خطای سرور در ورود' });
  }
});

// GET /sega-api/auth/verify-email
router.get('/verify-email', async (req, res) => {
  try {
    const { token } = req.query;
    const user = await User.findOne({ emailVerifyToken: token });
    if (!user) {
      return res.send(`
        <html dir="rtl" lang="fa"><head><meta charset="utf-8"><title>خطا</title></head>
        <body style="background:#0d1117;color:#ff7b72;font-family:Tahoma,sans-serif;text-align:center;padding:50px;">
          <h2>❌ لینک فعال‌سازی نامعتبر یا منقضی شده است</h2>
        </body></html>
      `);
    }
    user.emailVerified = true;
    user.emailVerifyToken = undefined;
    user.otpCode = undefined;
    await user.save();
    const jwtToken = signToken(user._id.toString());
    res.send(`
      <!DOCTYPE html>
      <html dir="rtl" lang="fa">
      <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>تایید ایمیل</title></head>
      <body style="background:#0d1117;color:#f0f6fc;font-family:Tahoma,sans-serif;text-align:center;padding:40px;">
        <div style="max-width:440px;margin:0 auto;background:#161b22;border:2px solid #2ea043;border-radius:18px;padding:32px;">
          <h2 style="color:#3fb950;">✅ ایمیل شما با موفقیت فعال شد!</h2>
          <p style="color:#8b949e;line-height:1.8;">حساب کاربری <b>${user.displayName}</b> در کلوپ سگا شاه‌سرا فعال گردید.</p>
          <a href="intent://auth-callback?token=${jwtToken}&uid=${user._id}#Intent;scheme=segaclub;package=com.shahsara.segaclub;end" style="display:inline-block;margin-top:18px;background:#238636;color:#fff;padding:12px 28px;border-radius:10px;text-decoration:none;font-weight:bold;">بازگشت به اپلیکیشن کلوپ سگا</a>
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
    if (!otpCode) return res.status(400).json({ message: 'کد تایید الزامی است' });
    if (req.user.otpCode !== otpCode.trim()) {
      return res.status(400).json({ message: 'کد وارد شده صحیح نیست' });
    }
    req.user.emailVerified = true;
    req.user.otpCode = undefined;
    req.user.emailVerifyToken = undefined;
    await req.user.save();
    res.json({ user: req.user.toSafeJSON(), message: 'حساب شما با موفقیت فعال شد!' });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/auth/resend-verification
router.post('/resend-verification', requireAuth, async (req, res) => {
  try {
    const token = uuidv4();
    const otpCode = generateOtp();
    req.user.emailVerifyToken = token;
    req.user.otpCode = otpCode;
    await req.user.save();
    await sendVerificationEmail(req.user.email, req.user.displayName, token, otpCode);
    res.json({ message: 'لینک فعال‌سازی و کد تایید مجدداً به ایمیل شما ارسال شد' });
  } catch (err) {
    res.status(500).json({ message: 'خطا در ارسال ایمیل' });
  }
});

// GET /sega-api/auth/google/login (OAuth Web/App flow)
router.get('/google/login', (req, res) => {
  const clientId = process.env.GOOGLE_CLIENT_ID;
  const redirectUri = process.env.GOOGLE_REDIRECT_URI || 'https://shahsara.com/sega-api/auth/google/callback';
  const state = req.query.platform || 'app';
  const url = `https://accounts.google.com/o/oauth2/v2/auth?client_id=${clientId}&redirect_uri=${encodeURIComponent(redirectUri)}&response_type=code&scope=openid%20email%20profile&access_type=online&prompt=select_account&state=${encodeURIComponent(state)}`;
  res.redirect(url);
});

// GET /sega-api/auth/google/callback
router.get('/google/callback', async (req, res) => {
  try {
    const { code, error } = req.query;
    if (error || !code) {
      return res.send(`
        <html dir="rtl" lang="fa"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="background:#0d1117;color:#fff;font-family:Tahoma;text-align:center;padding:40px;">
          <p style="color:#ff7b72;">ورود با گوگل لغو شد.</p>
          <a href="segaclub://auth-callback?error=cancelled" style="color:#58a6ff;">بازگشت به بازی</a>
        </body></html>
      `);
    }
    const clientId = process.env.GOOGLE_CLIENT_ID;
    const clientSecret = process.env.GOOGLE_CLIENT_SECRET;
    const redirectUri = process.env.GOOGLE_REDIRECT_URI || 'https://shahsara.com/sega-api/auth/google/callback';

    const tokenResponse = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        code,
        client_id: clientId,
        client_secret: clientSecret,
        redirect_uri: redirectUri,
        grant_type: 'authorization_code',
      }),
    });
    const tokenData = await tokenResponse.json();
    if (!tokenResponse.ok || !tokenData.access_token) {
      return res.status(400).send('خطا در دریافت توکن از گوگل');
    }

    const userinfoResponse = await fetch('https://www.googleapis.com/oauth2/v3/userinfo', {
      headers: { Authorization: `Bearer ${tokenData.access_token}` },
    });
    const profile = await userinfoResponse.json();
    const email = (profile.email || '').toLowerCase().trim();
    const googleId = profile.sub || profile.id;
    const displayName = profile.name || email.split('@')[0] || 'بازیکن سگا';
    const photoUrl = profile.picture || '';

    let user = await User.findOne({ $or: [{ googleId }, { email }] });
    if (user) {
      user.googleId = googleId;
      if (photoUrl && !user.photoUrl) user.photoUrl = photoUrl;
      user.emailVerified = true;
      user.lastSeen = new Date();
      await user.save();
    } else {
      let baseUsername = (email.split('@')[0] || 'sega_player').replace(/[^a-zA-Z0-9_]/g, '_').toLowerCase();
      if (baseUsername.length < 3) baseUsername = 'sega_' + Math.floor(1000 + Math.random() * 9000);
      const exists = await User.findOne({ username: baseUsername });
      if (exists) baseUsername += '_' + Math.floor(100 + Math.random() * 900);

      user = await User.create({
        email,
        username: baseUsername,
        displayName,
        googleId,
        photoUrl,
        avatarColor: randomColor(),
        emailVerified: true,
        lastSeen: new Date(),
      });
    }

    const jwtToken = signToken(user._id.toString());
    res.send(`
      <!DOCTYPE html>
      <html dir="rtl" lang="fa">
      <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>ورود به کلوپ سگا</title>
      </head>
      <body style="background:#0d1117;color:#fff;font-family:Tahoma,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:16px;text-align:center;">
        <div style="background:#161b22;border:2px solid #58a6ff;border-radius:20px;padding:32px;max-width:400px;width:100%;">
          <h2 style="color:#58a6ff;margin-top:0;">ورود با موفقیت انجام شد 🎮</h2>
          <p style="color:#8b949e;font-size:14px;">خوش آمدید <b>${user.displayName}</b>! در حال انتقال به اپلیکیشن کلوپ سگا...</p>
          <a id="appBtn" href="intent://auth-callback?token=${jwtToken}&uid=${user._id}#Intent;scheme=segaclub;package=com.shahsara.segaclub;end" style="display:inline-block;margin-top:16px;background:linear-gradient(135deg,#1f6feb,#58a6ff);color:#fff;padding:14px 28px;border-radius:12px;text-decoration:none;font-weight:bold;">ورود به بازی</a>
        </div>
        <script>
          var intentUrl = "intent://auth-callback?token=${jwtToken}&uid=${user._id}#Intent;scheme=segaclub;package=com.shahsara.segaclub;end";
          var schemeUrl = "segaclub://auth-callback?token=${jwtToken}&uid=${user._id}";
          try { window.location.href = intentUrl; } catch(e) {}
          setTimeout(function() { window.location.href = schemeUrl; }, 500);
        </script>
      </body>
      </html>
    `);
  } catch (err) {
    console.error('Google callback error:', err);
    res.status(500).send('خطا در احراز هویت گوگل');
  }
});

// POST /sega-api/auth/google (Native Android Google Sign-In ID Token / Account Info)
router.post('/google', async (req, res) => {
  try {
    const { idToken, googleId, email, displayName, photoUrl } = req.body;
    let verifiedEmail = email ? email.toLowerCase().trim() : '';
    let verifiedSub = googleId || '';
    let verifiedName = displayName || '';
    let verifiedPic = photoUrl || '';

    if (idToken) {
      const tokenInfoRes = await fetch(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(idToken)}`);
      if (tokenInfoRes.ok) {
        const info = await tokenInfoRes.json();
        const allowedAuds = [
          process.env.GOOGLE_CLIENT_ID,
          process.env.GOOGLE_ANDROID_CLIENT_ID,
          '758013541-21oosq9r9qispa08vjjfut0m0iibaa4t.apps.googleusercontent.com',
          '758013541-ampa0s7sn4gb0giabim4hi082h4aj3l3.apps.googleusercontent.com',
        ].filter(Boolean);
        if (!info.aud || allowedAuds.includes(info.aud) || allowedAuds.includes(info.azp)) {
          verifiedEmail = (info.email || verifiedEmail).toLowerCase().trim();
          verifiedSub = info.sub || verifiedSub;
          verifiedName = info.name || verifiedName;
          verifiedPic = info.picture || verifiedPic;
        }
      }
    }

    if (!verifiedEmail) {
      return res.status(400).json({ message: 'ایمیل حساب گوگل دریافت نشد' });
    }

    const orQuery = [{ email: verifiedEmail }];
    if (verifiedSub) {
      orQuery.unshift({ googleId: verifiedSub });
    }
    let user = await User.findOne({
      $or: orQuery,
    });

    if (user) {
      if (verifiedSub && !user.googleId) user.googleId = verifiedSub;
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

    const token = signToken(user._id.toString());
    res.json({ token, user: user.toSafeJSON() });
  } catch (err) {
    console.error('Native Google auth error:', err);
    res.status(500).json({ message: 'خطای سرور در ورود با گوگل' });
  }
});

// GET /sega-api/auth/me
router.get('/me', requireAuth, (req, res) => {
  res.json({ user: req.user.toSafeJSON() });
});

module.exports = router;

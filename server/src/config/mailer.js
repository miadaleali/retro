const nodemailer = require('nodemailer');

const transporter = nodemailer.createTransport({
  host: process.env.MAIL_HOST || 'smtp.gmail.com',
  port: Number(process.env.MAIL_PORT) || 465,
  secure: true,
  auth: {
    user: process.env.MAIL_USER,
    pass: (process.env.MAIL_PASS || '').replace(/\s+/g, ''),
  },
});

async function sendVerificationEmail(toEmail, displayName, token, otpCode) {
  const safeName = String(displayName).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
  const verifyLink = `${process.env.API_BASE_URL || 'https://shahsara.com/sega-api'}/auth/verify-email?token=${token}`;
  const html = `
    <div dir="rtl" style="font-family:Tahoma,Arial,sans-serif;max-width:520px;margin:0 auto;background:#0d1117;color:#f0f6fc;border:2px solid #58a6ff;border-radius:18px;padding:32px;text-align:center;">
      <h2 style="color:#58a6ff;margin-top:0;">🎮 کلوپ آنلاین سگا (شاه‌سرا)</h2>
      <p style="font-size:15px;color:#c9d1d9;">سلام <b>${safeName}</b> عزیز، به کلوپ بازی‌های رترو خوش آمدید!</p>
      <p style="font-size:14px;color:#8b949e;line-height:1.8;">برای فعال‌سازی حساب کاربری خود، روی دکمه زیر کلیک کنید:</p>
      <a href="${verifyLink}" style="display:inline-block;margin:20px 0;background:linear-gradient(135deg,#238636,#2ea043);color:#ffffff;padding:14px 32px;border-radius:12px;text-decoration:none;font-weight:bold;font-size:15px;">✅ فعال‌سازی حساب کاربری</a>
      ${otpCode ? `<div style="margin-top:18px;padding:12px;background:#161b22;border:1px solid #30363d;border-radius:10px;"><span style="color:#8b949e;font-size:12px;">یا کد تایید ۶ رقمی را در برنامه وارد کنید:</span><div style="font-size:24px;font-weight:bold;color:#58a6ff;letter-spacing:4px;margin-top:6px;">${otpCode}</div></div>` : ''}
      <p style="font-size:11px;color:#6e7681;margin-top:24px;">اگر این درخواست توسط شما ارسال نشده است، این ایمیل را نادیده بگیرید.</p>
    </div>
  `;

  await transporter.sendMail({
    from: process.env.MAIL_FROM || process.env.MAIL_USER,
    to: {address:toEmail,name:""},
    subject: 'فعال‌سازی حساب کاربری کلوپ سگا 🎮',
    html,
  });
}

module.exports = { sendVerificationEmail };

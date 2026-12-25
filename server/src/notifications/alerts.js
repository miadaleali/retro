const mongoose = require('mongoose');
const User = require('../models/User');

const schema = new mongoose.Schema({
  recipient: { type: mongoose.Schema.Types.ObjectId, required: true },
  sender: { type: mongoose.Schema.Types.ObjectId, required: true },
  kind: { type: String, enum: ['friend_request', 'room_invitation', 'hokm_room_invitation', 'private_chat_message'], required: true },
  title: String, body: String, roomId: String,
  expiresAt: { type: Date, expires: 0 },
});
schema.index({ recipient: 1, _id: 1 });
const Alert = mongoose.model('SegaAlert', schema);
const Device = mongoose.model('SegaAlertDevice', new mongoose.Schema({
  token: { type: String, unique: true }, recipient: { type: mongoose.Schema.Types.ObjectId, index: true },
}));

function summary(alert) {
  return { id: String(alert._id), recipient: String(alert.recipient), kind: alert.kind,
    title: alert.title, body: alert.body, expires: String(alert.expiresAt.getTime()) };
}

async function deliverPush(alert) {
  if (!process.env.GOOGLE_APPLICATION_CREDENTIALS && !process.env.FIREBASE_CONFIG) return;
  const { getApps, initializeApp } = require('firebase-admin/app');
  const { getMessaging } = require('firebase-admin/messaging');
  if (!getApps().length) initializeApp();
  const tokens = await Device.find({ recipient: alert.recipient }).distinct('token');
  for (let i = 0; i < tokens.length; i += 500) {
    const batch = tokens.slice(i, i + 500);
    const result = await getMessaging().sendEachForMulticast({ tokens: batch, data: summary(alert),
      android: { priority: 'high', ttl: Math.max(0, alert.expiresAt.getTime() - Date.now()) } });
    const invalid = batch.filter((_, n) =>
      result.responses[n].error?.code === 'messaging/registration-token-not-registered');
    if (invalid.length) await Device.deleteMany({ token: { $in: invalid }, recipient: alert.recipient });
  }
}

async function publish(hub, recipient, event) {
  const who = event.fromUser || event.message;
  const sender = who?.senderId || who?.id;
  if (!mongoose.isObjectIdOrHexString(recipient) || !mongoose.isObjectIdOrHexString(sender) || String(sender) === String(recipient)) return;
  const allowed = await User.exists({ _id: recipient, blockedUsers: { $ne: sender } });
  if (!allowed) return;
  const name = who.displayName || who.senderName || 'بازیکن';
  const titles = { friend_request: 'درخواست دوستی', private_chat_message: 'پیام خصوصی',
    room_invitation: 'دعوت به بازی سگا', hokm_room_invitation: event.room?.chess ? 'دعوت به میز شطرنج' : event.room?.checkers ? 'دعوت به میز چکرز' : event.room?.domino ? 'دعوت به میز دومینو' : event.room?.dooz ? 'دعوت به میز دوز' : event.room?.pasur ? 'دعوت به میز یازده' : event.room?.mench ? 'دعوت به میز منچ' : event.room?.spades ? 'دعوت به میز اسپیدز' : 'دعوت به میز حکم' };
  const alert = await Alert.create({ recipient, sender, kind: event.type, title: titles[event.type],
    body: event.type === 'private_chat_message' ? name + ' · ' + who.text : name + ' · ' + titles[event.type],
    roomId: event.room?.id, expiresAt: new Date(Date.now() + (event.room ? 3600000 : 86400000 * 3)) });
  hub.sendToUser(recipient, { type: 'club_alert', alert: summary(alert) });
  await deliverPush(alert);
}

module.exports = { Alert, Device, summary, publish };

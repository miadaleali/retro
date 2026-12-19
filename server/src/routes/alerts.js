const router = require('express').Router();
const { requireAuth } = require('../middleware/auth');
const { Alert, Device, summary } = require('../notifications/alerts');
const User = require('../models/User');
router.use(requireAuth);

router.get('/', async (req, res, next) => {
  try {
    const filter = { recipient: req.user._id, sender: { $nin: req.user.blockedUsers }, expiresAt: { $gt: new Date() } };
    if (req.query.after) {
      if (!/^[a-f0-9]{24}$/.test(req.query.after)) return res.sendStatus(400);
      filter._id = { $gt: req.query.after };
    }
    res.json({ alerts: (await Alert.find(filter).sort({ _id: 1 }).limit(50)).map(summary) });
  } catch (e) { next(e); }
});

router.post('/device', async (req, res, next) => {
  try {
    const token = req.body.token;
    if (typeof token !== 'string' || token.length < 20 || token.length > 4096) return res.sendStatus(400);
    await Device.updateOne({ token }, { $set: { recipient: req.user._id } }, { upsert: true });
    res.json({ ok: true });
  } catch (e) { next(e); }
});

router.delete('/device', async (req, res, next) => {
  try {
    if (typeof req.body.token !== 'string') return res.sendStatus(400);
    await Device.deleteOne({ token: req.body.token, recipient: req.user._id });
    res.json({ ok: true });
  } catch (e) { next(e); }
});

router.get('/:id', async (req, res, next) => {
  try {
    if (!/^[a-f0-9]{24}$/.test(req.params.id)) return res.sendStatus(404);
    const notice = await Alert.findOne({ _id: req.params.id, recipient: req.user._id,
      sender: { $nin: req.user.blockedUsers }, expiresAt: { $gt: new Date() } });
    if (!notice) return res.status(404).json({ message: 'اعتبار این اعلان تمام شده است' });
    const sender = await User.findById(notice.sender).select('displayName username avatarColor photoUrl');
    if (!sender) return res.sendStatus(404);
    const fromUser = { id: String(sender._id), displayName: sender.displayName, username: sender.username,
      photoUrl: sender.photoUrl, avatarColor: sender.avatarColor };
    if (!notice.roomId) return res.json({ type: notice.kind, fromUser });
    const hub = req.app.get('wsHub');
    const hokm = notice.kind === 'hokm_room_invitation';
    const room = (hokm ? hub.hokmRooms : hub.rooms).get(notice.roomId);
    const seats = hokm ? room?.seats.map(s => s.userId) : [room?.seat1?.id, room?.seat2?.id];
    if (!room || room.status === 'playing' || !seats.includes(fromUser.id))
      return res.status(410).json({ message: 'این دعوت دیگر فعال نیست' });
    res.json({ type: notice.kind, fromUser, room: hokm ? hub.serializeHokmRoom(room) : hub.serializeRoom(room),
      password: room.password || '' });
  } catch (e) { next(e); }
});
module.exports = router;

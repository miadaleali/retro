const router = require('express').Router();
const bcrypt = require('bcryptjs');
const User = require('../models/User');
const { requireAuth } = require('../middleware/auth');

router.param('id', (req,res,next,id) => {
  if (!/^[0-9a-f]{24}$/i.test(id)) return res.sendStatus(400);
  req.params.id = id.toLowerCase();
  next();
});

function blocked(a,b) {
  return a.blockedUsers.some(id => String(id) === String(b._id)) ||
    b.blockedUsers.some(id => String(id) === String(a._id));
}

// POST /sega-api/users/profile/change-password
router.post('/profile/change-password', requireAuth, async (req, res) => {
  try {
    const me = req.user;
    const { currentPassword, newPassword } = req.body || {};

    if (!newPassword || typeof newPassword !== 'string' || newPassword.trim().length < 8 || Buffer.byteLength(newPassword.trim()) > 72) {
      return res.status(400).json({ message: 'رمز عبور جدید باید حداقل ۸ کاراکتر و حداکثر ۷۲ بایت باشد' });
    }

    if (me.passwordHash) {
      if (typeof currentPassword !== 'string' || !currentPassword) return res.sendStatus(403);
      const match = await me.comparePassword(currentPassword);
      if (!match) {
        return res.status(400).json({ message: 'رمز عبور فعلی واردشده صحیح نیست' });
      }
    }

    const passwordHash = await bcrypt.hash(newPassword.trim(), 10);
    const changed = await User.updateOne({_id:me._id,passwordHash:me.passwordHash ?? null},
      {$set:{passwordHash},$inc:{sessionVersion:1}});
    if (!changed.modifiedCount) return res.sendStatus(409);
    const hub = req.app.get('wsHub');
    for (const ws of hub?.userSockets.get(String(me._id)) || []) ws.close(4001,'Sign in again');
    res.json({ message: 'رمز عبور شما با موفقیت تغییر یافت 🔒' });
  } catch (err) {
    require('../log')('error','change_password_error');
    res.status(500).json({ message: 'خطا در تغییر رمز عبور' });
  }
});

// POST /sega-api/users/profile/update
router.post('/profile/update', requireAuth, async (req, res) => {
  try {
    const me = req.user;
    const { username, displayName, age, gender, photoUrl, bio } = req.body || {};

    if (username && typeof username === 'string') {
      const cleanUsername = username.trim();
      if (cleanUsername.length < 2) {
        return res.status(400).json({ message: 'نام کاربری باید حداقل ۲ کاراکتر باشد' });
      }
      if (cleanUsername.toLowerCase() !== (me.username || '').toLowerCase()) {
        const existing = await User.findOne({
          _id: { $ne: me._id },
          username: new RegExp(`^${cleanUsername.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`, 'i')
        });
        if (existing) {
          return res.status(400).json({ message: 'این نام کاربری قبلاً توسط بازیکن دیگری انتخاب شده است' });
        }
        me.username = cleanUsername;
      }
    }

    if (displayName && typeof displayName === 'string' && displayName.trim().length > 0) {
      me.displayName = displayName.trim().slice(0, 40);
    } else if (username && typeof username === 'string' && username.trim().length > 0) {
      me.displayName = username.trim().slice(0, 40);
    }

    if (age !== undefined && age !== null && age !== '') {
      const parsedAge = parseInt(age, 10);
      if (!isNaN(parsedAge) && parsedAge >= 4 && parsedAge <= 120) {
        me.age = parsedAge;
      }
    }

    if (gender !== undefined && typeof gender === 'string') {
      me.gender = gender.trim();
    }

    if (photoUrl !== undefined && typeof photoUrl === 'string') {
      me.photoUrl = photoUrl.trim();
    }

    if (bio !== undefined && typeof bio === 'string' && bio.trim().length > 0) {
      me.bio = bio.trim().slice(0, 120);
    }

    me.profileCompleted = true;
    await me.save();

    const wsHub = req.app.get('wsHub');
    if (wsHub && typeof wsHub.updateConnectedUser === 'function') {
      wsHub.updateConnectedUser(me);
    }

    res.json({
      message: 'اطلاعات پروفایل با موفقیت ذخیره شد ✅',
      user: me.toSafeJSON()
    });
  } catch (err) {
    require('../log')('error','profile_update_error');
    res.status(500).json({ message: 'خطا در ذخیره اطلاعات پروفایل' });
  }
});

// GET /sega-api/users/:id/profile
router.get('/:id/profile', requireAuth, async (req, res) => {
  try {
    const target = await User.findById(req.params.id);
    if (!target) return res.status(404).json({ message: 'کاربر یافت نشد' });
    const me = req.user;
    const isFriend = me.friends.some(id => id.toString() === target._id.toString());
    const requestSent = me.friendRequestsSent.some(id => id.toString() === target._id.toString());
    const requestReceived = me.friendRequestsReceived.some(id => id.toString() === target._id.toString());
    const isBlocked = me.blockedUsers.some(id => id.toString() === target._id.toString());

    res.json({
      profile: {
        id: target._id.toString(),
        username: target.username,
        displayName: target.displayName,
        photoUrl: target.photoUrl || '',
        avatarColor: target.avatarColor || '#FF5722',
        bio: target.bio || 'بازیکن کلوپ سگا 🎮',
        age: target.age || 0,
        gender: target.gender || '',
        profileCompleted: !!target.profileCompleted,
        wins: target.wins || 0,
        hokmPoints: target.hokmPoints || 0,
        gamesPlayed: target.gamesPlayed || 0,
        isFriend,
        requestSent,
        requestReceived,
        isBlocked,
      }
    });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/users/:id/friend-request
router.post('/:id/friend-request', requireAuth, async (req, res) => {
  try {
    const targetId = req.params.id;
    const me = req.user;
    if (me._id.toString() === targetId) {
      return res.status(400).json({ message: 'نمی‌توانید به خودتان درخواست دوستی بدهید' });
    }
    const target = await User.findById(targetId);
    if (!target) return res.status(404).json({ message: 'کاربر یافت نشد' });
    if (blocked(me,target)) return res.sendStatus(403);

    if (me.friends.some(id => id.toString() === targetId)) {
      return res.json({ message: 'شما هم‌اکنون با این کاربر دوست هستید' });
    }

    // If target already sent us a request, auto-accept
    if (me.friendRequestsReceived.some(id => id.toString() === targetId)) {
      me.friendRequestsReceived = me.friendRequestsReceived.filter(id => id.toString() !== targetId);
      target.friendRequestsSent = target.friendRequestsSent.filter(id => id.toString() !== me._id.toString());
      me.friends.push(target._id);
      target.friends.push(me._id);
      await me.save();
      await target.save();
      return res.json({ message: 'درخواست دوستی پذیرفته شد! اکنون دوست هستید 🤝', status: 'friends' });
    }

    const newRequest = !me.friendRequestsSent.some(id => id.toString() === targetId);
    if (newRequest) {
      me.friendRequestsSent.push(target._id);
      target.friendRequestsReceived.push(me._id);
      await me.save();
      await target.save();
    }

    // Notify via WebSocket if online
    const wsHub = req.app.get('wsHub');
    if (wsHub && newRequest) {
      wsHub.notifyUser(targetId, {
        type: 'friend_request',
        fromUser: {
          id: me._id.toString(),
          displayName: me.displayName,
          username: me.username,
          avatarColor: me.avatarColor,
        },
      });
    }

    res.json({ message: 'درخواست دوستی ارسال شد ✅', status: 'request_sent' });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/users/:id/accept-friend
router.post('/:id/accept-friend', requireAuth, async (req, res) => {
  try {
    const targetId = req.params.id;
    const me = req.user;
    const target = await User.findById(targetId);
    if (!target) return res.status(404).json({ message: 'کاربر یافت نشد' });
    if (blocked(me,target)) return res.sendStatus(403);
    if (!me.friendRequestsReceived.some(id=>String(id)===targetId)) return res.sendStatus(403);

    me.friendRequestsReceived = me.friendRequestsReceived.filter(id => id.toString() !== targetId);
    target.friendRequestsSent = target.friendRequestsSent.filter(id => id.toString() !== me._id.toString());

    if (!me.friends.some(id => id.toString() === targetId)) me.friends.push(target._id);
    if (!target.friends.some(id => id.toString() === me._id.toString())) target.friends.push(me._id);

    await me.save();
    await target.save();
    res.json({ message: 'درخواست دوستی تایید شد 🤝', user: me.toSafeJSON() });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/users/:id/remove-friend
router.post('/:id/remove-friend', requireAuth, async (req, res) => {
  try {
    const targetId = req.params.id;
    const me = req.user;
    me.friends = (me.friends || []).filter(id => id.toString() !== targetId);
    me.friendRequestsSent = (me.friendRequestsSent || []).filter(id => id.toString() !== targetId);
    me.friendRequestsReceived = (me.friendRequestsReceived || []).filter(id => id.toString() !== targetId);
    await me.save();

    const target = await User.findById(targetId);
    if (target) {
      target.friends = (target.friends || []).filter(id => id.toString() !== me._id.toString());
      target.friendRequestsSent = (target.friendRequestsSent || []).filter(id => id.toString() !== me._id.toString());
      target.friendRequestsReceived = (target.friendRequestsReceived || []).filter(id => id.toString() !== me._id.toString());
      await target.save();
    }

    res.json({ message: 'کاربر از لیست دوستان حذف شد', user: me.toSafeJSON() });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// GET /sega-api/users/:id/private-messages
router.get('/:id/private-messages', requireAuth, async (req, res) => {
  try {
    const wsHub = req.app.get('wsHub');
    const target = await User.findById(req.params.id).select('blockedUsers');
    if (!target || blocked(req.user,target)) return res.sendStatus(403);
    const messages = wsHub ? wsHub.getPrivateMessages(req.user._id.toString(), req.params.id) : [];
    res.json({ messages });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// POST /sega-api/users/:id/block
router.post('/:id/block', requireAuth, async (req, res) => {
  try {
    const targetId = req.params.id;
    const me = req.user;
    if (me._id.toString() === targetId) {
      return res.status(400).json({ message: 'عملیات نامعتبر' });
    }
    const alreadyBlocked = me.blockedUsers.some(id => id.toString() === targetId);
    if (alreadyBlocked) {
      me.blockedUsers = me.blockedUsers.filter(id => id.toString() !== targetId);
      await me.save();
      req.app.get('wsHub')?.refreshBlocks(me);
      return res.json({ message: 'کاربر از لیست مسدودها خارج شد', blocked: false, blockedUsers: me.blockedUsers.map(x => x.toString()) });
    } else {
      me.blockedUsers.push(targetId);
      me.friends = me.friends.filter(id => id.toString() !== targetId);
      await me.save();
      req.app.get('wsHub')?.refreshBlocks(me);
      return res.json({ message: 'کاربر مسدود (بلاک) شد 🚫', blocked: true, blockedUsers: me.blockedUsers.map(x => x.toString()) });
    }
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

// GET /sega-api/users/friends/list
router.get('/friends/list', requireAuth, async (req, res) => {
  try {
    const me = await User.findById(req.user._id)
      .populate('friends', 'username displayName photoUrl avatarColor wins gamesPlayed lastSeen')
      .populate('friendRequestsReceived', 'username displayName photoUrl avatarColor');
    const wsHub = req.app.get('wsHub');
    const onlineIds = wsHub ? wsHub.getOnlineUserIds() : new Set();

    const friends = (me.friends || []).map(f => ({
      id: f._id.toString(),
      username: f.username,
      displayName: f.displayName,
      photoUrl: f.photoUrl || '',
      avatarColor: f.avatarColor || '#FF5722',
      wins: f.wins || 0,
      online: onlineIds.has(f._id.toString()),
    }));

    const requests = (me.friendRequestsReceived || []).map(f => ({
      id: f._id.toString(),
      username: f.username,
      displayName: f.displayName,
      photoUrl: f.photoUrl || '',
      avatarColor: f.avatarColor || '#FF5722',
    }));

    res.json({ friends, requests });
  } catch (err) {
    res.status(500).json({ message: 'خطای سرور' });
  }
});

module.exports = router;

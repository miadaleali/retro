const mongoose = require('mongoose');
const bcrypt = require('bcryptjs');

const userSchema = new mongoose.Schema({
  email: { type: String, required: true, unique: true, lowercase: true, trim: true },
  username: { type: String, required: true, unique: true, trim: true },
  displayName: { type: String, required: true, trim: true },
  sessionVersion: { type: Number, default: 0 },
  passwordHash: { type: String },
  googleId: { type: String },
  photoUrl: { type: String, default: '' },
  avatarColor: { type: String, default: '#FF5722' },
  bio: { type: String, default: 'بازیکن کلوپ سگا 🎮' },
  age: { type: Number, default: 0 },
  gender: { type: String, default: '' },
  profileCompleted: { type: Boolean, default: false },
  emailVerified: { type: Boolean, default: false },
  emailVerifyToken: { type: String },
  otpCode: { type: String },
  otpExpires: { type: Date },
  wins: { type: Number, default: 0 },
  hokmPoints: { type: Number, default: 0 },
  gamesPlayed: { type: Number, default: 0 },
  friends: [{ type: mongoose.Schema.Types.ObjectId, ref: 'SegaUser' }],
  friendRequestsSent: [{ type: mongoose.Schema.Types.ObjectId, ref: 'SegaUser' }],
  friendRequestsReceived: [{ type: mongoose.Schema.Types.ObjectId, ref: 'SegaUser' }],
  blockedUsers: [{ type: mongoose.Schema.Types.ObjectId, ref: 'SegaUser' }],
  lastSeen: { type: Date, default: Date.now },
}, { timestamps: true });

userSchema.methods.comparePassword = async function (plain) {
  if (!this.passwordHash) return false;
  return bcrypt.compare(plain, this.passwordHash);
};

userSchema.methods.toSafeJSON = function () {
  return {
    id: this._id.toString(),
    email: this.email,
    username: this.username,
    displayName: this.displayName,
    photoUrl: this.photoUrl || '',
    avatarColor: this.avatarColor || '#FF5722',
    bio: this.bio || 'بازیکن کلوپ سگا 🎮',
    age: this.age || 0,
    gender: this.gender || '',
    profileCompleted: !!this.profileCompleted,
    emailVerified: this.emailVerified,
    wins: this.wins || 0,
    hokmPoints: this.hokmPoints || 0,
    gamesPlayed: this.gamesPlayed || 0,
    friends: (this.friends || []).map(x => x._id ? x._id.toString() : x.toString()),
    friendRequestsSent: (this.friendRequestsSent || []).map(x => x._id ? x._id.toString() : x.toString()),
    friendRequestsReceived: (this.friendRequestsReceived || []).map(x => x._id ? x._id.toString() : x.toString()),
    blockedUsers: (this.blockedUsers || []).map(x => x._id ? x._id.toString() : x.toString()),
    lastSeen: this.lastSeen,
  };
};

module.exports = mongoose.model('SegaUser', userSchema);

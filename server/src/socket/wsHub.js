const NardRules = require('../games/backgammon');
const { randomInt } = require('node:crypto');
const BackgammonRooms = require('./backgammonRooms');
const Domino = require('../games/domino');
const Chess = require('../games/chess');
const Checkers = require('../games/checkers');
const Dooz = require('../games/dooz');
const Pasur = require('../games/pasur');
const Mench = require('../games/mench');
const Shelem = require('../games/shelem');
const WebSocket = require('ws');
const url = require('url');
const { verifyToken } = require('../middleware/auth');
const User = require('../models/User');
const { SEGA_GAMES, RETRO_GAMES, findGame } = require('../config/gamesCatalog');

const HOKM_ABSENCE_MS = 180000;

// Older clients play signed little-endian PCM at 16 kHz. A new uplink is 8 kHz G.711 µ-law.
function expandVoice(data) {
  const pcm = Buffer.alloc(data.length * 4);
  for (let i = 0; i < data.length; i++) {
    const code = data[i] ^ 255;
    const magnitude = (((code & 15) * 8 + 132) << ((code >> 4) & 7)) - 132;
    const sample = code & 128 ? -magnitude : magnitude;
    pcm.writeInt16LE(sample, 4 * i);
    pcm.writeInt16LE(sample, 4 * i + 2);
  }
  return pcm;
}

class WsHub {
  constructor(server) {
    this.wss = new WebSocket.Server({ noServer: true, maxPayload: 6*1024*1024, perMessageDeflate:false });
    this.backgammon = new BackgammonRooms(this);
    this.clients = new Map(); // ws -> { user, currentRoomId, currentHokmRoomId }
    this.userSockets = new Map(); // userId -> Set<ws>
    this.rooms = new Map(); // roomId -> SegaRoomObject
    this.hokmRooms = new Map(); // roomId -> HokmRoomObject (4 seats)
    this.publicMessages = []; // last 60 public chat messages
    this.privateMessages = new Map(); // pairKey -> Array<PrivateChatMessage>
    this.disconnectTimers = new Map(); // userId -> TimeoutId

    this.wss.on('headers', headers => headers.push('X-Shahsara-Solo: 1', 'X-Shahsara-Room-Policy: 2', 'X-Shahsara-Voice: 1'));

    server.on('upgrade', (request, socket, head) => {
      const parsed = url.parse(request.url, true);
      if (request.headers.origin && !['https://shahsara.com','https://www.shahsara.com'].includes(request.headers.origin)) {
        socket.destroy();
        return;
      }
      if (parsed.pathname === '/sega-ws' || parsed.pathname === '/sega-ws/') {
        this.wss.handleUpgrade(request, socket, head, (ws) => {
          this.wss.emit('connection', ws, request, parsed.query);
        });
      } else {
        socket.destroy();
      }
    });

    // A killed app or a broken network may never send a close frame.
    const heartbeat = setInterval(() => {
      const now = Date.now();
      for (const [ws, connection] of this.clients) {
        if (connection.voice && connection.voiceExpiresAt <= now) connection.voice.close(4001,'Expired');
        if (connection.expiresAt <= now) { ws.close(4001,'Expired'); continue; }
        const interval = connection.currentRoomId || connection.currentHokmRoomId ? 5000 : 30000;
        if (now - (ws.lastPingAt || 0) < interval) continue;
        ws.lastPingAt = now;
        if (ws.awaitingPong) ws.terminate();
        else if (ws.readyState === WebSocket.OPEN) {
          ws.awaitingPong = true;
          ws.ping();
        }
      }
    }, 5000);
    heartbeat.unref();
    server.on('close', () => clearInterval(heartbeat));
    this.wss.on('connection', (ws, req, query) => this.onConnection(ws, req, query));
  }

  async onConnection(ws, req, query) {
    ws.on('error', () => {});
    try {
      const {bearer,budget} = require('../middleware/policy');
      if (query.channel === 'voice') {
        const { uid, version, exp } = verifyToken(bearer(req.headers));
        this.attachVoice(ws, String(uid), query.session, query.room, version ?? 0, exp * 1000);
        return;
      }
      const cutoff = Date.parse(process.env.LEGACY_WS_UNTIL || '');
      const token = bearer(req.headers) || (Date.now() < cutoff && typeof query.token === 'string' ? query.token : '');
      if (!token) {
        ws.close(4001, 'Unauthorized');
        return;
      }
      const decoded = verifyToken(token);
      const dbUser = await User.findById(decoded.uid);
      if (ws.readyState !== WebSocket.OPEN) return;
      if (!dbUser || (decoded.version ?? 0) !== dbUser.sessionVersion) {
        ws.close(4001, 'User not found');
        return;
      }

      const safeUser = {
        id: dbUser._id.toString(),
        username: dbUser.username,
        displayName: dbUser.displayName,
        photoUrl: dbUser.photoUrl || '',
        avatarColor: dbUser.avatarColor || '#FF5722',
        age: dbUser.age || 0,
        gender: dbUser.gender || '',
        profileCompleted: !!dbUser.profileCompleted,
        wins: dbUser.wins || 0,
        hokmPoints: dbUser.hokmPoints || 0,
        gamesPlayed: dbUser.gamesPlayed || 0,
      };

      // Android can detect a short loss before the old TCP connection times out.
      // Only retire the authenticated user's socket for that specific lost network session.
      if (typeof query.lost === 'string' && query.lost.length === 36) {
        for (const old of this.userSockets.get(safeUser.id) || []) {
          if (this.clients.get(old)?.session === query.lost) {
            this.onClose(old);
            old.terminate();
          }
        }
      }
      const pending = this.disconnectTimers.get(safeUser.id);
      if (pending && Date.now() >= pending.until) pending.expire();

      // Re-attach user to any active Sega or Hokm room they are currently seated in
      let activeSegaRoomId = null;
      for (const [rId, r] of this.rooms) {
        if (r.game?.consoleType && query.nintendo !== '1') continue;
        if ((r.seat1 && r.seat1.id === safeUser.id) || (r.seat2 && r.seat2.id === safeUser.id)) {
          activeSegaRoomId = rId;
          break;
        }
      }
      if (pending && activeSegaRoomId === pending.roomId && this.disconnectTimers.get(safeUser.id) === pending) {
        clearTimeout(pending.timer);
        this.disconnectTimers.delete(safeUser.id);
      }
      let activeHokmRoomId = null;
      let activeHokmSeat = -1;
      for (const [rId, r] of this.hokmRooms) {
        if (r.domino && query.domino !== '1') continue;
        if (r.chess && query.chess !== '1') continue;
        if (r.checkers && query.checkers !== '1') continue;
        if (r.dooz && query.dooz !== '1') continue;
        if (r.pasur && query.pasur !== '1') continue;
        if (r.mench && query.mench !== '1') continue;
        if (r.spades && query.spades !== '1') continue;
        if (r.shelemRules && query.shelem !== '1') continue;
        const present = query.appActive !== 'false' || this.hasHokmSocket(safeUser.id, rId);
        if (r.seats.some(s => s.userId === safeUser.id)) this.setHokmPresence(r, safeUser.id, present);
        if (!this.hokmRooms.has(rId)) continue;
        const foundSeat = r.seats && r.seats.find(s => s.userId === safeUser.id);
        if (foundSeat) {
          activeHokmRoomId = rId;
          activeHokmSeat = foundSeat.seatIndex;
          break;
        }
      }

      this.clients.set(ws, {
        user: safeUser,
        blocked: new Set(dbUser.blockedUsers.map(String)),
        expiresAt: decoded.exp*1000,
        sessionVersion: dbUser.sessionVersion,
        session: query.session,
        separateVoice: query.voiceV === '1',
        appActive: query.appActive !== 'false',
        nardMatch: query.nard === '2',
        supportsDomino: query.domino === '1',
        supportsChess: query.chess === '1',
        rematch: query.rematch === '1',
        supportsCheckers: query.checkers === '1',
        supportsDooz: query.dooz === '1',
        supportsPasur: query.pasur === '1',
        supportsMench: query.mench === '1',
        supportsSpades: query.spades === '1',
        supportsShelem: query.shelem === '1',
        supportsNintendo: query.nintendo === '1',
        currentRoomId: activeSegaRoomId,
        currentHokmRoomId: activeHokmRoomId,
      });
      if (!this.userSockets.has(safeUser.id)) {
        this.userSockets.set(safeUser.id, new Set());
      }
      this.userSockets.get(safeUser.id).add(ws);
      this.backgammon.connected(safeUser.id);

      const activeHokmRoomObj = activeHokmRoomId ? this.hokmRooms.get(activeHokmRoomId) : null;

      // Send initial lobby snapshot to connected user (including any active room they were in!)
      this.send(ws, {
        type: 'init_state',
        voiceChannel: 1,
        user: safeUser,
        games: query.nintendo === '1' ? RETRO_GAMES : SEGA_GAMES,
        rooms: this.getPublicRoomsList(query.nintendo === '1'),
        hokmRooms: this.getHokmRoomsList(),
        menchRooms: this.getHokmRoomsList("mench"),
        dominoRooms: this.getHokmRoomsList("domino"),
        chessRooms: this.getHokmRoomsList("chess"),
        checkersRooms: this.getHokmRoomsList("checkers"),
        doozRooms: this.getHokmRoomsList("dooz"),
        pasurRooms: this.getHokmRoomsList("pasur"),
        spadesRooms: this.getHokmRoomsList("spades"),
        shelemRooms: this.getHokmRoomsList("shelem"),
        shelemTableVersion: 2,
        backgammonVersion: 1,
        nardRoomVersion: 2,
        onlineUsers: this.getOnlineUsersList(),
        publicChat: this.publicMessages,
        activeHokmRoom: activeHokmRoomObj ? this.serializeHokmRoom(activeHokmRoomObj) : null,
        myHokmSeat: activeHokmSeat,
        activeHokmGameState: activeHokmRoomObj ? activeHokmRoomObj.gameState : null,
      });

      if (activeHokmRoomObj?.duelGame) this.sendDuel(ws, activeHokmRoomObj, activeHokmSeat);
      if (activeHokmRoomObj?.menchGame) this.send(ws, this.menchSnapshot(activeHokmRoomObj));
      if (activeHokmRoomObj?.shelem) this.sendShelem(ws, activeHokmRoomObj, activeHokmSeat);
      if (activeHokmRoomObj?.gameState) this.sendConcessionOffer(ws, activeHokmRoomObj, activeHokmSeat);
      if (activeHokmRoomObj) {
        this.broadcastHokmRoom(activeHokmRoomId, {
          type: 'hokm_room_updated',
          room: this.serializeHokmRoom(activeHokmRoomObj),
        }, ws);
        if (activeHokmRoomObj.gameState) {
          this.broadcastHokmRoom(activeHokmRoomId, {
            type: 'hokm_state_sync',
            gameState: activeHokmRoomObj.gameState,
          }, ws);
        }
      }

      this.broadcastLobbyState();

      ws.on('pong', () => { ws.awaitingPong = false; });
      const packets = budget(500,1000,1);
      const chat = budget(16,5000,1);
      ws.on('message', (raw,binary) => {
        if (binary || !packets(0)) return ws.close(1008,'Message limit');
        if (Date.now() >= decoded.exp*1000) return ws.close(4001,'Expired');
        this.onMessage(ws, raw, chat).catch(() => require('../log')('error','socket_handler_failed'));
      });
      ws.on('close', () => this.onClose(ws));
      ws.on('error', () => {});
    } catch (err) {
      ws.close(4001, 'Invalid token');
    }
  }

  send(ws, data) {
    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify(data));
    }
  }

  sendToUser(userId, data) {
    const set = this.userSockets.get(userId);
    if (!set) return;
    for (const ws of set) {
      this.send(ws, data);
    }
  }

  notifyUser(userId, event) {
    this.sendToUser(userId, event);
    require('../notifications/alerts').publish(this, userId, event)
      .catch(() => require('../log')('error','notification_failed'));
  }

  broadcastAll(data) {
    const payload = JSON.stringify(data);
    for (const [ws] of this.clients) {
      if (ws.readyState === WebSocket.OPEN) {
        ws.send(payload);
      }
    }
  }

  broadcastRoom(roomId, data, excludeWs = null) {
    const room = this.rooms.get(roomId);
    if (!room) return;
    const payload = JSON.stringify(data);
    for (const [ws, info] of this.clients) {
      if (info.currentRoomId === roomId && ws !== excludeWs && ws.readyState === WebSocket.OPEN) {
        ws.send(payload);
      }
    }
  }

  sendSegaPeer(room, userId, data, realtimeMedia = false) {
    for (const ws of this.userSockets.get(userId) || []) {
      if (this.clients.get(ws)?.currentRoomId !== room.id || ws.readyState !== WebSocket.OPEN) continue;
      if (realtimeMedia && ws.bufferedAmount > 64 * 1024) continue;
      this.send(ws, { ...data, roomId: room.id });
    }
  }

  voiceRoom(client) {
    const card = this.hokmRooms.get(client.currentHokmRoomId);
    const room = card || this.rooms.get(client.currentRoomId);
    if (!room?.voiceEnabled) return null;
    const ids = card ? room.seats.map(s => s.userId) : [room.seat1?.id, room.seat2?.id];
    const seat = ids.indexOf(client.user.id);
    if (seat < 0) return null;
    return { key: (card ? 'card:' : 'retro:') + room.id, ids, seat };
  }

  // This socket belongs to a logged-in session. It never counts as a player or keeps a seat alive.
  attachVoice(ws, userId, session, key, version, expiresAt) {
    if (typeof session !== 'string' || session.length !== 36 || typeof key !== 'string') {
      return ws.close(4003, 'Invalid voice session');
    }
    const client = [...(this.userSockets.get(userId) || [])].map(s => this.clients.get(s))
      .find(c => c && c.session === session && this.voiceRoom(c)?.key === key);
    if (!client || version !== client.sessionVersion || !Number.isFinite(expiresAt) ||
        expiresAt <= Date.now() || client.expiresAt <= Date.now()) return ws.close(4003, 'Room unavailable');
    client.voiceExpiresAt = Math.min(expiresAt, client.expiresAt);
    client.voice?.close();
    client.separateVoice = true;
    let frames = 0, resetAt = Date.now()+1000;
    client.voice = ws;
    client.voiceKey = key;
    ws.on('error', () => {});
    ws.on('close', () => {
      if (client.voice === ws) client.voice = null;
    });
    ws.on('message', (raw, binary) => {
      if (client.voice !== ws) return;
      if (Date.now() >= client.voiceExpiresAt) return ws.close(4001,'Expired');
      if (!binary || raw.length !== 400) return ws.close(1008,'Invalid audio frame');
      if (Date.now() >= resetAt) { frames = 0; resetAt = Date.now()+1000; }
      if (++frames > 100) return ws.close(1008,'Audio limit');
      this.relayVoice(client, raw, true);
    });
  }

  relayVoice(client, data, compact) {
    const room = this.voiceRoom(client);
    if (!room || client.appActive === false || (compact && client.voiceKey !== room.key)) return;
    // Allow brief bursts after network jitter, but never queue a backlog of old speech.
    const now = Date.now();
    const due = Math.max(now - 150, client.voiceDue || 0);
    if (due > now + 50) return;
    client.voiceDue = due + 50;
    let legacy, frame;
    for (const id of room.ids) {
      if (!id || id === client.user.id) continue;
      for (const socket of this.userSockets.get(id) || []) {
        const target = this.clients.get(socket);
        if (!target || target.appActive === false || this.voiceRoom(target)?.key !== room.key) continue;
        if (client.blocked?.has(id) || target.blocked?.has(client.user.id)) continue;
        const voice = target.voiceKey === room.key && target.voiceExpiresAt > now ? target.voice : null;
        if (voice?.readyState === WebSocket.OPEN && (voice.bufferedAmount || 0) < 1200) {
          if (!frame) {
            frame = Buffer.alloc(compact ? 401 : 1601);
            frame[0] = room.seat;
            data.copy(frame, 1);
          }
          voice.send(frame);
        } else if (!target.separateVoice && socket.readyState === WebSocket.OPEN && (socket.bufferedAmount || 0) < 2200) {
          if (!legacy) {
            const pcm = compact ? expandVoice(data) : data;
            legacy = JSON.stringify({ type: 'voice_chunk', fromId: client.user.id, pcmBase64: pcm.toString('base64') });
          }
          socket.send(legacy);
        }
      }
    }
  }

  refreshBlocks(user) {
    for (const socket of this.userSockets.get(String(user._id)) || []) {
      const client = this.clients.get(socket);
      if (client) client.blocked = new Set(user.blockedUsers.map(String));
    }
  }

  updateConnectedUser(dbUser) {
    const uid = dbUser._id.toString();
    for (const [, info] of this.clients) {
      if (info && info.user && info.user.id === uid) {
        info.user.username = dbUser.username;
        info.user.displayName = dbUser.displayName;
        info.user.photoUrl = dbUser.photoUrl || '';
        info.user.avatarColor = dbUser.avatarColor || '#FF5722';
        info.user.age = dbUser.age || 0;
        info.user.gender = dbUser.gender || '';
        info.user.profileCompleted = !!dbUser.profileCompleted;
      }
    }
    this.broadcastLobbyState();
  }

  getOnlineUserIds() {
    return new Set(this.userSockets.keys());
  }

  getOnlineUsersList() {
    const seen = new Map();
    for (const [, info] of this.clients) {
      if (info && info.user && !seen.has(info.user.id)) {
        seen.set(info.user.id, {
          id: info.user.id,
          username: info.user.username,
          displayName: info.user.displayName,
          photoUrl: info.user.photoUrl,
          avatarColor: info.user.avatarColor,
          age: info.user.age || 0,
          gender: info.user.gender || '',
          profileCompleted: !!info.user.profileCompleted,
          wins: info.user.wins,
          inRoom: !!info.currentRoomId,
        });
      }
    }
    return Array.from(seen.values());
  }

  getPublicRoomsList(includeNintendo = true) {
    const list = [];
    for (const [, room] of this.rooms) {
      if (includeNintendo || !room.game?.consoleType) list.push(this.serializeRoom(room));
    }
    return list.sort((a, b) => b.createdAt - a.createdAt);
  }

  serializeRoom(room) {
    return {
      id: room.id,
      name: room.name,
      consoleType: room.consoleType || 'sega',
      game: room.game,
      hostId: room.hostId,
      isPrivate: !!room.password,
      chatEnabled: room.chatEnabled !== false,
      voiceEnabled: room.voiceEnabled !== false,
      solo: room.solo === true,
      consoleRound: room.consoleRound,
      status: room.status, // 'waiting' | 'ready' | 'playing'
      nardRound: room.nardRound,
      nardTarget: room.nardTarget,
      nardScore: room.nardState?.score,
      seat1: room.seat1,
      seat2: room.seat2,
      createdAt: room.createdAt,
    };
  }

  getPairKey(uid1, uid2) {
    return [String(uid1), String(uid2)].sort().join('_');
  }

  getPrivateMessages(uid1, uid2) {
    const key = this.getPairKey(uid1, uid2);
    return this.privateMessages.get(key) || [];
  }

  broadcastHokmRoom(roomId, data, excludeWs = null) {
    const room = this.hokmRooms.get(roomId);
    if (!room) return;
    const payload = JSON.stringify(data);
    for (const [ws, info] of this.clients) {
      if (info.currentHokmRoomId === roomId && ws !== excludeWs && ws.readyState === WebSocket.OPEN) {
        ws.send(payload);
      }
    }
  }

  getHokmRoomsList(kind = 'hokm') {
    const list = [];
    for (const room of this.hokmRooms.values()) {
      const game = room.chess ? 'chess' : room.checkers ? 'checkers' : room.domino ? 'domino' : room.dooz ? 'dooz' : room.pasur ? 'pasur' :
        room.mench ? 'mench' : room.spades ? 'spades' : room.shelemRules ? 'shelem' : 'hokm';
      if (game === kind) list.push(this.serializeHokmRoom(room));
    }
    return list.sort((a, b) => b.createdAt - a.createdAt);
  }

  serializeHokmRoom(room) {
    return {
      id: room.id,
      name: room.name,
      hostId: room.hostId,
      targetScore: room.targetScore || 7,
      minLevel: room.minLevel || 0,
      isPrivate: !!room.password,
      chatEnabled: room.chatEnabled !== false,
      voiceEnabled: room.voiceEnabled !== false,
      status: room.status || 'waiting',
      domino: room.domino,
      chess: room.chess,
      checkers: room.checkers,
      dooz: room.dooz,
      pasur: room.pasur,
      mench: room.mench,
      spades: room.spades,
      shelemRules: room.shelemRules,
      teamScore: room.duelGame?.score || room.shelem?.score || room.gameState?.teamScore || [0, 0],
      seats: room.seats,
      createdAt: room.createdAt,
    };
  }

  broadcastLobbyState() {
    const state = {
      type: 'lobby_update',
      rooms: this.getPublicRoomsList(),
      hokmRooms: this.getHokmRoomsList(),
      menchRooms: this.getHokmRoomsList("mench"),
      dominoRooms: this.getHokmRoomsList("domino"),
      chessRooms: this.getHokmRoomsList("chess"),
      checkersRooms: this.getHokmRoomsList("checkers"),
      doozRooms: this.getHokmRoomsList("dooz"),
      pasurRooms: this.getHokmRoomsList("pasur"),
      spadesRooms: this.getHokmRoomsList("spades"),
      shelemRooms: this.getHokmRoomsList("shelem"),
      onlineUsers: this.getOnlineUsersList(),
    };
    const full = JSON.stringify(state);
    const legacy = JSON.stringify({ ...state, rooms: state.rooms.filter(r => !r.game?.consoleType) });
    for (const [socket, client] of this.clients) {
      if (socket.readyState === WebSocket.OPEN) socket.send(client.supportsNintendo ? full : legacy);
    }
  }

  sendDuel(ws, room, seat) {
    this.send(ws, { type:room.chess ? 'chess_state' : room.checkers ? 'checkers_state' : room.domino ? 'domino_state' : room.dooz ? 'dooz_state' : 'pasur_state', roomId:room.id,
      state:room.chess ? Chess.view(room.duelGame) : room.checkers ? Checkers.view(room.duelGame) : room.domino ? Domino.view(room.duelGame, seat) : room.dooz ? Dooz.view(room.duelGame) : Pasur.view(room.duelGame, seat),
      duration:room.duelDuration, remaining:Math.max(0, room.duelDeadline - Date.now()) });
  }

  publishDuel(room) {
    clearTimeout(room.duelTimer);
    const g = room.duelGame;
    const delay = g.winner >= 0 ? 10000 : g.result ? 5500 : room.seats[g.turn].userId ? (room.chess ? 30000 : 15000) : 1600;
    room.duelDuration = delay;
    room.duelDeadline = Date.now() + delay;
    for (const [ws, client] of this.clients) {
      if (client.currentHokmRoomId !== room.id) continue;
      const seat = room.seats.findIndex(s => s.userId === client.user.id);
      if (seat >= 0) this.sendDuel(ws, room, seat);
    }
    const timer = setTimeout(() => {
      if (room.duelTimer !== timer || this.hokmRooms.get(room.id) !== room || room.duelGame !== g) return;
      if (g.winner >= 0) {
        room.duelGame = null;
        for (const seat of room.seats) seat.isReady = false;
        room.status = 'waiting';
        this.broadcastHokmRoom(room.id, { type:'hokm_room_updated', room:this.serializeHokmRoom(room) });
        this.broadcastLobbyState();
        return;
      }
      (room.chess ? Chess : room.checkers ? Checkers : room.domino ? Domino : room.dooz ? Dooz : Pasur).automatic(g);
      this.publishDuel(room);
    }, delay);
    room.duelTimer = timer;
  }

  menchSnapshot(room) {
    return { type: 'mench_state', roomId: room.id, state: room.menchGame,
      remaining: Math.max(0, room.menchDeadline - Date.now()) };
  }

  armMench(room) {
    clearTimeout(room.menchTimer);
    const g = room.menchGame;
    const fast = !room.seats[g.turn].userId || g.auto || (g.die && !g.moves.length);
    const delay = g.winner >= 0 ? 10000 : fast ? 900 : g.die ? 10000 : 15000;
    room.menchDeadline = Date.now() + delay;
    const timer = setTimeout(() => {
      if (room.menchTimer !== timer || this.hokmRooms.get(room.id) !== room || room.menchGame !== g) return;
      if (g.winner >= 0) {
        room.menchGame = null;
        for (const seat of room.seats) seat.isReady = false;
        room.status = 'waiting';
        this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room) });
        this.broadcastLobbyState();
        return;
      }
      Mench.automatic(g);
      this.publishMench(room);
    }, delay);
    room.menchTimer = timer;
  }

  publishMench(room) {
    this.armMench(room);
    this.broadcastHokmRoom(room.id, this.menchSnapshot(room));
  }

  nardSnapshot(room) {
    return { type:'nard_shared_state', roomId:room.id, packet:{
      kind:'state', round:room.nardRound, game:room.nardState, duration:room.nardDuration,
      remaining:Math.max(0,room.nardDeadline-Date.now())
    }};
  }

  armNard(room) {
    clearTimeout(room.nardTimer);
    const game = room.nardState;
    const seat = NardRules.actor(game);
    const player = seat === 0 ? room.seat1 : room.seat2;
    const missed = game.missed[seat];
    const away = this.disconnectTimers.get(player.id)?.roomId === room.id;
    const duration = game.phase === 'won' ? 3200 : missed >= 10 ? 2000 : missed || away ? 3000 : 7000;
    room.nardDuration = duration;
    room.nardDeadline = Date.now()+duration;
    const timer = setTimeout(() => {
      if (room.nardTimer !== timer || this.rooms.get(room.id) !== room ||
          room.status !== 'playing' || room.nardState !== game) return;
      if (game.phase === 'won') return this.publishNard(room,NardRules.nextHand(game));
      if (!game.counted && missed >= 19) {
        this.sendSegaPeer(room,player.id,{type:'room_closed',message:'به دلیل ۲۰ نوبت غیبت از میز خارج شدید.'});
        return this.removeDisconnectedRetroSeat(room,player.id);
      }
      const packet = game.offered ? {kind:'drop'} : game.phase === 'move'
        ? {kind:'move', ...NardRules.bot(game)} : {kind:'roll'};
      this.publishNard(room,NardRules.action(game,packet,()=>randomInt(1,7),true));
    },duration);
    room.nardTimer = timer;
    timer.unref?.();
  }

  publishNard(room,game) {
    room.nardState = game;
    const over = game.phase === 'won' && game.score[game.turn] >= game.target;
    if (over) {
      clearTimeout(room.nardTimer);
      room.status = 'ready';
      room.seat1.ready = room.seat2.ready = false;
      room.nardDeadline = 0;
      room.seat1.endVote = room.seat2.endVote = false;
    } else this.armNard(room);
    this.broadcastRoom(room.id,this.nardSnapshot(room));
    if (game.phase === 'won') {
      const winner = game.turn === 0 ? room.seat1 : room.seat2;
      this.broadcastRoom(room.id,{type:'room_updated', room:this.serializeRoom(room),
        matchWinner:over ? winner.id : undefined, notice:`${winner.displayName} برندهٔ ${over ? 'مسابقه' : 'دست'} شد · ${game.score[0]} – ${game.score[1]}`});
      this.broadcastLobbyState();
    }
  }

  async canContact(sender,target) {
    if (!/^[0-9a-f]{24}$/i.test(target) || sender === target) return false;
    const pair = [sender,target];
    return await User.countDocuments({_id:{$in:pair},blockedUsers:{$nin:pair}}) === 2;
  }

  async onMessage(ws, raw, chat) {
    let msg;
    try {
      msg = JSON.parse(raw.toString());
    } catch {
      return;
    }

    if (!msg || typeof msg.type !== 'string' || msg.type.length > 64 || Array.isArray(msg)) return;
    if (['public_chat','room_chat','hokm_table_chat','private_chat','invite_friend','invite_friend_hokm',
        'share_room_to_lobby','share_hokm_room_to_lobby'].includes(msg.type)) {
      if (chat && !chat(0)) return;
      if (msg.text != null && typeof msg.text !== 'string') return;
    }
    const client = this.clients.get(ws);
    if (!client) return;
    const { user } = client;
    if (['private_chat','invite_friend','invite_friend_hokm'].includes(msg.type)) {
      if (typeof msg.targetUserId !== 'string' || !msg.targetUserId || msg.targetUserId.length>64) return;
      const room = client.currentRoomId, card = client.currentHokmRoomId;
      if (!await this.canContact(user.id,msg.targetUserId) || this.clients.get(ws)!==client ||
          room!==client.currentRoomId || card!==client.currentHokmRoomId) return;
    }


    if (msg.type === 'nard_table') {
      const room = this.rooms.get(client.currentRoomId);
      if (!room || room.id !== msg.roomId || room.game.id !== 'backgammon') return;
      const me = [room.seat1, room.seat2].find(s => s?.id === user.id);
      if (!me) return;
      let notice;
      if (room.status !== 'playing') {
        if (msg.action === 'ready' && typeof msg.value === 'boolean') me.ready = msg.value;
        else if (msg.action === 'kick' && room.hostId === user.id && room.seat2?.id === msg.target && room.seat2) {
          for (const [peer, info] of this.clients) {
            if (info.currentRoomId === room.id && info.user.id === room.seat2.id) {
              info.currentRoomId = null;
              this.send(peer, { type: 'room_closed', message: 'میزبان صندلی شما را آزاد کرد.' });
            }
          }
          room.seat2 = null;
          room.status = 'waiting';
        } else return;
      } else {
        if (msg.round !== room.nardRound || !room.seat2) return;
        const other = me === room.seat1 ? room.seat2 : room.seat1;
        if (msg.action === 'white') notice = `${me.displayName} بازی را واگذار کرد. ${other.displayName} برنده شد.`;
        else if (msg.action === 'red' && typeof msg.value === 'boolean') {
          me.endVote = msg.value;
          if (me.endVote && other.endVote) notice = 'بازی با توافق دو بازیکن پایان یافت.';
        } else return;
        if (notice) {
          room.status = 'ready';
          room.seat1.ready = room.seat2.ready = false;
          clearTimeout(room.nardTimer);
          delete room.nardState;
          room.seat1.endVote = room.seat2.endVote = false;
        }
      }
      this.broadcastRoom(room.id, { type: 'room_updated', room: this.serializeRoom(room), notice,
        matchWinner: notice && msg.action === 'white' ? (me === room.seat1 ? room.seat2 : room.seat1).id : undefined,
        matchDraw: Boolean(notice && msg.action === 'red') });
      this.broadcastLobbyState();
      return;
    }
    if (msg.type === 'nard_shared_action') {
      const room = this.rooms.get(client.currentRoomId);
      if (!room || msg.roomId !== room.id || room.status !== 'playing' || !room.nardState) return;
      const seat = room.seat1?.id === user.id ? 0 : room.seat2?.id === user.id ? 1 : -1;
      if (seat < 0) return;
      const packet = msg.packet || {};
      const game = room.nardState;
      const sync = () => this.send(ws,this.nardSnapshot(room));
      if (packet.kind === 'hello' || seat !== NardRules.actor(game) || game.phase === 'won' ||
          packet.version !== game.version || (client.nardMatch && packet.round !== room.nardRound) ||
          Date.now() >= room.nardDeadline) return sync();
      let next;
      try { next = NardRules.action(game,packet,()=>randomInt(1,7)); }
      catch { return sync(); }
      if (!next) return sync();
      this.publishNard(room,next);
      return;
    }
    if (typeof msg.type === 'string' && msg.type.startsWith('nard_')) return this.backgammon.handle(ws,client,msg);
    switch (msg.type) {
      // ─── PUBLIC LOBBY CHAT ──────────────────────────────────────────────────
      case 'public_chat': {
        const text = (msg.text || '').trim().slice(0, 400);
        if (!text) return;
        const chatItem = {
          id: Date.now().toString(36) + Math.random().toString(36).slice(2, 6),
          senderId: user.id,
          senderName: user.displayName,
          senderUsername: user.username,
          senderPhotoUrl: user.photoUrl || '',
          avatarColor: user.avatarColor,
          text,
          roomInvite: msg.roomInvite || null,
          timestamp: Date.now(),
        };
        this.publicMessages.push(chatItem);
        if (this.publicMessages.length > 60) {
          this.publicMessages.shift();
        }
        this.broadcastAll({ type: 'public_chat_message', message: chatItem });
        break;
      }

      // ─── CREATE ROOM ────────────────────────────────────────────────────────
      case 'create_room': {
        const nard = msg.gameId === 'backgammon';
        const game = nard ? { id:'backgammon', title:'Backgammon', titleFa:'تخته‌نرد', genre:'تخته‌ای', players:'۲ نفره' } :
          (msg.gameId ? findGame(msg.gameId) : SEGA_GAMES[0]);
        if (!game || (game.consoleType && !client.supportsNintendo)) {
          this.send(ws, { type: 'error', message: 'این بازی در این نسخه در دسترس نیست.' });
          return;
        }
        this.leaveCurrentRoom(ws, false);
        const roomId = Math.random().toString(36).substring(2, 7).toUpperCase();
        const password = (msg.password || '').trim();
        const roomName = (msg.roomName || `میز ${user.displayName}`).trim().slice(0, 40);

        const room = {
          id: roomId,
          name: roomName,
          nardTarget: nard ? ([1,3,5,7].includes(msg.targetScore) ? msg.targetScore : 1) : undefined,
          consoleType: nard ? 'backgammon' : (game.consoleType || 'sega'),
          game,
          hostId: user.id,
          password: password || null,
          chatEnabled: msg.chatEnabled !== false,
          voiceEnabled: msg.voiceEnabled !== false,
          status: 'waiting',
          hostRematch: client.rematch,
          seat1: { ...user, ready: true, controller: 1 },
          seat2: null,
          createdAt: Date.now(),
        };

        this.rooms.set(roomId, room);
        client.currentRoomId = roomId;

        this.send(ws, {
          type: 'room_joined',
          room: this.serializeRoom(room),
          myController: 1,
        });
        this.broadcastLobbyState();
        break;
      }

      // ─── JOIN ROOM ──────────────────────────────────────────────────────────
      case 'join_room': {
        const roomId = (msg.roomId || '').trim().toUpperCase();
        const room = this.rooms.get(roomId);
        if (!room) {
          this.send(ws, { type: 'error', message: 'این اتاق دیگر وجود ندارد یا بسته شده است' });
          return;
        }
        if (room.nardTarget > 1 && !client.nardMatch) {
          return this.send(ws, {type:'error', message:'برای مسابقهٔ چنددستی، برنامه را به‌روز کنید.'});
        }
        if (room.solo && room.hostId !== user.id) {
          this.send(ws, { type: 'error', message: 'میزبان در حال بازی تک‌نفره است.' });
          return;
        }
        if ((msg.gameId && msg.gameId !== room.game.id) ||
            (room.game.id.startsWith('md_') && msg.romSha256 !== room.game.sha256)) {
          this.send(ws, { type: 'error', message: 'برای نشستن روی این میز، کارتریج همین نسخه باید آماده باشد.' });
          return;
        }
        if (room.game?.consoleType && !client.supportsNintendo) {
          this.send(ws, { type: 'error', message: 'برای ورود به اتاق نینتندو نسخهٔ بومی جدید را نصب کنید.' });
          return;
        }
        if (room.password && room.password !== (msg.password || '').trim() && room.hostId !== user.id) {
          this.send(ws, { type: 'error', message: 'رمز عبور اتاق نادرست است 🔒' });
          return;
        }

        // Check if already seated in this room
        if (room.seat1 && room.seat1.id === user.id) {
          client.currentRoomId = roomId;
          this.send(ws, { type: 'room_joined', room: this.serializeRoom(room), myController: 1 });
          return;
        }
        if (room.seat2?.id === user.id) {
          client.currentRoomId = roomId;
          this.send(ws, { type: 'room_joined', room: this.serializeRoom(room), myController: 2 });
          return;
        }
        if (room.seat2) {
          this.send(ws, { type: 'error', message: 'ظرفیت این اتاق تکمیل است (۲ از ۲ صندلی پر است)' });
          return;
        }

        this.leaveCurrentRoom(ws, false);
        room.seat2 = { ...user, ready: true, controller: 2 };
        room.consoleRound = room.hostRematch && client.rematch && !room.nardTarget ? (room.roundCounter || 0) : undefined;
        if (!room.nardTarget && room.consoleRound == null) room.seat1.ready = true;
        room.status = 'ready';
        client.currentRoomId = roomId;

        this.send(ws, {
          type: 'room_joined',
          room: this.serializeRoom(room),
          myController: 2,
        });

        this.broadcastRoom(roomId, {
          type: 'room_updated',
          room: this.serializeRoom(room),
        });
        this.broadcastLobbyState();
        break;
      }

      // ─── LEAVE ROOM ─────────────────────────────────────────────────────────
      case 'leave_room': {
        this.leaveCurrentRoom(ws, true);
        this.send(ws, { type: 'room_left' });
        break;
      }

      // ─── INVITE FRIEND TO ROOM ──────────────────────────────────────────────
      case 'invite_friend': {
        const roomId = client.currentRoomId;
        const room = this.rooms.get(roomId);
        if (!room || !msg.targetUserId) return;
        this.notifyUser(msg.targetUserId, {
          type: 'room_invitation',
          fromUser: user,
          room: this.serializeRoom(room),
          password: room.password || '',
        });
        this.send(ws, { type: 'toast', message: 'دعوت‌نامه برای دوست شما ارسال شد 📨' });
        break;
      }

      // ─── SHARE ROOM TO PUBLIC CHAT ──────────────────────────────────────────
      case 'share_room_to_lobby': {
        const roomId = client.currentRoomId;
        const room = this.rooms.get(roomId);
        if (!room) return;
        const chatItem = {
          id: Date.now().toString(36) + Math.random().toString(36).slice(2, 6),
          senderId: user.id,
          senderName: user.displayName,
          senderUsername: user.username,
          senderPhotoUrl: user.photoUrl || '',
          avatarColor: user.avatarColor,
          text: `🎮 منتظر همبازی در «${room.game.titleFa}» هستم! روی دکمه زیر بزنید و روی صندلی ۲ بنشینید:`,
          roomInvite: {
            roomId: room.id,
            gameTitle: room.game.titleFa,
            isPrivate: !!room.password,
          },
          timestamp: Date.now(),
        };
        this.publicMessages.push(chatItem);
        if (this.publicMessages.length > 60) this.publicMessages.shift();
        this.broadcastAll({ type: 'public_chat_message', message: chatItem });
        this.send(ws, { type: 'toast', message: 'میز بازی در چت عمومی لابی به اشتراک گذاشته شد 📢' });
        break;
      }

      // ─── START MULTIPLAYER GAME ─────────────────────────────────────────────
      case 'start_game': {
        const roomId = client.currentRoomId;
        const room = this.rooms.get(roomId);
        if (!room || room.hostId !== user.id || room.status === 'playing') return;
        if (msg.roomId && msg.roomId !== roomId) return;
        const nard = room.game.id === 'backgammon' || room.name.startsWith('تخته‌نرد · ');
        const solo = msg.solo === true;
        if (solo && (nard || room.seat2)) {
          this.send(ws, { type: 'error', message: 'شروع تک‌نفره فقط برای میز کنسول با صندلی دوم خالی ممکن است.' });
          return;
        }
        if (!solo && !room.seat2) {
          this.send(ws, { type: 'error', message: 'هنوز بازیکن دوم روی صندلی ۲ ننشسته است!' });
          return;
        }
        if (!nard && !solo && room.consoleRound != null) {
          if (!room.seat1.ready || !room.seat2.ready) return;
          room.consoleRound = room.roundCounter = room.consoleRound + 1;
        }
        room.solo = solo;
        if (nard) {
          if (!room.seat1.ready || !room.seat2.ready) return;
          room.nardRound = (room.nardRound || 0) + 1;
          room.seat1.endVote = room.seat2.endVote = false;
          room.nardState = NardRules.match(room.nardTarget);
        }
        room.status = 'playing';
        if (nard) this.armNard(room);
        this.broadcastRoom(roomId, {
          type: 'game_started',
          room: this.serializeRoom(room),
        });
        this.broadcastLobbyState();
        break;
      }

      case 'end_console_game':
      case 'console_ready': {
        const room = this.rooms.get(client.currentRoomId);
        if (!room || room.id !== msg.roomId || room.consoleRound == null || room.consoleRound !== msg.round ||
            !room.seat2 || room.solo || room.nardTarget || room.game.id === 'backgammon') return;
        const seat = [room.seat1,room.seat2].find(s=>s.id===user.id);
        if (!seat) return;
        if (msg.type === 'end_console_game') {
          if (room.status !== 'playing') return;
          room.status = 'ready';
          room.seat1.ready = room.seat2.ready = false;
        } else {
          if (room.status !== 'ready' || typeof msg.ready !== 'boolean') return;
          seat.ready = msg.ready;
        }
        this.broadcastRoom(room.id,{type:'room_updated',room:this.serializeRoom(room)});
        this.broadcastLobbyState();
        break;
      }
      case 'end_solo_game': {
        const room = this.rooms.get(client.currentRoomId);
        if (!room || room.id !== msg.roomId || room.hostId !== user.id || !room.solo) return;
        room.solo = false;
        room.status = 'waiting';
        this.broadcastRoom(room.id, { type: 'room_updated', room: this.serializeRoom(room) });
        this.broadcastLobbyState();
        break;
      }

      // ─── IN-ROOM / IN-GAME TEXT CHAT ────────────────────────────────────────
      case 'room_chat': {
        const roomId = client.currentRoomId;
        const room = this.rooms.get(roomId);
        if (!room || !room.chatEnabled) return;
        const text = (msg.text || '').trim().slice(0, 300);
        if (!text) return;
        this.broadcastRoom(roomId, {
          type: 'room_chat_message',
          message: {
            id: Date.now().toString(36),
            senderId: user.id,
            senderName: user.displayName,
            controller: room.hostId === user.id ? 1 : 2,
            text,
            timestamp: Date.now(),
          },
        });
        break;
      }

      case 'pad_input':
      case 'webrtc_signal':
      case 'emu_state':
      case 'request_host_state':
      case 'video_frame':
      case 'audio_frame': {
        const room = this.rooms.get(client.currentRoomId);
        if (!room || room.status !== 'playing' || !room.seat1 || !room.seat2) return;
        if (msg.roomId != null && msg.roomId !== room.id) return;
        const host = user.id === room.seat1.id;
        if (!host && user.id !== room.seat2.id) return;
        const peer = host ? room.seat2.id : room.seat1.id;
        switch (msg.type) {
          case 'pad_input':
            if (Number.isInteger(msg.mask)) this.sendSegaPeer(room, peer, {
              type: 'remote_pad_input', controller: host ? 1 : 2, mask: msg.mask & 0xfff,
              frame: msg.frame || 0, t: msg.t || Date.now(),
            });
            break;
          case 'webrtc_signal':
            this.sendSegaPeer(room, peer, { type: msg.type, fromId: user.id, signal: msg.signal });
            break;
          case 'emu_state':
            if ((host || msg.isManualLoad === true) && typeof msg.stateBase64 === 'string') {
              this.sendSegaPeer(room, peer, {
                type: msg.type, stateBase64: msg.stateBase64, frame: msg.frame || 0,
                isManualLoad: msg.isManualLoad === true, slot: msg.slot || 1, senderName: user.displayName,
              });
            }
            break;
          case 'request_host_state':
            if (!host) this.sendSegaPeer(room, peer, { type: msg.type });
            break;
          case 'video_frame':
            if (host && Number.isSafeInteger(msg.frame) && msg.frame >= 0 &&
                typeof msg.jpegBase64 === 'string' && msg.jpegBase64.length <= 256 * 1024) {
              this.sendSegaPeer(room, peer, { type: msg.type, jpegBase64: msg.jpegBase64, frame: msg.frame }, true);
            }
            break;
          case 'audio_frame':
            if (host && typeof msg.pcmBase64 === 'string' && msg.pcmBase64.length <= 64 * 1024) {
              this.sendSegaPeer(room, peer, { type: msg.type, pcmBase64: msg.pcmBase64 }, true);
            }
            break;
        }
        break;
      }

      case 'voice_chunk': {
        const raw = msg.pcmBase64;
        if (typeof raw === 'string' && raw.length <= 2136) {
          const pcm = Buffer.from(raw, 'base64');
          if (pcm.length && pcm.length <= 1600) this.relayVoice(client, pcm, false);
        }
        break;
      }

      // ─── PLAYER APP FOREGROUND / BACKGROUND PRESENCE (Yellow Away Indicator) ─
      case 'player_app_state': {
        client.appActive = !!msg.isActive;
        const isActive = client.appActive || this.hasHokmSocket(user.id, client.currentHokmRoomId);
        const hokmRoomId = client.currentHokmRoomId;
        if (hokmRoomId) {
          const room = this.hokmRooms.get(hokmRoomId);
          if (room) {
            this.updateHokmPresence(room, user.id, isActive);
          }
        }
        break;
      }

      // ─── SHAHSARA 4-PLAYER HOKM MULTIPLAYER ROOMS ───────────────────────────
      case 'create_hokm_room': {
        const chess = msg.gameType === 'chess';
        if (chess && !client.supportsChess) return;
        const checkers = msg.gameType === 'checkers';
        if (checkers && !client.supportsCheckers) return;
        const domino = msg.gameType === 'domino';
        if (domino && (!client.supportsDomino || !Number.isInteger(msg.targetScore) ||
            msg.targetScore < 1 || msg.targetScore > 999)) {
          return this.send(ws, { type:'error', message:'سقف دومینو باید بین ۱ و ۹۹۹ باشد.' });
        }
        const dooz = msg.gameType === 'dooz' ? msg.mode : undefined;
        if (msg.gameType === 'dooz' && (!client.supportsDooz || !['classic','nine'].includes(dooz))) return;
        const pasur = msg.gameType === 'pasur';
        if (pasur && !client.supportsPasur) return;
        // Older clients send the Hokm hand count in targetScore even on Pasur tables.
        if (pasur && msg.pasurTarget !== undefined &&
            (!Number.isInteger(msg.pasurTarget) || msg.pasurTarget < 1 || msg.pasurTarget > 999)) {
          return this.send(ws, { type:'error', message:'سقف یازده باید بین ۱ و ۹۹۹ باشد.' });
        }
        const mench = msg.gameType === 'mench';
        if (mench && !client.supportsMench) return;
        const spades = msg.gameType === 'spades';
        if (spades && !client.supportsSpades) return;
        let shelemRules;
        if (msg.gameType === 'shelem') {
          try { shelemRules = Shelem.options(msg); }
          catch (err) { return this.send(ws, { type: 'error', message: err.message }); }
        }
        this.leaveCurrentHokmRoom(ws);
        const roomId = 'HK' + Math.random().toString(36).substring(2, 6).toUpperCase();
        const password = (msg.password || '').trim();
        const targetScore = domino ? msg.targetScore : pasur ? (msg.pasurTarget ?? 62) : spades ? ([250, 500, 750].includes(msg.targetScore) ? msg.targetScore : 500)
          : shelemRules?.targetScore || ([1, 3, 5, 7].includes(msg.targetScore) ? msg.targetScore : 7);
        const minLevel = Math.max(0, Math.min(500, parseInt(msg.minLevel, 10) || 0));
        const roomName = (msg.roomName || `میز ${chess ? 'شطرنج' : checkers ? 'چکرز' : domino ? 'دومینو' : dooz ? 'دوز' : pasur ? 'یازده' : mench ? 'منچ' : spades ? 'اسپیدز' : 'حکم'} ${user.displayName}`).trim().slice(0, 40);

        const seats = (chess || checkers || domino || dooz || pasur ? [0, 1] : [0, 1, 2, 3]).map(idx => ({
          seatIndex: idx,
          userId: idx === 0 ? user.id : '',
          displayName: idx === 0 ? user.displayName : '',
          photoUrl: idx === 0 ? (user.photoUrl || '') : '',
          avatarColor: idx === 0 ? (user.avatarColor || '#2563EB') : '#2563EB',
          isBot: false,
          isConnected: true,
          botRoundsPlayed: 0,
          isReady: idx === 0,
          level: Math.max(1, (user.wins || 0) + 1),
        }));

        const room = {
          id: roomId,
          name: roomName,
          hostId: user.id,
          targetScore,
          minLevel,
          password: password || null,
          chatEnabled: msg.chatEnabled !== false,
          voiceEnabled: msg.voiceEnabled !== false,
          status: 'waiting',
          seats,
          lastJoinOrder: 0,
          chess,
          checkers,
          domino,
          dooz,
          pasur,
          mench,
          spades,
          shelemRules,
          gameState: null,
          createdAt: Date.now(),
        };

        this.hokmRooms.set(roomId, room);
        client.currentHokmRoomId = roomId;

        this.send(ws, {
          type: 'hokm_room_joined',
          room: this.serializeHokmRoom(room),
          mySeat: 0,
          quickStart: msg.quickStart === true,
        });
        this.broadcastLobbyState();
        break;
      }

      case 'join_hokm_room': {
        const roomId = (msg.roomId || '').trim().toUpperCase();
        const room = this.hokmRooms.get(roomId);
        if (!room) {
          this.send(ws, { type: 'error', message: 'این میز بسته شده است' });
          return;
        }
        if (room.chess && !client.supportsChess) return this.send(ws, {type:'error', message:'برای شطرنج نسخهٔ جدید را نصب کنید.'});
        if (room.checkers && !client.supportsCheckers) return this.send(ws, {type:'error', message:'برای چکرز نسخهٔ جدید را نصب کنید.'});
        if (room.domino && !client.supportsDomino) {
          return this.send(ws, { type:'error', message:'برای دومینو نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.dooz && !client.supportsDooz) {
          return this.send(ws, { type:'error', message:'برای دوز نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.pasur && !client.supportsPasur) {
          return this.send(ws, { type:'error', message:'برای یازده نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.mench && !client.supportsMench) {
          return this.send(ws, { type: 'error', message: 'برای منچ نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.spades && !client.supportsSpades) {
          return this.send(ws, { type: 'error', message: 'برای بازی اسپیدز نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.shelemRules && !client.supportsShelem) {
          return this.send(ws, { type: 'error', message: 'برای بازی شلم نسخهٔ جدید باشگاه را نصب کنید.' });
        }
        if (room.password && room.password !== (msg.password || '').trim() && !room.seats.some(s => s.userId === user.id)) {
          this.send(ws, { type: 'error', message: `رمز میز خصوصی ${room.chess ? 'شطرنج' : room.checkers ? 'چکرز' : room.domino ? 'دومینو' : room.dooz ? 'دوز' : room.pasur ? 'یازده' : room.mench ? 'منچ' : room.spades ? 'اسپیدز' : 'حکم'} نادرست است 🔒` });
          return;
        }

        this.setHokmPresence(room, user.id, client.appActive !== false);
        if (!this.hokmRooms.has(roomId)) return;
        const existingSeat = room.seats.find(s => s.userId === user.id);
        if (existingSeat) {
          client.currentHokmRoomId = roomId;
          this.send(ws, {
            type: 'hokm_room_joined',
            room: this.serializeHokmRoom(room),
            mySeat: existingSeat.seatIndex,
            gameState: room.gameState,
          });
          if (room.duelGame) this.sendDuel(ws, room, existingSeat.seatIndex);
          if (room.menchGame) this.send(ws, this.menchSnapshot(room));
          if (room.shelem) this.sendShelem(ws, room, existingSeat.seatIndex);
          if (room.gameState) this.sendConcessionOffer(ws, room, existingSeat.seatIndex);
          return;
        }

        if (room.duelGame?.winner >= 0 || room.menchGame?.winner >= 0 || room.gameState?.phase === 'GAME_OVER' || room.shelem?.result?.over || room.shelem?.phase === 'ended') {
          this.send(ws, { type: 'error', message: 'بازی تمام شده است. چند لحظه دیگر وارد میز شوید.' });
          return;
        }
        const preferred = typeof msg.preferredSeat === 'number' ? msg.preferredSeat : -1;
        const emptySeat = preferred !== -1
          ? room.seats.find(s => s.seatIndex === preferred && !s.userId)
          : room.seats.find(s => !s.userId);

        if (!emptySeat) {
          this.send(ws, { type: 'error', message: 'این صندلی دیگر آزاد نیست.' });
          return;
        }

        this.leaveCurrentHokmRoom(ws);
        emptySeat.joinOrder = ++room.lastJoinOrder;
        emptySeat.userId = user.id;
        emptySeat.displayName = user.displayName;
        emptySeat.photoUrl = user.photoUrl || '';
        emptySeat.avatarColor = user.avatarColor || '#2563EB';
        emptySeat.isBot = false;
        emptySeat.isConnected = true;
        emptySeat.isReady = true;
        emptySeat.level = Math.max(1, (user.wins || 0) + 1);

        if (room.menchGame?.turn === emptySeat.seatIndex) this.armMench(room);
        if (room.shelem) this.resetShelemSeat(room, emptySeat.seatIndex);
        if (room.gameState) this.replaceGameSeat(room, emptySeat);
        client.currentHokmRoomId = roomId;

        this.send(ws, {
          type: 'hokm_room_joined',
          room: this.serializeHokmRoom(room),
          gameState: room.gameState,
          mySeat: emptySeat.seatIndex,
        });
        this.broadcastHokmRoom(roomId, {
          type: 'hokm_room_updated',
          room: this.serializeHokmRoom(room),
          notice: `${user.displayName} روی صندلی ${emptySeat.seatIndex + 1} نشست.`,
        }, ws);
        if (room.duelGame) {
          if (!room.duelGame.result && room.duelGame.turn === emptySeat.seatIndex) this.publishDuel(room);
          else this.sendDuel(ws, room, emptySeat.seatIndex);
        }
        if (room.menchGame) this.broadcastHokmRoom(roomId, this.menchSnapshot(room));
        if (room.shelem) this.publishShelem(room);
        if (room.gameState) {
          this.broadcastHokmRoom(roomId, { type: 'hokm_state_sync', gameState: room.gameState }, ws);
          this.broadcastConcessionFlags(room);
        }
        this.broadcastLobbyState();
        break;
      }

      case 'switch_hokm_seat': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room || room.status === 'playing') return;
        const targetIdx = parseInt(msg.targetSeat, 10);
        if (isNaN(targetIdx) || targetIdx < 0 || targetIdx >= room.seats.length) return;
        const currentSeat = room.seats.find(s => s.userId === user.id);
        const targetSeat = room.seats[targetIdx];
        if (!currentSeat || !targetSeat || targetSeat.userId) return;

        targetSeat.joinOrder = currentSeat.joinOrder || 0;
        targetSeat.isConnected = currentSeat.isConnected;
        targetSeat.userId = currentSeat.userId;
        targetSeat.displayName = currentSeat.displayName;
        targetSeat.photoUrl = currentSeat.photoUrl;
        targetSeat.avatarColor = currentSeat.avatarColor;
        targetSeat.isReady = currentSeat.isReady;
        targetSeat.level = currentSeat.level;

        currentSeat.userId = '';
        currentSeat.displayName = '';
        currentSeat.photoUrl = '';
        currentSeat.isReady = false;

        this.send(ws, {
          type: 'hokm_room_joined',
          room: this.serializeHokmRoom(room),
          mySeat: targetIdx,
        });
        this.broadcastHokmRoom(roomId, {
          type: 'hokm_room_updated',
          room: this.serializeHokmRoom(room),
        }, ws);
        this.broadcastLobbyState();
        break;
      }

      case 'toggle_hokm_ready': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room || room.status !== 'waiting') return;
        const seat = room.seats.find(s => s.userId === user.id);
        if (!seat) return;
        seat.isReady = !seat.isReady;
        this.broadcastHokmRoom(roomId, {
          type: 'hokm_room_updated',
          room: this.serializeHokmRoom(room),
        });
        break;
      }

      case 'share_hokm_room_to_lobby': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room) return;
        const chatItem = {
          id: Date.now().toString(36) + Math.random().toString(36).slice(2, 6),
          senderId: user.id,
          senderName: user.displayName,
          senderUsername: user.username,
          senderPhotoUrl: user.photoUrl || '',
          avatarColor: user.avatarColor,
          text: room.chess ? `منتظر حریف در میز شطرنج (کد: ${room.id}) هستم!` : room.checkers ? `منتظر حریف در میز چکرز (کد: ${room.id}) هستم!` : room.domino ? `منتظر حریف در میز دومینو (کد: ${room.id}) هستم!` : room.dooz ? `منتظر حریف در میز دوز (کد: ${room.id}) هستم!` : room.pasur ? `منتظر حریف در میز یازده (کد: ${room.id}) هستم!` : room.mench ? `🎲 منتظر شما در میز منچ (کد: ${room.id}) هستم!` : `🃏 منتظر یار و حریف در میز «${room.spades ? "اسپیدز" : room.shelemRules ? "شلم" : "حکم"} ${room.targetScore}» (کد: ${room.id}) هستم!`,
          roomInvite: {
            roomId: room.id,
            gameTitle: room.chess ? 'شطرنج' : room.checkers ? 'چکرز' : room.domino ? `دومینو ${room.targetScore} امتیازی` : room.dooz ? (room.dooz === 'nine' ? 'دوز ۹ مهره‌ای' : 'دوز سه‌درسه') : room.pasur ? `یازده ${room.targetScore} امتیازی` : room.mench ? 'منچ' : room.spades ? `اسپیدز ${room.targetScore} امتیازی` : room.shelemRules ? `شلم ${room.targetScore} امتیازی` : `حکم ${room.targetScore} دستی`,
            isPrivate: !!room.password,
          },
          timestamp: Date.now(),
        };
        this.publicMessages.push(chatItem);
        if (this.publicMessages.length > 60) this.publicMessages.shift();
        this.broadcastAll({ type: 'public_chat_message', message: chatItem });
        this.send(ws, { type: 'toast', message: `میز ${room.chess ? 'شطرنج' : room.checkers ? 'چکرز' : room.domino ? 'دومینو' : room.dooz ? 'دوز' : room.pasur ? 'یازده' : room.mench ? 'منچ' : room.spades ? 'اسپیدز' : 'حکم'} در چت عمومی باشگاه به اشتراک گذاشته شد 📢` });
        break;
      }

      case 'shelem_action': {
        const room = this.hokmRooms.get(client.currentHokmRoomId);
        const g = room?.shelem;
        const seat = room?.seats.find(s => s.userId === user.id);
        if (!g || !seat || msg.gameId !== g.id) return;
        const isFlag = msg.action === 'white' || msg.action === 'red';
        const sameRoundFlag = isFlag && msg.round === g.round && typeof msg.raised === 'boolean';
        if (msg.version !== g.version && !sameRoundFlag) return this.sendShelem(ws, room, seat.seatIndex);
        if (sameRoundFlag && g[msg.action].includes(seat.seatIndex) === msg.raised) {
          return this.sendShelem(ws, room, seat.seatIndex);
        }
        try { Shelem.act(g, seat.seatIndex, msg); }
        catch (err) { return this.send(ws, { type: 'error', message: err.message }); }
        if (!isFlag) room.missed[seat.seatIndex] = 0;
        this.publishShelem(room);
        break;
      }
      case 'chess_action':
      case 'checkers_action':
      case 'domino_action':
      case 'dooz_action':
      case 'pasur_action': {
        const room = this.hokmRooms.get(client.currentHokmRoomId);
        const g = room?.duelGame;
        if (!g || room.id !== msg.roomId || g.match !== msg.match || g.version !== msg.version ||
            room.seats[g.turn].userId !== user.id || Date.now() >= room.duelDeadline) return;
        if (msg.type !== (room.chess ? 'chess_action' : room.checkers ? 'checkers_action' : room.domino ? 'domino_action' : room.dooz ? 'dooz_action' : 'pasur_action')) return;
        const changed = room.chess ? Chess.play(g,msg.from,msg.to,msg.promotion) : room.checkers ? Checkers.play(g,msg.from,msg.to) : room.domino ? Domino.play(g, msg.tile, msg.side) : room.dooz ? Dooz.play(g, msg.from, msg.to) : Pasur.play(g, msg.card, msg.take);
        if (changed) this.publishDuel(room);
        break;
      }
      case 'mench_action': {
        const room = this.hokmRooms.get(client.currentHokmRoomId);
        const g = room?.menchGame;
        if (!g || room.id !== msg.roomId || g.match !== msg.match || g.version !== msg.version ||
            room.seats[g.turn].userId !== user.id || Date.now() >= room.menchDeadline) return;
        const changed = msg.action === 'roll' ? Mench.roll(g)
          : msg.action === 'move' && g.moves.length && Mench.advance(g, msg.piece);
        if (changed) this.publishMench(room);
        break;
      }
      case 'start_hokm_game': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        const game = msg.gameState;
        if (!room || room.hostId !== user.id || room.status !== 'waiting') return;
        if (room.chess || room.checkers || room.domino || room.dooz || room.pasur) {
          if (room.seats.some(s => s.userId && !s.isReady)) return;
          room.status = 'playing';
          const opener = room.seats.findIndex(s => s.userId === user.id);
          room.duelGame = room.chess ? Chess.start(opener) : room.checkers ? Checkers.start(opener) : room.domino ? Domino.start(room.targetScore) : room.dooz ? Dooz.start(opener, room.dooz) : Pasur.start(opener, room.targetScore);
          this.broadcastHokmRoom(room.id, { type:'hokm_room_updated', room:this.serializeHokmRoom(room) });
          this.publishDuel(room);
          this.broadcastLobbyState();
          return;
        }
        if (room.mench) {
          if (room.seats.some(s => s.userId && !s.isReady)) return;
          room.status = 'playing';
          room.menchGame = Mench.start(room.seats.findIndex(s => s.userId === user.id));
          this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room) });
          this.publishMench(room);
          this.broadcastLobbyState();
          return;
        }
        if (room.shelemRules) {
          if (room.seats.some(s => s.userId && !s.isReady)) return;
          room.status = 'playing';
          room.shelem = Shelem.start(room.shelemRules, room.seats.find(s => s.userId === user.id).seatIndex);
          room.missed = [0,0,0,0];
          this.publishShelem(room);
          this.broadcastLobbyState();
          return;
        }
        if (!game || game.roomId !== roomId || !Array.isArray(game.players)) return;
        if (Boolean(room.spades) !== Boolean(game.spades)) return;
        if (room.spades && (game.phase !== 'BIDDING' || game.targetScore !== room.targetScore ||
            game.trumpSuit !== 'spade' || game.spades.bids?.length !== 4)) return;
        const canStart = room.seats.every(seat => {
          const player = game.players.find(p => p.seatIndex === seat.seatIndex);
          if (!player) return false;
          return seat.userId ? seat.isReady && seat.userId === player.userId : player.isBot;
        });
        if (!canStart) {
          this.send(ws, { type: 'error', message: 'برای شروع، همهٔ بازیکنان حاضر باید آماده باشند.' });
          return;
        }
        game.matchId ||= require('node:crypto').randomUUID();
        room.status = 'playing';
        room.concededHand = -1;
        room.concessionOffers = null;
        room.gameState = game;
        this.armHokmTurnGuard(room, game);
        for (const seat of room.seats) {
          if (seat.userId && seat.isConnected === false) this.setHokmPresence(room, seat.userId, false);
        }
        this.broadcastHokmRoom(roomId, {
          type: 'hokm_game_started',
          room: this.serializeHokmRoom(room),
          gameState: game,
        });
        this.broadcastLobbyState();
        break;
      }

      case 'hokm_state_sync': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        const game = msg.gameState;
        if (room?.status !== 'playing' || !room.gameState || game?.roomId !== roomId) return;
        if (room.turnGuard && Date.now() >= room.turnGuard.until) {
          this.expireCardSeat(room, room.turnGuard.userId);
          return;
        }
        const active = room.gameState;
        if (active.phase === 'GAME_OVER' || (game.matchId && game.matchId !== active.matchId)) return;
        const membersMatch = game.players?.length === active.players.length &&
          active.players.every(p => game.players.some(n => p.seatIndex === n.seatIndex &&
            p.userId === n.userId && p.isBot === n.isBot));
        if (Boolean(room.spades) !== Boolean(game.spades) ||
            (room.spades && (game.trumpSuit !== 'spade' || game.targetScore !== room.targetScore ||
              !Array.isArray(game.spades.bids) || game.spades.bids.length !== 4 ||
              game.spades.bids.some(n => !Number.isInteger(n) || n < (game.phase === 'BIDDING' || game.phase === 'GAME_OVER' ? -1 : 0) || n > 13))) ||
            !membersMatch || game.adminSeatIndex !== active.adminSeatIndex ||
            (game.rosterVersion != null && game.rosterVersion !== (active.rosterVersion || 0)) ||
            (msg.baseVersion != null && msg.baseVersion !== active.stateVersion)) {
          this.send(ws, { type: 'hokm_state_sync', gameState: active });
          return;
        }
        game.rosterVersion = active.rosterVersion || 0;
        if (game.gameResult?.reason === 'PLAYER_EXIT') {
          this.removeHokmSeat(room, user.id);
          return;
        }
        // Older clients omit the match ID when serializing updates.
        if (active.matchId) game.matchId = active.matchId;
        // A late tap or timeout must not reopen an already conceded hand.
        if (game.lastHandResult?.conceded || game.handsPlayed < active.handsPlayed ||
            (room.concededHand === active.handsPlayed && active.phase === 'HAND_COMPLETE' &&
             !(game.phase === (room.spades ? 'BIDDING' : 'SELECTING_TRUMP') && game.handsPlayed === active.handsPlayed + 1 &&
               game.teamScore?.every((score, i) => score === active.teamScore[i]) &&
               game.hakemSeatIndex === active.hakemSeatIndex))) {
          this.send(ws, { type: 'hokm_state_sync', gameState: active });
          return;
        }
        if (game.phase === 'GAME_OVER' && game.gameResult?.reason === 'BOT_TIMEOUT') {
          const loser = game.players.find(p => p.seatIndex === game.gameResult.loserSeatIndex);
          const turn = active.phase === 'SELECTING_TRUMP' ? active.hakemSeatIndex : active.currentTurnSeatIndex;
          if (loser && !loser.isBot && loser.seatIndex === turn && loser.botRoundsPlayed >= 20 &&
              active.players[turn].botRoundsPlayed >= 19 &&
              (user.id === loser.userId || user.id === active.players[active.adminSeatIndex].userId)) {
            this.expireCardSeat(room, loser.userId);
          } else this.send(ws, { type: 'hokm_state_sync', gameState: active });
          return;
        }
        for (const p of game.players) p.isConnected = active.players[p.seatIndex].isConnected;
        this.publishHokmGame(room, game, ws);
        break;
      }

      case 'hokm_hand_offer':
        this.handleHandOffer(this.hokmRooms.get(client.currentHokmRoomId), user.id, msg, ws);
        break;

      case 'hokm_table_chat': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room || !room.chatEnabled) return;
        const text = (msg.text || '').trim().slice(0, 240);
        if (!text) return;
        const seat = room.seats.find(s => s.userId === user.id);
        const seatIndex = seat ? seat.seatIndex : (msg.seatIndex || 0);
        this.broadcastHokmRoom(roomId, {
          type: 'hokm_table_chat_message',
          message: {
            id: Date.now().toString(36),
            senderId: user.id,
            senderName: user.displayName,
            senderPhotoUrl: user.photoUrl || '',
            avatarColor: user.avatarColor,
            controller: seatIndex,
            text,
            timestamp: Date.now(),
          },
        });
        break;
      }

      case 'leave_hokm_room': {
        this.leaveCurrentHokmRoom(ws);
        this.send(ws, { type: 'hokm_room_left' });
        break;
      }

      case 'kick_hokm_player': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room || room.hostId !== user.id || room.status === 'playing') return;
        const targetUserId = (msg.targetUserId || '').trim();
        if (!targetUserId || targetUserId === user.id) return;

        const seat = room.seats.find(s => s.userId === targetUserId);
        if (!seat) return;
        const kickedName = seat.displayName || 'بازیکن';
        seat.userId = '';
        seat.displayName = '';
        seat.photoUrl = '';
        seat.isReady = false;

        // Clear currentHokmRoomId on kicked user's sockets & notify them
        for (const [kWs, info] of this.clients) {
          if (info && info.user && info.user.id === targetUserId && info.currentHokmRoomId === roomId) {
            info.currentHokmRoomId = null;
            this.send(kWs, {
              type: 'hokm_room_closed',
              message: 'شما توسط سازنده میز از اتاق اخراج شدید.',
            });
          }
        }

        this.broadcastHokmRoom(roomId, {
          type: 'hokm_room_updated',
          room: this.serializeHokmRoom(room),
          notice: `${kickedName} توسط مدیر میز اخراج شد.`,
        });
        this.broadcastLobbyState();
        break;
      }

      case 'invite_friend_hokm': {
        const roomId = client.currentHokmRoomId;
        const room = this.hokmRooms.get(roomId);
        if (!room || !msg.targetUserId) return;
        this.notifyUser(msg.targetUserId, {
          type: 'hokm_room_invitation',
          fromUser: user,
          room: this.serializeHokmRoom(room),
          password: room.password || '',
        });
        this.send(ws, { type: 'toast', message: `دعوت‌نامه میز ${room.chess ? 'شطرنج' : room.checkers ? 'چکرز' : room.domino ? 'دومینو' : room.dooz ? 'دوز' : room.pasur ? 'یازده' : room.mench ? 'منچ' : room.spades ? 'اسپیدز' : 'حکم'} برای دوست شما ارسال شد 📨` });
        break;
      }

      case 'private_chat': {
        const targetUserId = (msg.targetUserId || '').trim();
        const text = (msg.text || '').trim().slice(0, 400);
        if (!targetUserId || !text) return;
        const dm = {
          id: Date.now().toString(36) + Math.random().toString(36).slice(2, 6),
          senderId: user.id,
          senderName: user.displayName,
          senderPhotoUrl: user.photoUrl || '',
          avatarColor: user.avatarColor,
          targetUserId,
          text,
          timestamp: Date.now(),
        };
        const key = this.getPairKey(user.id, targetUserId);
        if (!this.privateMessages.has(key)) {
          if (this.privateMessages.size >= 1000) this.privateMessages.delete(this.privateMessages.keys().next().value);
          this.privateMessages.set(key, []);
        }
        const list = this.privateMessages.get(key);
        list.push(dm);
        if (list.length > 80) list.shift();

        this.sendToUser(user.id, { type: 'private_chat_message', message: dm });
        if (targetUserId !== user.id) {
          this.notifyUser(targetUserId, { type: 'private_chat_message', message: dm });
        }
        break;
      }
    }
  }

  leaveCurrentRoom(ws, broadcast = true) {
    const client = this.clients.get(ws);
    if (!client || !client.currentRoomId) return;
    const roomId = client.currentRoomId;
    client.currentRoomId = null;
    const room = this.rooms.get(roomId);
    if (!room) return;

    const userId = client.user.id;
    if (room.nardTarget && room.status === 'playing') {
      this.removeDisconnectedRetroSeat(room,userId);
      return;
    }
    if (room.hostId === userId) {
      // Host left -> notify guest and close room (or promote guest)
      this.broadcastRoom(roomId, {
        type: 'room_closed',
        message: 'میزبان اتاق را ترک کرد و میز بسته شد.',
      }, ws);
      for (const [, info] of this.clients) {
        if (info.currentRoomId === roomId) {
          info.currentRoomId = null;
        }
      }
      this.rooms.delete(roomId);
    } else if (room.seat2 && room.seat2.id === userId) {
      room.seat2 = null;
      room.status = 'waiting';
      this.broadcastRoom(roomId, {
        type: 'room_updated',
        room: this.serializeRoom(room),
        notice: `${client.user.displayName} صندلی ۲ را ترک کرد.`,
      }, ws);
    }

    if (broadcast) {
      this.broadcastLobbyState();
    }
  }

  resetShelemSeat(room, index) {
    room.shelem.red = room.shelem.red.filter(i => i !== index);
    room.shelem.white = room.shelem.white.filter(i => i !== index);
    room.shelem.version++;
    room.missed[index] = 0;
  }

  sendShelem(ws, room, seat) {
    this.send(ws, { type: 'shelem_state', room: this.serializeHokmRoom(room), mySeat: seat,
      state: { ...Shelem.view(room.shelem, seat), missed: [...room.missed],
        turnTimeoutMs: room.shelemClock?.duration, turnRemainingMs: Math.max(0,(room.shelemClock?.until || 0)-Date.now()) } });
  }

  publishShelem(room) {
    const g = room.shelem;
    g.idleRed = room.missed.flatMap((missed,seat) => missed >= 10 ? [seat] : []);
    const turnSeat = room.seats[g.turn];
    const whiteBot = g.white.map(i => (i + 2) % 4).find(i => !room.seats[i].userId && !g.white.includes(i));
    const reply = ['play','trick'].includes(g.phase) && whiteBot !== undefined;
    const clockKey = [g.id, g.round, g.phase, g.turn, g.bid, g.table.length, g.tricks.join(','), turnSeat.userId, turnSeat.isConnected].join('/');
    if (room.shelemClock?.key !== clockKey) {
      const missed = room.missed[g.turn];
      const away = missed > 0 || !turnSeat.isConnected;
      const base = missed >= 10 || (away && g.red.includes(g.turn)) ? 2000 : away ? 3000 : 7000;
      const duration = !turnSeat.userId ? 800 : base + (g.phase === 'bid' ? 8000 : g.phase === 'exchange' ? 13000 : 0);
      room.shelemClock = { key: clockKey, duration, until: Date.now() + duration };
    }
    for (const [ws, client] of this.clients) {
      if (client.currentHokmRoomId !== room.id) continue;
      const seat = room.seats.find(s => s.userId === client.user.id);
      if (seat) this.sendShelem(ws, room, seat.seatIndex);
    }
    const key = clockKey + '/' + (reply ? whiteBot : '');
    if (room.shelemTimerKey === key) return;
    clearTimeout(room.shelemTimer);
    room.shelemTimerKey = key;
    const delay = g.phase === 'result' ? 3500 : g.phase === 'ended' ? 50 : reply || g.phase === 'trick' ? 1100 :
      Math.max(0,room.shelemClock.until-Date.now());
    room.shelemTimer = setTimeout(() => {
      if (this.hokmRooms.get(room.id) !== room || room.shelem !== g || room.shelemTimerKey !== key) return;
      room.shelemTimerKey = null;
      if (g.phase === 'ended' || g.result?.over) {
        room.shelem = null;
        room.status = 'waiting';
        for (const s of room.seats) s.isReady = false;
        this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room) });
        this.broadcastLobbyState();
        return;
      }
      if (reply) Shelem.act(g, whiteBot, { action: 'white' });
      else if (g.phase === 'trick') { Shelem.collect(g); g.version++; }
      else if (g.phase === 'result') { Shelem.deal(g, Shelem.nextSeat(g.opener)); g.version++; }
      else {
        if (turnSeat.userId && ++room.missed[g.turn] >= 20) return this.expireCardSeat(room, turnSeat.userId);
        Shelem.act(g, g.turn, Shelem.bot(g));
      }
      this.publishShelem(room);
    }, delay);
    if (g.phase === 'result') this.broadcastLobbyState();
  }

  publishHokmGame(room, game, excludeWs = null) {
    if (room.gameState?.handsPlayed !== game.handsPlayed ||
        !['SELECTING_TRUMP', 'PLAYING', 'TRICK_COMPLETE'].includes(game.phase)) room.concessionOffers = null;
    const scoreChanged = game.teamScore?.some((n, i) => n !== room.gameState?.teamScore?.[i]);
    room.gameState = game;
    if (scoreChanged) this.broadcastLobbyState();
    this.broadcastHokmRoom(room.id, { type: 'hokm_state_sync', gameState: game }, excludeWs);
    if (game.phase !== 'GAME_OVER') {
      this.armHokmTurnGuard(room, game);
      return;
    }
    if (room.turnGuard) clearTimeout(room.turnGuard.timer);
    room.turnGuard = null;
    const returnToSeats = () => {
      if (this.hokmRooms.get(room.id) !== room || room.gameState !== game) return;
      room.status = 'waiting';
      room.gameState = null;
      for (const seat of room.seats) seat.isReady = false;
      this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room) });
      this.broadcastLobbyState();
    };
    if (game.gameResult?.reason === 'SCORE_REACHED') setTimeout(returnToSeats, 3800);
    else returnToSeats();
  }

  replaceGameSeat(room, seat) {
    const game = room.gameState;
    const index = seat.seatIndex;
    game.players[index] = seat.userId ? { ...seat, botRoundsPlayed: 0 } : {
      ...seat, userId: `bot_${room.id}_${index}`, displayName: 'ربات', isBot: true,
      isReady: true, isConnected: true, botRoundsPlayed: 0
    };
    game.voteEndSeats = (game.voteEndSeats || []).filter(i => i !== index);
    const team = index % 2;
    const offer = room.concessionOffers?.[team];
    if (offer?.seat === index) room.concessionOffers[team] = null;
    else if (offer && !seat.userId) this.scheduleBotHandOffer(room, team, offer);
    game.rosterVersion = (game.rosterVersion || 0) + 1;
    this.selectHokmDriver(room);
    this.armHokmTurnGuard(room, game);
  }

  selectHokmDriver(room) {
    const game = room.gameState;
    if (!game || game.phase === 'GAME_OVER') return;
    const current = room.seats[game.adminSeatIndex];
    if (current?.userId && current.isConnected) return;
    const next = room.seats.find(s => s.userId && s.isConnected) || room.seats.find(s => s.userId);
    if (next && next.seatIndex !== game.adminSeatIndex) {
      game.adminSeatIndex = next.seatIndex;
      game.rosterVersion = (game.rosterVersion || 0) + 1;
    }
  }

  earliestCardPlayer(room, excludeId) {
    return room.seats.filter(s => s.userId && s.userId !== excludeId && this.hasHokmSocket(s.userId, room.id, true))
      .sort((a,b) => (a.joinOrder || 0) - (b.joinOrder || 0))[0];
  }

  recordTableDeparture(userId) {
      User.findByIdAndUpdate(userId, { $inc: { hokmPoints: -1 } }, { new: true }).select('hokmPoints').lean().exec()
        .then(updated => {
          if (updated) this.sendToUser(userId, { type: 'hokm_points', points: updated.hokmPoints });
        })
        .catch(() => require('../log')('error','departure_failed'));
  }

  expireCardSeat(room, userId) {
    const seat = room.seats.find(s => s.userId === userId);
    if (!seat || this.hokmRooms.get(room.id) !== room) return;
    this.removeHokmSeat(room, userId, null, !room.chess && !room.checkers && !room.domino && !room.dooz && !room.pasur && !room.mench && !seat.isConnected && room.status === 'playing');
  }

  removeHokmSeat(room, userId, leavingSocket = null, endMatch = false) {
    const seat = room.seats.find(s => s.userId === userId);
    if (!seat) return;
    const name = seat.displayName;
    const playing = room.status === 'playing' && !(room.duelGame?.winner >= 0) && !(room.menchGame?.winner >= 0) && room.gameState?.phase !== 'GAME_OVER' && !room.shelem?.result?.over && room.shelem?.phase !== 'ended';
    clearTimeout(room.absences?.get(userId)?.timer);
    room.absences?.delete(userId);
    Object.assign(seat, { userId: '', displayName: '', photoUrl: '', isBot: false,
      isReady: false, isConnected: false, botRoundsPlayed: 0, level: 1 });
    if (playing && !room.chess && !room.checkers && !room.domino && !room.dooz && !room.pasur && !room.mench) this.recordTableDeparture(userId);
    for (const [ws, info] of this.clients) {
      if (info.currentHokmRoomId !== room.id || info.user.id !== userId) continue;
      info.currentHokmRoomId = null;
      if (ws !== leavingSocket) this.send(ws, { type: 'hokm_room_closed', message: 'صندلی شما در میز آزاد شد.' });
    }
    if (endMatch) {
      clearTimeout(room.turnGuard?.timer);
      clearTimeout(room.shelemTimer);
      room.turnGuard = room.shelem = room.shelemTimerKey = room.shelemClock = room.gameState = null;
      room.concessionOffers = null;
      room.status = 'waiting';
      for (const other of room.seats) other.isReady = false;
    }
    const next = this.earliestCardPlayer(room, userId) || room.seats.find(s => s.userId);
    if (next && !this.hasHokmSocket(next.userId, room.id, true) && room.seats.filter(s => s.userId).length === 1 && room.absences?.has(next.userId)) {
      this.removeHokmSeat(room, next.userId);
      return;
    }
    if (!next) {
      clearTimeout(room.turnGuard?.timer);
      clearTimeout(room.shelemTimer);
      clearTimeout(room.duelTimer);
      clearTimeout(room.menchTimer);
      this.hokmRooms.delete(room.id);
    } else {
      if (room.hostId === userId) room.hostId = next.userId;
      if (playing && room.duelGame?.turn === seat.seatIndex && !room.duelGame.result) this.publishDuel(room);
      if (playing && room.menchGame?.turn === seat.seatIndex) this.publishMench(room);
      if (playing && room.gameState) this.replaceGameSeat(room, seat);
      if (room.shelem) this.resetShelemSeat(room, seat.seatIndex);
      this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room),
        notice: endMatch ? `مهلت بازگشت ${name} تمام شد و بازی پایان یافت.` : `${name} میز را ترک کرد.` });
      if (room.shelem) this.publishShelem(room);
      if (playing && room.gameState) {
        this.broadcastHokmRoom(room.id, { type: 'hokm_state_sync', gameState: room.gameState });
        this.broadcastConcessionFlags(room);
      }
    }
    this.broadcastLobbyState();
  }

  hasHokmSocket(userId, roomId, includeBackground = false) {
    for (const ws of this.userSockets.get(userId) || []) {
      const info = this.clients.get(ws);
      if (info?.currentHokmRoomId === roomId && (includeBackground || info.appActive !== false)) return true;
    }
    return false;
  }

  armHokmTurnGuard(room, game) {
    const turn = game.phase === 'SELECTING_TRUMP' ? game.hakemSeatIndex : game.currentTurnSeatIndex;
    const player = game.players.find(p => p.seatIndex === turn);
    if (!player) return;
    const needsHuman = ['PLAYING', 'SELECTING_TRUMP', 'BIDDING'].includes(game.phase) && !player.isBot;
    const userId = needsHuman ? player.userId : game.players[game.adminSeatIndex]?.userId || room.hostId;
    const key = [userId, game.matchId, game.handsPlayed, game.phase, turn, game.completedTricks?.length, game.currentTrickPlays?.length].join('/');
    if (room.turnGuard?.key === key) return;
    if (room.turnGuard) clearTimeout(room.turnGuard.timer);
    const guard = { key, userId, until: Date.now() + HOKM_ABSENCE_MS };
    room.turnGuard = guard;
    guard.timer = setTimeout(() => {
      if (this.hokmRooms.get(room.id) === room && room.turnGuard === guard) this.expireCardSeat(room, userId);
    }, HOKM_ABSENCE_MS);
  }

  updateHokmPresence(room, userId, active) {
    this.setHokmPresence(room, userId, active);
    if (this.hokmRooms.get(room.id) !== room) return;
    if (room.shelem && this.hokmRooms.has(room.id)) this.publishShelem(room);
    if (!room.seats.some(s => s.userId === userId)) return;
    this.broadcastHokmRoom(room.id, { type: 'hokm_room_updated', room: this.serializeHokmRoom(room) });
    if (room.gameState) {
      this.broadcastHokmRoom(room.id, { type: 'hokm_state_sync', gameState: room.gameState });
    }
  }

  setHokmPresence(room, userId, active) {
    if (room.turnGuard && Date.now() >= room.turnGuard.until) this.expireCardSeat(room, room.turnGuard.userId);
    const seat = room.seats.find(s => s.userId === userId);
    if (!seat) return;
    const entry = room.absences?.get(userId);
    if (entry && Date.now() >= entry.until) {
      this.expireCardSeat(room, userId);
      return;
    }
    if (!active && room.status === 'playing' && !room.seats.some(s => s.userId && s.userId !== userId)) {
      this.removeHokmSeat(room, userId);
      return;
    }
    seat.isConnected = active;
    if (room.gameState && room.gameState.phase !== 'GAME_OVER') {
      room.gameState.players[seat.seatIndex].isConnected = active;
      this.selectHokmDriver(room);
      this.armHokmTurnGuard(room, room.gameState);
    }
    room.absences ||= new Map();
    if (active && entry) {
      clearTimeout(entry.timer);
      room.absences.delete(userId);
    } else if (!active && !entry) {
      const grace = HOKM_ABSENCE_MS;
      const absence = { until: Date.now() + grace };
      room.absences.set(userId, absence);
      absence.timer = setTimeout(() => {
        if (this.hokmRooms.get(room.id) === room && room.absences.get(userId) === absence) this.expireCardSeat(room, userId);
      }, grace);
    }
  }

  sendConcessionOffer(ws, room, seatIndex) {
    const offers = room.concessionOffers || [];
    const ownTeamOffer = offers[seatIndex % 2];
    this.send(ws, { type: 'hokm_hand_offer', roomId: room.id, matchId: room.gameState.matchId,
      hand: room.gameState.handsPlayed, flagSeats: offers.filter(Boolean).map(offer => offer.seat),
      seat: ownTeamOffer?.seat ?? -1, offerId: ownTeamOffer?.id ?? 0 });
  }

  broadcastConcessionFlags(room) {
    for (const [ws, client] of this.clients) {
      if (client.currentHokmRoomId !== room.id) continue;
      const seat = room.seats.find(s => s.userId === client.user.id);
      if (seat) this.sendConcessionOffer(ws, room, seat.seatIndex);
    }
  }

  handleHandOffer(room, userId, msg, ws) {
    const game = room?.gameState;
    if (!game || !['SELECTING_TRUMP', 'PLAYING', 'TRICK_COMPLETE'].includes(game.phase) || msg.roomId !== room.id ||
        msg.matchId !== game.matchId || msg.hand !== game.handsPlayed) return;
    const seat = room.seats.find(s => s.userId === userId)?.seatIndex;
    if (seat == null) return;
    const team = seat % 2;
    room.concessionOffers ||= [null, null];
    const pending = room.concessionOffers[team];
    if (msg.action === 'offer' && !pending) {
      room.offerSerial = (room.offerSerial || 0) + 1;
      const offer = { seat, id: room.offerSerial };
      room.concessionOffers[team] = offer;
      this.broadcastConcessionFlags(room);
      this.scheduleBotHandOffer(room, team, offer);
      return;
    }
    if (!pending) return this.sendConcessionOffer(ws, room, seat);
    if (msg.action === 'cancel' && (msg.offerId === pending.id || (seat === pending.seat && msg.offerId === 0))) {
      room.concessionOffers[team] = null;
      this.broadcastConcessionFlags(room);
      return;
    }
    // Both players can raise their own flag before either receives the other's update.
    if (seat !== (pending.seat + 2) % 4 ||
        !(msg.action === 'offer' || (msg.action === 'accept' && msg.offerId === pending.id))) return this.sendConcessionOffer(ws, room, seat);
    this.finishConcededHand(room, team);
  }

  scheduleBotHandOffer(room, team, offer) {
    const partner = (offer.seat + 2) % 4;
    if (!room.gameState.players[partner]?.isBot) return;
    setTimeout(() => {
      if (this.hokmRooms.get(room.id) === room && room.concessionOffers?.[team] === offer &&
          room.gameState?.players[partner]?.isBot && !room.seats[partner].userId) {
        this.finishConcededHand(room, team);
      }
    }, 1200);
  }

  finishConcededHand(room, team) {
    const game = room.gameState;
    const winner = 1 - team;
    if (room.spades) {
      // A concession forfeits the bidding team's contracts and awards the opponents theirs.
      const delta = [0, 0];
      game.spades.bids.forEach((bid, seat) => {
        delta[seat % 2] += (seat % 2 === winner ? 1 : -1) * (bid === 0 ? 100 : bid * 10);
      });
      const score = delta.map((change, i) => game.teamScore[i] + change);
      const over = score[winner] >= game.targetScore && score[winner] > score[team];
      room.concededHand = game.handsPlayed;
      this.publishHokmGame(room, { ...game, currentTrickPlays: [], teamScore: score,
        spades: { ...game.spades, delta }, phase: over ? 'GAME_OVER' : 'HAND_COMPLETE', stateVersion: Date.now(),
        lastHandResult: { winnerTeamIndex: winner, teamTricks0: game.teamTricksThisHand[0],
          teamTricks1: game.teamTricksThisHand[1], isKoot: false, isHakemKoot: false,
          pointsAwarded: delta[winner], newHakemSeatIndex: game.hakemSeatIndex, conceded: true },
        gameResult: over ? { winnerTeamIndex: winner, finalScore: score, reason: 'SCORE_REACHED' } : null });
      return;
    }
    const tricks = [...game.teamTricksThisHand];
    tricks[winner] = 7;
    const score = [...game.teamScore];
    score[winner] += 1;
    const hakem = game.hakemSeatIndex % 2 === winner ? game.hakemSeatIndex : (game.hakemSeatIndex + 3) % 4;
    const over = score[winner] >= game.targetScore;
    room.concededHand = game.handsPlayed;
    this.publishHokmGame(room, { ...game, currentTrickPlays: [], teamScore: score, teamTricksThisHand: tricks,
      phase: over ? 'GAME_OVER' : 'HAND_COMPLETE', hakemSeatIndex: hakem, stateVersion: Date.now(),
      lastHandResult: { winnerTeamIndex: winner, teamTricks0: tricks[0], teamTricks1: tricks[1],
        isKoot: false, isHakemKoot: false, pointsAwarded: 1, newHakemSeatIndex: hakem, conceded: true },
      gameResult: over ? { winnerTeamIndex: winner, finalScore: score, reason: 'SCORE_REACHED' } : null });
  }

  leaveCurrentHokmRoom(ws) {
    const client = this.clients.get(ws);
    if (!client || !client.currentHokmRoomId) return;
    const room = this.hokmRooms.get(client.currentHokmRoomId);
    if (room) this.removeHokmSeat(room, client.user.id, ws);
    client.currentHokmRoomId = null;
  }

  removeDisconnectedRetroSeat(room, userId) {
    if (this.rooms.get(room.id) !== room) return;
    const nardForfeit = room.nardTarget && room.status === 'playing';
    if (nardForfeit) this.recordTableDeparture(userId);
    clearTimeout(room.nardTimer);
    const remaining = [room.seat1, room.seat2].find(s => s && s.id !== userId &&
      [...(this.userSockets.get(s.id) || [])].some(ws => this.clients.get(ws)?.currentRoomId === room.id));
    if (remaining) {
      room.seat1 = { ...remaining, controller: 1 };
      room.hostId = remaining.id;
      room.seat2 = null;
      room.status = 'waiting';
      room.solo = false;
      delete room.nardState;
      this.broadcastRoom(room.id, { type: 'room_updated', room: this.serializeRoom(room),
        matchWinner: nardForfeit ? remaining.id : undefined,
        notice: nardForfeit ? 'حریف از میز خارج شد؛ شما برنده شدید.' : 'صندلی بازیکن قطع‌شده آزاد شد.' });
    } else {
      this.broadcastRoom(room.id, { type: 'room_closed', message: 'میز بسته شد.' });
      this.rooms.delete(room.id);
    }
    for (const info of this.clients.values()) {
      if (info.currentRoomId === room.id && info.user.id !== remaining?.id) info.currentRoomId = null;
    }
    for (const [id, pending] of this.disconnectTimers) {
      if (pending.roomId === room.id) { clearTimeout(pending.timer); this.disconnectTimers.delete(id); }
    }
    this.broadcastLobbyState();
  }

  allowRetroReconnect(room, userId) {
    if (room.seat2?.id === userId) this.sendSegaPeer(room, room.seat1.id, { type: 'remote_pad_input', controller: 2, mask: 0 });
    if (this.disconnectTimers.get(userId)?.roomId === room.id) return;
    const grace = room.nardState ? HOKM_ABSENCE_MS : 60000;
    const pending = { roomId: room.id, until: Date.now() + grace };
    pending.expire = () => {
      if (this.disconnectTimers.get(userId) !== pending) return;
      this.disconnectTimers.delete(userId);
      if (room.seat1?.id === userId || room.seat2?.id === userId) this.removeDisconnectedRetroSeat(room, userId);
    };
    this.disconnectTimers.set(userId, pending);
    pending.timer = setTimeout(pending.expire, grace);
  }

  onClose(ws) {
    const client = this.clients.get(ws);
    if (client) {
      const userId = client.user.id;
      const segaRoomId = client.currentRoomId;
      const hokmRoomId = client.currentHokmRoomId;

      const set = this.userSockets.get(userId);
      if (set) {
        set.delete(ws);
        if (set.size === 0) {
          this.userSockets.delete(userId);
        }
      }
      this.clients.delete(ws);
      client.voice?.close();
      client.voice = null;

      if (!this.userSockets.has(userId)) this.backgammon?.disconnected(userId);
      const others = [...(this.userSockets.get(userId) || [])].map(socket => this.clients.get(socket));
      const cardRoom = this.hokmRooms.get(hokmRoomId);
      if (cardRoom && !others.some(c => c?.currentHokmRoomId === hokmRoomId)) {
        if (cardRoom.status === 'waiting') this.removeHokmSeat(cardRoom, userId);
        else {
          const successor = this.earliestCardPlayer(cardRoom, userId);
          if (successor && cardRoom.hostId === userId) cardRoom.hostId = successor.userId;
          this.updateHokmPresence(cardRoom, userId, false);
        }
      }
      if (cardRoom && others.some(c => c?.currentHokmRoomId === hokmRoomId) && !this.hasHokmSocket(userId, hokmRoomId)) {
        this.updateHokmPresence(cardRoom, userId, false);
      }
      const room = this.rooms.get(segaRoomId);
      if (room && !others.some(c => c?.currentRoomId === segaRoomId)) {
        if (room.status !== 'playing' || !room.seat2) this.removeDisconnectedRetroSeat(room, userId);
        else this.allowRetroReconnect(room, userId);
      }
      this.broadcastLobbyState();
    }
  }
}

module.exports = WsHub;

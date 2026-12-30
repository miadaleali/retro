const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function club() {
  const timers = [];
  const points = new Map();
  const users = {
    findByIdAndUpdate(id, update) {
      points.set(id, (points.get(id) || 0) + update.$inc.hokmPoints);
      return { select() { return this; }, lean() { return this; },
        async exec() { return { hokmPoints: points.get(id) }; } };
    },
  };
  const ctx = { module: { exports: {} }, console, Buffer,
    require(id) {
      if (id === '../config/gamesCatalog') return require('../src/config/gamesCatalog');
      if (id === '../games/backgammon') return require('../src/games/backgammon');
      if (id === '../games/shelem') return require('../src/games/shelem');
      if (id === '../games/mench') return require('../src/games/mench');
      if (id === '../games/pasur') return require('../src/games/pasur');
      if (id === '../games/chess') return require('../src/games/chess');
      if (id === '../games/checkers') return require('../src/games/checkers');
      if (id === '../games/domino') return require('../src/games/domino');
      if (id === '../games/dooz') return require('../src/games/dooz');
      if (id === 'ws') return { OPEN: 1 };
      if (id === '../models/User') return users;
      return {};
    },
    setTimeout(fn, ms) {
      const timer = { fn, ms };
      timers.push(timer);
      return timer;
    },
    clearTimeout(timer) { if (timer) timer.cancelled = true; },
  };
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../src/socket/wsHub.js'), 'utf8'), ctx);
  const hub = Object.create(ctx.module.exports.prototype);
  hub.canContact = async () => true; // fixture identities are short labels, not database IDs
  for (const key of ['clients', 'userSockets', 'hokmRooms', 'rooms', 'disconnectTimers', 'privateMessages']) hub[key] = new Map();
  function player(id) {
    const ws = { readyState: 1, events: [], send(raw) { this.events.push(JSON.parse(raw)); } };
    hub.clients.set(ws, { user: { id, displayName: id }, appActive: true, supportsShelem: true });
    hub.userSockets.set(id, new Set([ws]));
    return { ws, send: (type, data = {}) => hub.onMessage(ws, JSON.stringify({ type, ...data })),
      last: type => ws.events.findLast(event => event.type === type) };
  }
  async function setup(humans, password = '') {
    const players = Array.from({ length: 5 }, (_, i) => player('p' + i));
    await players[0].send('create_hokm_room', { password, targetScore: 5 });
    const room = [...hub.hokmRooms.values()][0];
    for (const index of humans.filter(n => n !== 0)) {
      await players[index].send('join_hokm_room', { roomId: room.id, preferredSeat: index, password });
    }
    const ids = room.seats.map(s => s.userId || 'bot' + s.seatIndex);
    const game = { roomId: room.id, matchId: 'game', handsPlayed: 2, stateVersion: 10, rosterVersion: 0,
      players: room.seats.map((s, i) => ({ ...s, userId: ids[i], isBot: !s.userId })),
      adminSeatIndex: 0, hakemSeatIndex: 0, currentTurnSeatIndex: 1, phase: 'PLAYING',
      playerHands: [['AS'], ['4H'], ['5D'], ['KC']], currentTrickPlays: [{ seatIndex: 2, card: '7C' }],
      teamTricksThisHand: [2, 1], teamScore: [1, 2], targetScore: 5, voteEndSeats: [], completedTricks: [] };
    await players[0].send('start_hokm_game', { gameState: game });
    const flag = (i, action = 'offer') => players[i].send('hokm_hand_offer', { action, roomId: room.id,
      matchId: game.matchId, hand: room.gameState.handsPlayed, offerId: 0 });
    return { players, room, game, flag };
  }
  return { hub, points, timers, setup, player };
}

for (const [consoleType, gameId] of [['nintendo_nes','nes_battletoads_dd'],['super_nintendo','snes_bomberman']]) {
  test(consoleType + ' uses its cartridge, two seats and native input relay',async()=>{
    const {hub, player}=club();
    const host=player('one'), guest=player('two'), legacy=player('old');
    for (const p of [host,guest]) hub.clients.get(p.ws).supportsNintendo=true;
    await host.send('create_room',{gameId});
    const room=host.last('room_joined').room;
    assert.equal(room.game.id,gameId);
    assert.equal(room.consoleType,consoleType);
    assert.equal(guest.last('lobby_update').rooms[0].id,room.id);
    assert.equal(legacy.last('lobby_update').rooms.length,0);
    await legacy.send('join_room',{roomId:room.id});
    assert.ok(legacy.last('error'));
    await guest.send('join_room',{roomId:room.id});
    assert.equal(guest.last('room_joined').myController,2);
    await host.send('start_game');
    assert.equal(guest.last('game_started').room.game.consoleType,consoleType);
    const signal={kind:'lockstep-v1',roomId:room.id,packet:{type:'input',at:10,masks:[32]}};
    await guest.send('webrtc_signal',{roomId:room.id,signal});
    assert.deepEqual(host.last('webrtc_signal').signal,signal);
  });
}

test('native backgammon uses the club room for invites, chat, voice, state recovery and rematches', async () => {
  const { hub, player } = club();
  const host = player('ivory'), guest = player('jade');
  hub.notifyUser = (id, event) => hub.sendToUser(id,event);
  await host.send('create_room',{gameId:'backgammon'});
  const room = [...hub.rooms.values()][0];
  await host.send('invite_friend',{targetUserId:'jade'});
  assert.equal(guest.last('room_invitation').room.id,room.id);
  await guest.send('join_room',{roomId:room.id});
  await guest.send('room_chat',{text:'سلام'});
  assert.equal(host.last('room_chat_message').message.text,'سلام');
  await host.send('voice_chunk',{pcmBase64:'AA=='});
  assert.equal(guest.last('voice_chunk').pcmBase64,'AA==');
  await host.send('start_game');
  await guest.send('nard_shared_action',{roomId:room.id,packet:{kind:'hello'}});
  assert.equal(guest.last('nard_shared_state').packet.game.phase,'opening');
  room.nardState = {...room.nardState,phase:'move',left:[1],off:[14,0],points:Array(24).fill(0)};
  room.nardState.points[0]=1;
  room.nardState.points[23]=-15;
  await host.send('nard_shared_action',{roomId:room.id,packet:{kind:'move',version:0,from:0,to:25,die:1}});
  assert.equal(guest.last('nard_shared_state').packet.game.phase,'won');
  assert.equal(guest.last('room_updated').room.status,'ready');
  assert.ok(!room.seat1.ready && !room.seat2.ready);
  for (const p of [host,guest]) await p.send('nard_table',{roomId:room.id,action:'ready',value:true});
  await host.send('start_game');
  assert.equal(room.nardState.phase,'opening');
  assert.equal(room.seat2.id,'jade');
});

test('partner flags award the current round once and update the public score', async () => {
  const { setup } = club();
  const { players, room, game, flag } = await setup([0, 2]);
  await flag(0);
  assert.deepEqual(players[2].last('hokm_hand_offer').flagSeats, [0]);
  assert.equal(room.gameState.phase, 'PLAYING');
  await flag(1); // unseated spectator
  await flag(0);
  await flag(2);
  await flag(2);
  assert.equal(room.gameState.phase, 'HAND_COMPLETE');
  assert.deepEqual(Array.from(room.gameState.teamScore), [1, 3]);
  const publicTable = players[4].last('lobby_update').hokmRooms[0];
  assert.deepEqual(publicTable.teamScore, [1, 3]);
  assert.equal(publicTable.gameState, undefined);
  assert.equal(publicTable.playerHands, undefined);
  await players[0].send('hokm_state_sync', { gameState: game });
  assert.equal(room.gameState.phase, 'HAND_COMPLETE');
  const next = { ...room.gameState, phase: 'SELECTING_TRUMP', handsPlayed: 3, lastHandResult: null };
  await players[0].send('hokm_state_sync', { baseVersion: room.gameState.stateVersion, gameState: next });
  assert.equal(room.gameState.handsPlayed, 3);
  assert.equal(room.gameState.phase, 'SELECTING_TRUMP');
});

test('host departure, contested bot seat and stale client updates preserve cards, turn and score', async () => {
  const { setup, points, hub } = club();
  const { players, room, game, flag } = await setup([0, 1], 'secret');
  await flag(0);
  await players[0].send('leave_hokm_room');
  await players[0].send('leave_hokm_room');
  assert.equal(points.get('p0'), -1);
  assert.equal(room.gameState.players[0].isBot, true);
  assert.equal(room.hostId, 'p1');
  assert.equal(room.gameState.adminSeatIndex, 1);
  assert.deepEqual(players[1].last('hokm_hand_offer').flagSeats, []);
  const join = { roomId: room.id, preferredSeat: 0, password: 'secret' };
  await players[3].send('join_hokm_room', { ...join, password: '' });
  assert.equal(room.gameState.players[0].isBot, true);
  await Promise.all([players[2].send('join_hokm_room', join), players[3].send('join_hokm_room', join)]);
  assert.equal(players[3].last('error').type, 'error');
  const joined = players[2].last('hokm_room_joined');
  assert.equal(joined.mySeat, 0);
  assert.deepEqual(joined.gameState.playerHands, game.playerHands);
  assert.deepEqual(joined.gameState.currentTrickPlays, game.currentTrickPlays);
  assert.deepEqual(joined.gameState.teamScore, game.teamScore);
  assert.equal(joined.gameState.currentTurnSeatIndex, game.currentTurnSeatIndex);
  await players[1].send('hokm_state_sync', { gameState: game });
  assert.equal(room.gameState.players[0].userId, 'p2');
  await players[1].send('leave_hokm_room');
  await players[2].send('leave_hokm_room');
  assert.equal(hub.getHokmRoomsList().length, 0);
  assert.equal(points.get('p2'), -1);
});

test('taking the bot partner seat invalidates its pending vote', async () => {
  const { setup, timers } = club();
  const { players, room, flag } = await setup([0]);
  await flag(0);
  const old = timers.findLast(t => t.ms === 1200);
  await players[2].send('join_hokm_room', { roomId: room.id, preferredSeat: 2 });
  old.fn();
  assert.equal(room.gameState.phase, 'PLAYING');
  assert.deepEqual(players[2].last('hokm_hand_offer').flagSeats, [0]);
  await flag(2);
  assert.equal(room.gameState.phase, 'HAND_COMPLETE');
});

test('foreground recovery cancels expiry, host migrates, last disconnected human expires without a client move', async () => {
  const { setup, points, hub } = club();
  const { players, room } = await setup([0, 1]);
  await players[0].send('player_app_state', { isActive: false });
  assert.equal(room.gameState.adminSeatIndex, 1);
  const early = room.absences.get('p0');
  await players[0].send('player_app_state', { isActive: true });
  early.timer.fn();
  assert.equal(points.size, 0);
  hub.onClose(players[0].ws);
  room.absences.get('p0').timer.fn();
  assert.equal(room.gameState, null);
  assert.equal(room.status, 'waiting');
  assert.equal(room.hostId, 'p1');
  hub.onClose(players[1].ws);
  assert.equal(hub.hokmRooms.size, 0);
  assert.equal(points.get('p0'), -1);
  assert.equal(points.has('p1'), false);
});

test('twentieth automated turn releases just that seat', async () => {
  const { setup, points } = club();
  const { players, room } = await setup([0, 1]);
  room.gameState.players[1].botRoundsPlayed = 19;
  const timedOut = JSON.parse(JSON.stringify(room.gameState));
  Object.assign(timedOut.players[1], { isConnected: false, botRoundsPlayed: 20 });
  Object.assign(timedOut, { phase: 'GAME_OVER', teamScore: [5, 2],
    gameResult: { reason: 'BOT_TIMEOUT', loserSeatIndex: 1 } });
  await players[0].send('hokm_state_sync', { gameState: timedOut });
  assert.equal(room.gameState.phase, 'PLAYING');
  assert.equal(room.gameState.players[1].isBot, true);
  assert.deepEqual(Array.from(room.gameState.teamScore), [1, 2]);
  assert.equal(points.get('p1'), -1);
});

test('normal match end preserves real seats and waiting-room expiry carries no penalty', async () => {
  const { setup, hub, points, timers } = club();
  const { players, room, flag } = await setup([0, 2]);
  room.gameState.teamScore[1] = 4;
  await flag(0);
  await flag(2);
  assert.equal(room.gameState.phase, 'GAME_OVER');
  timers.findLast(t => t.ms === 3800).fn();
  assert.equal(room.status, 'waiting');
  assert.equal(room.seats[2].userId, 'p2');
  assert.equal(room.seats[2].isReady, false);
  await players[0].send('leave_hokm_room');
  await players[2].send('player_app_state', { isActive: false });
  room.absences.get('p2').timer.fn();
  assert.equal(points.size, 0);
  assert.equal(hub.hokmRooms.size, 0);
});

test('white flag can be withdrawn before bot consent or agreed during trump selection', async () => {
  const { setup, timers } = club();
  const { room, flag, players } = await setup([0]);
  room.gameState.phase = 'SELECTING_TRUMP';
  await flag(0);
  const old = timers.findLast(t => t.ms === 1200);
  await flag(0, 'cancel');
  old.fn();
  assert.equal(room.gameState.phase, 'SELECTING_TRUMP');
  assert.deepEqual(players[0].last('hokm_hand_offer').flagSeats, []);
  await flag(0);
  const accepted = timers.findLast(t => t.ms === 1200);
  accepted.fn();
  accepted.fn();
  assert.equal(room.gameState.phase, 'HAND_COMPLETE');
  assert.deepEqual(Array.from(room.gameState.teamScore), [1, 3]);
});

test('return after the grace deadline cannot reclaim the expired seat before its timer runs', async () => {
  const { setup, hub, points } = club();
  const { room, players } = await setup([0,1]);
  await players[0].send('player_app_state', { isActive: false });
  room.absences.get('p0').until = Date.now() - 1;
  hub.setHokmPresence(room, 'p0', true);
  assert.equal(room.gameState, null);
  assert.equal(room.status, "waiting");
  assert.equal(room.seats[0].userId, "");
  assert.equal(points.get('p0'), -1);
});

test('Shelem socket flow keeps hands private, supports bot takeover, flags, reconnect and restart', async () => {
  const { hub, player, timers } = club();
  const host=player('host'), ally=player('ally'), watcher=player('watcher');
  await host.send('create_hokm_room',{gameType:'shelem',targetScore:800,jokers:true,aerial:true});
  const room=[...hub.hokmRooms.values()][0];
  const join={roomId:room.id,preferredSeat:2};
  await ally.send('join_hokm_room',join);
  await host.send('start_hokm_game');
  const view=p=>p.last('shelem_state').state;
  assert.equal(view(host).hand.length,12);assert.deepEqual(view(host).kitty,[]);
  assert.equal(view(ally).hand.some(c=>view(host).hand.includes(c)),false);
  assert.equal(watcher.last('shelem_state'),undefined);
  assert.equal(watcher.last('lobby_update').hokmRooms.length,0);
  assert.equal(watcher.last('lobby_update').shelemRooms[0].status,'playing');
  const act=(p,action,data={})=>p.send('shelem_action',{gameId:view(p).id,version:view(p).version,action,...data});
  await act(host,'bid',{amount:200});assert.equal(view(host).kitty.length,6);
  assert.deepEqual(view(ally).kitty,[]);
  await act(host,'exchange',{cards:view(host).kitty});
  const mine=view(ally).hand;await ally.send('join_hokm_room',join);assert.deepEqual(view(ally).hand,mine);
  const formerBot=Array.from(room.shelem.hands[3]);
  await watcher.send('join_hokm_room',{roomId:room.id,preferredSeat:3});
  assert.deepEqual(view(watcher).hand,formerBot);
  const vote={version:view(host).version, round:view(host).round, gameId:view(host).id, action:'white',raised:true};
  await host.send('shelem_action',vote);
  await host.send('shelem_action',vote);
  await ally.send('shelem_action',vote);
  assert.equal(view(host).phase,'result');
  timers.findLast(t=>t.ms===3500).fn();
  assert.equal(view(host).phase,'bid');assert.equal(view(host).opener,3);
  await act(host,'red');await act(ally,'red');await act(watcher,'red');
  timers.findLast(t=>t.ms===50).fn();assert.equal(room.status,'waiting');assert.equal(room.seats[3].userId,'watcher');
});

test('two updated clients create, join, play and restore Shelem through ordinary Hokm messages', async () => {
  const { hub, player } = club();
  const host = player('host'), guest = player('guest');
  hub.clients.get(host.ws).supportsShelem = false;
  hub.clients.get(guest.ws).supportsShelem = false;
  await host.send('create_hokm_room',{roomName:'شلم [800/7] دوستان',targetScore:800});
  const room = [...hub.hokmRooms.values()][0];
  assert.equal(room.shelemRules,undefined);
  assert.equal(guest.last('lobby_update').hokmRooms[0].name,room.name);
  await guest.send('join_hokm_room',{roomId:room.id,preferredSeat:3});

  // The legacy service only stores/relays snapshots; the Android assets run the rules.
  const context = { module: { exports: {} }, require: id => require(id) };
  const assets = path.join(__dirname,'../../app/src/main/assets/shelem/table.js');
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../src/games/shelem.js'),'utf8') +
    '\n' + fs.readFileSync(assets,'utf8'),context);
  const step = request => JSON.parse(JSON.stringify(context.stepShelem(context.module.exports,request)));
  let game = step({step:'start',seat:0,rules:{targetScore:800,jokers:true,aerial:true,threePass:true}});
  const base = {roomId:room.id,matchId:game.id,adminSeatIndex:0,stateVersion:1,phase:'PLAYING',
    handsPlayed:1,teamScore:[0,0],currentTurnSeatIndex:0,currentTrickPlays:[],completedTricks:[],
    players:room.seats.map(s=>({...s,userId:s.userId || 'bot'+s.seatIndex,isBot:!s.userId})),roomShelem:game};
  await host.send('start_hokm_game',{gameState:base});
  assert.equal(guest.last('hokm_game_started').gameState.roomShelem.phase,'bid');
  async function advance(who, request) {
    game=step({...request,game});
    const old=room.gameState;
    await who.send('hokm_state_sync',{baseVersion:old.stateVersion,gameState:{...old,
      roomShelem:game,currentTurnSeatIndex:game.turn,currentTrickPlays:game.table,
      teamScore:game.score,stateVersion:old.stateVersion+1}});
    assert.deepEqual(JSON.parse(JSON.stringify(room.gameState.roomShelem)),game);
  }
  await advance(host,{step:'action',seat:0,move:{action:'bid',amount:120}});
  await advance(guest,{step:'action',seat:3,move:{action:'bid',amount:200}});
  await advance(guest,{step:'action',seat:3,move:{action:'exchange',cards:game.kitty}});
  const own=game.hands[3][0];
  await advance(guest,{step:'action',seat:3,move:{action:'play',card:own,trump:'h'}});
  await guest.send('join_hokm_room',{roomId:room.id});
  assert.equal(guest.last('hokm_room_joined').gameState.roomShelem.hands[3].length,11);
  assert.equal(guest.last('hokm_room_joined').gameState.roomShelem.table[0].card,own);
  assert.equal(room.shelem,undefined);
  while (game.phase!=='result') {
    await advance(host,{step:game.phase==='trick'?'collect':'timeout'});
  }
  assert.equal(game.result.points[0]+game.result.points[1],200);
});

test('Shelem clocks persist across flags, shorten for inactivity and reset on manual play', async () => {
  const {hub, player} = club();
  const host=player('host'), ally=player('ally');
  await host.send('create_hokm_room',{gameType:'shelem',targetScore:800,jokers:true});
  const room=[...hub.hokmRooms.values()][0];
  await ally.send('join_hokm_room',{roomId:room.id,preferredSeat:2});
  await host.send('start_hokm_game');
  const view=()=>host.last('shelem_state').state;
  const act=(who,action,data={})=>who.send('shelem_action',{gameId:view().id,version:view().version,action,...data});
  assert.equal(view().turnTimeoutMs,15000);
  const deadline=room.shelemClock.until;
  await act(ally,'red');
  assert.equal(room.shelemClock.until,deadline);
  await act(host,'bid',{amount:200});
  assert.equal(view().turnTimeoutMs,20000);
  await act(host,'exchange',{cards:view().kitty});
  assert.equal(view().turnTimeoutMs,7000);
  room.shelemTimer.fn();
  assert.equal(view().missed[0],1);
  await act(host,'white');
  assert.equal(view().missed[0],1);
  await act(host,'white');
  // Return the lead to the host with an empty trick at each inactivity threshold.
  for (const [missed,duration] of [[1,3000],[10,2000],[19,2000]]) {
    room.shelem.turn=0;
    room.shelem.table=[];
    room.shelem.tricks[0]++;
    room.missed[0]=missed;
    hub.publishShelem(room);
    assert.equal(view().turnTimeoutMs,duration);
    assert.equal(view().idleRed.includes(0),missed>=10);
  }
  await act(host,'play',{card:view().legal[0],trump:'h'});
  assert.equal(view().missed[0],0);
  room.shelem.turn=0;
  room.shelem.table=[];
  room.missed[0]=19;
  hub.publishShelem(room);
  room.shelemTimer.fn();
  assert.equal(room.seats[0].userId,'');
  assert.equal(room.status,'playing');
});

test('a white flag agreement that reaches the target sends the result before returning players to their seats', async () => {
  const {hub,player,timers}=club();
  const host=player('host'), partner=player('partner');
  await host.send('create_hokm_room',{gameType:'shelem',targetScore:400,jokers:true});
  const room=[...hub.hokmRooms.values()][0];
  await partner.send('join_hokm_room',{roomId:room.id,preferredSeat:2});
  await host.send('start_hokm_game');
  const view=p=>p.last('shelem_state').state;
  const act=(p,action,data={})=>p.send('shelem_action',{gameId:view(p).id,version:view(p).version,action,...data});
  await act(host,'bid',{amount:200});
  await act(host,'exchange',{cards:view(host).kitty});
  await act(host,'white');
  assert.equal(view(partner).result,null);
  await act(partner,'white');
  for(const p of [host,partner]) {
    assert.equal(view(p).result.over,true);
    assert.equal(view(p).result.concession,0);
    assert.ok(view(p).score[1]>view(p).score[0]);
  }
  timers.findLast(t=>t.ms===3500).fn();
  assert.equal(room.status,'waiting');
  assert.deepEqual([room.seats[0].userId,room.seats[2].userId],['host','partner']);
  assert.ok(room.seats.every(s=>!s.isReady));
  await host.send('toggle_hokm_ready');
  await host.send('start_hokm_game');
  assert.equal(room.status,'waiting');
  await partner.send('toggle_hokm_ready');
  await host.send('start_hokm_game');
  assert.equal(room.status,'playing');
  assert.equal(partner.last('shelem_state').mySeat,2);
});

test('guest remains unseated until joining with the matching library cartridge', async () => {
  const { hub, player } = club();
  const host = player('lib-host');
  const guest = player('lib-guest');
  await host.send('create_room', {gameId:'sonic2'});
  const room = hub.rooms.get(host.last('room_joined').room.id);
  room.game = {...room.game, id:'md_library_test', sha256:'a'.repeat(64)};
  for (const data of [{}, {gameId:room.game.id, romSha256:'incorrect'}]) {
    await guest.send('join_room', {roomId:room.id, ...data});
    assert.equal(room.seat2, null);
    assert.ok(guest.last('error'));
  }
  await guest.send('join_room', {roomId:room.id, gameId:room.game.id, romSha256:room.game.sha256});
  assert.equal(guest.last('room_joined').myController, 2);
});

test('host plays solo, returns to the same seat, then starts with a guest', async () => {
  const { hub, player } = club();
  const host = player('solo-host'), guest = player('solo-guest');
  await host.send('create_room', {gameId:'sonic2'});
  const roomId = host.last('room_joined').room.id;
  const room = hub.rooms.get(roomId);
  await host.send('start_game', {roomId});
  assert.equal(room.status, 'waiting');
  await host.send('start_game', {roomId, solo:true});
  assert.equal(host.last('game_started').room.solo, true);
  assert.equal(room.seat2, null);
  await guest.send('join_room', {roomId});
  assert.ok(guest.last('error'));
  await guest.send('end_solo_game', {roomId});
  assert.equal(room.status, 'playing');
  await host.send('end_solo_game', {roomId});
  assert.equal(host.last('room_updated').room.status, 'waiting');
  assert.equal(room.seat1.id, 'solo-host');
  await guest.send('join_room', {roomId});
  await host.send('start_game', {roomId, solo:true});
  await guest.send('start_game', {roomId, solo:true});
  assert.equal(room.status, 'ready');
  await host.send('start_game', {roomId, solo:false});
  assert.equal(guest.last('game_started').room.solo, false);
});

test('waiting host succession follows admission order even after changing seats', async () => {
  const { hub, player } = club();
  const host=player('host'), first=player('first'), second=player('second'), third=player('third');
  await host.send('create_hokm_room');
  const room=[...hub.hokmRooms.values()][0];
  await first.send('join_hokm_room',{roomId:room.id,preferredSeat:2});
  await first.send('switch_hokm_seat',{targetSeat:3});
  await second.send('join_hokm_room',{roomId:room.id,preferredSeat:1});
  await third.send('join_hokm_room',{roomId:room.id,preferredSeat:2});
  await first.send('player_app_state',{isActive:false});
  hub.onClose(host.ws);
  assert.equal(room.hostId,'first');
  assert.equal(room.seats[0].userId,'');
  hub.onClose(first.ws);
  assert.equal(room.hostId,'second');
  hub.onClose(second.ws);
  hub.onClose(third.ws);
  assert.equal(hub.hokmRooms.size,0);
});

for (const gameType of ['hokm','shelem']) {
  test(gameType + ' bot-only match closes on the last gameplay socket loss', async () => {
    const {hub,player,setup}=club();
    let host, room;
    if (gameType === 'hokm') {
      const match=await setup([0]);
      room=match.room; host=match.players[0];
    } else {
      host=player('host');
      await host.send('create_hokm_room',{gameType,targetScore:400,jokers:true});
      await host.send('start_hokm_game');
      room=[...hub.hokmRooms.values()][0];
    }
    const original=hub.clients.get(host.ws);
    const other={readyState:1,send(){}};
    hub.clients.set(other,{...original});
    hub.userSockets.get(original.user.id).add(other);
    hub.onClose(host.ws);
    assert.ok(hub.hokmRooms.has(room.id));
    hub.onClose(other);
    assert.ok(!hub.hokmRooms.has(room.id));
  });
}

test('absent Shelem player reaching the turn cap ends the match for the remaining human', async () => {
  const {hub,player}=club();
  const a=player('a'),b=player('b');
  await a.send('create_hokm_room',{gameType:'shelem',targetScore:400,jokers:true});
  const room=[...hub.hokmRooms.values()][0];
  await b.send('join_hokm_room',{roomId:room.id,preferredSeat:1});
  await a.send('start_hokm_game');
  const turn=room.shelem.turn;
  const absent=turn === 0 ? a : b;
  if(turn>1) room.shelem.turn=1;
  hub.onClose(absent.ws);
  room.missed[room.shelem.turn]=19;
  room.shelemTimer.fn();
  assert.equal(room.status,'waiting');
  assert.equal(room.shelem,null);
  assert.equal(room.seats.filter(s=>s.userId).length,1);
});

test('retro host transfers before start, solo expires immediately, and doubles has a bounded grace', async () => {
  const {hub,player}=club();
  const host=player('host'), guest=player('guest'), next=player('next');
  await host.send('create_room',{gameId:'sonic2'});
  const room=[...hub.rooms.values()][0];
  await guest.send('join_room',{roomId:room.id});
  hub.onClose(host.ws);
  assert.equal(room.seat1.controller,1);
  assert.equal(room.hostId,'guest');
  await next.send('join_room',{roomId:room.id});
  await guest.send('start_game');
  hub.onClose(guest.ws);
  assert.equal(room.status,'playing');
  const pending=hub.disconnectTimers.get('guest');
  assert.equal(pending.timer.ms,60000);
  pending.timer.fn();
  assert.equal(room.hostId,'next');
  assert.equal(room.status,'waiting');
  await next.send('start_game',{roomId:room.id,solo:true});
  hub.onClose(next.ws);
  assert.equal(hub.rooms.size,0);
});

test('lone waiting rooms disappear on close for every retro console', async () => {
  for (const id of ['umk3','nes_battletoads_dd','snes_bomberman']) {
    const {hub,player}=club();
    const host=player(id);
    hub.clients.get(host.ws).supportsNintendo=true;
    await host.send('create_room',{gameId:id});
    assert.equal(hub.rooms.size,1);
    hub.onClose(host.ws);
    assert.equal(hub.rooms.size,0);
  }
});

function voiceSocket() {
  const socket = new (require('node:events').EventEmitter)();
  socket.readyState = 1;
  socket.frames = [];
  socket.send = frame => socket.frames.push(frame);
  socket.close = () => { socket.readyState = 3; socket.emit('close'); };
  return socket;
}

test('voice channel is session-bound, drops backlog, and never occupies a seat', async () => {
  const { hub, player } = club();
  const host = player('host'), guest = player('guest');
  await host.send('create_room', {gameId:'sonic2'});
  const roomId = host.last('room_joined').room.id;
  await guest.send('join_room', {roomId});
  await host.send('start_game', {roomId});
  const session = 'a'.repeat(36);
  for (const p of [host, guest]) Object.assign(hub.clients.get(p.ws),{session,sessionVersion:1,expiresAt:Date.now()+60000});
  const rejected = voiceSocket(), mic = voiceSocket(), receiver = voiceSocket();
  hub.attachVoice(rejected,'host','b'.repeat(36),'retro:'+roomId,1,Date.now()+60000);
  assert.equal(rejected.readyState,3);
  const stale = voiceSocket(), expired = voiceSocket();
  hub.attachVoice(stale,'host',session,'retro:'+roomId,0,Date.now()+60000);
  hub.attachVoice(expired,'host',session,'retro:'+roomId,1,Date.now()-1);
  assert.equal(stale.readyState,3);
  assert.equal(expired.readyState,3);
  hub.attachVoice(mic,'host',session,'retro:'+roomId,1,Date.now()+60000);
  hub.attachVoice(receiver,'guest',session,'retro:'+roomId,1,Date.now()+60000);
  assert.equal(hub.clients.size,2);
  const bytes = Buffer.alloc(400, 0xff);
  mic.emit('message', bytes, true);
  assert.equal(receiver.frames.length,1);
  assert.equal(receiver.frames[0].length,401);
  assert.equal(receiver.frames[0][0],0);
  assert.deepEqual(receiver.frames[0].subarray(1),bytes);
  receiver.bufferedAmount = 8000;
  mic.emit('message', bytes, true);
  assert.equal(receiver.frames.length,1);
  assert.equal(guest.last('voice_chunk'),undefined);
  await host.send('room_chat',{text:'ping'});
  assert.equal(guest.last('room_chat_message').message.text,'ping');
  const signal={kind:'lockstep-v1',roomId,packet:{type:'input',at:10,masks:[32]}};
  await host.send('webrtc_signal',{roomId,signal});
  assert.deepEqual(guest.last('webrtc_signal').signal,signal);
  receiver.close();
  assert.equal(hub.rooms.get(roomId).seat2.id,'guest');
  hub.onClose(host.ws);
  assert.equal(mic.readyState,3);
});

test('card room relays old and new audio formats only to current participants', async () => {
  const { hub, setup } = club();
  const { players, room } = await setup([0,1,2]);
  const session = 's'.repeat(36);
  Object.assign(hub.clients.get(players[0].ws),{session,sessionVersion:1,expiresAt:Date.now()+60000});
  const mic = voiceSocket();
  hub.attachVoice(mic,'p0',session,'card:'+room.id,1,Date.now()+60000);
  mic.emit('message',Buffer.alloc(400,0xff),true);
  const legacy = players[1].last('voice_chunk');
  assert.equal(legacy.fromId,'p0');
  assert.deepEqual(Buffer.from(legacy.pcmBase64,'base64'),Buffer.alloc(1600));
  assert.equal(players[3].last('voice_chunk'),undefined);
  await players[1].send('voice_chunk',{pcmBase64:Buffer.alloc(1600,1).toString('base64')});
  assert.equal(mic.frames[0].length,1601);
  assert.equal(mic.frames[0][0],1);
  hub.clients.get(players[0].ws).currentHokmRoomId = null;
  mic.emit('message',Buffer.alloc(400,0),true);
  assert.equal(players[1].last('voice_chunk'),legacy);
});

test('Spades uses separate listings, compatible seats, private join and shared table chat', async () => {
  const { hub, player } = club();
  const host = player('host'), guest = player('guest');
  hub.clients.get(host.ws).supportsSpades = true;
  await host.send('create_hokm_room', { gameType: 'spades', password: 'table', targetScore: 500 });
  const room = host.last('hokm_room_joined').room;
  assert.equal(room.spades, true);
  assert.equal(room.targetScore, 500);
  assert.equal(hub.getHokmRoomsList().length, 0);
  assert.equal(hub.getHokmRoomsList("shelem").length, 0);
  assert.equal(hub.getHokmRoomsList("spades")[0].id, room.id);
  const join = { roomId: room.id, preferredSeat: 2, password: 'table' };
  await guest.send('join_hokm_room', join);
  assert.equal(guest.last('hokm_room_joined'), undefined);
  hub.clients.get(guest.ws).supportsSpades = true;
  await guest.send('join_hokm_room', { ...join, password: 'wrong' });
  assert.equal(guest.last('hokm_room_joined'), undefined);
  await guest.send('join_hokm_room', join);
  assert.equal(guest.last('hokm_room_joined').mySeat, 2);
  await guest.send('hokm_table_chat', { text: 'ready' });
  assert.equal(host.last('hokm_table_chat_message').message.text, 'ready');
});

test('backgammon readiness, mutual end vote, stale flags, surrender and host moderation', async () => {
  const { hub, player } = club();
  const host = player('white'), guest = player('black');
  await host.send('create_room', {gameId:'backgammon'});
  const room = [...hub.rooms.values()][0];
  const roomId = room.id;
  await guest.send('join_room', {roomId});
  const act = (who, action, value = true, round = room.nardRound) =>
    who.send('nard_table', {roomId, action, value, round, target:'black'});
  await act(guest, 'ready', false);
  await host.send('start_game');
  assert.equal(room.status, 'ready');
  await act(guest, 'ready');
  await host.send('start_game');
  await act(host, 'red');
  assert.equal(room.status, 'playing');
  assert.equal(guest.last('room_updated').room.seat1.endVote, true);
  await act(guest, 'red');
  assert.equal(room.status, 'ready');
  await host.send('start_game');
  assert.equal(room.status, 'ready');
  await act(host,'ready');
  await act(guest,'ready');
  await host.send('start_game');
  await act(host, 'white', true, 1);
  assert.equal(room.status, 'playing');
  await act(guest, 'white');
  assert.equal(room.status, 'ready');
  assert.match(host.last('room_updated').notice, /white/);
  await act(guest, 'kick');
  assert.ok(room.seat2);
  await act(host, 'kick');
  assert.equal(room.seat2, null);
});

test('match clocks survive hello, discard stale timers and release an inactive seat', async () => {
  const { hub, player } = club();
  const a = player('a'), b = player('b');
  for (const p of [a,b]) hub.clients.get(p.ws).nardMatch = true;
  await a.send('create_room',{gameId:'backgammon',targetScore:5});
  const room = [...hub.rooms.values()][0];
  const roomId = room.id;
  await b.send('join_room',{roomId});
  await a.send('start_game');
  assert.equal(room.nardState.target,5);
  const timer = room.nardTimer;
  assert.equal(timer.ms,7000);
  await b.send('nard_shared_action',{roomId,packet:{kind:'hello'}});
  assert.equal(timer,room.nardTimer);
  assert.equal(b.last('nard_shared_state').packet.round,1);
  room.nardState = {...room.nardState,phase:'roll'};
  hub.armNard(room);
  await a.send('nard_shared_action',{roomId,packet:{kind:'double',version:0,round:1}});
  assert.equal(room.nardState.offered,true);
  timer.fn();
  assert.equal(room.nardState.version,1);
  room.nardTimer.fn();
  assert.deepEqual([...room.nardState.score],[1,0]);
  assert.equal(room.nardState.phase,'won');
  room.nardTimer.fn();
  assert.equal(room.nardState.phase,'opening');
  room.nardState.missed[0]=19;
  hub.armNard(room);
  assert.equal(room.nardTimer.ms,2000);
  room.nardTimer.fn();
  assert.equal(room.hostId,'b');
  assert.equal(room.status,'waiting');
  assert.equal(hub.clients.get(a.ws).currentRoomId,null);
});

test('Mench seats share chat and state, reject stale turns and keep playing after a timeout', async () => {
  const { hub, player } = club();
  const host = player('host'), guest = player('guest');
  hub.clients.get(host.ws).supportsMench = true;
  await host.send('create_hokm_room', {gameType:'mench', password:'private'});
  const room = [...hub.hokmRooms.values()][0];
  const join = {roomId: room.id, password:'private'};
  hub.notifyUser = (id, event) => hub.sendToUser(id, event);
  await host.send('invite_friend_hokm', {targetUserId:'guest'});
  const invitation = guest.last('hokm_room_invitation');
  assert.equal(invitation.room.mench, true);
  assert.equal(invitation.password, join.password);
  assert.equal(hub.getHokmRoomsList().length, 0);
  assert.equal(hub.getHokmRoomsList("mench")[0].id, room.id);
  await guest.send('join_hokm_room', join);
  assert.equal(guest.last('hokm_room_joined'), undefined);
  hub.clients.get(guest.ws).supportsMench = true;
  await guest.send('join_hokm_room', {...join, password:'bad'});
  assert.equal(guest.last('hokm_room_joined'), undefined);
  await guest.send('join_hokm_room', join);
  const outside = player('outside');
  hub.relayVoice(hub.clients.get(host.ws), Buffer.alloc(1600), false);
  assert.equal(guest.last('voice_chunk').fromId, 'host');
  assert.equal(outside.last('voice_chunk'), undefined);
  await guest.send('hokm_table_chat', {text:'ready'});
  assert.equal(host.last('hokm_table_chat_message').message.text, 'ready');
  await host.send('start_hokm_game');
  const g = room.menchGame;
  const action = {roomId:room.id, match:g.match, version:0, action:'roll'};
  assert.equal(room.menchTimer.ms, 15000);
  await guest.send('mench_action', action);
  assert.equal(g.version, 0);
  const old = room.menchTimer;
  g.pieces[0][0] = 3;
  await host.send('mench_action', action);
  assert.equal(room.menchTimer.ms, 10000);
  old.fn();
  await host.send('mench_action', action);
  assert.equal(g.version, 1);
  room.menchTimer.fn();
  assert.equal(g.version, 2);
  assert.equal(g.last.auto, true);
  assert.deepEqual(host.last('mench_state'), guest.last('mench_state'));
  await guest.send('join_hokm_room', join);
  assert.equal(guest.last('mench_state').state.version, 2);
  await host.send('leave_hokm_room');
  assert.equal(room.hostId, 'guest');
  assert.equal(room.status, 'playing');
  const timer = room.menchTimer;
  await guest.send('leave_hokm_room');
  assert.ok(timer.cancelled);
  timer.fn();
  assert.equal(g.version, 2);
});

test('Mench times out both phases and returns a finished table to waiting', async () => {
  const { hub, player } = club();
  const host = player('host');
  hub.clients.get(host.ws).supportsMench = true;
  await host.send('create_hokm_room', {gameType:'mench'});
  await host.send('start_hokm_game');
  const room = [...hub.hokmRooms.values()][0];
  const g = room.menchGame;
  g.pieces[0][0] = 4;
  room.menchTimer.fn();
  assert.equal(g.auto, true);
  assert.equal(room.menchTimer.ms, 900);
  room.menchTimer.fn();
  assert.ok(g.pieces[0].some(p => p > 4 || p === 0));
  g.turn = 0;
  g.pieces[0] = [39,41,42,43];
  require('../src/games/mench').roll(g, 1);
  hub.publishMench(room);
  await host.send('mench_action', {roomId:room.id, match:g.match, version:g.version, action:'move', piece:0});
  assert.equal(host.last('mench_state').state.winner, 0);
  room.menchTimer.fn();
  assert.equal(room.status, 'waiting');
  assert.equal(room.menchGame, null);
  assert.ok(room.seats.every(s=>!s.isReady));
});

test('Pasur has exactly two seats, private hands, protected turns and a timed bot', async () => {
  const { hub, player } = club();
  const a = player('a'), b = player('b'), c = player('c');
  for (const p of [a,b,c]) hub.clients.get(p.ws).supportsPasur = true;
  await a.send('create_hokm_room', {gameType:'pasur', password:'private'});
  const room = [...hub.hokmRooms.values()][0];
  const join = {roomId:room.id, password:'private'};
  assert.equal(room.seats.length, 2);
  assert.equal(hub.getHokmRoomsList().length, 0);
  assert.equal(hub.getHokmRoomsList("pasur").length, 1);
  await a.send('switch_hokm_seat', {targetSeat:2});
  assert.equal(room.seats[0].userId, 'a');
  hub.notifyUser = (id,event) => hub.sendToUser(id,event);
  await a.send('invite_friend_hokm', {targetUserId:'b'});
  assert.equal(b.last('hokm_room_invitation').room.pasur, true);
  await b.send('join_hokm_room', {...join,password:'wrong'});
  assert.equal(b.last('hokm_room_joined'), undefined);
  await b.send('join_hokm_room', join);
  await c.send('join_hokm_room', join);
  assert.equal(c.last('hokm_room_joined'), undefined);
  await a.send('start_hokm_game');
  const g = room.duelGame;
  const view = a.last('pasur_state').state;
  assert.deepEqual(view.hand, g.hands[0]);
  assert.deepEqual(b.last('pasur_state').state.hand, g.hands[1]);
  assert.ok(!view.deck && !view.hands && !view.piles);
  assert.equal(c.last('pasur_state'), undefined);
  assert.ok(!hub.serializeHokmRoom(room).duelGame);
  await b.send('hokm_table_chat', {text:'ready'});
  assert.equal(a.last('hokm_table_chat_message').message.text, 'ready');
  hub.relayVoice(hub.clients.get(a.ws), Buffer.alloc(1600), false);
  assert.equal(b.last('voice_chunk').fromId, 'a');
  assert.equal(c.last('voice_chunk'), undefined);
  const card = view.hand[0];
  const action = {roomId:room.id, match:view.match, version:view.version, card, take:view.choices[card][0]};
  const timer = room.duelTimer;
  assert.equal(timer.ms, 15000);
  await b.send('pasur_action', action);
  assert.equal(g.version, view.version);
  await a.send('pasur_action', action);
  timer.fn();
  await a.send('pasur_action', action);
  assert.equal(g.version, view.version + 1);
  await b.send('join_hokm_room', join);
  assert.equal(b.last('pasur_state').state.version, g.version);
  await b.send('leave_hokm_room');
  assert.equal(room.duelTimer.ms, 1600);
  room.duelTimer.fn();
  assert.equal(g.turn, 0);
  room.duelTimer.fn();
  assert.equal(g.turn, 1);
  await a.send('leave_hokm_room');
  assert.ok(room.duelTimer.cancelled);
});

test('Pasur creation validates custom targets and keeps old clients at 62', async () => {
  const { hub, player } = club();
  const a = player('a');
  hub.clients.get(a.ws).supportsPasur = true;
  for (const pasurTarget of [0,-5,2.5,1000]) {
    await a.send('create_hokm_room',{gameType:'pasur',pasurTarget});
    assert.equal(hub.hokmRooms.size,0);
  }
  await a.send('create_hokm_room',{gameType:'pasur',targetScore:7});
  assert.equal(a.last('hokm_room_joined').room.targetScore,62);
  await a.send('create_hokm_room',{gameType:'pasur',pasurTarget:88});
  assert.equal(a.last('hokm_room_joined').room.targetScore,88);
  await a.send('start_hokm_game');
  assert.equal(a.last('pasur_state').state.target,88);
});

for (const mode of ['classic','nine']) test('Dooz '+mode+': two seats, mode, chat, bot, timer and rejoin', async () => {
  const { hub, player } = club();
  const host = player('host'), guest = player('guest'), third = player('third');
  for (const p of [host,guest,third]) hub.clients.get(p.ws).supportsDooz = true;
  await host.send('create_hokm_room',{gameType:'dooz',mode,password:'secret'});
  const room = [...hub.hokmRooms.values()][0];
  const join = {roomId:room.id,password:'secret'};
  assert.equal(room.seats.length,2);
  assert.equal(hub.getHokmRoomsList().length,0);
  assert.equal(host.last('hokm_room_joined').room.dooz,mode);
  await guest.send('join_hokm_room',join);
  await third.send('join_hokm_room',join);
  assert.equal(third.last('hokm_room_joined'),undefined);
  await guest.send('hokm_table_chat',{text:'ready'});
  assert.equal(host.last('hokm_table_chat_message').message.text,'ready');
  await host.send('start_hokm_game');
  const g = room.duelGame;
  const timer = room.duelTimer;
  const action = {roomId:room.id,match:g.match,version:0,from:-1,to:0};
  assert.equal(timer.ms,15000);
  await guest.send('dooz_action',action);
  await host.send('pasur_action',action);
  assert.equal(g.version,0);
  await host.send('dooz_action',action);
  await host.send('dooz_action',action);
  timer.fn();
  assert.equal(g.version,1);
  assert.equal(g.board[0],0);
  await guest.send('join_hokm_room',join);
  assert.equal(guest.last('dooz_state').state.version,1);
  await guest.send('leave_hokm_room');
  assert.equal(room.duelTimer.ms,1600);
  room.duelTimer.fn();
  assert.equal(g.version,2);
  room.duelTimer.fn();
  assert.equal(g.version,3);
  await host.send('leave_hokm_room');
  assert.ok(room.duelTimer.cancelled);
});

test('Domino room isolates hands and rejects stale or out-of-turn packets', async () => {
  const {hub,player} = club();
  const host = player('host'), guest = player('guest');
  for (const p of [host,guest]) hub.clients.get(p.ws).supportsDomino = true;
  await host.send('create_hokm_room',{gameType:'domino',targetScore:50});
  const room = [...hub.hokmRooms.values()][0];
  assert.equal(room.seats.length,2);
  await guest.send('join_hokm_room',{roomId:room.id});
  await host.send('start_hokm_game');
  const g = room.duelGame, timer = room.duelTimer;
  assert.equal(g.target,50);
  const players = [host,guest];
  const actor = players[g.turn], other = players[1-g.turn];
  const view = actor.last('domino_state').state;
  assert.deepEqual(view.hand,g.hands[g.turn]);
  assert.deepEqual(other.last('domino_state').state.moves,[]);
  const [tile,side] = view.moves[0];
  const action = {roomId:room.id,match:g.match,version:g.version,tile,side};
  await other.send('domino_action',action);
  await actor.send('dooz_action',action);
  assert.equal(g.version,action.version);
  await actor.send('domino_action',action);
  await actor.send('domino_action',action);
  timer.fn();
  assert.equal(g.version,action.version+1);
  assert.equal(other.last('domino_state').state.opponentCount,6);
});

test('Checkers lobby, chat, input, timeout and reconnection', async () => {
  const {hub,player} = club();
  const host = player('host'), guest = player('guest');
  hub.clients.get(host.ws).supportsCheckers = true;
  await host.send('create_hokm_room',{gameType:'checkers'});
  const room = [...hub.hokmRooms.values()][0];
  assert.equal(room.seats.length,2);
  assert.equal(hub.getHokmRoomsList('checkers').length,1);
  assert.equal(hub.getHokmRoomsList('dooz').length,0);
  await guest.send('join_hokm_room',{roomId:room.id});
  assert.equal(guest.last('hokm_room_joined'),undefined);
  hub.clients.get(guest.ws).supportsCheckers = true;
  await guest.send('join_hokm_room',{roomId:room.id});
  await host.send('start_hokm_game');
  await guest.send('hokm_table_chat',{text:'سلام'});
  assert.equal(host.last('hokm_table_chat_message').message.controller,1);
  const g = room.duelGame;
  const action = {roomId:room.id,match:g.match,version:0,from:40,to:33};
  await guest.send('checkers_action',action);
  await host.send('dooz_action',action);
  assert.equal(g.version,0);
  await host.send('checkers_action',action);
  assert.equal(guest.last('checkers_state').state.board[33],0);
  room.duelTimer.fn();
  assert.equal(g.version,2);
  await guest.send('join_hokm_room',{roomId:room.id});
  assert.equal(guest.last('checkers_state').state.version,2);
});

test('chess seat ownership, legal moves, return and readiness for a rematch', async () => {
  const {hub,player} = club();
  const a = player('a'), b = player('b');
  for (const p of [a,b]) hub.clients.get(p.ws).supportsChess = true;
  await a.send('create_hokm_room',{gameType:'chess'});
  const room = [...hub.hokmRooms.values()][0];
  const roomId = room.id;
  await b.send('join_hokm_room',{roomId});
  await a.send('start_hokm_game');
  const match = room.duelGame.match;
  const move = (p,from,to) => p.send('chess_action',{roomId,match,version:room.duelGame.version,from,to});
  assert.equal(room.duelTimer.ms,30000);
  await move(b,53,45);
  assert.equal(room.duelGame.version,0);
  await move(a,53,45);
  await move(b,12,28);
  await move(a,54,38);
  await move(b,3,39);
  assert.equal(a.last('chess_state').state.winner,1);
  room.duelTimer.fn();
  assert.equal(room.status,'waiting');
  assert.deepEqual([...room.seats].map(s=>s.userId),['a','b']);
  assert.ok(room.seats.every(s=>!s.isReady));
  await a.send('toggle_hokm_ready');
  await a.send('start_hokm_game');
  assert.equal(room.status,'waiting');
  await b.send('toggle_hokm_ready');
  await a.send('start_hokm_game');
  assert.notEqual(room.duelGame.match,match);
});

test('both console players return to seats and stale exit cannot end a rematch', async () => {
  const {hub,player} = club();
  const a = player('a'), b = player('b');
  for (const p of [a,b]) hub.clients.get(p.ws).rematch = true;
  await a.send('create_room',{gameId:'sonic2'});
  const roomId = a.last('room_joined').room.id;
  const room = hub.rooms.get(roomId);
  await b.send('join_room',{roomId});
  await a.send('start_game',{roomId});
  const round = room.consoleRound;
  await b.send('end_console_game',{roomId,round});
  assert.equal(room.status,'ready');
  assert.ok(!room.seat1.ready && !room.seat2.ready);
  await b.send('join_room',{roomId});
  assert.equal(b.last('room_joined').room.seat2.ready,false);
  await a.send('console_ready',{roomId,round,ready:true});
  await a.send('start_game',{roomId});
  assert.equal(room.status,'ready');
  await b.send('console_ready',{roomId,round,ready:true});
  await a.send('start_game',{roomId});
  await b.send('end_console_game',{roomId,round});
  assert.equal(room.status,'playing');
  assert.equal(room.consoleRound,round+1);
});

test('contact restriction prevents private delivery, storage and invitations', async () => {
  const {hub,player} = club();
  const a = player('a'), b = player('b');
  hub.canContact = async () => false;
  await a.send('create_room',{gameId:'sonic2'});
  await a.send('invite_friend',{targetUserId:'b'});
  await a.send('private_chat',{targetUserId:'b',text:'hello'});
  assert.equal(b.last('room_invitation'),undefined);
  assert.equal(b.last('private_chat_message'),undefined);
  assert.equal(hub.privateMessages.size,0);
});

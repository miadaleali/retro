const { randomInt, randomUUID } = require('node:crypto');

const suits = ['s', 'h', 'd', 'c'];
const ranks = ['2','3','4','5','6','7','8','9','10','J','Q','K','A'];
const targets = { joker: [400, 800, 1200, 1600], plain: [400, 665, 1165] };
const nextSeat = seat => (seat + 3) % 4;
const joker = card => card === 'JR' || card === 'JB';
const suit = (card, trump) => joker(card) ? trump : card.slice(-1);
const power = card => card === 'JR' ? 14 : card === 'JB' ? 13 : ranks.indexOf(card.slice(0, -1));
const maxBid = rules => rules.jokers ? 200 : 165;
const minBid = rules => rules.jokers ? 120 : 100;

function options(msg) {
  const jokers = msg.jokers === true;
  const allowed = jokers ? targets.joker : targets.plain;
  if (!allowed.includes(msg.targetScore)) throw Error('امتیاز پایان بازی معتبر نیست');
  return { jokers, targetScore: msg.targetScore, aerial: msg.aerial === true, threePass: msg.threePass === true };
}

function deal(g, opener) {
  const cards = suits.flatMap(s => ranks.map(r => r + s));
  if (g.rules.jokers) cards.push('JR','JB');
  for (let i = cards.length - 1; i > 0; i--) {
    const j = randomInt(i + 1);
    [cards[i], cards[j]] = [cards[j], cards[i]];
  }
  Object.assign(g, { round: g.round + 1, opener, turn: opener, phase: 'bid', declarer: -1,
    bid: 0, aerial: false, passed: [], bids: [null,null,null,null], trump: null,
    tricks: [0,0], handPoints: [0,0], captured: [[],[]], table: [], white: [], red: [], result: null,
    hands: Array.from({length: 4}, () => cards.splice(0,12)), kitty: cards });
}

function start(rules, opener) {
  const g = { id: randomUUID(), rules, score: [0,0], round: 0, version: 1 };
  deal(g, opener);
  return g;
}

function declare(g, seat, n, aerial) {
  g.declarer = seat;
  g.bid = n;
  g.bids[seat] = n;
  if (aerial || n === maxBid(g.rules)) {
    g.aerial = aerial;
    g.turn = seat;
    g.phase = aerial ? 'play' : 'exchange';
  }
}

function bid(g, seat, msg) {
  if (msg.action === 'pass') {
    g.passed.push(seat);
    if (!g.bid && g.passed.length >= (g.rules.threePass ? 3 : 4)) {
      deal(g, nextSeat(g.opener));
      return;
    }
  } else if (msg.action === 'aerial' && g.rules.aerial) {
    declare(g, seat, maxBid(g.rules), true);
  } else if (msg.action === 'bid' && Number.isInteger(msg.amount) &&
      msg.amount >= minBid(g.rules) && msg.amount <= maxBid(g.rules) &&
      msg.amount % 5 === 0 && msg.amount > g.bid) {
    declare(g, seat, msg.amount, false);
  } else throw Error('خواندن در این نوبت معتبر نیست');
  if (g.passed.length === 3 && g.declarer >= 0) g.phase = g.aerial ? 'play' : 'exchange';
  if (g.phase !== 'bid') {
    g.turn = g.declarer;
    return;
  }
  do { g.turn = nextSeat(g.turn); } while (g.passed.includes(g.turn) || g.turn === g.declarer);
}

function exchange(g, seat, discard) {
  const pool = [...g.hands[seat], ...g.kitty];
  if (!Array.isArray(discard) || discard.length !== g.kitty.length ||
      new Set(discard).size !== discard.length || !discard.every(c => pool.includes(c))) {
    throw Error('تعداد برگ‌های کف درست نیست');
  }
  g.hands[seat] = pool.filter(c => !discard.includes(c));
  g.kitty = [...discard];
  g.phase = 'play';
}

function legal(g, seat) {
  const hand = g.hands[seat];
  if (!g.table.length) return hand;
  const lead = suit(g.table[0].card, g.trump);
  const follows = hand.filter(card => suit(card, g.trump) === lead);
  return follows.length ? follows : hand;
}

function trickWinner(table, trump) {
  return table.reduce((best, play) => {
    const s = suit(play.card, trump), b = suit(best.card, trump);
    return ((s === b && power(play.card) > power(best.card)) || (s === trump && b !== trump)) ? play : best;
  }).seat;
}

function play(g, seat, card, chosenTrump) {
  if (!legal(g, seat).includes(card)) throw Error('این برگ قابل بازی نیست');
  if (!g.trump) {
    if (joker(card) && !suits.includes(chosenTrump)) throw Error('خال حکم را انتخاب کنید');
    g.trump = suit(card, chosenTrump);
  }
  g.hands[seat].splice(g.hands[seat].indexOf(card),1);
  g.table.push({ seat, card });
  if (g.table.length === 4) {
    g.turn = trickWinner(g.table, g.trump);
    g.phase = 'trick';
  } else g.turn = nextSeat(seat);
}

function cardPoints(card) {
  if (card === 'JR') return 25;
  if (card === 'JB') return 20;
  const rank = card.slice(0,-1);
  return rank === 'A' || rank === '10' ? 10 : rank === '5' ? 5 : 0;
}

function scoreHand(g, points, concession = null) {
  const maker = g.declarer % 2, other = 1 - maker;
  const delta = [...points];
  const sweep = g.tricks[maker] === 12 || (!g.rules.jokers && points[other] === 0 && !g.aerial);
  if (g.aerial) {
    const award = {400:400,800:600,1200:800,1600:1200,665:600,1165:800}[g.rules.targetScore];
    delta[maker] = sweep ? award : -award;
  } else if (sweep) delta[maker] = g.bid * 2;
  else if (points[maker] < g.bid || concession === maker) {
    delta[maker] = points[other] > maxBid(g.rules)/2 ? -2*g.bid : -g.bid;
  }
  g.score = g.score.map((n,i) => n + delta[i]);
  g.phase = 'result';
  g.handPoints = [...points];
  g.result = { points, delta, concession, over: g.score[0] !== g.score[1] && (Math.max(...g.score) >= g.rules.targetScore ||
    Math.abs(g.score[0] - g.score[1]) >= g.rules.targetScore) };
}

function collect(g) {
  const team = g.turn % 2;
  g.tricks[team]++;
  g.captured[team].push(...g.table.map(p => p.card));
  g.handPoints = capturedPoints(g);
  g.table = [];
  if (g.tricks[0] + g.tricks[1] !== 12) { g.phase = 'play'; return; }
  settleCaptured(g);
}

function capturedPoints(g) {
  return g.captured.map((cards, team) => g.tricks[team]*5 + cards.reduce((n, card) => n + cardPoints(card), 0));
}

function settleCaptured(g, concession = null) {
  const maker = g.declarer % 2;
  const defenders = 1 - maker;
  g.captured[maker].push(...g.kitty);
  g.kitty = [];
  const total = maxBid(g.rules);
  const taken = g.tricks[defenders]*5 + g.captured[defenders].reduce((n,c) => n+cardPoints(c),0);
  const points = [0,0];
  points[defenders] = Math.min(total,taken);
  points[maker] = total - points[defenders];
  scoreHand(g, points, concession);
}

function flag(g, seat, color) {
  if (['result','ended'].includes(g.phase) || (color === 'white' && g.phase !== 'play' && g.phase !== 'trick')) {
    throw Error('پرچم در این مرحله فعال نیست');
  }
  if (g[color].includes(seat)) g[color] = g[color].filter(i => i !== seat);
  else g[color].push(seat);
  if (color === 'red' && new Set([...g.red, ...(g.idleRed || [])]).size >= 3) g.phase = 'ended';
  if (color === 'white' && g.white.includes((seat+2)%4) && g.white.includes(seat)) {
    const recipient = 1 - seat%2;
    g.tricks[recipient] += 12 - g.tricks[0] - g.tricks[1];
    g.captured[recipient].push(...g.table.map(p => p.card), ...g.hands.flat());
    g.table = [];
    g.hands = [[],[],[],[]];
    settleCaptured(g, seat%2);
  }
}

function act(g, seat, msg) {
  if (msg.action === 'white' || msg.action === 'red') flag(g, seat, msg.action);
  else {
    const earlyAerial = msg.action === 'aerial' && g.phase === 'bid' && g.rules.aerial && !g.passed.includes(seat);
    if (g.turn !== seat && !earlyAerial) throw Error('نوبت شما نیست');
    if (g.phase === 'bid') bid(g, seat, msg);
    else if (g.phase === 'exchange' && msg.action === 'exchange') exchange(g, seat, msg.cards);
    else if (g.phase === 'play' && msg.action === 'play') play(g, seat, msg.card, msg.trump);
    else throw Error('حرکت در این مرحله معتبر نیست');
  }
  g.version++;
}

function bot(g) {
  const hand = g.hands[g.turn];
  if (g.phase === 'bid') {
    const limit = minBid(g.rules) + 5*(hand.filter(c => power(c)>=11).length-2);
    const amount = Math.max(minBid(g.rules), g.bid) + 5;
    return limit >= amount || (!g.bid && g.passed.length === 3) ? {action:'bid',amount} : {action:'pass'};
  }
  if (g.phase === 'exchange') {
    const cards = [...hand,...g.kitty].sort((a,b) => power(a)-power(b)).slice(0,g.kitty.length);
    return {action:'exchange', cards};
  }
  const moves = [...legal(g,g.turn)].sort((a,b) => power(a)-power(b));
  const card = moves.find(c => g.table.length && trickWinner([...g.table,{seat:g.turn,card:c}],g.trump)===g.turn) || moves[0];
  const trump = [...suits].sort((a,b) => hand.filter(c=>c.endsWith(b)).length-hand.filter(c=>c.endsWith(a)).length)[0];
  return {action:'play',card,trump};
}

function view(g, seat) {
  const {hands, kitty, captured, ...visible} = g;
  return { ...visible, handPoints: g.result?.points || g.handPoints || capturedPoints(g), hand: hands[seat], counts: hands.map(h=>h.length), legal: g.phase === 'play' && seat === g.turn ? legal(g,seat) : [],
    kitty: g.phase === 'exchange' && g.declarer === seat ? kitty : [], kittySize: kitty.length };
}

module.exports = { options, start, deal, act, bot, collect, view, nextSeat, legal, trickWinner, scoreHand };

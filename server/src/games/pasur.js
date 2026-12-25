const { randomInt, randomUUID } = require('node:crypto');

const ranks = ['A','2','3','4','5','6','7','8','9','10','J','Q','K'];
const rank = card => ranks.indexOf(card.slice(0, -1)) + 1;
const club = card => card.endsWith('c');
const points = card => card === '10d' ? 3 : card === '2c' ? 2 : [1,11].includes(rank(card)) ? 1 : 0;
const sum = cards => cards.reduce((total, card) => total + points(card), 0);

function shuffle(cards) {
  for (let i = cards.length - 1; i > 0; i--) {
    const j = randomInt(i + 1);
    [cards[i], cards[j]] = [cards[j], cards[i]];
  }
}

function deal(g) {
  g.hands = [g.deck.splice(0,4), g.deck.splice(0,4)];
  g.deal++;
}

function round(g) {
  const deck = ranks.flatMap(r => [...'shdc'].map(s => r + s));
  shuffle(deck);
  const table = deck.filter(c => rank(c) !== 11).slice(0,4);
  const rest = deck.filter(c => !table.includes(c));
  shuffle(rest);
  Object.assign(g, { deck:rest, table, piles:[[],[]], sur:[0,0], last:null, lastTaker:null,
    result:null, turn:g.opener, deal:0, round:g.round + 1, version:g.version + 1 });
  deal(g);
}

function start(opener, target = 62) {
  const g = { target, opener, match:randomUUID(), version:0, round:0, score:[0,0], winner:-1 };
  round(g);
  return g;
}

// Empty capture is legal only when this card cannot take anything.
function choices(card, table) {
  const r = rank(card);
  if (r === 11) return [table.filter(c => rank(c) <= 11)];
  const sets = [];
  if (r > 11) {
    for (const c of table) if (rank(c) === r) sets.push([c]);
  } else {
    function visit(from, left, chosen) {
      if (!left) { sets.push(chosen); return; }
      for (let i = from; i < table.length; i++) {
        const n = rank(table[i]);
        if (n <= left) visit(i + 1, left - n, [...chosen, table[i]]);
      }
    }
    visit(0, 11 - r, []);
  }
  return sets.length ? sets : [[]];
}

function finish(g) {
  g.piles[g.lastTaker ?? g.opener].push(...g.table);
  g.table = [];
  g.result = g.piles.map((pile, i) => sum(pile) + (pile.filter(club).length >= 7 ? 7 : 0) + g.sur[i] * 5);
  g.score = g.score.map((n, i) => n + g.result[i]);
  if (Math.max(...g.score) >= g.target && g.score[0] !== g.score[1]) g.winner = g.score[0] > g.score[1] ? 0 : 1;
  g.opener = 1 - g.opener;
}

function play(g, card, take) {
  const seat = g.turn;
  if (g.result || !g.hands[seat].includes(card) || !Array.isArray(take) || take.length > g.table.length) return false;
  const valid = choices(card, g.table).some(set => set.length === take.length && set.every(c => take.includes(c)));
  if (!valid) return false;
  g.hands[seat].splice(g.hands[seat].indexOf(card), 1);
  g.last = { seat, card, take };
  if (take.length) {
    g.piles[seat].push(card, ...take);
    g.lastTaker = seat;
    g.table = g.table.filter(c => !take.includes(c));
    if (!g.table.length && rank(card) !== 11 && g.deck.length && g.score[seat] < 50) {
      if (g.sur[1-seat]) g.sur[1-seat]--;
      else g.sur[seat]++;
    }
  } else g.table.push(card);
  g.turn = 1 - seat;
  g.version++;
  if (g.hands.every(hand => !hand.length)) {
    if (g.deck.length) deal(g);
    else finish(g);
  }
  return true;
}

function automatic(g) {
  if (g.winner >= 0) return;
  if (g.result) return round(g);
  let best;
  for (const card of g.hands[g.turn]) {
    for (const take of choices(card, g.table)) {
      const sweep = take.length && take.length === g.table.length && rank(card) !== 11 && g.deck.length && g.score[g.turn] < 50;
      const cards = [card, ...take];
      const value = take.length ? (sweep ? 50 : 0) + sum(cards)*8 + cards.filter(club).length*4 + take.length
        : -points(card)*8 - (club(card) ? 4 : 0) - (rank(card) === 11 ? 9 : 0);
      if (!best || value > best.value) best = { card, take, value };
    }
  }
  play(g, best.card, best.take);
}

function view(g, seat) {
  const { match, version, turn, table, score, sur, round, deal, result, winner, last } = g;
  const hand = g.hands[seat];
  return { target:g.target, match, version, turn, table, score, sur, round, deal, result, winner, last, hand,
    clubs:g.piles.map(p => p.filter(club).length), opponentCount:g.hands[1-seat].length,
    choices:seat === turn && !result ? Object.fromEntries(hand.map(c => [c, choices(c, table)])) : {} };
}

module.exports = { start, play, choices, automatic, view };

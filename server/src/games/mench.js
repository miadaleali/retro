// Each seat counts from its own entrance. 0..39 share the track, 40..43 are private.
const { randomInt, randomUUID } = require('node:crypto');

function start(turn) {
  return { match: randomUUID(), version: 0, turn, die: 0, attempts: 0, moves: [],
    pieces: Array.from({ length: 4 }, () => [-1, -1, -1, -1]), winner: -1 };
}

function destination(position, die) {
  return position < 0 ? (die === 6 ? 0 : -1) : position + die;
}

function victim(g, to) {
  if (to >= 40) return null;
  const square = (g.turn * 10 + to) % 40;
  for (let seat = 0; seat < 4; seat++) {
    if (seat === g.turn) continue;
    const piece = g.pieces[seat].indexOf((square - seat * 10 + 40) % 40);
    if (piece >= 0) return { seat, piece };
  }
  return null;
}

function roll(g, die = randomInt(1, 7), auto = false) {
  if (g.die || g.winner >= 0) return false;
  const row = g.pieces[g.turn];
  g.die = die;
  g.auto = auto;
  g.last = { seat: g.turn, die, auto };
  g.moves = row.flatMap((position, index) => {
    const to = destination(position, die);
    if (to < 0 || to > 43 || row.includes(to)) return [];
    // A piece cannot jump over another one inside the finish lane.
    if (row.some(p => p >= 40 && p > position && p < to)) return [];
    return [index];
  });
  g.version++;
  return true;
}

function advance(g, piece, auto = false) {
  if (!g.die || g.winner >= 0) return false;
  const row = g.pieces[g.turn];
  let again = g.die === 6;
  if (g.moves.length) {
    if (!g.moves.includes(piece)) return false;
    const to = destination(row[piece], g.die);
    const hit = victim(g, to);
    if (hit) g.pieces[hit.seat][hit.piece] = -1;
    row[piece] = to;
    Object.assign(g.last, { piece, auto: auto || g.auto });
    if (hit) g.last.hit = hit;
    if (row.every(p => p >= 40)) g.winner = g.turn;
    g.attempts = 0;
  } else {
    g.last.pass = true;
    if (!again && row.includes(-1) && row.every(p => p === -1 || p >= 40)) {
      again = ++g.attempts < 3;
    }
  }
  if (!again && g.winner < 0) {
    g.turn = (g.turn + 1) % 4;
    g.attempts = 0;
  }
  g.auto = false;
  g.moves = [];
  g.die = 0;
  g.version++;
  return true;
}

function automatic(g) {
  if (!g.die) return roll(g, undefined, true);
  const score = i => {
    const from = g.pieces[g.turn][i];
    const to = destination(from, g.die);
    return (victim(g, to) ? 200 : 0) + (from < 0 ? 100 : to);
  };
  const best = [...g.moves].sort((a, b) => score(b) - score(a))[0];
  return advance(g, best, true);
}

module.exports = { start, roll, advance, automatic };

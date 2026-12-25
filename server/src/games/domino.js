const {randomInt, randomUUID} = require('node:crypto');

// A tile is encoded as 10 * low + high. The chain stores oriented pairs.
const ends = id => [Math.floor(id / 10), id % 10];
const pips = id => Math.floor(id / 10) + id % 10;
const total = hand => hand.reduce((n,id) => n + pips(id), 0);

function round(g) {
  const tiles = [];
  for (let a = 0; a <= 6; a++) for (let b = a; b <= 6; b++) tiles.push(10*a+b);
  for (let i = tiles.length-1; i > 0; i--) {
    const j = randomInt(i+1);
    [tiles[i], tiles[j]] = [tiles[j], tiles[i]];
  }
  g.hands = [tiles.splice(0,7), tiles.splice(0,7)];
  g.bank = tiles;
  g.chain = [];
  g.result = null;
  g.last = null;
  g.round++;
  g.version++;
  if (g.round === 1) {
    const all = g.hands.flat();
    const doubles = all.filter(t => t % 11 === 0);
    g.opening = doubles.length ? Math.max(...doubles) : all.sort((a,b) => pips(b)-pips(a) || b-a)[0];
    g.turn = g.hands[0].includes(g.opening) ? 0 : 1;
  } else g.opening = null;
}

function start(target) {
  const g = {match:randomUUID(), version:0, round:0, score:[0,0], target, winner:-1};
  round(g);
  return g;
}

function options(g, seat) {
  const moves = [];
  for (const tile of g.hands[seat]) {
    const pair = ends(tile);
    if (!g.chain.length) {
      if (g.opening == null || tile === g.opening) moves.push([tile,'right']);
    } else {
      if (pair.includes(g.chain[0][0])) moves.push([tile,'left']);
      if (pair.includes(g.chain[g.chain.length-1][1])) moves.push([tile,'right']);
    }
  }
  return moves;
}

function finish(g) {
  const remaining = g.hands.map(total);
  const winner = !g.hands[0].length ? 0 : !g.hands[1].length ? 1 :
    remaining[0] === remaining[1] ? -1 : Number(remaining[1] < remaining[0]);
  const points = Math.abs(remaining[0] - remaining[1]);
  g.result = {winner, points, remaining};
  if (winner >= 0) {
    g.score[winner] += points;
    if (g.score[winner] >= g.target) g.winner = winner;
    g.turn = winner;
  } else g.turn = 1-g.turn;
}

function play(g, tile, side) {
  if (g.result) return false;
  const seat = g.turn;
  const hand = g.hands[seat];
  const moves = options(g,seat);
  if (!moves.length) {
    if (side !== (g.bank.length ? 'draw' : 'pass')) return false;
    if (side === 'draw') {
      // Draw to the first playable tile, keeping the turn for the player's choice.
      do { hand.push(g.bank.pop()); } while (g.bank.length && !options(g,seat).length);
    } else g.turn = 1-seat;
  } else {
    if (!moves.some(([id,end]) => tile === id && side === end)) return false;
    hand.splice(hand.indexOf(tile),1);
    const pair = ends(tile);
    if (side === 'left') {
      if (pair[1] !== g.chain[0][0]) pair.reverse();
      g.chain.unshift(pair);
    } else {
      if (g.chain.length && pair[0] !== g.chain[g.chain.length-1][1]) pair.reverse();
      g.chain.push(pair);
    }
    g.turn = 1-seat;
  }
  g.last = {seat,side};
  g.version++;
  if (!hand.length || (!g.bank.length && !options(g,0).length && !options(g,1).length)) finish(g);
  return true;
}

function automatic(g) {
  if (g.winner >= 0) return;
  if (g.result) return round(g);
  const moves = options(g,g.turn).sort(([a],[b]) => pips(b)-pips(a));
  if (moves.length) play(g,...moves[0]);
  else play(g,null,g.bank.length ? 'draw' : 'pass');
}

function view(g,seat) {
  const {match,version,turn,round,chain,score,target,result,winner,last} = g;
  return {match,version,turn,round,chain,score,target,result,winner,last,
    hand:g.hands[seat], opponentCount:g.hands[1-seat].length, bankCount:g.bank.length,
    moves:seat === turn && !result ? options(g,seat) : []};
}

module.exports = {start, play, automatic, view, options};

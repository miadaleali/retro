const { randomUUID, randomInt } = require('node:crypto');

const grid = [[0,1,2],[3,4,5],[6,7,8],[0,3,6],[1,4,7],[2,5,8],[0,4,8],[2,4,6]];
// Clockwise from the upper left, outer ring first, then middle and inner.
const lines = [];
for (const base of [0,8,16]) {
  for (const i of [0,2,4,6]) lines.push([base+i, base+i+1, base+(i+2)%8]);
}
for (const mid of [1,3,5,7]) lines.push([mid, mid+8, mid+16]);
const adjacent = Array.from({length:24}, () => []);
for (const [a,b,c] of lines) {
  adjacent[a].push(b);
  adjacent[b].push(a,c);
  adjacent[c].push(b);
}

function start(turn, mode) {
  const nine = mode === 'nine';
  return { match:randomUUID(), version:0, mode, turn, winner:-1, line:[], capture:false,
    board:Array(nine ? 24 : 9).fill(-1), stock:nine ? [9,9] : [0,0], quiet:0, seen:new Map() };
}

function cells(board, owner) {
  return board.flatMap((p,i) => p === owner ? [i] : []);
}
function mill(board, point, owner, paths = lines) {
  return paths.find(line => line.includes(point) && line.every(i => board[i] === owner));
}

function actions(g) {
  if (g.winner >= 0) return [];
  const {board, turn} = g;
  if (g.capture) {
    const all = cells(board, 1-turn);
    const exposed = all.filter(i => !mill(board, i, 1-turn));
    return (exposed.length ? exposed : all).map(to => [-1,to]);
  }
  const empty = cells(board, -1);
  if (g.mode === 'classic' || g.stock[turn] > 0) return empty.map(to => [-1,to]);
  const mine = cells(board, turn);
  if (mine.length < 3) return [];
  return mine.flatMap(from => (mine.length === 3 ? empty : adjacent[from].filter(i => board[i] < 0))
    .map(to => [from,to]));
}

function play(g, from, to) {
  if (!actions(g).some(([a,b]) => a === from && b === to)) return false;
  const {board,turn} = g;
  g.version++;
  g.last = { from, to, seat:turn, capture:g.capture };
  if (g.capture) {
    board[to] = -1;
    g.capture = false;
    g.quiet = 0;
  } else {
    if (from >= 0) board[from] = -1;
    board[to] = turn;
    if (g.mode === 'classic') {
      g.line = mill(board, to, turn, grid) || [];
      if (g.line.length) g.winner = turn;
      else if (!board.includes(-1)) g.winner = 2;
      else g.turn = 1-turn;
      return true;
    }
    if (from < 0) g.stock[turn]--;
    else g.quiet++;
    g.line = mill(board, to, turn) || [];
    if (g.line.length && board.includes(1-turn)) {
      g.capture = true;
      return true;
    }
  }
  g.turn = 1-turn;
  if (g.stock[g.turn] + cells(board, g.turn).length < 3 || !actions(g).length) g.winner = turn;
  else if (!g.stock[0] && !g.stock[1]) {
    const key = g.turn + ':' + board.join(',');
    const times = (g.seen.get(key) || 0) + 1;
    g.seen.set(key, times);
    if (times >= 3 || g.quiet >= 100) g.winner = 2;
  }
  return true;
}

function automatic(g) {
  const paths = g.mode === 'classic' ? grid : lines;
  const options = actions(g);
  if (!options.length) return;
  const score = ([from,to]) => {
    const b = [...g.board];
    if (from >= 0) b[from] = -1;
    const owner = g.capture ? 1-g.turn : g.turn;
    b[to] = owner;
    let value = mill(b,to,owner,paths) ? 100 : 0;
    for (const line of paths.filter(line => line.includes(to))) {
      const others = line.filter(i => i !== to);
      if (others.every(i => b[i] === 1-owner)) value += 30;
      if (others.some(i => b[i] === owner) && others.some(i => b[i] === -1)) value += 4;
      value++;
    }
    return value;
  };
  const ranked = options.map(move => ({move, value:score(move)}));
  const top = Math.max(...ranked.map(o => o.value));
  const best = ranked.filter(o => o.value === top);
  play(g, ...best[randomInt(best.length)].move);
}

function view(g) {
  const {seen, ...state} = g;
  return {...state, actions:actions(g)};
}
module.exports = {start, play, automatic, view, actions};

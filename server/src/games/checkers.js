const {randomUUID, randomInt} = require('node:crypto');

// English draughts. Men are 0/1, kings 2/3, and empty squares -1.
function actions(g) {
  if (g.winner >= 0) return [];
  const jumps = [], steps = [];
  for (let from=0; from<64; from++) {
    const piece = g.board[from];
    if (piece%2 !== g.turn || (g.forced >= 0 && g.forced !== from)) continue;
    const col = from%8;
    for (const dy of piece >= 2 ? [-1,1] : [g.turn ? 1 : -1]) {
      for (const dx of [-1,1]) {
        if (col+dx < 0 || col+dx > 7) continue;
        const next = from+8*dy+dx;
        if (g.board[next] === -1 && g.forced < 0) steps.push([from,next]);
        const to = next+8*dy+dx;
        if (col+2*dx >= 0 && col+2*dx < 8 && g.board[next]%2 === 1-g.turn &&
            g.board[to] === -1) jumps.push([from,to]);
      }
    }
  }
  return jumps.length ? jumps : steps;
}

function repeated(g) {
  const key = g.turn+':'+g.board.join(',');
  g.positions.set(key, (g.positions.get(key)||0)+1);
  return g.positions.get(key) >= 3;
}

function start(turn=0) {
  const board = Array.from({length:64}, (_,i) => {
    const row = Math.floor(i/8);
    return (row+i)%2 === 0 ? -1 : row < 3 ? 1 : row >= 5 ? 0 : -1;
  });
  const g = {match:randomUUID(),mode:'checkers',version:0,turn,board,winner:-1,
    last:null,forced:-1,quiet:0,positions:new Map()};
  repeated(g);
  return g;
}

function play(g,from,to) {
  if (!actions(g).some(([a,b]) => a===from && b===to)) return false;
  const piece = g.board[from], jump = Math.abs(to-from)>9;
  const crown = piece<2 && (to<8 || to>=56);
  g.board[from] = -1;
  g.board[to] = crown ? piece+2 : piece;
  if (jump) g.board[(from+to)/2] = -1;
  g.last = {from,to};
  g.version++;
  if (jump || piece<2) {
    g.quiet = 0;
    g.positions.clear();
  } else g.quiet++;
  if (jump && !crown) {
    g.forced = to;
    if (actions(g).length) return true;
  }
  g.forced = -1;
  g.turn = 1-g.turn;
  if (!actions(g).length) g.winner = 1-g.turn;
  else if (repeated(g) || g.quiet>=80) g.winner = 2;
  return true;
}

function automatic(g) {
  const moves = actions(g);
  if (moves.length) play(g,...moves[randomInt(moves.length)]);
}

function view(g) {
  const {positions,...state} = g;
  const moves = actions(g);
  return {...state,actions:moves,capture:moves.some(([a,b])=>Math.abs(a-b)>9)};
}
module.exports = {start,actions,play,automatic,view};

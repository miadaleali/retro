const {randomUUID, randomInt} = require('node:crypto');
// chess.js 1.4.0, unmodified npm CommonJS distribution, BSD-2-Clause.
const {Chess} = require('../vendor/chess.js/dist/cjs/chess.js');
const types = 'pnbrqk';
const index = square => (8-Number(square[1]))*8 + square.charCodeAt(0)-97;
const value = {p:1,n:3,b:3,r:5,q:9,k:0};

function refresh(g) {
  const engine = g.engine;
  g.moves = engine.moves({verbose:true});
  g.check = engine.isCheck();
  if (!g.moves.length) {
    g.winner = g.check ? 1-g.turn : 2;
    g.reason = g.check ? 'مات' : 'پات';
  } else if (engine.isInsufficientMaterial() || engine.isThreefoldRepetition() || engine.isDrawByFiftyMoves()) {
    g.winner = 2;
    g.reason = engine.isInsufficientMaterial() ? 'مهره‌های ناکافی' :
      engine.isThreefoldRepetition() ? 'تکرار سه‌بارهٔ وضعیت' : 'قانون پنجاه حرکت';
  }
  if (g.winner >= 0) g.moves = [];
}

function start(white=0, fen) {
  const engine = new Chess(fen);
  const g = {engine,white,turn:engine.turn()==='w' ? white : 1-white,
    match:randomUUID(),version:0,winner:-1,last:null};
  refresh(g);
  return g;
}

function apply(g,m) {
  g.engine.move({from:m.from,to:m.to,promotion:m.promotion});
  g.last = {from:index(m.from),to:index(m.to),san:m.san};
  g.version++;
  g.turn = 1-g.turn;
  refresh(g);
  return true;
}

function play(g,from,to,promotion) {
  const m = g.moves.find(m => index(m.from)===from && index(m.to)===to && m.promotion===promotion);
  return m ? apply(g,m) : false;
}

function automatic(g) {
  if (!g.moves.length) return;
  const rank = m => m.san.endsWith('#') ? 100 : (value[m.captured]||0)+(value[m.promotion]||0)+(m.san.endsWith('+') ? .5 : 0);
  const best = Math.max(...g.moves.map(rank));
  const options = g.moves.filter(m => rank(m)===best);
  apply(g,options[randomInt(options.length)]);
}

function view(g) {
  const {match,version,turn,winner,reason,white,last,check} = g;
  const board = g.engine.board().flat().map(p=>p ? types.indexOf(p.type)*2+(p.color==='w'?0:1) : -1);
  const actions = g.moves.filter(m=>!m.promotion || m.promotion==='q').map(m=>[index(m.from),index(m.to)]);
  return {match,version,turn,winner,reason,white,last,check,board,actions,mode:'chess',capture:false};
}
module.exports = {start,play,automatic,view};

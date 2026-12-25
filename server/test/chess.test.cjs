const test = require('node:test');
const assert = require('node:assert/strict');
const C = require('../src/games/chess');

test('legal opening, checkmate and immutable final position', () => {
  const g = C.start(1);
  assert.equal(g.turn,1);
  assert.equal(C.view(g).actions.length,20);
  assert.equal(C.play(g,52,28),false);
  for (const move of [[53,45],[12,28],[54,38],[3,39]]) assert.ok(C.play(g,...move));
  assert.equal(g.winner,0);
  assert.equal(C.view(g).reason,'مات');
  C.automatic(g);
  assert.equal(g.version,4);
});

test('castling, en passant and explicit underpromotion', () => {
  const castle = C.start(0,'r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1');
  assert.ok(C.play(castle,60,62));
  assert.equal(C.view(castle).board[61],6);
  const g = C.start();
  for (const move of [[52,36],[8,16],[36,28],[11,27],[28,19]]) assert.ok(C.play(g,...move));
  assert.equal(C.view(g).board[27],-1);
  const pawn = C.start(0,'7k/P7/8/8/8/8/8/7K w - - 0 1');
  assert.equal(C.play(pawn,8,0,'k'),false);
  assert.ok(C.play(pawn,8,0,'n'));
  assert.equal(C.view(pawn).board[0],2);
  assert.equal(pawn.winner,2);
});

test('stalemate, repetition and automatic moves', () => {
  assert.equal(C.start(0,'7k/5K2/6Q1/8/8/8/8/8 b - - 0 1').winner,2);
  const g = C.start();
  for (let i=0;i<2;i++) for (const m of [[62,45],[6,21],[45,62],[21,6]]) assert.ok(C.play(g,...m));
  assert.equal(g.winner,2);
  const bot = C.start();
  C.automatic(bot);
  assert.equal(bot.turn,1);
});

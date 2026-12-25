const test = require('node:test');
const assert = require('node:assert/strict');
const D = require('../src/games/dooz');

test('classic: occupied cells, diagonal win, draw and closed board', () => {
  const g = D.start(0,'classic');
  assert.ok(D.play(g,-1,0));
  assert.equal(D.play(g,-1,0), false);
  for (const to of [1,4,2,8]) assert.ok(D.play(g,-1,to));
  assert.equal(g.winner,0);
  assert.deepEqual(g.line,[0,4,8]);
  assert.equal(D.play(g,-1,3),false);
  const tie = D.start(0,'classic');
  for (const to of [0,1,2,4,3,5,7,6,8]) assert.ok(D.play(tie,-1,to));
  assert.equal(tie.winner,2);
});

test('classic bot blocks an immediate threat and takes a winning move', () => {
  const g = D.start(0,'classic');
  for (const to of [0,4,1]) D.play(g,-1,to);
  D.automatic(g);
  assert.equal(g.board[2],1);
  D.play(g,-1,5);
  D.automatic(g);
  assert.equal(g.winner,1);
});

function position(a,b) {
  const g = D.start(0,'nine');
  g.stock = [0,0];
  a.forEach(i => g.board[i] = 0);
  b.forEach(i => g.board[i] = 1);
  return g;
}

test('nine: placement, protected mill, extra removal and correct next turn', () => {
  const g = D.start(0,'nine');
  for (const to of [0,3,1,4,2]) assert.ok(D.play(g,-1,to));
  assert.equal(g.capture,true);
  assert.equal(g.turn,0);
  assert.equal(D.play(g,-1,0),false);
  assert.ok(D.play(g,-1,4));
  assert.equal(g.turn,1);
  assert.deepEqual(g.stock,[6,7]);
  const p = position([0,1,3,6],[8,9,10,12]);
  assert.ok(D.play(p,3,2));
  assert.deepEqual(D.actions(p),[[-1,12]]);
  assert.equal(D.play(p,-1,9),false);
  assert.ok(D.play(p,-1,12));
  assert.equal(p.winner,-1);
});

test('nine: adjacency, cross-ring mill, flying and win by reducing to two', () => {
  const g = position([1,9,4,6],[8,10,12]);
  assert.equal(D.play(g,4,17),false);
  assert.ok(D.play(g,1,2));
  assert.ok(D.play(g,8,23));
  const p = position([1,9,4],[8,10,12]);
  assert.ok(D.play(p,4,17));
  assert.ok(p.capture);
  assert.ok(D.play(p,-1,8));
  assert.equal(p.winner,0);
  assert.deepEqual(D.actions(p),[]);
});

test('nine: blocked opponent loses and repeated position draws', () => {
  const g = position([1,3,5,15],[0,2,4,6]);
  assert.ok(D.play(g,15,7));
  assert.equal(g.winner,0);
  const p = position([0,2,4],[8,10,12]);
  for (let i=0;i<2;i++) {
    for (const [a,b] of [[0,7],[8,15],[7,0],[15,8]]) assert.ok(D.play(p,a,b));
  }
  D.play(p,0,7);
  assert.equal(p.winner,2);
  assert.ok(!D.view(p).seen);
});

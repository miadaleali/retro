const test = require('node:test');
const assert = require('node:assert/strict');
const Mench = require('../src/games/mench');

test('three attempts from base, six enters and grants another roll, no stacking', () => {
  const g = Mench.start(3);
  for (const die of [2,3,4]) {
    assert.equal(g.turn, 3);
    Mench.roll(g, die);
    assert.deepEqual(g.moves, []);
    Mench.automatic(g);
  }
  assert.equal(g.turn, 0);
  Mench.roll(g, 6);
  assert.equal(Mench.roll(g, 1), false);
  assert.equal(Mench.advance(g, 7), false);
  Mench.advance(g, 2);
  assert.equal(Object.hasOwn(g.last, "hit"), false);
  assert.equal(g.turn, 0);
  assert.equal(g.pieces[0][2], 0);
  Mench.roll(g, 6);
  assert.deepEqual(g.moves, [2]);
});

test('automatic move chooses a capture across the wrap and leaves private lanes alone', () => {
  const g = Mench.start(3);
  g.pieces[3] = [8, 24, -1, -1];
  g.pieces[0] = [1, 41, -1, -1];
  Mench.roll(g, 3);
  Mench.automatic(g);
  assert.equal(g.pieces[3][0], 11);
  assert.deepEqual(g.last.hit, { seat: 0, piece: 0 });
  assert.deepEqual(g.pieces[0], [-1,41,-1,-1]);
  assert.equal(g.turn, 0);
});

test('finish requires four exact positions and cannot jump a home piece', () => {
  const g = Mench.start(0);
  g.pieces[0] = [39,40,42,43];
  Mench.roll(g, 2);
  assert.deepEqual(g.moves, []);
  const end = Mench.start(2);
  end.pieces[2] = [39,41,42,43];
  Mench.roll(end, 1);
  Mench.advance(end, 0);
  assert.equal(end.winner, 2);
  assert.equal(Mench.roll(end, 6), false);
});

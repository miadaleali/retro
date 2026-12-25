const test = require('node:test');
const assert = require('node:assert/strict');
const C = require('../src/games/checkers');

function position(pieces) {
  const g = C.start();
  g.board.fill(-1);
  Object.assign(g.board,pieces);
  g.positions.clear();
  return g;
}

test('standard opening, no backwards moves or edge wrapping', () => {
  const g = C.start();
  for (const seat of [0,1]) assert.equal(g.board.filter(p=>p===seat).length,12);
  assert.equal(C.actions(g).length,7);
  assert.ok(C.play(g,40,33));
  assert.equal(C.play(g,33,40),false);
  assert.deepEqual(C.actions(position({40:0,31:1})),[[40,33]]);
  assert.equal(C.view(g).positions,undefined);
});

test('capture outranks all steps and continuation locks the same piece', () => {
  const g = position({40:0,46:0,33:1,19:1});
  assert.equal(C.play(g,46,37),false);
  assert.ok(C.play(g,40,26));
  assert.equal(g.forced,26);
  assert.deepEqual(C.actions(g),[[26,12]]);
  C.automatic(g);
  assert.equal(g.winner,0);
  assert.equal(g.board[33],-1);
  assert.equal(g.board[19],-1);
  assert.deepEqual(C.actions(g),[]);
});

test('crowning ends a jump, kings can jump back, immobility loses', () => {
  const g = position({17:0,10:1,12:1});
  assert.ok(C.play(g,17,3));
  assert.equal(g.board[3],2);
  assert.equal(g.turn,1);
  assert.ok(C.play(position({3:2,12:1}),3,21));
  const blocked = position({40:0,56:1});
  assert.ok(C.play(blocked,40,33));
  assert.equal(blocked.winner,0);
});

test('repeating a position with same player to move draws', () => {
  const g = position({56:2,7:3});
  for (let i=0;i<2;i++) {
    for (const move of [[56,49],[7,14],[49,56],[14,7]]) assert.ok(C.play(g,...move));
  }
  assert.ok(C.play(g,56,49));
  assert.equal(g.winner,2);
});

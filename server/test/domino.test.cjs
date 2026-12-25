const test = require('node:test');
const assert = require('node:assert/strict');
const D = require('../src/games/domino');

test('private deal, legal opening and automatic play through match end', () => {
  const g = D.start(50);
  assert.deepEqual(g.hands.map(h => h.length), [7,7]);
  assert.equal(g.bank.length,14);
  assert.equal(D.options(g,g.turn).length,1);
  for (let i=0; i<5000 && g.winner<0; i++) {
    const view = D.view(g,g.turn);
    assert.ok(!('hands' in view) && !('bank' in view));
    const tiles = g.chain.map(([a,b]) => 10*Math.min(a,b)+Math.max(a,b));
    assert.equal(new Set([...tiles,...g.bank,...g.hands.flat()]).size,28);
    for (let j=1; j<g.chain.length; j++) assert.equal(g.chain[j-1][1],g.chain[j][0]);
    D.automatic(g);
  }
  assert.ok(g.score[g.winner]>=50);
});

test('draw until playable and orient both ends', () => {
  const g = Object.assign(D.start(50), {turn:0,chain:[[3,5]],hands:[[11],[45,22]],bank:[66,13,12]});
  assert.ok(D.play(g,null,'draw'));
  assert.deepEqual(g.hands[0],[11,12,13]);
  assert.equal(D.play(g,null,'draw'),false);
  assert.equal(D.play(g,13,'right'),false);
  assert.ok(D.play(g,13,'left'));
  assert.ok(D.play(g,45,'right'));
  assert.deepEqual(g.chain,[[1,3],[3,5],[5,4]]);
});

test('pass and score pip difference on a blocked chain', () => {
  const g = Object.assign(D.start(5), {turn:0,chain:[[3,5]],hands:[[66],[45,11]],bank:[]});
  assert.ok(D.play(g,null,'pass'));
  assert.ok(D.play(g,45,'right'));
  assert.equal(g.winner,1);
  assert.deepEqual(g.score,[0,10]);
});

const test = require('node:test');
const assert = require('node:assert/strict');
const P = require('../src/games/pasur');

test('choose a legal eleven, pair court cards and sweep with a jack', () => {
  const table = ['As','2h','4s','5d','Kc','Qs','Jd'];
  assert.deepEqual(P.choices('5c', table), [['As','5d'],['2h','4s']]);
  assert.deepEqual(P.choices('Kh', table), [['Kc']]);
  assert.deepEqual(P.choices('Qc', table), [['Qs']]);
  assert.deepEqual(P.choices('Jc', table), [['As','2h','4s','5d','Jd']]);
  assert.deepEqual(P.choices('Jc', ['Ks','Qh']), [[]]);
  const g = P.start(0);
  g.table = table;
  g.hands[0] = ['5c'];
  assert.equal(P.play(g, '5c', []), false);
  assert.equal(P.play(g, '5c', ['As','As']), false);
  assert.equal(P.play(g, '5c', ['4s','2h']), true);
  assert.deepEqual(g.table, ['As','5d','Kc','Qs','Jd']);
});

test('surs cancel, excluding jacks, final deal and scores at 50', () => {
  const g = P.start(0);
  function sweep(card, other) {
    g.hands[g.turn] = [card,'Kc'];
    g.table = [other];
    assert.ok(P.play(g, card, [other]));
  }
  sweep('Ac','10h');
  assert.deepEqual(g.sur, [1,0]);
  sweep('Qh','Qd');
  assert.deepEqual(g.sur, [0,0]);
  sweep('Js','9s');
  g.score[1] = 50;
  sweep('5s','6c');
  g.deck = [];
  sweep('7s','4h');
  assert.deepEqual(g.sur, [0,0]);
});

test('final capture, special cards, seven clubs and 62 point victory', () => {
  const g = P.start(1);
  Object.assign(g, { deck:[], hands:[[],['10d']], table:['Ah','Kh'], score:[0,43], sur:[0,1],
    piles:[[],['2c','3c','4c','5c','6c','7c','Jc']] });
  P.play(g,'10d',['Ah']);
  assert.ok(g.piles[1].includes('Kh'));
  assert.equal(g.result[1], 19);
  assert.equal(g.winner, 1);
});

test('automated match preserves all 52 cards, six deals and score totals', () => {
  const g = P.start(0);
  for (let round = 1; round <= 10; round++) {
    assert.equal(g.round, round);
    assert.ok(g.table.every(c => !c.startsWith('J')));
    for (let i = 0; i < 48; i++) {
      assert.equal(g.deal, Math.floor(i/8) + 1);
      const cards = [...g.deck,...g.table,...g.hands.flat(),...g.piles.flat()];
      assert.equal(cards.length, 52);
      assert.equal(new Set(cards).size, 52);
      P.automatic(g);
    }
    assert.equal(g.result[0] + g.result[1], 20 + 5 * (g.sur[0] + g.sur[1]));
    if (g.winner >= 0) break;
    P.automatic(g);
  }
  assert.ok(g.score[g.winner] >= 62);
});

test('custom targets survive rounds and determine the winner instead of 62', () => {
  for (const target of [31,62,81,100,999]) {
    const g = P.start(0,target);
    Object.assign(g,{deck:[],hands:[['10d'],[]],table:['Ah'],score:[target-4,0]});
    assert.ok(P.play(g,'10d',['Ah']));
    assert.equal(g.winner,0);
    assert.equal(P.view(g,0).target,target);
  }
  const g = P.start(0,100);
  Object.assign(g,{deck:[],hands:[['10d'],[]],table:['Ah'],score:[60,0]});
  P.play(g,'10d',['Ah']);
  assert.equal(g.winner,-1);
  P.automatic(g);
  assert.equal(g.target,100);
});

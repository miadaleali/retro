const test = require('node:test');
const assert = require('node:assert/strict');
const S = require('../src/games/shelem');
function game(jokers = true, extra = {}) {
  return S.start(S.options({ jokers, targetScore: 400, aerial: true, threePass: false, ...extra }), 0);
}
function move(g, action, data = {}) { S.act(g, g.turn, { action, ...data }); }

test('deal sizes, unique cards and private views', () => {
  for (const jokers of [true,false]) {
    const g = game(jokers);
    assert.deepEqual(g.hands.map(h=>h.length),[12,12,12,12]);
    assert.equal(g.kitty.length,jokers?6:4);
    assert.equal(new Set([...g.hands.flat(),...g.kitty]).size,jokers?54:52);
    for(let i=0;i<4;i++) {
      const v=S.view(g,i);
      assert.deepEqual(v.hand,g.hands[i]);
      assert.equal(v.hands,undefined);
      assert.deepEqual(v.kitty,[]);
    }
  }
});

test('multiple auction circuits retain passes, advance counterclockwise, let the winner exchange part or none',()=>{
  const g=game();
  for(const [seat,amount] of [[0,120],[3,0],[2,130],[1,135],[0,0],[2,140],[1,145],[2,0]]) {
    assert.equal(g.turn,seat);
    move(g,amount?'bid':'pass',{amount});
  }
  assert.equal(g.declarer,1); assert.equal(g.phase,'exchange'); assert.equal(g.bid,145);
  const own=[...g.hands[1]], kitty=[...g.kitty];
  assert.deepEqual(S.view(g,0).kitty,[]);
  assert.deepEqual(S.view(g,1).kitty,kitty);
  const other=structuredClone(g);
  move(other,'exchange',{cards:kitty}); assert.deepEqual(other.hands[1],own);
  assert.throws(()=>move(g,'exchange',{cards:Array(6).fill(own[0])}));
  move(g,'exchange',{cards:[own[0],...kitty.slice(1)]});
  assert.equal(g.hands[1].length,12); assert.ok(g.hands[1].includes(kitty[0]));
  assert.equal(g.turn,1); assert.equal(g.phase,'play');
});

test('three-pass redeal, disabled three-pass, and rotating opener',()=>{
  const g=game(false,{threePass:true});
  for(let i=0;i<3;i++)move(g,'pass');
  assert.equal(g.round,2);assert.equal(g.opener,3);assert.equal(g.turn,3);
  const h=game(false);
  for(let i=0;i<3;i++)move(h,'pass');
  assert.equal(h.round,1); move(h,'bid',{amount:100});assert.equal(h.phase,'exchange');
  assert.throws(()=>S.options({jokers:false,targetScore:800}));
});

test('joker led first requires a suit, both jokers always follow trump, red wins',()=>{
  const g=game();move(g,'aerial');
  assert.equal(g.phase,'play');assert.deepEqual(S.view(g,g.turn).kitty,[]);
  g.hands=[['JB'],['As'],['2d','Ks'],['JR','Ah']];
  assert.throws(()=>move(g,'play',{card:'JB'}));
  move(g,'play',{card:'JB',trump:'s'});
  assert.deepEqual(S.legal(g,3),['JR']);assert.throws(()=>move(g,'play',{card:'Ah'}));
  move(g,'play',{card:'JR'});move(g,'play',{card:'Ks'});move(g,'play',{card:'As'});
  assert.equal(g.turn,3);assert.equal(g.phase,'trick');
});

test('contract examples, double penalty, sweep, aerial rewards and gap victory',()=>{
  for(const [tricks,points,delta] of [[7,[145,55],[145,55]],[8,[140,60],[-145,60]],
    [2,[95,105],[-290,105]],[12,[200,0],[290,0]]]) {
    const g=game();g.declarer=0;g.bid=145;g.tricks=[tricks,12-tricks];
    S.scoreHand(g,points);assert.deepEqual(g.score,delta);
  }
  for(const [target,bonus] of [[400,400],[800,600],[1200,800],[1600,1200]]) {
    for(const win of [true,false]) {
      const g=game(true,{targetScore:target});move(g,'aerial');
      g.tricks=win?[12,0]:[11,1];S.scoreHand(g,win?[200,0]:[195,5]);
      assert.equal(g.score[0],win?bonus:-bonus);
    }
  }
  const g=game(true,{targetScore:800});g.declarer=0;g.bid=145;g.tricks=[12,0];
  g.score=[310,-200];S.scoreHand(g,[200,0]);assert.deepEqual(g.score,[600,-200]);assert.ok(g.result.over);
});

test('bots complete 12 legal tricks in both modes and discard exactly once',()=>{
  for(const jokers of [false,true])for(let n=0;n<12;n++){
    const g=game(jokers);
    for(let i=0;i<400 && g.phase!=='result';i++) {
      if(g.phase==='trick') S.collect(g); else S.act(g,g.turn,S.bot(g));
    }
    assert.equal(g.phase,'result');assert.equal(g.tricks[0]+g.tricks[1],12);
    assert.equal(new Set(g.captured.flat()).size,jokers?54:52);
    assert.deepEqual(g.hands.map(h=>h.length),[0,0,0,0]);
  }
});

test('defender points determine the complement and no-joker double begins at 85',()=>{
  for (const jokers of [false,true]) {
    const g=game(jokers);g.declarer=0;g.bid=jokers?145:100;
    g.tricks=[7,4];g.turn=1;g.table=[{card:'As'},{card:'5h'},{card:'10d'},{card:'2c'}];
    g.captured=[[],['10h']];g.kitty=['5d'];
    S.collect(g);
    assert.deepEqual(g.result.points,jokers?[140,60]:[105,60]);
  }
  for(const [their,ours] of [[80,-100],[85,-200]]) {
    const g=game(false);g.declarer=0;g.bid=100;g.tricks=[8,4];
    S.scoreHand(g,[165-their,their]);assert.deepEqual(g.score,[ours,their]);
  }
  for(const [target,reward] of [[400,400],[665,600],[1165,800]]) {
    const g=game(false,{targetScore:target});move(g,'aerial');
    for(const won of [true,false]) {
      const copy=structuredClone(g);copy.tricks=won?[12,0]:[11,1];
      S.scoreHand(copy,won?[165,0]:[160,5]);assert.equal(copy.score[0],won?reward:-reward);
    }
  }
});

test('early aerial ends bidding, a passed seat cannot re-enter and first ordinary card sets trump',()=>{
  const g=game();move(g,'pass');
  assert.throws(()=>S.act(g,0,{action:'aerial'}));
  S.act(g,2,{action:'aerial'});assert.equal(g.turn,2);assert.equal(g.declarer,2);
  assert.equal(g.phase,'play');assert.deepEqual(S.view(g,2).kitty,[]);
  const card=g.hands[2].find(c=>c!=='JR'&&c!=='JB');move(g,'play',{card});
  assert.equal(g.trump,card.slice(-1));
});

test('live hand points update once on collection; partner concessions retain the final hand and match scores',()=>{
  const g=game(true,{targetScore:800});
  move(g,'bid',{amount:200});move(g,'exchange',{cards:g.kitty});
  for(let i=0;i<4;i++) S.act(g,g.turn,S.bot(g));
  const team=g.turn%2, points=g.table.reduce((sum,{card})=>
    sum+({JR:25,JB:20}[card] ?? ({A:10,'10':10,'5':5}[card.slice(0,-1)] || 0)),5);
  S.collect(g);
  assert.equal(S.view(g,0).handPoints[team],points);
  assert.equal(S.view(g,2).handPoints[1-team],0);
  assert.deepEqual(g.score,[0,0]);
  S.act(g,0,{action:'white'});S.act(g,2,{action:'white'});
  assert.equal(g.result.concession,0);
  assert.deepEqual(S.view(g,1).handPoints,g.result.points);
  assert.equal(g.result.over,false);
  S.deal(g,3);
  assert.deepEqual(g.handPoints,[0,0]);
  assert.ok(g.score[0]<0);
});

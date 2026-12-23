const test=require('node:test');
const assert=require('node:assert/strict');
const E=require('../src/games/backgammon');
const Rooms=require('../src/socket/backgammonRooms');
const position=(points,left,more={})=>{
  const g={...E.start(),phase:'move',left,...more};
  g.points.fill(0);for(const [i,n] of points)g.points[i]=n;
  return g;
};
function roll(g,a,b){const dice=[a,b];return E.roll(g,()=>dice.shift());}
test('opening ties reroll; higher opening die starts with both original dice',()=>{
  let g=roll(E.start(),6,6);assert.equal(g.phase,'opening');
  g=roll(g,2,6);assert.equal(g.turn,1);assert.deepEqual(g.left,[2,6]);
  assert.equal(g.points.filter(v=>v>0).reduce((a,b)=>a+b),15);
  g=roll({...g,phase:'roll'},4,4);assert.deepEqual(g.left,[4,4,4,4]);
});
test('bar, hit and blocking apply in both directions and a closed board passes',()=>{
  for(const t of [0,1]){
    const s=t===0?1:-1, entry=t===0?23:0, blocked=t===0?22:1;
    const g=position([[entry,-s],[blocked,-2*s]],[1,2],{bar:t===0?[1,0]:[0,1],turn:t});
    const options=E.legal(g);assert.deepEqual(options,[{from:E.BAR,to:entry,die:1}]);
    const n=E.move(g,E.BAR,entry,1);assert.equal(n.bar[1-t],1);assert.equal(n.points[entry],s);
    assert.equal(g.bar[t],1);
    g.points[entry]=-2*s;const blockedTurn=roll({...g,phase:'roll'},1,2);
    assert.equal(blockedTurn.passed,true);assert.equal(blockedTurn.turn,1-t);
  }
});
test('use the maximum number of dice, or the higher of two playable singles',()=>{
  // Starting at 5, die two lands at 3 and then die one reaches 2. Die one is blocked.
  const g=position([[5,1],[4,-2]],[1,2]);
  assert.deepEqual(E.legal(g),[{from:5,to:3,die:2}]);
  const higher=position([[5,1],[2,-2]],[1,2]);
  assert.deepEqual(E.legal(higher),[{from:5,to:3,die:2}]);
  assert.throws(()=>E.move(higher,5,4,1));
  // Both entries are open. Entering with the smaller die also frees the checker at 10.
  const forced=position([[10,1],[9,-2],[21,-2]],[1,2],{bar:[1,0]});
  assert.deepEqual(E.legal(forced),[{from:E.BAR,to:23,die:1}]);
  const entered=E.move(forced,E.BAR,23,1);
  assert.deepEqual(E.legal(entered),[{from:10,to:8,die:2}]);
});
test('bearing off requires home, oversize takes furthest, victory classifies the loser',()=>{
  assert.ok(E.legal(position([[1,1],[4,1]],[6])).every(m=>m.from===4 && m.to===E.OFF));
  assert.ok(E.legal(position([[0,1],[6,1]],[1])).every(m=>m.to!==E.OFF));
  for(const [off,bar,win] of [[1,0,1],[0,0,2],[0,1,3]]){
    const g=position([[0,1],[10,-1]],[1],{off:[14,off],bar:[0,bar]});
    const n=E.move(g,0,E.OFF,1);assert.equal(n.off[0],15);assert.equal(n.win,win);assert.equal(n.phase,'won');
  }
});
test('seeded complete games conserve exactly 15 checkers of each colour at every step',()=>{
  for(let seed=1;seed<=12;seed++){
    let rand=seed,g=E.start();
    function die(){rand=(Math.imul(rand,1664525)+1013904223)>>>0;return 1+Math.floor(rand/4294967296*6);}
    for(let i=0;i<5000 && g.phase!=='won';i++){
      if(g.phase==='move'){const m=E.bot(g);g=E.move(g,m.from,m.to,m.die);}
      else g=E.roll(g,die);
      for(const t of [0,1])assert.equal(g.points.reduce((v,n)=>v+Math.max(0,t?-n:n),0)+g.off[t]+g.bar[t],15);
    }
    assert.equal(g.phase,'won');
  }
});
test('two online seats sync, reject wrong turns/stale versions and rejoin without rerolling',()=>{
  const sockets=[{},{},{}],clients=new Map(sockets.map((s,i)=>[s,{user:{id:String(i),displayName:'p'+i}}]));
  const events=[[],[],[]];
  const hub={clients,userSockets:new Map(),send:(s,e)=>events[sockets.indexOf(s)].push(e),
    sendToUser:(id,e)=>events[Number(id)].push(e)};
  const rooms=new Rooms(hub),send=(i,type,extra={})=>rooms.handle(sockets[i],clients.get(sockets[i]),{type,...extra});
  send(0,'nard_open');send(0,'nard_create');const id=rooms.list()[0].id;
  send(1,'nard_join',{id});send(2,'nard_join',{id});
  assert.equal(events[2].at(-1).type,'nard_error');
  const r=rooms.rooms.get(id);
  send(1,'nard_roll',{id,version:0});assert.equal(r.game.version,0);
  send(0,'nard_roll',{id,version:0});assert.equal(r.game.version,1);
  const old=r.game;send(0,'nard_roll',{id,version:0});assert.equal(r.game,old);
  while(r.game.phase==='opening')send(0,'nard_roll',{id,version:r.game.version});
  const m=E.legal(r.game)[0],version=r.game.version,t=r.game.turn;
  send(t,'nard_move',{id,version,from:m.from,to:99,die:m.die});assert.equal(r.game.version,version);
  send(t,'nard_move',{id,version,...m});send(t,'nard_move',{id,version,...m});assert.equal(r.game.version,version+1);
  rooms.disconnected('1');rooms.connected('1');send(1,'nard_open');
  assert.equal(events[1].at(-1).game,r.game);
  send(1,'nard_leave',{id});assert.equal(rooms.rooms.size,0);assert.equal(events[0].some(e=>e.type==='nard_closed'),true);
});

test('cube ownership, drop price and one Crawford game', () => {
  const opening = E.match(3);
  assert.equal(E.canDouble(opening),false);
  assert.equal(E.canDouble({...E.match(1),phase:'roll'}),false);
  const offered = E.action({...opening,phase:'roll'},{kind:'double'});
  assert.equal(E.actor(offered),1);
  assert.equal(E.action(offered,{kind:'roll'}),null);
  const accepted = E.action(offered,{kind:'take'});
  assert.equal(accepted.cube,2);
  assert.equal(accepted.owner,1);
  assert.equal(E.canDouble(accepted),false);
  const redouble = E.action({...accepted,turn:1},{kind:'double'});
  const dropped = E.action(redouble,{kind:'drop'});
  assert.deepEqual(dropped.score,[0,2]);
  const crawford = E.nextHand(dropped);
  assert.equal(crawford.cube,1);
  assert.equal(E.canDouble({...crawford,phase:'roll'}),false);
  assert.equal(E.canDouble({...E.nextHand({...crawford,score:[1,2]}),phase:'roll'}),true);
});

test('match points multiply normal, gammon and backgammon by the accepted cube', () => {
  for (const [point,off,value] of [[10,1,1],[10,0,2],[4,0,3]]) {
    const g = {...E.match(7),phase:'move',left:[1],off:[14,off],cube:2};
    g.points.fill(0); g.points[0]=1; g.points[point]=off-15;
    assert.deepEqual(E.action(g,{kind:'move',from:0,to:25,die:1}).score,[2*value,0]);
  }
});

test('multiple automatic checker moves count as one missed turn', () => {
  const g = {...E.match(5),phase:'roll'};
  const a = E.action(g,{kind:'roll'},()=>2,true);
  const b = E.action(a,{kind:'move',...E.bot(a)},null,true);
  assert.deepEqual(b.missed,[1,0]);
  assert.deepEqual(E.action(b,{kind:'move',...E.bot(b)}).missed,[0,0]);
});

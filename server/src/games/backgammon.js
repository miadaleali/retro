// Points are numbered 0..23. Ivory moves down, turquoise moves up.
const Backgammon = (() => {
  const BAR = 24, OFF = 25;
  function start() {
    const points = Array(24).fill(0);
    for (const [i,n] of [[23,2],[12,5],[7,3],[5,5]]) {
      points[i] = n;
      points[23-i] = -n;
    }
    return {points,bar:[0,0],off:[0,0],turn:0,phase:'opening',dice:[],left:[],
      rollId:0,version:0,last:null,win:0,passed:false};
  }
  function candidates(g,die) {
    const t=g.turn, sign=t===0?1:-1;
    const home = i => t===0 ? i<6 : i>=18;
    const allHome = !g.bar[t] && !g.points.some((v,i)=>v*sign>0 && !home(i));
    const moves=[];
    const sources=g.bar[t] ? [BAR] : g.points.map((n,i)=>n*sign>0?i:-1).filter(i=>i>=0);
    for (const from of sources) {
      let to = from===BAR ? (t===0?24-die:die-1) : from-sign*die;
      if (to<0 || to>23) {
        if (!allHome) continue;
        const distance=t===0?from+1:24-from;
        if (die>distance && g.points.some((v,i)=>v*sign>0 && (i-from)*sign>0)) continue;
        to=OFF;
      } else if (g.points[to]*sign < -1) continue;
      moves.push({from,to,die});
    }
    return moves;
  }
  function step(g,m) {
    const t=g.turn, s=t===0?1:-1;
    const next={...g,points:g.points.slice(),bar:g.bar.slice(),off:g.off.slice(),left:g.left.slice()};
    next.left.splice(next.left.indexOf(m.die),1);
    if (m.from===BAR) next.bar[t]--; else next.points[m.from]-=s;
    const hit=m.to!==OFF && next.points[m.to]===-s;
    if (m.to===OFF) next.off[t]++;
    else {
      if (hit) { next.bar[1-t]++; next.points[m.to]=0; }
      next.points[m.to]+=s;
    }
    next.last={...m,player:t,hit};
    return next;
  }
  function choices(g) {
    return [...new Set(g.left)].flatMap(d=>candidates(g,d));
  }
  function depth(g,memo) {
    if (!g.left.length) return 0;
    const key=[g.points,g.bar,g.left].join('/');
    if (memo.has(key)) return memo.get(key);
    let best=0;
    for (const move of choices(g)) {
      best=Math.max(best,1+depth(step(g,move),memo));
      if (best===g.left.length) break;
    }
    memo.set(key,best);
    return best;
  }
  function legal(g) {
    if (g.phase!=='move') return [];
    const moves=choices(g), memo=new Map();
    const counts=moves.map(m=>1+depth(step(g,m),memo));
    const longest=Math.max(0,...counts);
    let result=moves.filter((_,i)=>counts[i]===longest);
    if (longest===1) {
      const high=Math.max(...result.map(m=>m.die));
      result=result.filter(m=>m.die===high);
    }
    return result;
  }
  function endTurn(g) { return {...g,turn:1-g.turn,phase:'roll',left:[]}; }
  function roll(g,pick) {
    if (!['opening','roll'].includes(g.phase)) throw Error('زمان تاس ریختن نیست');
    const a=pick(), b=pick(), opening=g.phase==='opening';
    const next={...g,dice:[a,b],rollId:g.rollId+1,version:g.version+1,last:null,passed:false};
    if (opening && a===b) return next;
    next.turn=opening ? (a>b?0:1) : g.turn;
    next.left=a===b?[a,a,a,a]:[a,b];
    next.phase='move';
    return choices(next).length ? next : endTurn({...next,passed:true});
  }
  function move(g,from,to,die) {
    const m=legal(g).find(m=>m.from===from && m.to===to && m.die===die);
    if (!m) throw Error('این حرکت مجاز نیست');
    const next=step(g,m);
    next.version++;
    if (next.off[g.turn]===15) {
      const loser=1-g.turn, sign=loser===0?1:-1;
      const back=next.bar[loser]>0 || next.points.some((v,i)=>v*sign>0 && (g.turn===0?i<6:i>=18));
      return {...next,phase:'won',left:[],win:next.off[loser]?1:back?3:2};
    }
    return choices(next).length ? next : endTurn(next);
  }
  function bot(g) {
    const sign=g.turn===0?1:-1;
    function score(m) {
      const n=step(g,m);
      const blots=n.points.filter(v=>v===sign).length;
      return n.off[g.turn]*8 + n.bar[1-g.turn]*5 - blots*1.4 +
        n.points.filter(v=>v*sign>=2).length*.9 + (m.from===BAR?4:0) + m.die*.08;
    }
    return legal(g).sort((a,b)=>score(b)-score(a))[0];
  }
  function match(target = 1) {
    return {...start(), target, score:[0,0], cube:1, owner:-1, offered:false,
      crawford:target === 1, usedCrawford:target === 1, missed:[0,0], counted:false};
  }
  function actor(g) { return g.offered ? 1-g.turn : g.turn; }
  function canDouble(g) {
    return g.phase === 'roll' && !g.offered && !g.crawford && g.cube < 64 &&
      (g.owner === -1 || g.owner === g.turn);
  }
  function nextHand(g) {
    const crawford = !g.usedCrawford && g.score.includes(g.target-1);
    return {...match(g.target), score:g.score, missed:g.missed, version:g.version+1,
      crawford, usedCrawford:g.usedCrawford || crawford};
  }
  function action(g,packet,pick,automatic=false) {
    const seat = actor(g);
    let next;
    if (g.offered) {
      if (packet.kind === 'take') {
        next = {...g, offered:false, owner:seat, cube:g.cube*2, version:g.version+1};
      } else if (packet.kind === 'drop') {
        next = {...g, offered:false, phase:'won', win:1, last:null, version:g.version+1};
      } else return null;
    } else if (packet.kind === 'double' && canDouble(g)) {
      next = {...g, offered:true, last:null, version:g.version+1};
    } else if (packet.kind === 'roll') next = roll(g,pick);
    else if (packet.kind === 'move') next = move(g,packet.from,packet.to,packet.die);
    else return null;
    next.missed = g.missed.slice();
    if (!automatic) next.missed[seat] = 0;
    else if (!g.counted) next.missed[seat]++;
    next.counted = automatic && actor(next) === seat && next.phase === 'move';
    if (next.phase === 'won') {
      next.score = g.score.slice();
      next.score[next.turn] += next.win * next.cube;
    }
    return next;
  }
  return {start,legal,move,roll,bot,BAR,OFF,match,actor,canDouble,nextHand,action};
})();
if (typeof module!=='undefined') module.exports=Backgammon;

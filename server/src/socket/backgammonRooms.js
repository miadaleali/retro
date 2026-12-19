const engine = require('../games/backgammon');
const {randomInt,randomUUID} = require('node:crypto');

class BackgammonRooms {
  constructor(hub) {
    this.hub=hub;
    this.rooms=new Map();
    this.byUser=new Map();
  }
  list() {
    return [...this.rooms.values()].filter(r=>r.players.length===1)
      .map(r=>({id:r.id,name:r.players[0].name}));
  }
  publishList() {
    const event={type:'nard_list',rooms:this.list()};
    for (const [socket,client] of this.hub.clients) if (client.nardOpen) this.hub.send(socket,event);
  }
  state(room) {
    room.players.forEach((p,seat)=>this.hub.sendToUser(p.id,{type:'nard_state',id:room.id,seat,
      players:room.players.map(v=>v.name),game:room.game}));
  }
  close(room) {
    this.rooms.delete(room.id);
    for (const p of room.players) {
      clearTimeout(p.timer);
      this.byUser.delete(p.id);
      this.hub.sendToUser(p.id,{type:'nard_closed',id:room.id});
    }
    this.publishList();
  }
  connected(id) {
    const room=this.byUser.get(id);
    if (room) clearTimeout(room.players.find(p=>p.id===id).timer);
  }
  disconnected(id) {
    const room=this.byUser.get(id);
    if (!room) return;
    const p=room.players.find(v=>v.id===id);
    clearTimeout(p.timer);
    p.timer=setTimeout(()=>{if(this.byUser.get(id)===room && !this.hub.userSockets.has(id)) this.close(room);},180000);
    p.timer.unref?.();
  }
  handle(ws,client,msg) {
    const user=client.user, room=this.byUser.get(user.id);
    const player={id:user.id,name:user.displayName};
    const error=message=>this.hub.send(ws,{type:'nard_error',message});
    switch(msg.type) {
      case 'nard_open':
        client.nardOpen=true;
        this.hub.send(ws,{type:'nard_list',rooms:this.list(),active:room?.id||null});
        if(room) this.state(room);
        return;
      case 'nard_hide': client.nardOpen=false; return;
      case 'nard_create':
      case 'nard_join': {
        if(room) return this.state(room);
        const create=msg.type==='nard_create';
        const table=create?{id:randomUUID(),players:[],game:null}:this.rooms.get(msg.id);
        if (!table || table.players.length>=2) return error('این میز دیگر صندلی خالی ندارد.');
        table.players.push(player);
        if(create) this.rooms.set(table.id,table);
        else table.game=engine.start();
        this.byUser.set(user.id,table);
        this.state(table);
        this.publishList();
        return;
      }
      case 'nard_leave':
        if(room && room.id===msg.id) this.close(room);
        return;
      case 'nard_roll':
      case 'nard_move': {
        if(!room || !room.game || room.id!==msg.id) return;
        const game=room.game;
        if(game.version!==msg.version) return this.state(room);
        if(room.players[game.turn].id!==user.id) return error('نوبت حریف است.');
        try {
          room.game=msg.type==='nard_roll'?engine.roll(game,()=>randomInt(1,7)):
            engine.move(game,msg.from,msg.to,msg.die);
        } catch(e) { return error(e.message); }
        this.state(room);
      }
    }
  }
}
module.exports=BackgammonRooms;

// Fixed loopback fixtures, no production addresses, accounts or credentials.
const assert = require('node:assert/strict');
const {randomUUID,generateKeyPairSync}=require('node:crypto');
const {once}=require('node:events');
const {setTimeout:sleep}=require('node:timers/promises');
const {execFileSync}=require('node:child_process');
const mongoose=require('mongoose');
const WebSocket=require('ws');
const express=require('express');
const jwt=require('jsonwebtoken');
const {OAuth2Client}=require('google-auth-library');
const fs=require('node:fs');
const tls=require('node:tls');
const {monitorEventLoopDelay}=require('node:perf_hooks');

assert.equal(process.env.GITHUB_ACTIONS,'true');
const [db,port]=process.argv.slice(2);
assert.match(db,/^[a-f0-9]{64}$/);
assert.match(port,/^[0-9]{1,5}$/);
const base='mongodb://127.0.0.1:'+port+'/';
Object.assign(process.env,{JWT_SECRET:randomUUID(),GOOGLE_WEB_CLIENT_ID:'fixture.invalid',
  MAIL_HOST:'127.0.0.1',MAIL_USER:'fixture@example.invalid',MAIL_PASS:randomUUID(),
  API_BASE_URL:'https://example.invalid'});
const User=require('../src/models/User');
const {signToken}=require('../src/middleware/auth');
const WsHub=require('../src/socket/wsHub');
const result={};

// Minimal implicit-TLS mail sink. Only the test OTP is extracted in memory.
async function identity(app,url) {
  const sink=tls.createServer({key:fs.readFileSync('mail.key'),cert:fs.readFileSync('mail.pem')});
  const otp=new Promise(resolve=>{
    sink.on('secureConnection',socket=>{
      let data=false,body='';
      const reply=line=>socket.write(line+'\r\n');
      reply('220 local');
      require('node:readline').createInterface({input:socket,crlfDelay:Infinity}).on('line',line=>{
        if(data && line!=='.'){body+=line+'\n';return;}
        if(data){
          data=false;
          const [headers,...parts]=body.split('\n\n');
          const payload=parts.join('\n\n');
          const html=/transfer-encoding: base64/i.test(headers) ? Buffer.from(payload,'base64').toString() :
            payload.replace(/=\n/g,'').replace(/=([A-F0-9]{2})/gi,(_,v)=>String.fromCharCode(parseInt(v,16)));
          resolve(html.match(/>([0-9]{6})<\/div>/)?.[1]);
          reply('250 accepted');
        } else if(line.startsWith('EHLO'))reply('250-local\r\n250 AUTH PLAIN');
        else if(line.startsWith('AUTH PLAIN '))reply('235 ok');
        else if(line==='DATA'){data=true;reply('354 send');}
        else if(line==='QUIT')socket.end('221 bye\r\n');
        else reply('250 ok');
      });
    });
  });
  sink.listen(0,'127.0.0.1');
  await once(sink,'listening');
  process.env.MAIL_PORT=String(sink.address().port);
  const keys=generateKeyPairSync('rsa',{modulusLength:2048});
  // Replace only certificate discovery, leaving Google's verifier in the path.
  OAuth2Client.prototype.getFederatedSignonCertsAsync=async()=>({
    certs:{fixture:keys.publicKey.export({type:'spki',format:'pem'})}
  });
  app.use(express.json(),require('../src/middleware/policy').flatBody,require('../src/routes/auth'));
  const post=async(path,body,expected,token)=>{
    const res=await fetch(url+path,{method:'POST',headers:{'content-type':'application/json',
      ...(token?{authorization:'Bearer '+token}:{})},body:JSON.stringify(body)});
    assert.equal(res.status,expected,path);
    if(res.ok)return res.json();
  };
  const idToken=audience=>jwt.sign({email:'google@example.invalid',email_verified:true,sub:'fixture-id'},
    keys.privateKey,{issuer:'https://accounts.google.com',audience,algorithm:'RS256',keyid:'fixture',expiresIn:600});
  await post('/google',{idToken:idToken('other.invalid')},401);
  const google=await post('/google',{idToken:idToken('fixture.invalid')},200);
  assert.ok(google.user.emailVerified);
  result.googleLocalVerifier=true;
  const credentials={email:'member@example.invalid',password:randomUUID()};
  const account=await post('/register',{...credentials,username:'member'},201);
  const code=await Promise.race([otp,sleep(10000,null,{ref:false})]);
  assert.ok(code,'Expected an OTP in local mail');
  const verified=await post('/verify-otp',{otpCode:code},200,account.token);
  assert.ok(verified.user.emailVerified);
  await post('/verify-otp',{otpCode:code},400,account.token);
  const login=await post('/login',credentials,200);
  assert.equal(login.user.id,account.user.id);
  result.localSmtpTlsAndOtp=true;
  sink.close();
}

async function restore(){
  const {Alert,Device}=require('../src/notifications/alerts');
  await Promise.all([Alert.init(),Device.init()]);
  const people=await User.find({}).select('_id').lean();
  await Device.insertMany(people.map(({_id})=>({recipient:_id,token:randomUUID()})));
  const expiresAt=new Date(Date.now()+3600000);
  for(let batch=0;batch<10;batch++){
    await Alert.insertMany(Array.from({length:1000},(_,i)=>({
      recipient:people[i%people.length]._id,sender:people[(i+1)%people.length]._id,
      kind:'room_invitation',roomId:randomUUID(),title:'fixture',body:'test',expiresAt
    })));
  }
  const start=performance.now();
  const run=args=>execFileSync('docker',['exec',db,...args],{stdio:'ignore'});
  run(['mongodump','--db=fixture','--archive=/tmp/copy.gz','--gzip']);
  run(['mongorestore','--archive=/tmp/copy.gz','--gzip','--nsFrom=fixture.*','--nsTo=restored.*','--stopOnError']);
  const client=mongoose.connection.getClient();
  const source=client.db('fixture'), target=client.db('restored');
  const collections=async database=>(await database.listCollections().toArray()).map(c=>c.name).sort();
  const names=await collections(source);
  assert.deepEqual(await collections(target),names);
  let count=0;
  for(const name of names){
    const snapshot=async database=>{
      const c=database.collection(name);
      return JSON.stringify([await c.find().sort({_id:1}).toArray(),(await c.indexes()).sort((a,b)=>a.name.localeCompare(b.name))]);
    };
    assert.ok(await snapshot(source)===await snapshot(target),'restored data or index mismatch');
    count+=await target.collection(name).countDocuments();
  }
  assert.equal(names.length,3);
  assert.equal(count,10000+2*people.length);
  result.restore={collections:names.length,documents:count,elapsedMs:Math.round(performance.now()-start)};
}

async function load(hub,url){
  const users=await User.insertMany(Array.from({length:96},(_,i)=>({email:'load'+i+'@example.invalid',
    username:'load'+i,displayName:'Player '+i})));
  const startedAt=performance.now();
  const delay=monitorEventLoopDelay({resolution:10});
  delay.enable();
  const latencies=[],audioTimes=[];
  const request=(socket,msg)=>new Promise(resolve=>{
    function receive(raw){
      const event=JSON.parse(raw);
      if(event.type==='room_joined'){socket.off('message',receive);resolve(event.room.id);}
    }
    socket.on('message',receive);
    socket.send(JSON.stringify(msg));
  });
  for(let round=0;round<2;round++){
    const clients=await Promise.all(users.map(async user=>{
      const started=performance.now(),session=randomUUID(),id=String(user._id);
      const opts={headers:{Authorization:'Bearer '+signToken(id)}};
      const socket=new WebSocket(url+'?voiceV=1&session='+session,opts);
      const [frame]=await once(socket,'message');
      assert.equal(JSON.parse(frame).user.id,id);
      latencies.push(performance.now()-started);
      return {socket,opts,session};
    }));
    assert.equal(hub.clients.size,96);
    if(round){
      const talkers=clients.slice(0,16);
      for(let i=0;i<talkers.length;i+=2){
        const roomId=await request(talkers[i].socket,{type:'create_room',gameId:'sonic2',voiceEnabled:true});
        await request(talkers[i+1].socket,{type:'join_room',roomId});
        for(const j of [i,i+1]){
          const c=talkers[j];
          c.audio=new WebSocket(url+'?channel=voice&session='+c.session+'&room=retro:'+roomId,c.opts);
          c.received=0;
          c.audio.on('message',(buf,binary)=>{
            assert.ok(binary && buf.length===401);
            assert.equal(buf[1],j^1);
            assert.equal(buf.readUInt32BE(2),c.received++);
            audioTimes.push(performance.now()-buf.readDoubleBE(6));
          });
          await once(c.audio,'open');
        }
      }
      for(let tick=0;tick<2400;tick++){
        talkers.forEach((c,i)=>{
          const frame=Buffer.alloc(400);
          frame[0]=i;frame.writeUInt32BE(tick,1);frame.writeDoubleBE(performance.now(),5);
          c.audio.send(frame);
        });
        await sleep(50);
      }
      await sleep(300);
      talkers.forEach(c=>assert.equal(c.received,2400));
    }
    const closed=[...hub.wss.clients].map(ws=>once(ws,'close'));
    for(const c of clients)round?c.socket.close():c.socket.terminate();
    await Promise.all(closed);
    assert.equal(hub.clients.size+hub.userSockets.size+hub.wss.clients.size,0);
  }
  delay.disable();
  const p95=a=>Math.ceil(a.sort((a,b)=>a-b)[Math.ceil(a.length*.95)-1]);
  result.loopback={durationMs:Math.round(performance.now()-startedAt),users:96,connections:latencies.length,voiceRooms:8,voiceFrames:audioTimes.length,
    initP95ms:p95(latencies),audioP95ms:p95(audioTimes),eventLoopP95ms:Math.ceil(delay.percentile(95)/1e6),
    processPeakKiB:process.resourceUsage().maxRSS};
}

async function main(){
  await mongoose.connect(base+'fixture');
  await User.init();
  const app=express(),server=require('node:http').createServer(app);
  const hub=new WsHub(server);
  server.listen(0,'127.0.0.1');
  await once(server,'listening');
  const host='127.0.0.1:'+server.address().port;
  await identity(app,'http://'+host);
  await load(hub,'ws://'+host+'/sega-ws');
  await restore();
  await mongoose.disconnect();
  fs.writeFileSync('readiness.json',JSON.stringify(result,null,2));
}
main().then(()=>process.exit(0)).catch(e=>{
  console.error(e.name,e.stack?.split('\n').filter(l=>l.includes('readiness.cjs')).slice(-3));
  process.exit(1);
});

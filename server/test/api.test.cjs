const assert = require('node:assert/strict');
const test = require('node:test');
const {randomUUID} = require('node:crypto');

// This process uses no real account, production key, Mongo connection or Google network call.
process.env.JWT_SECRET = randomUUID();
process.env.GOOGLE_WEB_CLIENT_ID = 'fixture.invalid';
const express = require('express');
const {OAuth2Client} = require('google-auth-library');
const User = require('../src/models/User');
const {signToken} = require('../src/middleware/auth');
const {flatBody} = require('../src/middleware/policy');

test('local HTTP identity and session lifecycle', async t => {
  const account = new User({email:'member@example.org',username:'member',displayName:'Member',googleId:'fixture-sub'});
  t.mock.method(User,'findById',async()=>account);
  t.mock.method(User,'findOne',async()=>account);
  t.mock.method(account,'save',async()=>account);
  t.mock.method(OAuth2Client.prototype,'verifyIdToken',async ({audience})=>{
    assert.equal(audience,'fixture.invalid');
    return {getPayload:()=>({sub:'fixture-sub',email:account.email,email_verified:true})};
  });
  const app = express();
  app.use(express.json(),flatBody);
  app.use('/auth',require('../src/routes/auth'));
  const server = app.listen(0,'127.0.0.1');
  t.after(()=>server.close());
  await require('node:events').once(server,'listening');
  const base = 'http://127.0.0.1:'+server.address().port+'/auth';
  const me = token => fetch(base+'/me',{headers:{authorization:'Bearer '+token}});
  const login = await fetch(base+'/google',{method:'POST',headers:{'content-type':'application/json'},
    body:JSON.stringify({idToken:'fixture'})});
  assert.equal(login.status,200);
  const {token,user} = await login.json();
  assert.equal(user.username,account.username);
  assert.equal((await me(token)).status,200);
  account.sessionVersion++;
  assert.equal((await me(token)).status,401);
  assert.equal((await me(signToken(String(account._id),account.sessionVersion))).status,200);
});

test('Firebase messaging API is available without contacting FCM', async t => {
  const {initializeApp,deleteApp} = require('firebase-admin/app');
  const {getMessaging} = require('firebase-admin/messaging');
  const app = initializeApp({projectId:'demo-fixture'},'fixture');
  t.after(()=>deleteApp(app));
  assert.equal(typeof getMessaging(app).sendEachForMulticast,'function');
});

test('isolated MongoDB persists versioned sessions and unique identities', {
  skip: process.env.GITHUB_ACTIONS !== 'true' || !process.env.CI_MONGO_PORT
}, async t => {
  const mongoose = require('mongoose');
  const port = Number(process.env.CI_MONGO_PORT);
  assert.ok(Number.isInteger(port) && port > 0 && port < 65536);
  t.after(()=>mongoose.disconnect());
  await mongoose.connect('mongodb://127.0.0.1:'+port+'/ci_'+randomUUID(),{serverSelectionTimeoutMS:30000});
  await User.init();
  const data = {username:'fixture',displayName:'Fixture',email:'fixture@example.org'};
  const user = await User.create(data);
  assert.equal(user.sessionVersion,0);
  await assert.rejects(User.create(data),{code:11000});
  const update = () => User.updateOne({_id:user._id,sessionVersion:0},{$inc:{sessionVersion:1}});
  const results = await Promise.all([update(),update()]);
  assert.equal(results.reduce((n,r)=>n+r.modifiedCount,0),1);
  assert.equal((await User.findById(user._id)).sessionVersion,1);
});

test('loopback WebSocket clients reconnect and release their sessions', {
  timeout:30000, skip:process.env.GITHUB_ACTIONS !== 'true' || !process.env.CI_MONGO_PORT
}, async t => {
  const {once} = require('node:events');
  const mongoose = require('mongoose');
  const WebSocket = require('ws');
  const WsHub = require('../src/socket/wsHub');
  const port = Number(process.env.CI_MONGO_PORT);
  assert.ok(Number.isInteger(port) && port > 0 && port < 65536);
  const server = require('node:http').createServer();
  const hub = new WsHub(server);
  t.after(async()=>{
    for (const ws of hub.wss.clients) ws.terminate();
    server.close();
    await mongoose.disconnect();
  });
  await mongoose.connect('mongodb://127.0.0.1:'+port+'/ci_'+randomUUID());
  server.listen(0,'127.0.0.1');
  await once(server,'listening');
  const users = await User.create(Array.from({length:12},(_,i)=>({
    email:'user'+i+'@example.org',username:'player'+i,displayName:'Player '+i
  })));
  const connect = async user => {
    const id = String(user._id);
    const ws = new WebSocket('ws://127.0.0.1:'+server.address().port+'/sega-ws?session='+randomUUID(),
      {headers:{Authorization:'Bearer '+signToken(id)}});
    const [frame] = await once(ws,'message');
    const init = JSON.parse(frame);
    assert.equal(init.type,'init_state');
    assert.equal(init.user.id,id);
    return ws;
  };
  for (let round=0; round<2; round++) {
    const sockets = await Promise.all(users.map(connect));
    assert.equal(hub.clients.size,users.length);
    const closed = [...hub.clients.keys()].map(ws=>once(ws,'close'));
    for (const ws of sockets) round ? ws.close() : ws.terminate();
    await Promise.all(closed);
    assert.equal(hub.clients.size,0);
    assert.equal(hub.userSockets.size,0);
  }
});

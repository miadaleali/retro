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

const test = require('node:test');
const assert = require('node:assert/strict');
const {bearer,googleIdentity,budget,flatBody} = require('../src/middleware/policy');

test('only a bounded bearer value is accepted', () => {
  assert.equal(bearer({authorization:'Bearer test-token'}),'test-token');
  for (const authorization of [undefined, 'Basic abc', 'Bearer a b','Bearer '+ 'x'.repeat(8193)]) {
    assert.equal(bearer({authorization}),'');
  }
});

test('Google profile requires a verified address and a stable subject', () => {
  const profile = {sub:'example',email:'User@example.org',email_verified:true};
  assert.equal(googleIdentity({...profile,email_verified:false}),null);
  assert.equal(googleIdentity({...profile,sub:undefined}),null);
  assert.equal(googleIdentity(profile).authoritative,false);
  assert.equal(googleIdentity({...profile,hd:'example.org'}).authoritative,true);
  assert.equal(googleIdentity(profile).email,'user@example.org');
});

test('fixed window bounds memory, isolates users and replenishes', () => {
  const take = budget(2,1000,2);
  assert.ok(take('a',0) && take('a',10));
  assert.equal(take('a',20),false);
  assert.ok(take('b',30));
  assert.equal(take('c',40),false);
  assert.ok(take('c',1000));
});

test('REST input accepts scalar fields and rejects nested objects', () => {
  const check = body => {
    let status;
    const res = {status:n=>({json:()=>{ status=n; }})};
    flatBody({method:'POST',body},res,()=>{ status=200; });
    return status;
  };
  assert.equal(check({displayName:'test',age:18}),200);
  assert.equal(check({email:{value:'x'}}),400);
  assert.equal(check([]),400);
});

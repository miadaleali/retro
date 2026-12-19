const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { webcrypto } = require('node:crypto');
const html = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/sega/lockstep.html'), 'utf8');
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];

// Run the actual client scheduler twice. Replace the emulator and the Android
// packet bridge so tick timing and a brief network outage are reproducible.
async function table({solo = false, differentRoms = false, hook = [true,true], frozen = false, slowBoot = false, outageEnd = 344,
    delivery = (tick,seat)=>tick+1+(tick+seat)%4, ticks = slowBoot ? 1800 : frozen ? 1200 : 800} = {}) {
    let tick = 0;
    const wire = [];
    async function device(seat) {
        let count = 0, running = true, timer, displayTick;
        const masks = [0,0], pictures = [];
        const reports = [], loopCommands = [];
        const state = new Uint8Array(16 + 65536);
        state.set(Buffer.from('GENPLUS-GX'));
        const gm = {
            getState: () => state.slice(), loadState: data => state.set(data),
            getFrameNum: () => count, toggleMainLoop: value => {
                running = !!value;
                loopCommands.push(running);
            },
            functions: {simulateInput(port, button, value) {
                if (value) masks[port] |= 1 << button;
                else masks[port] &= ~(1 << button);
            }},
        };
        const emulator = {gameManager:gm, Module:{}};
        const status = {}, metrics = {set textContent(text) { reports.push({tick,text}); }};
        let loaded;
        const ready = new Promise(resolve => { loaded = resolve; });
        const ctx = {
            URL, crypto:webcrypto, Uint8Array, Uint32Array, File:require('node:buffer').File,
            atob,btoa, performance:{now:()=>tick*17 + seat*60000}, setInterval:fn=>{timer=fn;}, setTimeout(){},
            requestAnimationFrame:fn=>{displayTick=fn;},
            EJS_emulator:emulator, AndroidBridge:{onLockstepPacket(raw) {
                const packet = JSON.parse(raw);
                assert.ok(!solo, 'solo runner should never exchange netplay packets');
                wire.push({seat,packet,at:delivery(tick,seat)});
            }},
            document:{
                baseURI:'https://example.test/console?rom=sonic2&role='+(seat?'guest':'host')+(solo?'&solo=1':''),
                getElementById:id=>id==='status'?status:metrics,
                createElement:()=>({}), body:{appendChild(){ctx.EJS_onGameStart();loaded();}},
            },
            fetch:async url=>{
                assert.equal(url,'/sega-api/roms/sonic2.md');
                return {ok:true,arrayBuffer:async()=>Uint8Array.of(differentRoms?seat:0).buffer};
            },
        };
        ctx.window=ctx;
        vm.runInNewContext(script,ctx);
        await ready;
        return {ctx,status,pictures,reports,loopCommands,step() {
            if (tick%20===0) timer();
            if (running && !frozen && (!slowBoot || tick >= 1000 || tick % 10 === 0)) {
                count++;
                if (status.hidden) pictures.push(masks.slice());
                if (hook[seat]) emulator.Module.postMainLoop();
            }
            const observe = displayTick;
            displayTick = null;
            observe?.();
        }};
    }
    const peers = [await device(0)];
    if (!solo) peers.push(await device(1));
    for (tick=0;tick<ticks;tick++) {
        if (!solo && tick===320) peers[1].ctx.setLocalMask(32); // Android B = libretro button 0
        if (!solo && tick===321) peers[1].ctx.setLocalMask(0);
        if (tick===430) peers[0].ctx.setLocalMask(8); // right on pad 1
        if (tick===470) peers[0].ctx.setLocalMask(0);
        if (tick<310 || tick>outageEnd) {
            for(let i=0;i<wire.length;) {
                if(wire[i].at>tick){ i++; continue; }
                const {seat,packet}=wire.splice(i,1)[0];
                peers[1-seat].ctx.receiveLockstep(packet);
            }
        }
        for(const peer of peers) peer.step();
        await Promise.resolve();
    }
    return peers;
}

test('a short guest B press during a stall is played on port 2 on the same frame',async()=>{
    const [a,b]=await table();
    const length=Math.min(a.pictures.length,b.pictures.length);
    assert.ok(length>500);
    assert.deepEqual(a.pictures.slice(0,length),b.pictures.slice(0,length));
    assert.ok(a.pictures.some(([p1,p2])=>p1===0 && p2===1));
    assert.ok(a.pictures.some(([p1,p2])=>p1===128 && p2===0));
});

test('different ROM bytes prevent the game from starting',async()=>{
    for(const peer of await table({differentRoms:true})) assert.equal(peer.pictures.length,0);
});

test('ordered bursts in both directions keep full speed and identical pad sequences after adaptation',async()=>{
    const peers = await table({ticks:1600, outageEnd:0, delivery(tick,seat) {
        const arrival = tick + 4;
        // Every 663 ms, queue up to 170 ms of messages in order, at a
        // different phase in each direction as with independent relay queues.
        return arrival + Math.max(0, 10 - (arrival + 10*seat) % 39);
    }});
    for (const peer of peers) {
        const reports = peer.reports.filter(r=>r.tick >= 900);
        assert.ok(reports.length >= 10);
        const fps = reports.map(r=>Number(r.text.match(/فریم\/ثانیه (\d+)/)[1]));
        assert.ok(fps.reduce((a,b)=>a+b)/fps.length >= 58);
    }
    const length = Math.min(...peers.map(p=>p.pictures.length));
    assert.ok(length > 1200);
    assert.deepEqual(peers[0].pictures.slice(0,length),peers[1].pictures.slice(0,length));
    assert.ok(peers[0].pictures.some(([pad1,pad2])=>pad1 === 0 && pad2 === 1));
});

test('both cores change loop state only on transitions and report time blocked on peer input',async()=>{
    for (const peer of await table({outageEnd:510})) {
        assert.ok(peer.loopCommands.length > 2);
        let running = true;
        for (const next of peer.loopCommands) {
            assert.notEqual(next,running);
            running = next;
        }
        const waits = peer.reports.map(({tick,text})=>{
            const match = text.match(/انتظار ورودی حریف (\d+)٪/);
            assert.ok(match);
            const percent = Number(match[1]);
            assert.ok(percent >= 0 && percent <= 100);
            return {tick,percent};
        });
        assert.ok(waits.some(r=>r.tick > 390 && r.tick < 510 && r.percent === 100));
        assert.ok(waits.some(r=>r.tick > 610 && r.percent < 20));
    }
});

test('a WebView without postMainLoop starts and stays in step with a peer delivering both clocks',async()=>{
    const [a,b]=await table({hook:[false,true]});
    const length=Math.min(a.pictures.length,b.pictures.length);
    assert.ok(length>500);
    assert.deepEqual(a.pictures.slice(0,length),b.pictures.slice(0,length));
    assert.ok(a.pictures.some(([p1,p2])=>p1===0 && p2===1));
});

test('slow but advancing cores finish warm-up after fifteen seconds',async()=>{
    const peers=await table({slowBoot:true,hook:[false,false]});
    assert.ok(peers.every(p=>p.pictures.length>500));
});

test('display refreshes cannot start a frozen core or consume input',async()=>{
    for (const peer of await table({frozen:true})) {
        assert.equal(peer.pictures.length,0);
        assert.match(peer.status.textContent,/شمارندهٔ فریم/);
    }
});

test('solo frontend advances and accepts pad one without a second device', async () => {
    const [host] = await table({solo:true,ticks:500});
    assert.ok(host.pictures.length >= 490);
    assert.ok(host.pictures.some(([p1,p2]) => p1 === 128 && p2 === 0));
    assert.ok(host.pictures.every(([,p2]) => p2 === 0));
});

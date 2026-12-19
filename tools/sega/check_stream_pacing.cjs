// Run with Node from any directory. The simulated link acknowledges guest display.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const html = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/sega/console.html'), 'utf8');
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];

function simulate({ latency, bytesPerMs = Infinity, disconnected = () => false }) {
    let now = 0, nextTick, linkAvailable = 0, encodedBytes;
    const pending = [], sent = [], displayed = [];
    function element() {
        return {
            style: {}, getContext: () => ({ drawImage() {} }),
            toBlob(callback, format, quality) {
                assert.equal(format, 'image/jpeg');
                // Compressed size surrogate, including the base64 overhead.
                encodedBytes = this.width * this.height * quality * .18;
                callback({});
            }
        };
    }
    const host = {
        URL, performance: { now: () => now, timeOrigin: 1000000 },
        AndroidBridge: {
            onHostVideoFrame(seq) {
                sent.push(now);
                if (disconnected(now)) return true;
                linkAvailable = Math.max(now, linkAvailable) + encodedBytes / bytesPerMs;
                pending.push({ ack: linkAvailable + latency, seq, captured: now, bytes: encodedBytes });
                return true;
            }
        },
        EJS_emulator: { canvas: { tagName: 'CANVAS', width: 320, height: 224 }, gameManager: {} },
        AudioNode: class { connect() {} },
        document: {
            baseURI: 'https://test.invalid/?role=host', getElementById: element,
            createElement: element, body: { appendChild() {} }
        },
        FileReader: class {
            readAsDataURL() { this.result = 'data:image/jpeg;base64,QQ=='; this.onload(); this.onloadend(); }
        },
        requestAnimationFrame: callback => { nextTick = callback; }
    };
    host.window = host;
    vm.runInNewContext(script, host);
    host.EJS_onGameStart();
    for (let tick = 0; tick < 60 * 15; tick++) {
        now = tick * 1000 / 60;
        while (pending[0]?.ack <= now + 1e-8) {
            const frame = pending.shift();
            displayed.push(frame);
            host.framePresented(frame.seq);
        }
        nextTick(now);
    }
    return { sent, displayed };
}

for (const latency of [35, 100, 200, 300]) {
    const { displayed } = simulate({ latency });
    const steady = displayed.filter(f => f.ack >= 3000 && f.ack < 13000);
    assert.ok(steady.length >= 590, 'Smooth delivery at ' + latency + 'ms');
    assert.ok(steady.slice(1).every((f, i) => f.ack - steady[i].ack < 20));
}
const slow = simulate({ latency: 100, bytesPerMs: 180 });
const finalFrames = slow.displayed.filter(f => f.ack >= 12000);
assert.ok(finalFrames.length >= 60);
assert.ok(finalFrames.every(f => f.ack - f.captured < 450));
assert.ok(finalFrames.some(f => f.bytes < slow.displayed[0].bytes * .7));

const outage = simulate({ latency: 200, disconnected: t => t >= 4000 && t < 9000 });
assert.ok(outage.sent.filter(t => t >= 5000 && t < 9000).length <= 9);
assert.ok(outage.displayed.filter(f => f.ack >= 11000 && f.ack < 14000).length >= 175);
console.log('PASS stream cadence, constrained bandwidth, acknowledgement loss and recovery');

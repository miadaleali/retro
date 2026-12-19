"""Verify the same routes used by installed club clients, including the WS upgrade."""
import base64
import hashlib
import http.client
import json
import os
import socket
import ssl
import sys
import urllib.parse
from pathlib import Path

host = 'shahsara.com'
origin = sys.argv[1]
project = Path(__file__).resolve().parents[2]
context = ssl.create_default_context()

def connect():
    sock = socket.create_connection((origin, 443), timeout=20)
    return context.wrap_socket(sock, server_hostname=host)

def request(path, headers=''):
    sock = connect()
    try:
        sock.sendall(f'GET {path} HTTP/1.1\r\nHost: {host}\r\n{headers}\r\n'.encode('ascii'))
        response = http.client.HTTPResponse(sock)
        response.begin()
        if response.status == 101:
            return response.status, response.headers, b''
        if response.status != 200:
            raise RuntimeError(f'{path} returned {response.status}')
        return response.status, response.headers, response.read()
    finally:
        sock.close()

def payload(path):
    return request(path, 'Connection: close\r\n')[2]

def check(condition, message):
    if not condition:
        raise RuntimeError(message)

_, health_headers, health_body = request('/sega-api/health?probe='+os.urandom(8).hex(), 'Connection: close\r\n')
check(json.loads(health_body)['service'] == 'sega-multi-server', 'Wrong backend')
check(health_headers.get('X-Club-Origin') == sys.argv[2], 'Domain is not routing to this installation')
games = json.loads(payload('/sega-api/games?nintendo=1'))['games']
check({'sega','nintendo_nes','super_nintendo'} <= {g.get('consoleType','sega') for g in games}, 'Incomplete catalog')
for game in games:
    for key in ('romUrl','zipUrl'):
        if not game.get(key):
            continue
        url = urllib.parse.urlsplit(game[key])
        check(url.hostname == host and url.path.startswith('/sega-api/roms/'), 'Unexpected cartridge URL')
        ref = next((p / Path(url.path).name for p in (project/'roms',project/'server/roms') if (p/Path(url.path).name).is_file()), None)
        data = payload(url.path)
        check(bool(data) and (ref is None or data == ref.read_bytes()), f'Cartridge mismatch {url.path}')
check(payload('/sega-club.apk') == (project/'sega-club-nintendo-1.0.27.apk').read_bytes(), 'APK mismatch')
check(bool(payload('/')), 'Empty website')
key = base64.b64encode(os.urandom(16)).decode()
status, headers, _ = request('/sega-ws', f'Connection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n')
accept = base64.b64encode(hashlib.sha1((key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').encode()).digest()).decode()
check(status == 101 and headers.get('Sec-WebSocket-Accept') == accept, 'WebSocket upgrade failed')
print('Verified HTTPS, catalog, cartridges, APK and WebSocket on', origin)

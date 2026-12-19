"""Check both public routes used by the installed app before publishing its APK."""
import base64
import hashlib
import http.client
import json
import os
import sys
import time
from urllib.parse import urlsplit


def fetch_asset(url, limit):
    parts = urlsplit(url)
    if parts.scheme != 'https' or parts.netloc != 'shahsara.com' or not parts.path.startswith('/sega-api/roms/'):
        raise ValueError('نشانی فایل در فهرست معتبر نیست.')
    connection = http.client.HTTPSConnection(parts.netloc, timeout=20)
    try:
        connection.request('GET', parts.path)
        response = connection.getresponse()
        data = response.read(limit + 1)
        if response.status != 200 or not 0 < len(data) <= limit:
            raise ValueError(f'فایل {parts.path} به‌درستی دریافت نشد.')
        return data
    finally:
        connection.close()


def check_routes(expected):
    host = 'shahsara.com'
    api = http.client.HTTPSConnection(host, timeout=10)
    try:
        api.request('GET', '/sega-api/library?offset=0', headers={'Cache-Control': 'no-cache'})
        res = api.getresponse()
        if res.status != 200:
            raise ValueError(f'فهرست عمومی بازی‌ها پاسخ HTTP {res.status} داد.')
        page = json.load(res)
        total = page.get('total', 0)
        if page.get('importedCount') != expected or total < expected or len(page['games']) != min(total, 24):
            raise ValueError('فهرست عمومی با کارتریج‌های واردشده روی سرور مطابقت ندارد.')
        if page.get('nextOffset') != (24 if total > 24 else None):
            raise ValueError('صفحه‌بندی فهرست عمومی درست نیست.')
    finally:
        api.close()
    sample = next((game for game in page['games'] if game.get('sha256') and game['id'].startswith('md_')), None)
    if sample:
        rom = fetch_asset(sample['romUrl'], 16 * 1024 * 1024)
        if hashlib.sha256(rom).hexdigest() != sample['sha256']:
            raise ValueError('محتوای کارتریج دانلودشده با فهرست مطابقت ندارد.')
    cover = next((game.get('coverUrl') for game in page['games'] if game.get('coverUrl')), None)
    if cover and not fetch_asset(cover, 2 * 1024 * 1024).startswith(b'\xff\xd8'):
        raise ValueError('تصویر بازی از مسیر عمومی درست دریافت نشد.')
    ws = http.client.HTTPSConnection(host, timeout=10)
    try:
        key = base64.b64encode(os.urandom(16)).decode()
        ws.request('GET', '/sega-ws', headers={'Upgrade':'websocket', 'Connection':'Upgrade',
                   'Sec-WebSocket-Key':key, 'Sec-WebSocket-Version':'13'})
        res = ws.getresponse()
        accept = base64.b64encode(hashlib.sha1((key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').encode()).digest()).decode()
        if res.status != 101 or res.getheader('Sec-WebSocket-Accept') != accept or res.getheader('X-Shahsara-Solo') != '1':
            raise ValueError('وب‌سوکت عمومی نسخهٔ تک‌نفره را تأیید نکرد. مسیر /sega-ws باید به همان سرویس بازی برسد.')
        if res.getheader('X-Shahsara-Room-Policy') != '2':
            raise ValueError('وب‌سوکت عمومی هنوز نسخهٔ جدید مدیریت اتاق را اجرا نمی‌کند.')
        if res.getheader('X-Shahsara-Voice') != '1':
            raise ValueError('سرور هنوز کانال جداگانهٔ صدا را فعال نکرده است.')
    finally:
        ws.close()
    return total

if __name__ == '__main__':
    for attempt in range(3):
        try:
            print(f'فهرست عمومی {check_routes(int(sys.argv[1]))} بازی و وب‌سوکت تک‌نفره تأیید شدند.')
            break
        except (OSError, ValueError, KeyError, http.client.HTTPException) as error:
            if attempt == 2:
                sys.exit(str(error))
            time.sleep(2)

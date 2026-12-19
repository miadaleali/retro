"""Index the club's supplied cartridge and cover archives into its mounted ROM directory."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unicodedata
import zipfile

ROM = {'.bin', '.md', '.gen'}
ART = {'.jpg', '.jpeg', '.png', '.webp'}
LIMIT = 16 * 1024 * 1024
BASE = 'https://shahsara.com/sega-api/roms/'

def title_parts(name):
    name = name.replace('_', ' ').strip()
    tags = re.findall(r'\([^)]*\)|\[[^]]*\]', name)
    title = re.sub(r'\s*(\([^)]*\)|\[[^]]*\])', '', name).strip()
    return title or name, ' '.join(tags)

def key(name):
    title, _ = title_parts(name)
    title = re.sub(r'^(.*),\s*(The|An|A)$', r'\2 \1', title, flags=re.I)
    return ''.join(c for c in unicodedata.normalize('NFKD', title.casefold().replace('&','and')) if c.isalnum())

def entries(z):
    return [i for i in z.infolist() if not i.is_dir() and not any(
        p.startswith('.') or p == '__MACOSX' for p in Path(i.filename).parts)]

def thumbnail(raw, dest):
    if dest.exists():
        return
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        thumb = Path(tmp)/'thumb.jpg'
        if sys.platform == 'darwin':
            src = Path(tmp)/'cover'
            src.write_bytes(raw)
            subprocess.run(['sips','-Z','380','-s','format','jpeg','-s','formatOptions','78',str(src),'--out',str(thumb)], check=True,stdout=subprocess.DEVNULL)
        else:
            from PIL import Image
            with Image.open(io.BytesIO(raw)) as im:
                im.thumbnail((380,380))
                im.convert('RGB').save(thumb, quality=80)
        thumb.chmod(0o644)
        thumb.replace(dest)

def import_library(rom_zip, art_zip, roms):
    dest = roms/'library'
    covers = dest/'covers'
    covers.mkdir(parents=True, exist_ok=True)
    dest.chmod(0o755)
    covers.chmod(0o755)
    records, used = {}, {}
    legacy = {hashlib.sha256(f.read_bytes()).hexdigest():f.stem for f in roms.glob('*.md') if f.stat().st_size <= LIMIT}
    with zipfile.ZipFile(art_zip) as art, zipfile.ZipFile(rom_zip) as games:
        images = {}
        for pic in entries(art):
            if Path(pic.filename).suffix.lower() in ART:
                images.setdefault(key(Path(pic.filename).stem), pic)
        def add(data, name):
            digest = hashlib.sha256(data).hexdigest()
            if digest in records: return
            gid = legacy.get(digest, 'md_'+digest[:24])
            if digest not in legacy:
                target = dest/(gid+'.md')
                if not target.exists():
                    with tempfile.NamedTemporaryFile(dir=dest,delete=False) as tmp:
                        tmp.write(data)
                    os.chmod(tmp.name,0o644)
                    os.replace(tmp.name,target)
            title, variant = title_parts(name)
            image = None
            for alias in title.split(' ~ '):
                image = images.get(key(alias))
                if image: break
            cover = ''
            if image and image.file_size <= LIMIT:
                if image.filename not in used:
                    raw = art.read(image)
                    filename = hashlib.sha256(raw).hexdigest()[:24]+'.jpg'
                    thumbnail(raw, covers/filename)
                    used[image.filename] = BASE+'covers/'+filename
                cover = used[image.filename]
            records[digest] = dict(id=gid,title=title,titleFa=title,variant=variant,coverUrl=cover,
                                   romUrl=BASE+gid+'.md',sha256=digest,byteSize=len(data))
        for entry in entries(games):
            outer = Path(entry.filename)
            if outer.suffix.lower() not in ROM | {'.zip'} or not 0 < entry.file_size <= LIMIT*2: continue
            if outer.suffix.lower()=='.zip':
                with zipfile.ZipFile(io.BytesIO(games.read(entry))) as inner:
                    files=[i for i in entries(inner) if Path(i.filename).suffix.lower() in ROM and 0 < i.file_size <= LIMIT]
                    for item in files:
                        add(inner.read(item),outer.stem if len(files)==1 else Path(item.filename).stem)
            elif entry.file_size <= LIMIT:
                add(games.read(entry),outer.stem)
    if not records: raise ValueError('No supported cartridges found')
    result=sorted(records.values(),key=lambda g:(g['title'].casefold(),g['variant'],g['id']))
    with tempfile.NamedTemporaryFile(dir=dest,mode='w',delete=False) as tmp:
        json.dump(result,tmp,ensure_ascii=False)
    os.chmod(tmp.name,0o644)
    os.replace(tmp.name,dest/'catalog.json')
    print(f'{len(result)} cartridges, {sum(bool(g["coverUrl"]) for g in result)} with matching covers.')

if __name__ == '__main__':
    args=argparse.ArgumentParser()
    for arg in ('games','covers','roms'): args.add_argument(arg,type=Path)
    opt=args.parse_args()
    import_library(opt.games,opt.covers,opt.roms)

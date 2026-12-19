const SEGA_GAMES = [
  {
    id: 'umk3',
    title: 'Ultimate Mortal Kombat 3',
    titleFa: 'مورتال کامبت ۳ اولتیمیت',
    genre: 'مبارزه‌ای (Fighting)',
    players: '2 نفره',
    romUrl: 'https://shahsara.com/sega-api/roms/umk3.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/umk3.zip',
    coverColor: '#B71C1C',
    badge: '🔥 محبوب‌ترین',
  },
  {
    id: 'sor3',
    title: 'Streets of Rage 3',
    titleFa: 'شورش در شهر ۳',
    genre: 'اکشن خیابانی (Co-op)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/sor3.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/sor3.zip',
    coverColor: '#1A237E',
    badge: '⭐ خاطره انگیز',
  },
  {
    id: 'sor2',
    title: 'Streets of Rage 2',
    titleFa: 'شورش در شهر ۲',
    genre: 'اکشن خیابانی (Co-op)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/sor2.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/sor2.zip',
    coverColor: '#0D47A1',
    badge: '🥊 دونفره عالی',
  },
  {
    id: 'contra',
    title: 'Contra: Hard Corps',
    titleFa: 'کنترا (سرباز جهانی)',
    genre: 'اکشن شوتر (Run & Gun)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/contra.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/contra.zip',
    coverColor: '#E65100',
    badge: '💥 هیجانی',
  },
  {
    id: 'sunset',
    title: 'Sunset Riders',
    titleFa: 'کابوی‌ها (Sunset Riders)',
    genre: 'وسترن شوتر (Co-op)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/sunset.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/sunset.zip',
    coverColor: '#F57F17',
    badge: '🤠 وسترن',
  },
  {
    id: 'tmnt',
    title: 'TMNT: Hyperstone Heist',
    titleFa: 'لاک‌پشت‌های نینجا',
    genre: 'اکشن (Beat em up)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/tmnt.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/tmnt.zip',
    coverColor: '#1B5E20',
    badge: '🐢 دونفره',
  },
  {
    id: 'tinytoon',
    title: 'Tiny Toon: ACME All-Stars',
    titleFa: 'فوتبال و بسکتبال خرگوش‌ها',
    genre: 'ورزشی فانتزی',
    players: '2 نفره رقابتی',
    romUrl: 'https://shahsara.com/sega-api/roms/tinytoon.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/tinytoon.zip',
    coverColor: '#006064',
    badge: '⚽ ورزشی',
  },
  {
    id: 'mk2',
    title: 'Mortal Kombat II',
    titleFa: 'مورتال کامبت ۲',
    genre: 'مبارزه‌ای (Fighting)',
    players: '2 نفره',
    romUrl: 'https://shahsara.com/sega-api/roms/mk2.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/mk2.zip',
    coverColor: '#4A148C',
    badge: '🐉 کلاسیک',
  },
  {
    id: 'goldenaxe3',
    title: 'Golden Axe III',
    titleFa: 'تبر طلایی ۳',
    genre: 'شمشیرزنی (Co-op)',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/goldenaxe3.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/goldenaxe3.zip',
    coverColor: '#827717',
    badge: '⚔️ حماسی',
  },
  {
    id: 'sonic2',
    title: 'Sonic The Hedgehog 2',
    titleFa: 'سونیک ۲ (سونیک و تیلز)',
    genre: 'پلتفرمر و مسابقه',
    players: '2 نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/sonic2.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/sonic2.zip',
    coverColor: '#1565C0',
    badge: '🦔 سریع',
  },
  {
    id: 'fifa98',
    title: 'FIFA 98: Road to World Cup',
    titleFa: 'فوتبال فیفا ۹۸',
    genre: 'ورزشی فوتبال',
    players: '2 نفره رقابتی',
    romUrl: 'https://shahsara.com/sega-api/roms/fifa98.md',
    zipUrl: 'https://shahsara.com/sega-api/roms/fifa98.zip',
    coverColor: '#2E7D32',
    badge: '🏆 جام جهانی',
  },
];

const RETRO_GAMES = [...SEGA_GAMES,
  {
    id: 'nes_battletoads_dd', consoleType: 'nintendo_nes', title: 'Battletoads & Double Dragon',
    titleFa: 'بتل‌تودز و دابل دراگون', genre: 'اکشن خیابانی', players: '۲ نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/nes_battletoads_dd.nes', coverColor: '#397456', badge: 'NES',
  },
  {
    id: 'snes_bomberman', consoleType: 'super_nintendo', title: 'Super Bomberman',
    titleFa: 'سوپر بامبرمن', genre: 'اکشن و رقابت', players: '۲ نفره همزمان',
    romUrl: 'https://shahsara.com/sega-api/roms/snes_bomberman.sfc', coverColor: '#795B9F', badge: 'SNES',
  },
];

// Keep the socket handshake small for older clients. The library is paged over HTTP.
const path = require('node:path');
const fs = require('node:fs');
const libraryDir = path.join(__dirname, '../../roms/library');
const indexFile = path.join(libraryDir, 'catalog.json');
const imported = fs.existsSync(indexFile) ? JSON.parse(fs.readFileSync(indexFile, 'utf8')) : [];
const byId = new Map(RETRO_GAMES.map(game => [game.id, game]));
for (const item of imported) {
  const legacy = byId.get(item.id);
  byId.set(item.id, { players: '', genre: '', badge: '', coverColor: '#295456', ...item,
    ...(legacy || {}), coverUrl: item.coverUrl, sha256: item.sha256, byteSize: item.byteSize });
}
const library = [...byId.values()].filter(g => !g.consoleType)
  .sort((a,b) => a.title.localeCompare(b.title, 'en') || (a.variant || '').localeCompare(b.variant || '') || a.id.localeCompare(b.id));

function libraryPage(offset) {
  const games = library.slice(offset, offset + 24);
  const next = offset + games.length;
  return { games, importedCount: imported.length, total: library.length, nextOffset: next < library.length ? next : null };
}

module.exports = { SEGA_GAMES, RETRO_GAMES, libraryPage, libraryDir, findGame: id => byId.get(id) };

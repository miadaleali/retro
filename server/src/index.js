const path = require('path');
require('dotenv').config({ path: path.join(__dirname, '..', '.env') });
const http = require('http');
const express = require('express');
const cors = require('cors');
const mongoose = require('mongoose');

const authRoutes = require('./routes/auth');
const userRoutes = require('./routes/users');
const { SEGA_GAMES, RETRO_GAMES, libraryPage, libraryDir } = require('./config/gamesCatalog');
const WsHub = require('./socket/wsHub');

const app = express();
app.set('trust proxy', true);

app.use(cors({ origin: '*' }));
app.use(express.json({ limit: '10mb' }));
app.use(express.urlencoded({ extended: true, limit: '10mb' }));

// Static ROM files & Web Emulator runtime
const romsDir = path.join(__dirname, '..', 'roms');
const publicDir = path.join(__dirname, '..', 'public');
app.use('/sega-api/roms/covers', express.static(path.join(libraryDir, 'covers'), { immutable: true, maxAge: '1y' }));
app.get(/^\/sega-api\/roms\/(md_[a-f0-9]{24}\.md)$/, (req, res) => {
  res.sendFile(req.params[0], { root: libraryDir, immutable: true, maxAge: '1y' });
});
app.get('/sega-api/library', (req, res) => {
  const offset = Number(req.query.offset || 0);
  if (!Number.isSafeInteger(offset) || offset < 0) return res.sendStatus(400);
  res.json(libraryPage(offset));
});
app.use('/sega-api/roms', express.static(romsDir, {
  setHeaders: (res) => {
    res.set('Access-Control-Allow-Origin', '*');
    res.set('Cache-Control', 'public, max-age=86400');
  }
}));
app.use('/sega-api/public', express.static(publicDir));

// REST Routes
app.use('/sega-api/auth', authRoutes);
app.use('/sega-api/users', userRoutes);
app.use('/sega-api/alerts', require('./routes/alerts'));

app.get('/sega-api/games', (req, res) => {
  res.json({ games: req.query.nintendo === '1' ? RETRO_GAMES : SEGA_GAMES });
});

app.get('/sega-api/health', (req, res) => {
  res.json({ status: 'ok', service: 'sega-multi-server' });
});

const PORT = process.env.PORT || 5010;
const bindAddress = process.env.BIND_ADDRESS || '127.0.0.1';
const server = http.createServer(app);
const wsHub = new WsHub(server);
app.set('wsHub', wsHub);

mongoose.connect(process.env.MONGODB_URI || 'mongodb://127.0.0.1:27017/sega_multi')
  .then(() => {
    console.log('Connected to MongoDB (sega_multi)');
    server.listen(PORT, bindAddress, () => {
      console.log(`Sega Multiplayer Server running on http://${bindAddress}:${PORT}`);
    });
  })
  .catch((err) => {
    console.error('MongoDB connection error:', err);
    process.exit(1);
  });

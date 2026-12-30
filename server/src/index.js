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
const log = require('./log');
const {throttle,flatBody} = require('./middleware/policy');
app.disable('x-powered-by');
app.set('trust proxy','loopback');
app.set('query parser','simple');
app.use(cors({ origin: ['https://shahsara.com','https://www.shahsara.com'] }));
app.use((req,res,next) => {
  res.set('X-Content-Type-Options','nosniff');
  res.set('Referrer-Policy','no-referrer');
  next();
});
app.use(['/sega-api/auth','/sega-api/users','/sega-api/alerts'], (req,res,next) => {
  res.set('Cache-Control','no-store');
  next();
}, throttle(240,60000));
app.use('/sega-api/auth', throttle(45,60000));
app.use(['/sega-api/auth/verify-otp','/sega-api/auth/resend-verification',
  '/sega-api/users/profile/change-password'], throttle(10,60000));
app.use('/sega-api/users/profile/update', express.json({limit:'2mb',inflate:false}));
app.use(express.json({limit:'32kb',inflate:false}));
app.use(express.urlencoded({extended:false,limit:'32kb',parameterLimit:24,inflate:false}));
app.use(flatBody);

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

app.use((err,req,res,next) => {
  if (res.headersSent) return next(err);
  const status = [400,403,404,413,415,429].includes(err.status) ? err.status : 500;
  if (status===500) log('error','http_request_failed');
  res.status(status).json({message:status===500 ? 'خطای سرور' : 'درخواست نامعتبر است.'});
});

const PORT = process.env.PORT || 5010;
const bindAddress = process.env.BIND_ADDRESS || '127.0.0.1';
const server = http.createServer(app);
server.headersTimeout = 15000;
server.requestTimeout = 30000;
server.keepAliveTimeout = 5000;
const wsHub = new WsHub(server);
app.set('wsHub', wsHub);

mongoose.connect(process.env.MONGODB_URI || 'mongodb://127.0.0.1:27017/sega_multi')
  .then(() => {
    log('info','database_connected');
    server.listen(PORT, bindAddress, () => {
      log('info','listening');
    });
  })
  .catch((err) => {
    log('error','database_connection_failed');
    process.exit(1);
  });

let stopping = false;
function shutdown() {
  if (stopping) return;
  stopping = true;
  log('info','shutdown');
  setTimeout(() => process.exit(1),10000).unref();
  for (const ws of wsHub.wss.clients) ws.close(1001,'Restart');
  server.close(() => mongoose.disconnect().then(() => process.exit(0), () => process.exit(1)));
}
process.once('SIGINT',shutdown);
process.once('SIGTERM',shutdown);

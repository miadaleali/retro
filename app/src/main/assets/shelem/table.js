// Adapt the shared rules to the snapshots exchanged by the four-seat room service.
function stepShelem(engine, request) {
  const seat = request.seat;
  let game = request.game;
  switch (request.step) {
    case 'start':
      return engine.start(engine.options(request.rules), seat);
    case 'action':
      engine.act(game, seat, request.move);
      break;
    case 'timeout':
      engine.act(game, game.turn, engine.bot(game));
      break;
    case 'collect':
      if (game.phase !== 'trick') throw Error('دست جمع شده است');
      engine.collect(game);
      game.version++;
      break;
    case 'deal':
      if (game.phase !== 'result' || game.result.over) throw Error('زمان پخش برگ نیست');
      engine.deal(game, engine.nextSeat(game.opener));
      game.version++;
      break;
    default:
      throw Error('حرکت ناشناخته');
  }
  return game;
}

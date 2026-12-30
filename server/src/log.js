// Fixed event names only. Never serialize requests, exceptions or user input.
module.exports = function log(level,event) {
  const out = level === 'error' ? process.stderr : process.stdout;
  out.write(JSON.stringify({time:new Date().toISOString(),level,event})+'\n');
};

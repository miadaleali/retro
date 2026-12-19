"""Resolve the PM2 entry supervising the verified club HTTP listener."""
import json
import re
import sys
from pathlib import Path


def process_chain(pid, proc=Path('/proc')):
    chain = []
    while pid > 1 and pid not in chain:
        chain.append(pid)
        status = (proc / str(pid) / 'status').read_text(errors='replace')
        parent = re.search(r'^PPid:\s+(\d+)', status, re.MULTILINE)
        if not parent:
            raise SystemExit(f'Cannot identify the parent of PID {pid}.')
        pid = int(parent[1])
    return chain


def service_id(output, chain):
    # PM2 may print notices before the JSON. Never echo jlist: it includes credentials.
    for line in reversed(output.splitlines()):
        try:
            services = json.loads(line)
        except ValueError:
            continue
        if isinstance(services, list):
            break
    else:
        raise SystemExit('PM2 did not return a readable process list.')

    matches = []
    for service in services:
        pid = service.get('pid')
        if pid not in chain:
            continue
        env = service.get('pm2_env', {})
        entry = service.get('pm_id', env.get('pm_id'))
        if not str(entry).isdecimal() or env.get('status') != 'online':
            raise SystemExit(f'PM2 entry for PID {pid} is not ready.')
        matches.append((int(entry), pid))
    if len(matches) != 1:
        raise SystemExit(f'PM2 found {len(matches)} matching services for listener PID {chain[0]} '
                         f'and its parents {chain[1:]}. No service selected.')
    return matches[0]


if __name__ == '__main__':
    listener = int(sys.argv[1])
    entry, supervised = service_id(sys.stdin.read(), process_chain(listener))
    print(f'PM2 #{entry} → PID {supervised} → game API PID {listener}', file=sys.stderr)
    print(entry)

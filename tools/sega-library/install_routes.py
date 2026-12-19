"""Install just the catalog routes in the running server's Express entry point."""
import re
import sys
from pathlib import Path


def install_routes(live, release):
    # Keep one source of truth for the route handlers, including the ROM filename rules.
    start = release.index("app.use('/sega-api/roms/covers'")
    end = release.index("app.use('/sega-api/roms',", start)
    routes = release[start:end].rstrip()
    if routes in live:
        return live
    if re.search(r"""\bapp\s*\.\s*(?:get|use)\s*\(\s*['"]/sega-api/(?:library|roms/covers)['"]""", live):
        raise SystemExit('Existing custom library routes found. Preserved the original src/index.js.')

    # Add the handlers before generic static serving. Preserve the live port, bind
    # address, database setup, proxy configuration and other custom routes.
    anchor = re.search(r"""(?m)^[ \t]*app\s*\.\s*use\s*\(\s*['"]/sega-api/roms/?['"]""", live)
    if not anchor:
        anchor = re.search(r"""(?m)^[ \t]*app\s*\.\s*(?:get|use)\s*\(\s*['"]/sega-api/""", live)
    if not anchor:
        raise SystemExit('Could not locate Express routes in src/index.js. Original file preserved.')

    block = (
        "{\n"
        "const { libraryPage, libraryDir } = require('./config/gamesCatalog');\n"
        "const express = require('express');\n"
        "const path = require('path');\n"
        + routes + "\n}\n"
    )
    return live[:anchor.start()] + block + live[anchor.start():]


if __name__ == '__main__':
    original, release, output = map(Path, sys.argv[1:])
    output.write_text(install_routes(original.read_text(), release.read_text()))

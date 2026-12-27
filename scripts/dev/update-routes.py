"""Generate the in-site module map from the original directly accessible HTML entries."""
import argparse
import json
import posixpath
import re
from pathlib import Path

FRONT = Path(__file__).resolve().parents[2] / 'frontend'
WORKSPACE = FRONT / 'shared/core/workspace.js'


def generate():
    entries = []
    for page in sorted(FRONT.rglob('*.html')):
        html = page.read_text(encoding='utf-8')
        key = '/' + page.relative_to(FRONT).as_posix()
        guide = key == '/modules/public/guide.html'
        if not guide and 'shared/core/workspace.js' not in html:
            continue
        scripts = re.findall(r'<script src="([^"]+)"', html)
        marker = 'shared/core/api.js' if guide else 'shared/core/workspace.js'
        start = next(i for i, value in enumerate(scripts) if marker in value)
        deps = [posixpath.normpath(posixpath.join(posixpath.dirname(key), src))
                for src in scripts[start + 1:]]
        assert deps[-1].split('?')[0] == key[:-5] + '.js', key
        for dep in deps:
            assert (FRONT / dep[1:].split('?')[0]).is_file(), dep
        title = re.search('<title>(.*?)</title>', html)[1]
        entry = {'title': title, 'scripts': deps}
        modal = re.search(r'<div class="modal fade" id="([\w-]+)"', html)
        if modal or guide:
            entry['template'] = '.rd-guide main' if guide else '#' + modal[1]
        entries.append('    ' + json.dumps(key) + ': ' + json.dumps(entry, ensure_ascii=False))
    return ',\n'.join(entries)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    original = WORKSPACE.read_text(encoding='utf-8')
    result, count = re.subn(r'(?s)(  var routes = \{\n).*?(\n  \};)',
                            lambda m: m[1] + generate() + m[2], original, count=1)
    assert count == 1
    if args.check:
        if original != result:
            raise SystemExit('Run py scripts/dev/update-routes.py to update the workspace map.')
    else:
        WORKSPACE.write_text(result, encoding='utf-8', newline='\n')

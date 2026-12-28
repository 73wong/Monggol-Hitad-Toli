"""Offline checks and review drafts shared by release preparation and verification."""
from contextlib import closing
from itertools import zip_longest
import json
from pathlib import Path
import re
import sqlite3
import subprocess
import tempfile

from restore_data import ASSETS, ROOT, digest

REPO = '73wong/mongolian-chinese-dictionary'
VOICE = 'toli-voice-v2.zip'
FILES = ('toli-full.apk', 'toli-lite.apk', VOICE, 'dictionary.db')
UPLOAD = (*FILES, 'SHA256SUMS')


def version():
    gradle = (ROOT / 'app/build.gradle').read_text()
    def read(name, pattern):
        found = re.findall(r'^\s*' + name + r'\s+' + pattern, gradle, re.M)
        if len(found) != 1:
            raise ValueError('Expected one Gradle ' + name)
        return found[0]
    return (read('applicationId', r"['\"]([\w.]+)['\"]"),
            read('versionCode', r'(\d+)\s*$'),
            read('versionName', r"['\"](\d+\.\d+\.\d+)['\"]"))


def check_version(badging, info, lite):
    package, code, name = info
    expected = (package, code, name + ('-lite' if lite else '-offline'))
    actual = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not actual or actual.groups() != expected or 'application-debuggable' in badging:
        raise ValueError(f'Expected non-debuggable APK {expected}')


def readonly(path):
    return closing(sqlite3.connect(path.resolve().as_uri() + '?mode=ro&immutable=1', uri=True))


def check_lite(full, lite):
    with readonly(full) as source, readonly(lite) as copy:
        if copy.execute('pragma quick_check').fetchone() != ('ok',):
            raise ValueError('Invalid lite database')
        for table in ('entries', 'search_values'):
            sql = f'SELECT * FROM {table} ORDER BY rowid'
            if any(a != b for a, b in zip_longest(source.execute(sql), copy.execute(sql))):
                raise ValueError('Lite database differs in ' + table)


def check_database(archive, full, lite):
    if archive.read('assets/import-compat.json') != (ASSETS / 'import-compat.json').read_bytes():
        raise ValueError('Stale import compatibility data')
    with tempfile.TemporaryDirectory() as temp:
        embedded = Path(archive.extract('assets/dictionary.db', temp))
        sha = digest(embedded)
        if archive.read('assets/dictionary-db-version.txt').decode().strip() != sha:
            raise ValueError('Wrong database version file')
        if lite:
            check_lite(full, embedded)
        elif sha != digest(full):
            raise ValueError('Full APK contains a different dictionary')


def coverage(path):
    counts = dict(total=0, cyrillic=0, ipa=0, audio=0)
    with readonly(path) as db:
        for (payload,) in db.execute('SELECT payload FROM entries'):
            row = json.loads(payload)
            counts['total'] += 1
            counts['cyrillic'] += bool(row.get('pronunciation_extra'))
            for label, key in [('ipa', 'pronunciation'), ('audio', 'audio_file')]:
                counts[label] += bool(row.get(key) or row.get('resolved_' + key))
    return counts


def checksums(directory):
    return ''.join(f'{digest(directory / name)}  {name}\n' for name in FILES)


def validate_inventory(directory):
    if set(p.name for p in directory.iterdir()) != set(UPLOAD):
        raise ValueError(f'Expected only {UPLOAD} in {directory}')
    if (directory / 'SHA256SUMS').read_text().splitlines() != checksums(directory).splitlines():
        raise ValueError('Invalid SHA256SUMS')


def drafts(directory, info, recordings):
    """Write outside the upload folder. Handwritten prose stays in the repository."""
    _, code, name = info
    tag = 'v' + name
    base = f'https://github.com/{REPO}/releases/download/{tag}'
    counts = coverage(directory / 'dictionary.db')
    total = counts['total']
    rows = [f'# 蒙汉词典 Toli {tag}', '', f'Android versionCode {code}，共 {total:,} 条词目，{recordings:,} 段录音。', '',
            '| 文件 | 大小 | 用途 |', '| --- | ---: | --- |']
    for item, description in zip(UPLOAD, ('全量版', '轻量版', '独立语音包', '源码构建用词库', '文件校验清单')):
        size = (directory / item).stat().st_size
        display = f'{size / 1e6:.1f} MB' if size >= 1e6 else f'{size} B'
        rows.append(f'| [{item}]({base}/{item}) | {display} | {description} |')
    stats = [f'## {tag} · {total:,} 条词目 / entries', '',
             '| 项目 / Measure | 已有 / Present | 覆盖率 / Coverage | 缺少 / Missing |',
             '| --- | ---: | ---: | ---: |']
    for label, key in [('西里尔蒙古文 / Cyrillic', 'cyrillic'), ('国际音标 / IPA', 'ipa'), ('录音 / Audio', 'audio')]:
        n = counts[key]
        stats.append(f'| {label} | {n:,} | {n / total:.2%} | {total - n:,} |')
    stats.extend(['', '音标和录音含参见可用项。IPA and audio counts include resolved cross-references.'])
    for filename, lines in [('RELEASE.md', rows + [''] + stats), ('README-stats.md', stats)]:
        (directory.parent / filename).write_text('\n'.join(lines) + '\n', encoding='utf-8')


def check_remote(directory, tag, release, body):
    if release['tag_name'] != tag or release['draft'] or release['prerelease']:
        raise ValueError('Expected a published stable release ' + tag)
    def normalize(text):
        return text.replace('\r\n', '\n').strip()

    if normalize(release.get('body') or '') != normalize(body):
        raise ValueError('Published notes differ from docs/releases/' + tag + '.md')
    assets = release['assets']
    if sorted(a['name'] for a in assets) != sorted(UPLOAD):
        raise ValueError('Unexpected release attachments')
    for asset in assets:
        path = directory / asset['name']
        if (asset['state'] != 'uploaded' or asset['size'] != path.stat().st_size or
                asset.get('digest') != 'sha256:' + digest(path)):
            raise ValueError('Missing or incorrect remote metadata for ' + path.name)


def verify_published(directory, tag):
    def api(endpoint):
        return json.loads(subprocess.check_output(['gh', 'api', f'repos/{REPO}/{endpoint}'], cwd=ROOT))
    ref = 'refs/tags/' + tag
    commit = subprocess.check_output(['git', 'rev-parse', '--verify', ref + '^{commit}'],
                                     cwd=ROOT, text=True).strip()
    if api('commits/' + ref)['sha'] != commit:
        raise ValueError('Local and remote tags differ')
    body = (ROOT / 'docs/releases' / (tag + '.md')).read_text(encoding='utf-8')
    check_remote(directory, tag, api('releases/tags/' + tag), body)
    print('Verified GitHub tag, release notes and all five assets:', tag, commit)

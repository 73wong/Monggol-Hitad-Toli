"""Verify a finished offline dictionary or install it from a pinned full APK / lab export."""
import argparse
from contextlib import closing
import hashlib
import json
from pathlib import Path
import shutil
import sqlite3
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def verify(path, assets, manifest):
    actual = digest(path) if path.is_file() else 'missing'
    if actual != manifest['database_sha256']:
        raise ValueError(f"Expected {manifest['entries']:,} entries with database SHA-256 "
                         f"{manifest['database_sha256']}, got {actual}. "
                         "Use the matching source tag and database. See docs/building.md.")
    if digest(assets / 'import-compat.json') != manifest['compatibility_sha256']:
        raise ValueError('Import metadata does not match the dictionary')
    with closing(sqlite3.connect(path.resolve().as_uri() + '?mode=ro&immutable=1', uri=True)) as db:
        count, low, high = db.execute('SELECT count(*),min(pos),max(pos) FROM entries').fetchone()
        if (count, low, high) != (manifest['entries'], 0, manifest['entries'] - 1):
            raise ValueError('Invalid entry positions')
        if db.execute('PRAGMA quick_check').fetchone() != ('ok',):
            raise ValueError('Database integrity check failed')
        db.execute('SELECT pos,field,n,c,f,fc FROM search_values LIMIT 1').fetchone()


def verify_installed(pin=None):
    if pin is None:
        pin = json.loads((ROOT / 'data/manifest.json').read_bytes())
    path = ASSETS / 'dictionary.db'
    verify(path, ASSETS, pin)
    if (ASSETS / 'dictionary-db-version.txt').read_text().strip() != pin['database_sha256']:
        raise ValueError('Incorrect version marker')
    return path


def install(source, assets, manifest):
    with tempfile.TemporaryDirectory(dir=assets.parent) as tmp:
        staged = Path(tmp) / 'dictionary.db'
        if source.suffix.lower() == '.apk':
            with ZipFile(source) as apk:
                name = 'assets/dictionary.db'
                if apk.namelist().count(name) != 1 or apk.getinfo(name).file_size > 256 * 1024**2:
                    raise ValueError('Invalid APK dictionary')
                with apk.open(name) as src, staged.open('wb') as dest:
                    shutil.copyfileobj(src, dest)
        else:
            shutil.copyfile(source, staged)
        verify(staged, assets, manifest)
        target = assets / staged.name
        if target.exists() and digest(target) != manifest['database_sha256']:
            raise FileExistsError('A different database exists. Back it up before restoring.')
        version = staged.with_name('dictionary-db-version.txt')
        version.write_text(manifest['database_sha256'] + '\n', encoding='ascii')
        staged.replace(target)
        version.replace(assets / version.name)


def catalog_counts(path):
    # Compute the Android fixture independently from the Java reader, on the
    # pinned SQLite snapshot. Linked entries can share one audio file.
    entries = expanded = playable = 0
    with closing(sqlite3.connect(path.resolve().as_uri() + '?mode=ro&immutable=1', uri=True)) as db:
        for payload, in db.execute('SELECT payload FROM entries'):
            row = json.loads(payload)
            entries += 1
            expanded += 'resolved_definition' in row
            playable += any(row.get(key, '').strip() for key in ('audio_file', 'resolved_audio_file'))
    return dict(entries=entries, expanded=expanded, playable=playable)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument('--check', action='store_true')
    group.add_argument('source', type=Path, nargs='?')
    parser.add_argument('--test-stats', type=Path, help='Write verified Android test counts')
    args = parser.parse_args()
    if args.test_stats and not args.check:
        parser.error('--test-stats requires --check')
    pin = json.loads((ROOT / 'data/manifest.json').read_bytes())
    if args.check:
        path = verify_installed(pin)
        if args.test_stats:
            stats = catalog_counts(path)
            args.test_stats.parent.mkdir(parents=True, exist_ok=True)
            args.test_stats.write_text(json.dumps(stats), encoding='ascii')
    else:
        install(args.source, ASSETS, pin)
    print('Verified finished dictionary:', pin['entries'], pin['database_sha256'])

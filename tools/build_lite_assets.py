"""Stage an APK asset tree without the raw dictionary, audio, or SQLite indexes."""
import hashlib
import shutil
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'app/src/main/assets'
OUTPUT = ROOT/'app/build/lite-assets'


def copy_runtime_assets(output):
    # Explicit allowlist keeps local archives, raw data and reviews out of both APKs.
    output.mkdir(parents=True)
    for name in ('fonts', 'input-guide'):
        shutil.copytree(ASSETS/name, output/name, ignore=shutil.ignore_patterns('.DS_Store'))
    for name in ('ui-en.json', 'input-guide.json', 'import-compat.json'):
        shutil.copyfile(ASSETS/name, output/name)


def stage():
    if OUTPUT.exists():
        shutil.rmtree(OUTPUT)
    copy_runtime_assets(OUTPUT)
    target = OUTPUT/'dictionary.db'
    shutil.copyfile(ASSETS/'dictionary.db', target)
    with sqlite3.connect(target, isolation_level=None) as db:
        for column in ('n','c','f','fc'):
            db.execute('DROP INDEX search_'+column)
        db.execute('VACUUM')
    db.close()
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    (OUTPUT/'dictionary-db-version.txt').write_text(digest+'\n')


if __name__ == '__main__':
    stage()

"""Stage an APK asset tree without the raw dictionary, audio, or SQLite indexes."""
import hashlib
import shutil
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'app/src/main/assets'
OUTPUT = ROOT/'app/build/lite-assets'


RUNTIME_FILES = (
    'ui-en.json', 'input-guide.json', 'appendix.json', 'import-compat.json',
    'fonts/CharisSIL-Regular.ttf', 'fonts/CircledNumbers.otf',
    'fonts/MongolianBaiti.ttf',
    'fonts/SourceHanSerifCN-Medium.otf', 'fonts/SourceHanSerifCN-Bold.otf',
    'fonts/LICENSE',
    *(f'appendix-strokes/stroke_{i:02d}.png' for i in range(1, 35)),
)


def copy_runtime_assets(output):
    for name in RUNTIME_FILES:
        target = output / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / name, target)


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

from contextlib import closing
import json
from pathlib import Path
import shutil
import sqlite3
import tempfile
import unittest
from zipfile import ZipFile

from restore_data import ASSETS, ROOT, catalog_counts, digest, install, verify


class FinishedDictionaryTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.assets = self.root / 'assets'
        self.assets.mkdir()
        shutil.copyfile(ASSETS/'import-compat.json', self.assets/'import-compat.json')
        self.source = self.root / 'dictionary.db'
        with closing(sqlite3.connect(self.source)) as db, db:
            db.execute('CREATE TABLE entries(pos INTEGER PRIMARY KEY)')
            db.execute('INSERT INTO entries VALUES (0)')
            db.execute('CREATE TABLE search_values(pos, field, n, c, f, fc)')
        self.pin = json.loads((ROOT / 'data/manifest.json').read_bytes())
        self.pin.update(entries=1, database_sha256=digest(self.source))

    def test_android_counts_include_shared_recordings_once_per_entry(self):
        with closing(sqlite3.connect(self.source)) as db, db:
            db.execute("ALTER TABLE entries ADD COLUMN payload TEXT DEFAULT '{}'")
            for index, row in enumerate([
                    {"audio_file": "a", "resolved_audio_file": "b"},
                    {"audio_file": "", "resolved_audio_file": "a", "resolved_definition": "x"},
                    {"audio_file": " "}], 1):
                db.execute("INSERT INTO entries VALUES (?, ?)", (index, json.dumps(row)))
        self.assertEqual(catalog_counts(self.source), dict(entries=4, expanded=1, playable=2))

    def test_offline_install_and_integrity(self):
        install(self.source, self.assets, self.pin)
        self.assertEqual((self.assets/'dictionary-db-version.txt').read_text().strip(),
                         self.pin['database_sha256'])
        (self.assets/'import-compat.json').write_bytes(b'{}')
        with self.assertRaisesRegex(ValueError, 'metadata'):
            verify(self.assets/'dictionary.db', self.assets, self.pin)

    def test_invalid_package_cannot_replace_database(self):
        target = self.assets/'dictionary.db'
        target.write_bytes(b'local')
        apk = self.root/'corrupt.apk'
        with ZipFile(apk,'w') as z:
            z.writestr('assets/dictionary.db', b'broken')
            z.writestr('../unrelated', b'ignored')
        with self.assertRaises(ValueError):
            install(apk, self.assets, self.pin)
        with self.assertRaises(FileExistsError):
            install(self.source, self.assets, self.pin)
        self.assertEqual(target.read_bytes(), b'local')
        self.assertFalse((self.root/'unrelated').exists())

import json
from pathlib import Path
import shutil
import tempfile
import unittest
from zipfile import ZipFile

from restore_data import ASSETS, ROOT, install, verify


class FinishedDictionaryTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.assets = self.root / 'assets'
        self.assets.mkdir()
        shutil.copyfile(ASSETS/'import-compat.json', self.assets/'import-compat.json')
        self.pin = json.loads((ROOT / 'data/manifest.json').read_bytes())

    def test_offline_install_and_integrity(self):
        install(ASSETS/'dictionary.db', self.assets, self.pin)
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
            install(ASSETS/'dictionary.db', self.assets, self.pin)
        self.assertEqual(target.read_bytes(), b'local')
        self.assertFalse((self.root/'unrelated').exists())

import json
from pathlib import Path
import sqlite3
import tempfile
import unittest

import release_checks as checks


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.assets = Path(folder.name) / 'assets'
        self.assets.mkdir()
        for name in checks.FILES:
            (self.assets / name).touch()
        self.db = self.assets / 'dictionary.db'
        with sqlite3.connect(self.db) as db:
            db.execute('CREATE TABLE entries(payload TEXT)')
            db.execute('CREATE TABLE search_values(n TEXT)')
            db.execute('INSERT INTO entries VALUES (?)', (json.dumps(dict(
                resolved_audio_file='a.mp3', resolved_pronunciation='x', pronunciation_extra='a')),))
        (self.assets / 'SHA256SUMS').write_text(checks.checksums(self.assets))

    def test_checksums_include_database_and_no_extra_files(self):
        checks.validate_inventory(self.assets)
        extra = self.assets / 'notes.txt'
        extra.touch()
        with self.assertRaises(ValueError):
            checks.validate_inventory(self.assets)
        extra.unlink()
        self.db.write_bytes(b'changed')
        with self.assertRaises(ValueError):
            checks.validate_inventory(self.assets)

    def test_lite_requires_matching_search_rows(self):
        other = self.assets.parent / 'lite.db'
        other.write_bytes(self.db.read_bytes())
        checks.check_lite(self.db, other)
        with sqlite3.connect(other) as db:
            db.execute("INSERT INTO search_values VALUES ('unexpected')")
        with self.assertRaisesRegex(ValueError, 'search_values'):
            checks.check_lite(self.db, other)

    def test_version_and_edition(self):
        badging = "package: name='toli' versionCode='25' versionName='1.7.0-lite'"
        info = ('toli', '25', '1.7.0')
        checks.check_version(badging, info, True)
        for data, lite in [(badging, False), (badging.replace('25', '24'), True),
                           (badging + '\napplication-debuggable', True)]:
            with self.assertRaises(ValueError):
                checks.check_version(data, info, lite)

    def test_drafts_count_resolved_fields_and_stay_outside_upload(self):
        self.assertEqual(checks.coverage(self.db), dict(total=1, ipa=1, cyrillic=1, audio=1))
        checks.drafts(self.assets, ('toli', '25', '1.7.0'), 1)
        checks.validate_inventory(self.assets)
        text = (self.assets.parent / 'RELEASE.md').read_text()
        for name in checks.UPLOAD:
            self.assertIn('/v1.7.0/' + name, text)

    def test_sync_readme_stats_uses_database_counts_and_release_version(self):
        root = self.assets.parent / 'repo'
        root.mkdir()
        markers = ('<!-- BEGIN GENERATED DICTIONARY COVERAGE -->\nold\n'
                   '<!-- END GENERATED DICTIONARY COVERAGE -->\n')
        (root / 'README.md').write_text('before\n' + markers + 'after\n')
        (root / 'README_EN.md').write_text('before\n' + markers + 'after\n')
        lite = root / 'lite.apk'
        full = root / 'full.apk'
        lite.write_bytes(b'lite')
        full.write_bytes(b'full apk')

        checks.sync_readme_stats(
            root, dict(total=4, cyrillic=3, ipa=2, audio=1), '2.0.0', lite, full)

        zh = (root / 'README.md').read_text()
        en = (root / 'README_EN.md').read_text()
        self.assertIn('到 v2.0.0，词典收了 **4** 条', zh)
        self.assertIn('**3** 条有西里尔蒙古文对应', zh)
        self.assertIn('## Dictionary coverage in v2.0.0', en)
        self.assertIn('| Cyrillic coverage | 75.00% |', en)
        self.assertIn('| Entries with IPA transcriptions | 2 (50.00%) |', en)
        self.assertIn('| Lite APK size | 0.0 MB |', en)
        self.assertIn('after\n', zh)
        self.assertIn('after\n', en)

    def test_published_metadata_must_match_including_sums(self):
        release = dict(tag_name='v1', draft=False, prerelease=False, body='a\r\nb',
                       assets=[dict(name=p.name, state='uploaded', size=p.stat().st_size,
                                    digest='sha256:' + checks.digest(p)) for p in self.assets.iterdir()])
        checks.check_remote(self.assets, 'v1', release, 'a\nb\n')
        with self.assertRaises(ValueError):
            checks.check_remote(self.assets, 'v1', release, 'other notes')
        next(a for a in release['assets'] if a['name'] == 'SHA256SUMS')['digest'] = None
        with self.assertRaises(ValueError):
            checks.check_remote(self.assets, 'v1', release, 'a\nb')

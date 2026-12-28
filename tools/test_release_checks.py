from contextlib import closing
import json
from pathlib import Path
import sqlite3
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import build_signed_release as build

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
        with closing(sqlite3.connect(self.db)) as db, db:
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
        with closing(sqlite3.connect(other)) as db, db:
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
        counts = checks.coverage(self.db)
        self.assertEqual(counts, dict(total=1, ipa=1, cyrillic=1, audio=1))
        checks.drafts(self.assets, ('toli', '25', '1.7.0'), 1, counts)
        checks.validate_inventory(self.assets)
        text = (self.assets.parent / 'RELEASE.md').read_text()
        for name in checks.UPLOAD:
            self.assertIn('/v1.7.0/' + name, text)

    def doc_repo(self):
        root = self.assets.parent / 'repo'
        (root / 'docs/releases').mkdir(parents=True)
        for name in ('README.md', 'README_EN.md', 'docs/building.md'):
            (root / name).write_bytes((checks.ROOT / name).read_bytes())
        return root

    def test_release_docs_use_one_scan_and_keep_handwritten_notes(self):
        root = self.doc_repo()
        source = root / 'dictionary.db'
        source.write_bytes(self.db.read_bytes())
        with closing(sqlite3.connect(source)) as db, db:
            db.execute('INSERT INTO entries VALUES (?)', (json.dumps(dict(audio_file='b.mp3')),))
        pack = root / 'voice.zip'
        pack.write_bytes(b'x' * 1000000)
        version = '99.8.7'
        with patch.object(build, 'ASSETS', root), patch.object(build, 'ROOT', root), \
                patch.object(build, 'verify_assets', return_value=7), \
                patch.object(checks, 'coverage', wraps=checks.coverage) as scan:
            docs = build.prepare_assets(self.assets, pack, ('toli', '90', version))
            scan.assert_called_once_with(self.db)
        checks.validate_inventory(self.assets)
        zh, en = docs[root / 'README.md'], docs[root / 'README_EN.md']
        for text in (zh, en):
            self.assertIn('/releases/tag/v99.8.7', text)
            self.assertIn('docs/releases/v99.8.7.md', text)
            self.assertIn('26,679', text)
        self.assertIn('| 西里尔蒙古文 | 1 | 1 |', zh)
        self.assertIn('7 bundled recordings covering 2 entries', en)
        self.assertIn('## Dictionary coverage in v99.8.7', en)
        self.assertIn('| Cyrillic coverage | 50.00% |', en)
        self.assertIn('| Entries with IPA transcriptions | 1 (50.00%) |', en)
        self.assertIn('| Lite APK size | 0.0 MB |', en)
        guide = docs[root / 'docs/building.md']
        self.assertIn('/archive/refs/tags/v99.8.7.zip', guide)
        self.assertIn('/v99.8.7/dictionary.db', guide)
        self.assertIn('/v99.8.7/' + checks.VOICE, guide)
        self.assertIn(checks.digest(self.db), guide)
        self.assertIn('1.0 MB', guide)
        notes = root / 'docs/releases/v99.8.7.md'
        self.assertEqual(docs[notes], (self.assets.parent / 'RELEASE.md').read_text())
        for path, text in docs.items():
            path.write_text(text)
        notes.write_text('handwritten')
        again = checks.release_docs(root, self.assets, version, 7, checks.coverage(self.db))
        self.assertNotIn(notes, again)
        self.assertEqual(again, {p: text for p, text in docs.items() if p != notes})

    def test_local_tag_only_blocks_a_different_database(self):
        root = self.assets.parent
        manifest = root / 'data/manifest.json'
        manifest.parent.mkdir()
        manifest.write_text(json.dumps(dict(database_sha256='a' * 64)))
        def git(*args):
            subprocess.run(['git', '-c', 'user.name=Test', '-c', 'user.email=test@example.org',
                            '-c', 'commit.gpgsign=false', '-c', 'tag.gpgsign=false', *args],
                           cwd=root, check=True)
        git('init', '-q')
        git('add', 'data/manifest.json')
        git('commit', '-qm', 'Fixture')
        git('tag', 'v1.0.0')
        checks.check_release_pin(root, '1.0.0')
        manifest.write_text(json.dumps(dict(database_sha256='b' * 64)))
        checks.check_release_pin(root, '1.1.0')
        with self.assertRaisesRegex(ValueError, 'Bump versionName'):
            checks.check_release_pin(root, '1.0.0')

    def test_malformed_markers_do_not_change_any_document(self):
        root = self.doc_repo()
        guide = root / 'docs/building.md'
        guide.write_text(guide.read_text() + '<!-- END GENERATED BUILD INPUTS -->')
        before = {p: p.read_bytes() for p in root.rglob('*.md')}
        counts = checks.coverage(self.db)
        checks.drafts(self.assets, ('toli', '90', '99.8.7'), 7, counts)
        with self.assertRaisesRegex(ValueError, 'BUILD INPUTS'):
            checks.release_docs(root, self.assets, '99.8.7', 7, counts)
        self.assertEqual(before, {p: p.read_bytes() for p in root.rglob('*.md')})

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

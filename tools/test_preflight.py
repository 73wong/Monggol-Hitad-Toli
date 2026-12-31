from pathlib import Path
import os
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import preflight_repo as repo


class PreflightTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)

    def test_ignored_paths_that_can_be_force_added(self):
        for path in ('local.properties', '.env.test', 'keys/lineage.bin', 'x.secret.json',
                     'letters/a.md', 'AGENTS.md', 'docs/draft.eml', 'raw.db', 'old.html',
                     'tools/build_voice_v2.py', 'app/src/androidTest/assets/unknown.zip',
                     'audio.mp3', 'release/test.apk', 'STATUS.md', 'docs/roadmap.md',
                     'HANDOFF_6_3.md', 'INTERNAL_UI_ROADMAP.md', 'ANTIGRAVITY_HANDOFF.md',
                     'automation/status.py', '.githooks/post-commit'):
            self.assertTrue(repo.is_blocked(path), path)
        self.assertFalse(repo.check_tracked_paths(repo.FIXTURES))

    def test_archive_after_build_and_private_material(self):
        for name in ('app/build/a.apk', 'app/src/main/assets/dictionary.db',
                     'release/local-audit/toli-full.apk', 'local.properties', 'README_EN.md'):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.touch()
        paths, mode = repo.source_paths(self.root)
        self.assertEqual(mode, 'source archive')
        self.assertEqual(paths, {'README_EN.md'})
        key = '-----BEGIN ' + 'OPENSSH PRIVATE KEY-----'
        (self.root / 'README_EN.md').write_text(key + '\n[guide](missing.md)')
        errors = repo.check_sources(self.root, paths)
        self.assertEqual(len(errors), 2)
        self.assertNotIn(key, str(errors))

    @unittest.skipUnless(shutil.which('git'), 'Git unavailable')
    def test_staged_is_independent_of_worktree(self):
        # Never inherit the parent repository's index when running inside a Git hook.
        clean_env = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
        env = patch.dict(os.environ, clean_env, clear=True)
        env.start()
        self.addCleanup(env.stop)

        def git(*args):
            subprocess.run(['git', *args], cwd=self.root, check=True, capture_output=True)
        git('init', '-q')
        path = self.root / 'README.md'
        path.write_text('[guide](guide.md)')
        secret = self.root / 'STATUS.md'
        secret.touch()
        note = self.root / '空 格.md'
        note.write_text('-----BEGIN ' + 'PRIVATE KEY-----', encoding='utf-8')
        git('add', '-f', 'README.md', 'STATUS.md', note.name)
        note.write_text('Clean in worktree only')
        secret.unlink()
        path.write_text('Fixed but unstaged')
        self.assertEqual(repo.check_sources(self.root, repo.source_paths(self.root)[0]), [])
        paths, _ = repo.source_paths(self.root, True)
        self.assertCountEqual(repo.check_sources(self.root, paths, True), [
            'Blocked path: STATUS.md', 'Broken link in README.md: guide.md',
            'Private key in 空 格.md'])

    @unittest.skipUnless(shutil.which('git'), 'Git unavailable')
    def test_pre_push_checks_intermediate_commits(self):
        env = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
        with patch.dict(os.environ, env, clear=True):
            def git(*args):
                return subprocess.check_output([
                    'git', '-c', 'user.name=Test', '-c', 'user.email=test@example.invalid',
                    '-c', 'commit.gpgsign=false', '-c', 'core.hooksPath=.no-hooks', *args
                ], cwd=self.root, text=True).strip()

            git('init', '-q')
            git('commit', '-qm', 'start', '--allow-empty')
            old = git('rev-parse', 'HEAD')
            git('update-ref', 'refs/remotes/origin/main', old)
            private = self.root / 'STATUS.md'
            private.touch()
            git('add', '-f', private.name)
            git('commit', '-qm', 'mistake')
            private.rename(self.root / 'notes.md')
            git('add', '-A')
            git('commit', '-qm', 'rename')
            new = git('rev-parse', 'HEAD')
            zero = '0' * len(new)
            for base in (old, zero):
                paths = repo.outgoing_paths(self.root, 'origin', [f'HEAD {new} refs/heads/main {base}'])
                self.assertEqual(repo.check_tracked_paths(paths), ['Blocked path: STATUS.md'])
            self.assertFalse(repo.outgoing_paths(self.root, 'origin', [f'(delete) {zero} refs/heads/main {old}']))

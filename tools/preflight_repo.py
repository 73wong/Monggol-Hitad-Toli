#!/usr/bin/env python3
"""Check working files, the exact Git index (--staged), or an extracted source tree."""
import argparse
import os
from urllib.parse import unquote
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

FIXTURES = {'app/src/androidTest/assets/' + name for name in (
    'expansion-batch-01.zip', 'sample-audio.zip', 'kereg.mp3'
)}
BLOCKED_PATH_PATTERNS = [
    re.compile(r"(?:^|/)(?:letters|correspondence|backup|backups|\.codex|\.gemini|\.claude|\.cursor|build|\.gradle|\.idea|__pycache__|\.venv|venv|secrets)/", re.I),
    re.compile(r"(?:^|/)(?:local\.properties|lineage\.bin|ssh-config|\.DS_Store|.*\.secret\.json|model-config.*\.json|INTERNAL_.*\.md|.*_HANDOFF\.md)$", re.I),
    re.compile(r"\.(?:db|db\.tmp|bak|zip|mp3|ogg|wav|m4a|eml|html?|pyc|ocr\.json)$", re.I),
    re.compile(r"^(?:data/voice-v2-protected\.csv|tools/(?:build_voice_pack|build_voice_v2|voice_pilot)\.py|tools/requirements-voice\.txt|docs/chahar-cyrillic-grammar-guide\.md)$"),
    re.compile(r"^app/src/main/assets/dictionary-db-version\.txt$"),
    re.compile(r"^(?:review/|tools/(?:build_dictionary_db|overlay_batch|sync_to_dict_repo)\.py$)"),
    re.compile(r"^app/src/main/assets/(?:.*-corrections|cyrillic-additions|supplemental-entries|"
               r"reference-resolutions|optional-n-(?:forms|aliases)|favorite-migrations)\.json$"),
    re.compile(r"(?:^|/)(?:ANTIGRAVITY_HANDOFF|HANDOFF.*|CLAUDE|AGENTS)\.md$", re.I),
    re.compile(r"^docs/mongoltoli-request\.md$"),
    re.compile(r"^(?:collection|verification|automation|promo|release|scans|raw-scans|ocr|correspondence|secrets)/"),
    re.compile(r"^data/review/"),
    re.compile(r"^data/(?:reference-audit\.json|missing-audio\.csv)$"),
    re.compile(r"\.(?:jks|keystore|p12|pfx|key|pem|apk|aab|apks|sqlite|sqlite3|mp4|mov)$", re.I),
    re.compile(r"(?:^|/)(?:key\.properties|signing\.properties|\.env(?:\..*)?|hosts\.json)$"),
    re.compile(r"(?:^|/)(?:workstation-|decisions-|optional-n-review).*\.(?:json|html)$"),
    re.compile(r"^app/src/main/assets/(?:dictionary\.json|dictionary\.db|audio/)"),
]

DEPRECATED_STUDY_RE = re.compile(
    r"\b(?:StudyActivity|StudyStore|StudyRecordsView|AppNavigation|WordFamilies|WordAudioView|studyOnly)\b"
)


def is_blocked(path):
    return path not in FIXTURES and any(p.search(path) for p in BLOCKED_PATH_PATTERNS)


def check_tracked_paths(paths):
    return [f'Blocked path: {p}' for p in paths if is_blocked(p)]


def source_paths(root, staged=False):
    if (root / '.git').exists():
        def git_files(*flags):
            data = subprocess.check_output(['git', 'ls-files', '-z', *flags], cwd=root)
            return {os.fsdecode(p) for p in data.split(b'\0') if p}

        tracked = git_files('--cached')
        if staged:
            return tracked, 'Git index'
        paths = tracked | git_files('--others', '--exclude-standard')
        return {p for p in paths if (root / p).is_file()}, 'Git working tree'
    if staged:
        raise ValueError('--staged requires Git metadata')
    # Source ZIPs can be checked before and after local setup, even inside another repo.
    generated = {'app/src/main/assets/dictionary.db', 'app/src/main/assets/dictionary-db-version.txt',
                 'local.properties'}
    paths = set()
    for directory, dirs, files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in {
            'build', '.idea', '.gradle', '__pycache__', '.venv', 'venv', '.pytest_cache'}]
        base = Path(directory).relative_to(root)
        if base == Path('release'):
            dirs[:] = [d for d in dirs if d not in ('local-audit', 'prepared')]
        paths.update((base / name).as_posix() for name in files if name != '.DS_Store')
    return paths - generated, 'source archive'


def check_sources(root, paths, staged=False):
    blocked = {p for p in paths if is_blocked(p)}
    errors = check_tracked_paths(sorted(blocked))
    targets = set(paths) | {d.as_posix() for p in paths for d in Path(p).parents}
    for rel in sorted(paths - blocked):
        path = root / rel
        if path.suffix.lower() not in ('.md', '.java', '.xml', '.sh', '.py', '.properties', '.gradle', '.json', '.txt', '.yml', '.yaml'):
            continue
        if staged:
            text = subprocess.check_output(['git', 'show', ':' + rel], cwd=root).decode('utf-8')
        else:
            text = path.read_text(encoding='utf-8')
        if re.search(r'-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----', text):
            errors.append(f'Private key in {rel}')
        if rel != 'tools/preflight_repo.py' and DEPRECATED_STUDY_RE.search(text):
            errors.append(f'Deprecated Study symbol in {rel}')
        if path.suffix.lower() != '.md':
            continue
        for match in re.finditer(r'!?\[[^\]]*\]\(([^)]+)\)|<img\b[^>]*?src=["\x27]([^"\x27]+)', text):
            link = (match[1] or match[2]).strip().split('#', 1)[0]
            if not link or re.match(r'(?:https?://|mailto:)', link, re.I):
                continue
            target = os.path.normpath(Path(rel).parent / unquote(link)).replace('\\', '/')
            if target not in targets:
                errors.append(f'Broken link in {rel}: {link}')
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--staged', action='store_true')
    args = parser.parse_args()
    try:
        paths, mode = source_paths(ROOT, args.staged)
        errors = check_sources(ROOT, paths, args.staged)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        errors = [str(exc)]
    if errors:
        for error in errors:
            print(f'[PREFLIGHT FAIL] {error}', file=sys.stderr)
        return 1
    print(f'[PREFLIGHT OK] {mode}, {len(paths)} files')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())

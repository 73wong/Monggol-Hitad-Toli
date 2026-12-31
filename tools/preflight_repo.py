#!/usr/bin/env python3
"""Check working files, the exact Git index (--staged), or an extracted source tree."""
import argparse
import io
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
    re.compile(r"(?:^|/)(?:HANDOFF.*|CLAUDE|AGENTS|STATUS|ROADMAP)\.md$", re.I),
    re.compile(r"^\.githooks/post-(?:commit|merge|checkout)$", re.I),
    re.compile(r"(?:^|/)automation/", re.I),
    re.compile(r"^docs/mongoltoli-request\.md$"),
    re.compile(r"^(?:collection|verification|promo|release|scans|raw-scans|ocr|correspondence|secrets)/"),
    re.compile(r"^data/review/"),
    re.compile(r"^data/(?:reference-audit\.json|missing-audio\.csv)$"),
    re.compile(r"\.(?:jks|keystore|p12|pfx|key|pem|apk|aab|apks|sqlite|sqlite3|mp4|mov)$", re.I),
    re.compile(r"(?:^|/)(?:key\.properties|signing\.properties|\.env(?:\..*)?|hosts\.json)$"),
    re.compile(r"(?:^|/)(?:workstation-|decisions-|optional-n-review).*\.(?:json|html)$"),
    re.compile(r"^app/src/main/assets/(?:dictionary\.json|dictionary\.db|audio/)"),
]

DEPRECATED_SYMBOLS = ('StudyActivity', 'StudyStore', 'StudyRecordsView', 'AppNavigation',
                      'WordFamilies', 'WordAudioView', 'studyOnly')
DEPRECATED_STUDY_RE = re.compile(r"\b(?:" + "|".join(DEPRECATED_SYMBOLS) + r")\b")


def is_blocked(path):
    return path not in FIXTURES and any(p.search(path) for p in BLOCKED_PATH_PATTERNS)


def check_tracked_paths(paths):
    return [f'Blocked path: {p}' for p in paths if is_blocked(p)]


def outgoing_paths(root, remote, updates):
    """Check intermediate commits too, even if a later commit removed the file."""
    names = set()
    for line in updates:
        _, new, _, old = line.split()
        if not new.strip('0'):  # deleting a ref
            continue
        exclude = ['^' + old] if old.strip('0') else ['--not', '--remotes=' + remote]
        data = subprocess.check_output(
            ['git', 'log', '--format=', '--name-only', '-z', '--no-renames', '-m',
             '--diff-filter=AMT', new, *exclude, '--'], cwd=root)
        names.update(os.fsdecode(name) for name in data.split(b'\0') if name)
    return names


def source_paths(root, staged=False):
    if (root / '.git').exists():
        def git_files(*flags):
            data = subprocess.check_output(['git', 'ls-files', '-z', *flags], cwd=root)
            return {os.fsdecode(p) for p in data.split(b'\0') if p}

        if staged:
            # Capture names and object IDs in one index snapshot, including partially staged files.
            index = {}
            data = subprocess.check_output(['git', 'ls-files', '--stage', '-z'], cwd=root)
            for row in data.split(b'\0'):
                if row:
                    meta, name = row.split(b'\t', 1)
                    _, oid, stage = meta.split()
                    if stage != b'0':
                        raise ValueError('Unmerged index entry: ' + os.fsdecode(name))
                    index[os.fsdecode(name)] = oid
            return index, 'Git index'
        tracked = git_files('--cached')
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


def staged_texts(root, index, names):
    # Request by object ID so even filenames containing newlines are unambiguous.
    if not names:
        return
    request = b''.join(index[name] + b'\n' for name in names)
    data = io.BytesIO(subprocess.check_output(['git', 'cat-file', '--batch'], cwd=root, input=request))
    for name in names:
        header = data.readline().split()
        if len(header) != 3 or header[:2] != [index[name], b'blob']:
            raise ValueError('Cannot read staged blob: ' + name)
        content = data.read(int(header[2]))
        if data.read(1) != b'\n':
            raise ValueError('Truncated staged blob: ' + name)
        yield content.decode('utf-8')


def check_sources(root, paths, staged=False):
    blocked = {p for p in paths if is_blocked(p)}
    errors = [f'Blocked path: {p}' for p in sorted(blocked)]
    targets = set(paths) | {d.as_posix() for p in paths for d in Path(p).parents}
    suffixes = ('.md', '.java', '.xml', '.sh', '.py', '.properties', '.gradle', '.json', '.txt', '.yml', '.yaml')
    names = sorted(p for p in paths if p not in blocked and
                   (p.lower().endswith(suffixes) or p.startswith('.githooks/')))
    texts = staged_texts(root, paths, names) if staged else (
        (root / p).read_text(encoding='utf-8') for p in names)
    for rel, text in zip(names, texts):
        path = root / rel
        if re.search(r'-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----', text):
            errors.append(f'Private key in {rel}')
        if (rel != 'tools/preflight_repo.py' and any(word in text for word in DEPRECATED_SYMBOLS)
                and DEPRECATED_STUDY_RE.search(text)):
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
    mode_args = parser.add_mutually_exclusive_group()
    mode_args.add_argument('--staged', action='store_true')
    mode_args.add_argument('--pre-push', metavar='REMOTE', help='Check outgoing paths using Git hook input')
    args = parser.parse_args()
    try:
        if args.pre_push:
            paths = outgoing_paths(ROOT, args.pre_push, sys.stdin)
            mode = 'outgoing commits'
            errors = check_tracked_paths(sorted(paths))
        else:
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

#!/usr/bin/env python3
"""Build both release APKs and apply the maintainer's Android 13 key rotation."""
import argparse
from datetime import datetime
import sys
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

from build_full_assets import ASSETS, DEFAULT_PACK, verify_pack
from build_lite_assets import RUNTIME_FILES
from check_asset_limits import preflight_summary
import release_checks as checks
import restore_data

ROOT = Path(__file__).resolve().parents[1]
KEYS = Path.home() / '.android/toli-signing'
SDK = Path(os.environ.get('ANDROID_HOME', Path.home() / 'Library/Android/sdk'))
SIGNER = SDK / 'build-tools/36.0.0/apksigner'
OUT = ROOT / 'release/prepared'
OLD = '9e6d94a013d323e9a30df9a282bc38c173de98b3ca38a489f6715c743ef912bf'
NEW = 'd32d03244a4cc2f6f48647c0dd2e06c4719a501e6c3a33b58dafe103959b4a0e'
VOICE = checks.VOICE


def check_audio(apk, pack, *, lite):
    """Check final APK contents, even when Gradle reuses a cached build."""
    with ZipFile(apk) as archive:
        names = archive.namelist()
        audio = [n for n in names if n.startswith('assets/audio/')
                 or n.lower().endswith(('.mp3', '.ogg', '.wav', '.m4a', '.zip'))]
        expected = [] if lite else ['assets/' + n for n in pack.namelist()]
        if sorted(audio) != sorted(expected):
            raise ValueError(f'Wrong audio inventory in {apk.name}')
        for name in expected:
            if archive.read(name) != pack.read(name[len('assets/'):]):
                raise ValueError(f'Audio mismatch in {apk.name}: {name}')


def verify_assets(directory, info, *, fresh=False):
    checks.validate_inventory(directory)
    database = directory / 'dictionary.db'
    manifest = json.loads((ROOT / 'data/manifest.json').read_text())
    restore_data.verify(database, ASSETS, manifest)
    pin = json.loads((ROOT / 'data/voice-v2.json').read_text())
    if pin['files'] != manifest['audio_files']:
        raise ValueError('Voice count and dictionary manifest differ')
    with (directory / VOICE).open('rb') as stream:
        verify_pack(stream, pin, database)
        with ZipFile(stream) as pack:
            for variant in ('full', 'lite'):
                lite = variant == 'lite'
                apk = directory / f'toli-{variant}.apk'
                verify(apk)
                badging = subprocess.check_output([SIGNER.with_name('aapt'), 'dump', 'badging', apk], text=True)
                checks.check_version(badging, info, lite)
                check_audio(apk, pack, lite=lite)
                with ZipFile(apk) as archive:
                    checks.check_database(archive, database, lite)
                    if fresh:
                        names = sorted(n[7:] for n in archive.namelist()
                                       if n.startswith('assets/') and not n.startswith('assets/audio/'))
                        if names != sorted((*RUNTIME_FILES, 'dictionary.db', 'dictionary-db-version.txt')):
                            raise ValueError(f'Unexpected runtime assets in {apk.name}')
                print(f'{apk.name}: {apk.stat().st_size / 1e6:.1f} MB, database and audio verified')
    return pin['files']


def prepare_assets(directory, voice, info):
    shutil.copyfile(voice, directory / VOICE)
    shutil.copyfile(ASSETS / 'dictionary.db', directory / 'dictionary.db')
    (directory / 'SHA256SUMS').write_text(checks.checksums(directory), encoding='ascii')
    recordings = verify_assets(directory, info, fresh=True)
    counts = checks.coverage(directory / 'dictionary.db')
    checks.drafts(directory, info, recordings, counts)
    return checks.release_docs(ROOT, directory, info[2], recordings, counts)


def sign(unsigned, signed):
    password = subprocess.check_output([
        '/usr/bin/security', 'find-generic-password', '-s',
        'org.example.mongoldictionary.release', '-a', 'toli-signing', '-w'
    ]).rstrip(b'\n')
    if not password:
        raise SystemExit('Empty signing password')
    # apksigner reads one line per store. Never put credentials in argv or Gradle.
    subprocess.run([
        SIGNER, 'sign', '--debuggable-apk-permitted', 'false',
        '--v4-signing-enabled', 'false', '--rotation-min-sdk-version', '33',
        '--lineage', KEYS / 'lineage.bin',
        '--ks', KEYS / 'legacy.p12', '--ks-key-alias', 'legacy', '--ks-pass', 'stdin',
        '--next-signer',
        '--ks', KEYS / 'release.p12', '--ks-key-alias', 'toli', '--ks-pass', 'stdin',
        '--out', signed, unsigned
    ], input=(password + b'\n') * 2, check=True)


def verify(apk):
    # Build Tools 36 prints both v3 and v3.1 ranges even with --min-sdk-version 33.
    certs = subprocess.check_output([SIGNER, 'verify', '--print-certs', apk], text=True)
    actual = sorted(line for line in certs.splitlines()
                    if line.startswith('Signer ') and 'certificate SHA-256 digest:' in line)
    expected = [
        f'Signer (minSdkVersion=24, maxSdkVersion=32) certificate SHA-256 digest: {OLD}',
        f'Signer (minSdkVersion=33, maxSdkVersion=2147483647) certificate SHA-256 digest: {NEW}',
    ]
    if actual != expected:
        raise SystemExit(f'Unexpected signing certificates for {apk.name}: {actual}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--offline', action='store_true', help='Use only cached Gradle dependencies')
    parser.add_argument('--verify-dir', type=Path, help='Verify five existing files without signing or writing')
    parser.add_argument('--published', action='store_true', help='Also read the GitHub release via gh api')
    args = parser.parse_args()
    if args.published and (not args.verify_dir or args.offline):
        parser.error('--published requires --verify-dir and network access')
    info = checks.version()
    if args.verify_dir:
        verify_assets(args.verify_dir, info)
        if args.published:
            checks.verify_published(args.verify_dir, 'v' + info[2])
        return
    checks.check_release_pin(ROOT, info[2])
    for cmd in (['tools/preflight_repo.py'], ['tools/restore_data.py', '--check'],
                ['-m', 'unittest', 'discover', '-s', 'tools']):
        subprocess.run([sys.executable, '-B', *cmd], cwd=ROOT, check=True)
    for path in (SIGNER, KEYS / 'legacy.p12', KEYS / 'release.p12', KEYS / 'lineage.bin'):
        if not path.is_file():
            raise SystemExit(f'Missing {path}. See docs/signing.md')
    _, preflight_errors, preflight_lines = preflight_summary(ASSETS, verify_java=True, show_all=False)
    for line in preflight_lines:
        print('Preflight:', line)
    if preflight_errors:
        raise SystemExit('\n'.join(preflight_errors))
    gradle = [ROOT / 'gradlew'] + (['--offline'] if args.offline else [])
    subprocess.run([*gradle, ':app:assembleRelease'], cwd=ROOT, check=True)
    subprocess.run([*gradle, '--project-cache-dir', '.gradle/lite-project',
                    '-Plite', ':app:assembleRelease'], cwd=ROOT, check=True)
    OUT.mkdir(parents=True, exist_ok=True)
    label = f'v{info[2]}-build{info[1]}-{datetime.now():%Y%m%d-%H%M%S}'
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        bundle = Path(temp) / label
        directory = bundle / 'assets'
        directory.mkdir(parents=True)
        for variant, folder in [('full', 'app/build'), ('lite', 'app/build/lite')]:
            signed = directory / f'toli-{variant}.apk'
            sign(ROOT / folder / 'outputs/apk/release/app-release-unsigned.apk', signed)
        voice = Path(os.environ.get('TOLI_VOICE_V2', DEFAULT_PACK)).expanduser()
        docs = prepare_assets(directory, ROOT / voice, info)
        destination = OUT / label
        if destination.exists():
            raise FileExistsError(destination)
        bundle.rename(destination)
    for path, content in docs.items():
        path.write_text(content, encoding='utf-8')
    print(f'Verified release assets in {destination / "assets"}')
    print(f'Review docs/releases/v{info[2]}.md, both READMEs and docs/building.md before publishing.')


if __name__ == '__main__':
    main()

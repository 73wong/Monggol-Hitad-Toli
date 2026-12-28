"""Stage a full offline asset tree from the pinned v2 pack, never from raw MP3s."""
from contextlib import closing
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sqlite3
from zipfile import ZipFile

from build_lite_assets import copy_runtime_assets

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
OUTPUT = ROOT / "app/build/full-assets"
DEFAULT_PACK = ROOT / "app/build/outputs/voice/toli-voice-v2.zip"


def verify_pack(stream, pin, database):
    digest = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(chunk)
    if stream.tell() != pin["bytes"] or digest.hexdigest() != pin["sha256"]:
        raise ValueError("Voice v2 checksum mismatch. Check TOLI_VOICE_V2 and data/voice-v2.json.")
    with ZipFile(stream) as archive:
        names = archive.namelist()
        if len(names) != pin["files"] or any(
            not re.fullmatch(r"audio/[a-f0-9]{64}\.(ogg|mp3)", name) for name in names
        ):
            raise ValueError("Invalid voice v2 inventory")
        ids = {Path(name).stem + ".mp3" for name in names}
        if len(ids) != len(names):
            raise ValueError("Duplicate voice IDs")
    with closing(sqlite3.connect(database.resolve().as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
        for (row,) in db.execute("SELECT payload FROM entries"):
            entry = json.loads(row)
            name = entry.get("audio_file") or entry.get("resolved_audio_file")
            if name and name not in ids:
                raise ValueError("Missing voice v2 recording: " + name)


def stage():
    pack = Path(os.environ.get("TOLI_VOICE_V2", DEFAULT_PACK)).expanduser()
    if not pack.is_file():
        raise FileNotFoundError(
            f"Missing voice pack: {pack}. Set TOLI_VOICE_V2 to the downloaded "
            "toli-voice-v2.zip (see docs/building.md) or build with -Plite.")
    pin = json.loads((ROOT / "data/voice-v2.json").read_text())
    with pack.open("rb") as stream:
        verify_pack(stream, pin, ASSETS / "dictionary.db")
        if OUTPUT.exists():
            shutil.rmtree(OUTPUT)
        copy_runtime_assets(OUTPUT)
        shutil.copyfile(ASSETS / 'dictionary.db', OUTPUT / 'dictionary.db')
        shutil.copyfile(ASSETS / 'dictionary-db-version.txt', OUTPUT / 'dictionary-db-version.txt')
        # Direct assets allow playback without unpacking the entire ZIP on the phone.
        with ZipFile(stream) as archive:
            archive.extractall(OUTPUT)
    print("Staged", pin["files"], "verified v2 recordings")


if __name__ == "__main__":
    stage()

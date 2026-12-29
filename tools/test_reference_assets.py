import json
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"


class ReferenceAssetsTests(unittest.TestCase):
    def test_appendix_links_images_phonetics_and_tags_match_live_db(self):
        appx = json.loads((ASSETS / "appendix.json").read_text(encoding="utf-8"))
        db_path = ASSETS / "dictionary.db"
        self.assertTrue(db_path.is_file(), "dictionary.db must exist")

        conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
        try:
            by_id = {
                eid: json.loads(raw)
                for eid, raw in conn.execute("SELECT id, payload FROM entries")
            }
        finally:
            conn.close()

        # 1. All 34 strokes: valid entry_id, existing PNG plate, complete Cyrillic & IPA
        strokes = appx["strokes"]
        self.assertEqual(len(strokes), 34)
        stroke_ids = set()
        for s in strokes:
            sid = s["id"]
            stroke_ids.add(sid)
            eid = s["entry_id"]
            self.assertIn(eid, by_id, f"Dangling stroke entry_id {eid} on {sid}")
            self.assertTrue((ASSETS / "appendix-strokes" / s["image"]).is_file(), f"Missing PNG {s['image']}")
            self.assertTrue(s.get("mon") and s.get("tr") and s.get("cyr") and s.get("ipa"), f"Incomplete stroke metadata: {sid}")
            self.assertEqual(appx["entry_to_stroke"].get(eid), sid)

        # 2. Every '参见附录' entry in dictionary.db must resolve in entry_to_stroke -> valid stroke_XX
        e2s = appx["entry_to_stroke"]
        for eid, sid in e2s.items():
            self.assertIn(eid, by_id, f"Dangling entry_to_stroke key: {eid}")
            self.assertIn(sid, stroke_ids, f"Invalid stroke target {sid} for {eid}")
        for eid, e in by_id.items():
            if "参见附录" in (e.get("definition") or ""):
                self.assertIn(eid, e2s, f"Unmapped 参见附录 entry in appendix.json: {eid} ({e.get('transliteration')})")

        # 3. Every locative word must resolve to live DB with non-empty Cyrillic & IPA
        for grp in appx["locatives"]:
            for form in grp["forms"]:
                for w in form["words"]:
                    self.assertIn(w["id"], by_id, f"Dangling locative entry_id: {w}")
                    self.assertTrue(w.get("mon") and w.get("tr") and w.get("cyr") and w.get("ipa"), f"Incomplete locative word: {w}")

        # 4. Every listed POS / register / domain tag must actually exist in dictionary.db (zero dead tags)
        all_defs = "\n".join((e.get("definition") or "") for e in by_id.values())
        for sec in ("pos", "register", "domains"):
            for item in appx[sec]:
                self.assertIn(item["tag"], all_defs, f"Dead tag in appendix.{sec}: {item['tag']}")

    def test_input_guide_structure_and_letter_grouping(self):
        guide = json.loads((ASSETS / "input-guide.json").read_text(encoding="utf-8"))
        groups = {g["title_zh"]: g["rows"] for g in guide["groups"]}
        self.assertEqual([r["kuri"] for r in groups["元音字母"]], ["a", "e", "i", "o", "u", "O", "U"])
        self.assertEqual(groups["外来语音字母"][0]["kuri"], "E")
        self.assertEqual([m["sym"] for m in guide["marks"]], ["_", "-", "(n)"])
        # Keep horizontal prose free of sideways Traditional Mongolian codepoints
        for sec in guide["sections"]:
            for item in sec["items"]:
                for key in ("zh", "en"):
                    for ch in item[key]:
                        self.assertFalse(0x1800 <= ord(ch) <= 0x18AF, f"Mongolian codepoint in horizontal prose: {item[key]}")


if __name__ == "__main__":
    unittest.main()

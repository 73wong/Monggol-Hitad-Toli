import json
import unittest
from build_lite_assets import RUNTIME_FILES
from check_asset_limits import inspect_assets
from restore_data import ASSETS, ROOT, digest


class ReferenceAssetsTests(unittest.TestCase):
    def test_runtime_inputs_match_manifest_and_reader_limits(self):
        for name in RUNTIME_FILES:
            self.assertTrue((ASSETS / name).is_file(), name)
            if name.endswith('.json'):
                json.loads((ASSETS / name).read_bytes())
        for report in inspect_assets(baseline_sizes={}):
            self.assertNotEqual(report.status, 'BLOCKED', report.name)
        pin = json.loads((ROOT / 'data/manifest.json').read_bytes())
        voice = json.loads((ROOT / 'data/voice-v2.json').read_bytes())
        self.assertEqual(pin['compatibility_sha256'], digest(ASSETS / 'import-compat.json'))
        self.assertEqual(pin['audio_files'], voice['files'])

    def test_mongolian_baiti_for_sentence_marks(self):
        # Other builds under this name can have upright ASCII punctuation.
        font = ASSETS / "fonts" / "MongolianBaiti.ttf"
        self.assertEqual(
            digest(font),
            "8e9a0f14aa73e66c1134d16d24063c5824df9d6c3e7e212359911a35e037f92e",
            "Mongolian Baiti changed. Verify sentence marks against docs/building.md.",
        )

    def test_appendix_structure_and_images(self):
        appx = json.loads((ASSETS / "appendix.json").read_bytes())
        strokes = appx["strokes"]
        ids = {s["id"] for s in strokes}
        self.assertEqual(len(strokes), 34)
        self.assertEqual(len(ids), 34)
        for s in strokes:
            self.assertTrue((ASSETS / "appendix-strokes" / s["image"]).is_file(), s["id"])
            self.assertTrue(all(s.get(k) for k in ("mon", "tr", "cyr", "ipa")), s["id"])
            for eid in (s["entry_id"], s.get("alias_entry_id")):
                if eid:
                    self.assertEqual(appx["entry_to_stroke"][eid], s["id"])
        self.assertLessEqual(set(appx["entry_to_stroke"].values()), ids | {""})
        words = [w for group in appx["locatives"] for form in group["forms"] for w in form["words"]]
        self.assertEqual(len(words), 117)
        for w in words:
            self.assertTrue(all(w.get(k) for k in ("id", "mon", "tr", "cyr", "ipa")), w)
            self.assertIsInstance(w["focus"], list)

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

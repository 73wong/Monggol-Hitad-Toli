import hashlib
import json
import re
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"


class ReferenceAssetsTests(unittest.TestCase):
    def test_mongolian_baiti_for_sentence_marks(self):
        # Other builds under this name can have upright ASCII punctuation.
        font = ASSETS / "fonts" / "MongolianBaiti.ttf"
        self.assertEqual(
            hashlib.sha256(font.read_bytes()).hexdigest(),
            "8e9a0f14aa73e66c1134d16d24063c5824df9d6c3e7e212359911a35e037f92e",
            "Mongolian Baiti changed. Verify sentence marks against docs/building.md.",
        )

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

        # Same precedence as ReferenceDefinitions.text(), including resolved cross-references.
        definitions = {eid: e.get("resolved_definition", e["definition"]) for eid, e in by_id.items()}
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
            alias_eid = s.get("alias_entry_id")
            if alias_eid:
                self.assertIn(alias_eid, by_id, f"Dangling stroke alias_entry_id {alias_eid} on {sid}")
            for target in filter(None, (eid, alias_eid)):
                self.assertEqual(appx["entry_to_stroke"].get(target), sid)
                senses = re.findall(r"([一-\u9fff]+)[(（]蒙古文字母笔[画划]名称[。，]参见附录[)）]",
                                    definitions[target])
                self.assertEqual(len(senses), 1, (sid, target, senses))
                self.assertIn(senses[0], re.split("[（）、]", s["zh"]), (sid, target))

        # 2. Every '参见附录' entry in dictionary.db must resolve in entry_to_stroke -> valid stroke_XX or "" (strokes tab top)
        e2s = appx["entry_to_stroke"]
        for eid, sid in e2s.items():
            self.assertIn(eid, by_id, f"Dangling entry_to_stroke key: {eid}")
            if sid:
                self.assertIn(sid, stroke_ids, f"Invalid stroke target {sid} for {eid}")
        for eid, definition in definitions.items():
            if "参见附录" in definition:
                self.assertIn(eid, e2s, f"Unmapped 参见附录 entry in appendix.json: {eid}")

        # 3. Every locative word must resolve to live DB with non-empty Cyrillic & IPA
        total = focused = multiple = 0
        for grp in appx["locatives"]:
            for form in grp["forms"]:
                for w in form["words"]:
                    self.assertIn(w["id"], by_id, f"Dangling locative entry_id: {w}")
                    self.assertTrue(w.get("mon") and w.get("tr") and w.get("cyr") and w.get("ipa"), f"Incomplete locative word: {w}")

                    self.assertEqual(w["mon"], by_id[w["id"]]["mongolian"])
                    # An explicit empty list is a reviewed whole-entry link. A changed
                    # or ambiguously numbered definition needs a new review.
                    focus = w["focus"]
                    self.assertIsInstance(focus, list)
                    total += 1
                    focused += bool(focus)
                    multiple += len(focus) > 1
                    text = definitions[w["id"]]
                    positions = []
                    for key in focus:
                        tag, marker, gloss = re.fullmatch(r"(〔[^〕]+〕)([①-⑳]?)(.+)", key).groups()
                        self.assertEqual(text.count(tag), 1, key)
                        start = text.index(tag) + len(tag)
                        block = text[start:].split("〔", 1)[0]
                        if marker:
                            self.assertEqual(block.count(marker), 1, key)
                            start += block.index(marker) + 1
                            block = block.split(marker, 1)[1]
                        else:
                            self.assertEqual(len(focus), 1)
                            self.assertTrue(text.startswith(key + "〔"), key)
                        self.assertEqual(re.split(r"[①-⑳：:。；;◇]", block, 1)[0].strip(), gloss, w["tr"])
                        positions.append(start)
                    self.assertEqual(positions, sorted(set(positions)), w["tr"])
        self.assertEqual((total, focused, multiple), (117, 68, 14))

        # 4. Every listed POS / register / domain tag must actually exist in dictionary.db (zero dead tags)
        all_defs = "\n".join(definitions.values())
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

    def test_all_canjian_mongolian_cross_references_resolve(self):
        """Mirrors CrossReferences.java to verify 100% of inline '参见 <蒙文词>' links resolve cleanly."""
        db_path = ASSETS / "dictionary.db"
        self.assertTrue(db_path.is_file(), "dictionary.db must exist")

        mon_char = r"[\u180b-\u180f\u1820-\u18af\u202f\u200c\u200d]"
        canjian_pat = re.compile(rf"参见\s*({mon_char}+(?: {mon_char}+)*(?:\(\u180a?\u1828\))?)(?:\s*/(\d+))?")
        opt_n_pat = re.compile(r"\(\u180a?\u1828\)$")
        ctrl_pat = re.compile(r"[\u180b-\u180d\u180f\u200c\u200d]")

        def prep(s):
            return ctrl_pat.sub("", s).strip()

        def strip_opt_n(s):
            return opt_n_pat.sub("", s).strip()

        def vowel_skel(s):
            return s.replace("\u1824", "\u1823").replace("\u1826", "\u1825")

        conn = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
        try:
            by_pos = {}
            entries = []
            by_id = {}
            by_skel = {}
            for pos, raw in conn.execute("SELECT pos, payload FROM entries ORDER BY pos"):
                e = json.loads(raw)
                by_pos[pos] = e
                entries.append(e)
                by_id[e["id"]] = e
                by_skel.setdefault(vowel_skel(strip_opt_n(prep(e["mongolian"]))), []).append(e)

            # Bulk-load indexed field=1 search_values once (20x faster than 6,500 per-ref SQL round-trips).
            by_n = {}
            for n_val, pos in conn.execute("SELECT DISTINCT n, pos FROM search_values WHERE field=1 ORDER BY pos"):
                by_n.setdefault(n_val, []).append(by_pos[pos])

            def lookup_single(raw_target):
                p = prep(raw_target)
                has_opt = "(" in p
                bare = strip_opt_n(p) if has_opt else p
                rows = by_n.get(p, [])
                if has_opt and len(rows) > 1:
                    exact = [r for r in rows if prep(r["mongolian"]) == p]
                    if exact:
                        return exact
                if rows:
                    return rows
                if has_opt and bare != p:
                    rows = by_n.get(bare, [])
                    if rows:
                        return rows
                return by_skel.get(vowel_skel(bare), [])

            total = 0
            unresolved = []
            ambiguous = []
            for e in entries:
                d = e.get("resolved_definition") or e.get("definition") or ""
                if "参见" not in d:
                    continue
                for m in canjian_pat.finditer(d):
                    total += 1
                    raw_target = m.group(1).strip()
                    hom = int(m.group(2)) if m.group(2) else 0
                    rows = lookup_single(raw_target)
                    if not rows:
                        parts = raw_target.split(" ")
                        if len(parts) == 2 and parts[0] == parts[1]:
                            rows = lookup_single(parts[0])
                    rows = [r for r in rows if r["id"] != e["id"]]
                    if hom > 0 and len(rows) > 1:
                        hom_rows = [r for r in rows if r["transliteration"].strip().endswith(f"/{hom}")]
                        if hom_rows:
                            rows = hom_rows
                    if not rows:
                        unresolved.append((e["id"], e["transliteration"], m.group(0)))
                    elif len(rows) > 1:
                        ambiguous.append((e["id"], e["transliteration"], m.group(0), [r["transliteration"] for r in rows]))

            self.assertGreaterEqual(total, 280)
            self.assertEqual(unresolved, [], f"Unresolved inline 参见 cross-references: {unresolved}")
            self.assertEqual(ambiguous, [], f"Ambiguous (non-1:1) inline 参见 cross-references: {ambiguous}")

            # Also verify all （同 <蒙文词>） blocks resolve strictly 1-to-1 with zero ambiguity.
            mon_phrase = rf"{mon_char}+(?: {mon_char}+)*(?:\(\u180a?\u1828\))?"
            tong_item_nc = rf"(?:{mon_phrase}(?:\s*/\d+)?(?:\s*[\u2460-\u2473])?)"
            tong_block_pat = re.compile(
                rf"（同\s*({tong_item_nc}(?:\s*[、，,]\s*{tong_item_nc})*)）"
                rf"|\(同\s*({tong_item_nc}(?:\s*[、，,]\s*{tong_item_nc})*)\)"
            )
            tong_item_pat = re.compile(rf"({mon_phrase})(?:\s*/(\d+))?(?:\s*([\u2460-\u2473]))?")
            hom_suffix_pat = re.compile(r"/\d+$")

            tong_total = 0
            tong_resolved = 0
            tong_ambiguous = []
            for e in entries:
                d = e.get("resolved_definition") or e.get("definition") or ""
                if "（同" not in d and "(同" not in d:
                    continue
                ref_id = (e.get("resolved_reference_id") or "").strip()
                ref_hint = by_id.get(ref_id) if ref_id and ref_id != e["id"] else None
                blocks = list(tong_block_pat.finditer(d))
                for bm in blocks:
                    inner = (bm.group(1) or bm.group(2) or "").strip()
                    items = list(tong_item_pat.finditer(inner))
                    single_item = len(items) == 1
                    allow_rescue = len(blocks) == 1 and single_item
                    for im in items:
                        tong_total += 1
                        raw_target = im.group(1).strip()
                        hom = int(im.group(2)) if im.group(2) else 0
                        sense_mark = im.group(3) or ""
                        rows = lookup_single(raw_target)
                        if not rows:
                            parts = raw_target.split(" ")
                            if len(parts) == 2 and parts[0] == parts[1]:
                                rows = lookup_single(parts[0])
                        rows = [r for r in rows if r["id"] != e["id"]]
                        if hom > 0 and len(rows) > 1:
                            hom_rows = [r for r in rows if r["transliteration"].strip().endswith(f"/{hom}")]
                            if hom_rows:
                                rows = hom_rows
                        if len(rows) == 1:
                            tong_resolved += 1
                        elif len(rows) > 1:
                            sense_rows = [r for r in rows if sense_mark and sense_mark in (r.get("resolved_definition") or r.get("definition") or "")]
                            bare_rows = [r for r in rows if not hom_suffix_pat.search(r["transliteration"].strip())]
                            if len(sense_rows) == 1:
                                tong_resolved += 1
                            elif hom == 0 and len(bare_rows) == 1:
                                tong_resolved += 1
                            elif single_item and ref_hint and any(r["id"] == ref_hint["id"] for r in rows):
                                tong_resolved += 1
                            else:
                                tong_ambiguous.append((e["id"], e["transliteration"], bm.group(0), [r["transliteration"] for r in rows]))
                        elif allow_rescue and ref_hint is not None:
                            tong_resolved += 1

            self.assertGreaterEqual(tong_total, 6200)
            self.assertEqual(tong_ambiguous, [], f"Ambiguous (non-1:1) （同 ...） cross-references: {tong_ambiguous}")
            # At most the 6 known unattested multi-word phrases stay unlinked (zero dead links, zero hijacks).
            self.assertGreaterEqual(tong_resolved, tong_total - 6)
        finally:
            conn.close()


if __name__ == "__main__":
    unittest.main()

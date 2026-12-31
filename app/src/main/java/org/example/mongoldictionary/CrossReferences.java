package org.example.mongoldictionary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Parses and resolves inline Traditional Mongolian cross-references
 * ("参见 <蒙文词>[ /N]" and "（同 <蒙文词>[ /N]）") in definitions to strict 1-to-1
 * live dictionary entries, with zero dead links and zero ambiguity.
 */
final class CrossReferences {
    // Mongolian letters + format controls (excluding U+1800..U+180A punctuation like birga/full-stop).
    private static final String MON_CHAR = "[\\u180b-\\u180f\\u1820-\\u18af\\u202f\\u200c\\u200d]";
    private static final String MON_PHRASE = MON_CHAR + "+(?: " + MON_CHAR + "+)*(?:\\(\\u180a?\\u1828\\))?";
    private static final String HEAD = "(" + MON_PHRASE + ")(?:\\s*/(\\d{1,6})(?!\\d))?";
    private static final String QUALIFIER = "(?:\\s*(" + SenseTargets.POS + "))?(?:\\s*(" + SenseTargets.NUMBERS + "))?";
    static final Pattern ORIGINAL = Pattern.compile("[⇒→＝][ \\t　]*" + HEAD + QUALIFIER);
    static final Pattern CANJIAN_PATTERN = Pattern.compile("参见[ \\t　]*" + HEAD);
    static final Pattern SEE_SENSE = Pattern.compile("(?:\\s*(" + SenseTargets.POS + "))?\\s*("
            + SenseTargets.NUMBERS + ")(?=\\s*(?:[)）。；;，,、]|$))");
    private static final String TONG_ITEM_NC = MON_PHRASE + "(?:\\s*/\\d{1,6})?(?:\\s*" + SenseTargets.POS
            + ")?(?:\\s*" + SenseTargets.NUMBERS + ")?";
    private static final Pattern TONG_BLOCK_PATTERN = Pattern.compile(
            "[（(]同[ \\t　]*(" + TONG_ITEM_NC + "(?:\\s*[、，,]\\s*" + TONG_ITEM_NC + ")*)[）)]");
    private static final Pattern TONG_ITEM_PATTERN = Pattern.compile(HEAD + QUALIFIER);

    static int homograph(String value) { return value == null ? 0 : Integer.parseInt(value); }
    static String marks(String value) { return value == null ? "" : value.replaceAll("\\s+", ""); }

    private static final Pattern OPT_N_SUFFIX = Pattern.compile("\\(\\u180a?\\u1828\\)$");
    private static final Pattern HOMOGRAPH_SUFFIX = Pattern.compile("/\\d+$");

    static final class ResolvedRef {
        final int hitStart;
        final int hitEnd;
        final int drawStart;
        final int drawEnd;
        final JSONObject target;
        final int[] focus;

        ResolvedRef(int hitStart, int hitEnd, int drawStart, int drawEnd, JSONObject target, int[] focus) {
            this.hitStart = hitStart;
            this.hitEnd = hitEnd;
            this.drawStart = drawStart;
            this.drawEnd = drawEnd;
            this.target = target;
            this.focus = focus;
        }
    }

    private static final class TongBlock {
        final int blockStart;
        final int innerStart;
        final String inner;
        TongBlock(int blockStart, int innerStart, String inner) {
            this.blockStart = blockStart;
            this.innerStart = innerStart;
            this.inner = inner;
        }
    }

    private static final class TongItem {
        final int drawStart, drawEnd, homograph;
        final String rawTarget, pos, senseMark;
        TongItem(int drawStart, int drawEnd, String rawTarget, int homograph, String pos, String senseMark) {
            this.drawStart = drawStart;
            this.drawEnd = drawEnd;
            this.rawTarget = rawTarget;
            this.homograph = homograph;
            this.pos = pos;
            this.senseMark = senseMark;
        }
    }

    /** Lazily loads resolved_reference_id only when text lookup is ambiguous or empty (~5% of 同 entries). */
    private static final class LazyRefHint {
        private final String refId;
        private final String currentEntryId;
        private final List<JSONObject> entries;
        private boolean loaded;
        private JSONObject cached;

        LazyRefHint(String refId, String currentEntryId, List<JSONObject> entries) {
            this.refId = refId;
            this.currentEntryId = currentEntryId;
            this.entries = entries;
        }

        JSONObject get() {
            if (!loaded) {
                loaded = true;
                if (refId != null && !refId.isEmpty() && !refId.equals(currentEntryId)) {
                    cached = findById(refId, entries);
                }
            }
            return cached;
        }
    }

    private CrossReferences() {}

    static List<ResolvedRef> findAll(String definition, JSONObject currentEntry, List<JSONObject> entries) {
        if (definition == null || entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        boolean hasCanjian = definition.indexOf("参见") >= 0;
        boolean hasTong = definition.indexOf("（同") >= 0 || definition.indexOf("(同") >= 0;
        if (!hasCanjian && !hasTong) {
            return Collections.emptyList();
        }

        String currentEntryId = currentEntry == null ? null : currentEntry.optString("id");
        List<ResolvedRef> refs = null;

        if (hasCanjian) {
            Matcher m = CANJIAN_PATTERN.matcher(definition);
            while (m.find()) {
                String rawTarget = m.group(1).trim();
                if (rawTarget.isEmpty()) continue;
                int homograph = homograph(m.group(2));
                // Never absorb the source's next sense (参见 … ②下一义).
                Matcher q = SEE_SENSE.matcher(definition).region(m.end(), definition.length());
                boolean qualified = q.lookingAt();
                String numbers = qualified ? marks(q.group(2)) : "";
                String pos = qualified && q.group(1) != null ? q.group(1) : "";
                JSONObject target = resolveStrict(rawTarget, homograph, pos, numbers, currentEntryId, null, false, entries);
                if (target == null) continue;
                int end = qualified ? q.end() : m.end();
                int[] focus = qualified && exactHead(target, rawTarget)
                        ? SenseTargets.numbered(ReferenceDefinitions.text(target), pos, numbers) : null;
                if (refs == null) refs = new ArrayList<>(4);
                refs.add(new ResolvedRef(m.start(), end, m.start(1), end, target, focus));
            }
        }

        if (hasTong) {
            // Single-pass block collection (avoids scanning the definition twice with TONG_BLOCK_PATTERN).
            List<TongBlock> blocks = null;
            Matcher bm = TONG_BLOCK_PATTERN.matcher(definition);
            while (bm.find()) {
                int innerStart = bm.start(1);
                String inner = bm.group(1);
                if (inner == null || inner.isEmpty()) continue;
                if (blocks == null) blocks = new ArrayList<>(2);
                blocks.add(new TongBlock(bm.start(), innerStart, inner));
            }
            if (blocks != null) {
                String resolvedRefId = currentEntry == null ? "" : currentEntry.optString("resolved_reference_id").trim();
                LazyRefHint refHint = resolvedRefId.isEmpty() ? null : new LazyRefHint(resolvedRefId, currentEntryId, entries);
                boolean singleBlock = blocks.size() == 1;
                for (int bi = 0; bi < blocks.size(); bi++) {
                    TongBlock block = blocks.get(bi);
                    List<TongItem> items = new ArrayList<>(2);
                    Matcher im = TONG_ITEM_PATTERN.matcher(block.inner);
                    while (im.find()) {
                        String rawTarget = im.group(1).trim();
                        if (rawTarget.isEmpty()) continue;
                        int drawStart = block.innerStart + im.start(1);
                        int drawEnd = block.innerStart + im.end();
                        items.add(new TongItem(drawStart, drawEnd, rawTarget, homograph(im.group(2)),
                                im.group(3) == null ? "" : im.group(3), marks(im.group(4))));
                    }
                    boolean singleItem = items.size() == 1;
                    boolean allowRefRescue = singleBlock && singleItem;
                    for (int i = 0; i < items.size(); i++) {
                        TongItem item = items.get(i);
                        JSONObject target = resolveStrict(
                                item.rawTarget, item.homograph, item.pos, item.senseMark, currentEntryId,
                                singleItem ? refHint : null, allowRefRescue, entries
                        );
                        if (target == null) continue;
                        int hitStart = singleItem ? block.blockStart + 1 : item.drawStart;
                        if (refs == null) refs = new ArrayList<>(4);
                        int after = block.innerStart + block.inner.length() + 1;
                        int next = bi+1 < blocks.size() ? blocks.get(bi+1).blockStart : definition.length();
                        String excerpt = singleItem ? definition.substring(after, next).trim() : null;
                        if (excerpt != null && (excerpt.isEmpty() || excerpt.equals("。"))) excerpt = null;
                        int[] focus = exactHead(target, item.rawTarget)
                                ? SenseTargets.synonym(currentEntry, target, item.rawTarget, item.homograph,
                                        item.pos, item.senseMark, excerpt, singleBlock) : null;
                        refs.add(new ResolvedRef(hitStart, item.drawEnd, item.drawStart, item.drawEnd, target, focus));
                    }
                }
            }
        }
        return refs == null ? Collections.emptyList() : refs;
    }

    private static boolean exactHead(JSONObject target, String head) {
        return head.equals(target.optString("mongolian"));
    }

    private static JSONObject resolveStrict(String rawTarget, int homograph, String pos, String senseMark, String currentEntryId,
                                            LazyRefHint refHint, boolean allowRefRescue, List<JSONObject> entries) {
        List<JSONObject> rows = resolveCandidates(rawTarget, homograph, currentEntryId, entries);
        if (rows.size() == 1) return rows.get(0);
        if (rows.size() > 1) {
            if (senseMark != null && !senseMark.isEmpty()) {
                JSONObject only = null;
                int count = 0;
                for (JSONObject r : rows) {
                    if (SenseTargets.numbered(ReferenceDefinitions.text(r), pos, senseMark) != null) {
                        only = r;
                        if (++count > 1) break;
                    }
                }
                if (count == 1) return only;
            }
            if (homograph == 0) {
                // If exactly one candidate is an unnumbered bare headword (e.g. palang vs palang /1, /2), use it.
                JSONObject bare = null;
                int bareCount = 0;
                for (JSONObject r : rows) {
                    if (!HOMOGRAPH_SUFFIX.matcher(r.optString("transliteration").trim()).find()) {
                        bare = r;
                        if (++bareCount > 1) break;
                    }
                }
                if (bareCount == 1) return bare;
            }
            if (refHint != null) {
                JSONObject hint = refHint.get();
                if (hint != null) {
                    String hintId = hint.optString("id");
                    for (JSONObject r : rows) {
                        if (hintId.equals(r.optString("id"))) return r;
                    }
                }
            }
            return null;
        }
        // Zero text matches: only rescue via explicit compiled reference-resolution target_id.
        JSONObject hint = allowRefRescue && refHint != null ? refHint.get() : null;
        return hint != null && (homograph == 0 || hint.optString("transliteration").trim().endsWith("/" + homograph))
                ? hint : null;
    }

    private static JSONObject findById(String id, List<JSONObject> entries) {
        if (entries instanceof IndexedDictionary) {
            return ((IndexedDictionary) entries).byId().get(id);
        }
        for (JSONObject r : entries) {
            if (id.equals(r.optString("id"))) return r;
        }
        return null;
    }

    private static List<JSONObject> resolveCandidates(String rawTarget, int homograph, String currentEntryId, List<JSONObject> entries) {
        List<JSONObject> rows = lookupSingle(rawTarget, entries);
        if (rows.isEmpty()) {
            int sp = rawTarget.indexOf(' ');
            if (sp > 0 && rawTarget.indexOf(' ', sp + 1) < 0) {
                String first = rawTarget.substring(0, sp);
                if (first.equals(rawTarget.substring(sp + 1))) {
                    rows = lookupSingle(first, entries);
                }
            }
        }
        if (rows.isEmpty()) return Collections.emptyList();

        List<JSONObject> filtered = new ArrayList<>(rows.size());
        for (JSONObject r : rows) {
            if (currentEntryId != null && currentEntryId.equals(r.optString("id"))) continue;
            filtered.add(r);
        }
        if (filtered.isEmpty()) return Collections.emptyList();

        if (homograph > 0) {
            String suffix = "/" + homograph;
            List<JSONObject> exactHom = new ArrayList<>(2);
            for (JSONObject r : filtered) {
                if (r.optString("transliteration").trim().endsWith(suffix)) exactHom.add(r);
            }
            return exactHom;
        }
        return filtered;
    }

    private static List<JSONObject> lookupSingle(String rawTarget, List<JSONObject> entries) {
        String prep = SearchRules.prepare(rawTarget, false);
        if (prep.isEmpty()) return Collections.emptyList();
        boolean hasOptN = prep.indexOf('(') >= 0;
        String bare = hasOptN ? stripOptionalN(prep) : prep;

        if (entries instanceof IndexedDictionary) {
            IndexedDictionary idx = (IndexedDictionary) entries;
            List<JSONObject> rows = idx.exactMongolianHeadwords(prep);
            if (hasOptN && rows.size() > 1) {
                List<JSONObject> exact = filterExactMongolian(rows, prep);
                if (!exact.isEmpty()) return exact;
            }
            if (!rows.isEmpty()) return rows;
            if (hasOptN && !bare.equals(prep)) {
                rows = idx.exactMongolianHeadwords(bare);
                if (!rows.isEmpty()) return rows;
            }
            String latin = SearchRules.mongolPhraseToLatin(bare);
            if (!latin.isEmpty()) {
                List<JSONObject> fuzzyRows = idx.fuzzyTranslitHeadwords(latin);
                if (!fuzzyRows.isEmpty()) {
                    String skel = mongolVowelSkeleton(bare);
                    List<JSONObject> matched = new ArrayList<>(fuzzyRows.size());
                    for (JSONObject r : fuzzyRows) {
                        String candBare = stripOptionalN(SearchRules.prepare(r.optString("mongolian"), false));
                        if (skel.equals(mongolVowelSkeleton(candBare))) matched.add(r);
                    }
                    if (!matched.isEmpty()) return matched;
                }
            }
            return Collections.emptyList();
        }

        // Linear fallback for non-indexed in-memory lists.
        List<JSONObject> exact = new ArrayList<>();
        List<JSONObject> base = new ArrayList<>();
        List<JSONObject> vowel = new ArrayList<>();
        String skel = mongolVowelSkeleton(bare);
        for (JSONObject r : entries) {
            String mPrep = SearchRules.prepare(r.optString("mongolian"), false);
            if (mPrep.equals(prep)) exact.add(r);
            String mBare = stripOptionalN(mPrep);
            if (mBare.equals(bare)) base.add(r);
            else if (mongolVowelSkeleton(mBare).equals(skel)) vowel.add(r);
        }
        if (hasOptN && !exact.isEmpty()) return exact;
        if (!base.isEmpty()) return base;
        return vowel;
    }

    private static List<JSONObject> filterExactMongolian(List<JSONObject> rows, String prep) {
        List<JSONObject> exact = new ArrayList<>(rows.size());
        for (JSONObject r : rows) {
            if (prep.equals(SearchRules.prepare(r.optString("mongolian"), false))) exact.add(r);
        }
        return exact;
    }

    private static String stripOptionalN(String s) {
        return OPT_N_SUFFIX.matcher(s).replaceFirst("").trim();
    }

    /** Folds only visually identical Traditional Mongolian rounded vowels (o/u and O/U). */
    private static String mongolVowelSkeleton(String prepared) {
        StringBuilder b = new StringBuilder(prepared.length());
        for (int i = 0; i < prepared.length(); i++) {
            char c = prepared.charAt(i);
            if (c == '\u1824') c = '\u1823';
            else if (c == '\u1826') c = '\u1825';
            b.append(c);
        }
        return b.toString();
    }
}

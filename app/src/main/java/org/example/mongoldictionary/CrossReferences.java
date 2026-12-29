package org.example.mongoldictionary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * Parses and resolves inline Traditional Mongolian cross-references ("参见 <蒙文词>[ /N]")
 * in definitions to live dictionary entries, with zero dead links.
 */
final class CrossReferences {
    // Mongolian letters + format controls (excluding U+1800..U+180A punctuation like birga/full-stop).
    private static final String MON_CHAR = "[\\u180b-\\u180f\\u1820-\\u18af\\u202f\\u200c\\u200d]";
    private static final Pattern CANJIAN_PATTERN = Pattern.compile(
            "参见\\s*(" + MON_CHAR + "+(?: " + MON_CHAR + "+)*(?:\\(\\u180a?\\u1828\\))?)(?:\\s*/(\\d+))?"
    );
    private static final Pattern OPT_N_SUFFIX = Pattern.compile("\\(\\u180a?\\u1828\\)$");

    static final class ResolvedRef {
        final int hitStart;
        final int hitEnd;
        final int drawStart;
        final int drawEnd;
        final String targetMongolian;
        final int homograph;
        final JSONObject target;

        ResolvedRef(int hitStart, int hitEnd, int drawStart, int drawEnd,
                    String targetMongolian, int homograph, JSONObject target) {
            this.hitStart = hitStart;
            this.hitEnd = hitEnd;
            this.drawStart = drawStart;
            this.drawEnd = drawEnd;
            this.targetMongolian = targetMongolian;
            this.homograph = homograph;
            this.target = target;
        }
    }

    private CrossReferences() {}

    static List<ResolvedRef> findAll(String definition, String currentEntryId, List<JSONObject> entries) {
        if (definition == null || definition.indexOf("参见") < 0 || entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        Matcher m = CANJIAN_PATTERN.matcher(definition);
        List<ResolvedRef> refs = null;
        while (m.find()) {
            String rawTarget = m.group(1).trim();
            if (rawTarget.isEmpty()) continue;
            int homograph = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
            List<JSONObject> resolved = resolve(rawTarget, homograph, currentEntryId, entries);
            if (resolved.isEmpty()) continue;
            if (refs == null) refs = new ArrayList<>(4);
            refs.add(new ResolvedRef(
                    m.start(), m.end(),
                    m.start(1), m.end(),
                    rawTarget, homograph, resolved.get(0)
            ));
        }
        return refs == null ? Collections.emptyList() : refs;
    }

    private static List<JSONObject> resolve(String rawTarget, int homograph, String currentEntryId, List<JSONObject> entries) {
        List<JSONObject> rows = lookupSingle(rawTarget, entries);
        if (rows.isEmpty()) {
            int sp = rawTarget.indexOf(' ');
            if (sp > 0 && rawTarget.indexOf(' ', sp + 1) < 0) {
                String first = rawTarget.substring(0, sp);
                String second = rawTarget.substring(sp + 1);
                if (first.equals(second)) {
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

        if (homograph > 0 && filtered.size() > 1) {
            String suffix = "/" + homograph;
            List<JSONObject> exactHom = new ArrayList<>(2);
            for (JSONObject r : filtered) {
                String tr = r.optString("transliteration").trim();
                if (tr.endsWith(suffix)) exactHom.add(r);
            }
            if (!exactHom.isEmpty()) return exactHom;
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

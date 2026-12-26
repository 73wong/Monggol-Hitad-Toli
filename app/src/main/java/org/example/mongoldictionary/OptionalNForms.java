package org.example.mongoldictionary;

import java.util.regex.Pattern;
import org.json.JSONObject;

/** Two complete traditional spellings of a single headword. Never change the source key. */
final class OptionalNForms {
    private static final String MARK = "(᠊ᠨ)";
    private static final Pattern VOWEL_ENDING = Pattern.compile("[ᠠ-ᡂ][᠋-᠍ᠠ-ᡂ]*\u180E?[ᠠ-ᠦ]");
    final String plain;
    final String nasal;

    private OptionalNForms(String head, String nasal) {
        this.plain = stripMark(head);
        this.nasal = nasal;
    }

    static OptionalNForms get(JSONObject row) {
        String nasal = row.optString("with_n");
        return nasal.isEmpty() ? null : new OptionalNForms(row.optString("mongolian"), nasal);
    }

    private static String stripMark(String head) {
        return head.endsWith(MARK) ? head.substring(0, head.length() - MARK.length()) : head;
    }

    // Bundled exceptions are already compiled. Derive only for a new or edited head.
    static void deriveIfAbsent(JSONObject row) throws Exception {
        if (row.has("with_n")) return;
        String head = row.optString("mongolian");
        if (!head.endsWith(MARK) && !(row.optString("transliteration").contains("(n)")
                && row.optString("definition").equals("⇒ " + head + MARK))) return;
        String base = stripMark(head);
        if (VOWEL_ENDING.matcher(base).matches()) row.put("with_n", base.replace("\u180E", "") + "ᠨ");
    }
}

package org.example.mongoldictionary;

import java.util.*;
import java.util.regex.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Resolve against the actual displayed text, including imported dictionaries.
 * UTF-16 offsets are local to this rendering and never part of the catalog. */
final class SenseTargets {
    private SenseTargets() {}

    static final String POS = "〔[^〔〕]{1,12}〕";
    static final String NUMBERS = "[①-⑳](?:\\s*[①-⑳])*";
    // A parenthetical reference may itself contain circled numbers.
    private static final Pattern MARK = Pattern.compile(
            CrossReferences.CANJIAN_PATTERN.pattern() + CrossReferences.SEE_SENSE.pattern() + "|"
            + "[（(]同[^()（）]*(?:\\(᠊?ᠨ\\)[^()（）]*)*[)）]|" + POS + "|[①-⑳]");
    private static final Pattern LEAD = Pattern.compile("^(?:\\s|〈[^〉]+〉|" + POS + ")*");
    private static final Pattern STOP = Pattern.compile("[：:。；;◇①-⑳]|" + POS);
    private static final Pattern TAG = Pattern.compile(POS);

    private static final class Sense {
        final String number, pos, gloss;
        final int start, end;

        Sense(String text, int start, String pos) {
            this.start = start;
            this.number = text.substring(start, start + 1);
            Matcher inline = TAG.matcher(text).region(start + 1, text.length());
            this.pos = inline.lookingAt() ? inline.group() : pos;
            Matcher lead = LEAD.matcher(text).region(start + 1, text.length());
            lead.lookingAt();
            Matcher stop = STOP.matcher(text).region(lead.end(), text.length());
            int limit = stop.find() ? stop.start() : text.length();
            gloss = text.substring(lead.end(), limit).trim();
            // For long definitions only mark the number and leading tags.
            int last = limit - start > 22 ? lead.end() : limit;
            while (last > start + 1 && text.charAt(last - 1) == ' ') last--;
            end = last;
        }
    }

    private static List<Sense> senses(String text) {
        List<Sense> out = new ArrayList<>();
        Matcher m = MARK.matcher(text);
        String pos = "";
        while (m.find()) {
            String token = m.group();
            if (token.startsWith("〔")) pos = token;
            else if (token.length() == 1) out.add(new Sense(text, m.start(), pos));
        }
        return out;
    }

    private static int[] ranges(List<Sense> selected) {
        if (selected.isEmpty()) return null;
        selected.sort(Comparator.comparingInt(s -> s.start));
        int[] result = new int[selected.size()*2];
        int i = 0;
        for (Sense s : selected) {
            result[i++] = s.start;
            result[i++] = s.end;
        }
        return result;
    }

    // Per-form reviewed keys, e.g. 〔时位〕②西部. Empty selects the full entry.
    // Verify against the current definition, including user imports. If any
    // part has changed, never jump to a different or partial set of senses.
    static int[] locative(JSONArray focus, String text) {
        if (focus == null || focus.length() == 0) return null;
        String first = focus.optString(0);
        Matcher tag = TAG.matcher(first);
        if (!tag.lookingAt() || tag.end() == first.length()) return null;
        if (first.charAt(tag.end()) < '①' || first.charAt(tag.end()) > '⑳') {
            // An unnumbered opening POS block followed by another part of speech.
            Matcher next = TAG.matcher(text);
            if (focus.length() != 1 || !text.startsWith(first) || !next.find(tag.end())
                    || next.start() != first.length() || text.indexOf(tag.group(), tag.end()) >= 0)
                return null;
            return new int[]{0, first.length()};
        }
        List<Sense> all = senses(text), hits = new ArrayList<>();
        for (int i = 0; i < focus.length(); i++) {
            String key = focus.optString(i);
            Sense match = null;
            for (Sense s : all) {
                if (!key.startsWith(s.pos + s.number)) continue;
                if (match != null || s.gloss.isEmpty() || !key.equals(s.pos + s.number + s.gloss)) return null;
                match = s;
            }
            if (match == null || hits.contains(match)) return null;
            hits.add(match);
        }
        return ranges(hits);
    }

    static int[] numbered(String text, String pos, String numbers) {
        return select(senses(text), pos, numbers, null);
    }

    private static int[] select(List<Sense> all, String pos, String numbers, String excerpt) {
        List<Sense> hits = new ArrayList<>();
        String[] parts = null;
        if (excerpt != null && numbers.length() > 1 && excerpt.indexOf(numbers.charAt(0)) < 0) {
            parts = excerpt.split("[；;]", -1);
            if (parts.length != numbers.length()) return null;
        }
        for (int i = 0; i < numbers.length(); i++) {
            String n = numbers.substring(i, i+1);
            Sense match = null;
            for (Sense s : all) {
                if (!n.equals(s.number) || (!pos.isEmpty() && !pos.equals(s.pos))) continue;
                if (match != null) return null;
                match = s;
            }
            if (match == null || hits.contains(match)) return null;
            if (excerpt != null) {
                String part = excerpt;
                if (parts != null) part = parts[i];
                else if (numbers.length() > 1) {
                    int at = excerpt.indexOf(n);
                    if (at < 0) return null;
                    part = excerpt.substring(at + 1);
                }
                if (match.gloss.isEmpty() || !match.gloss.equals(gloss(part))) return null;
            }
            hits.add(match);
        }
        return ranges(hits);
    }

    private static String gloss(String value) {
        String body = LEAD.matcher(value).replaceFirst("");
        Matcher end = STOP.matcher(body);
        return (end.find() ? body.substring(0, end.start()) : body).trim();
    }

    // Compiled 同 expansions can omit numbers. Bind each original redirect to
    // one visible head, never to another link's ordinal or an indirect target.
    static int[] synonym(JSONObject source, JSONObject target, String head, int homograph,
                         String pos, String numbers, String excerpt, boolean singleBlock) {
        String text = ReferenceDefinitions.text(target);
        if (source != null && excerpt != null) {
            boolean confirmed = target.optString("id").equals(source.optString("resolved_reference_id"));
            Matcher old = CrossReferences.ORIGINAL.matcher(source.optString("definition"));
            boolean hasRedirect = false, matched = false;
            while (old.find()) {
                hasRedirect = true;
                String prior = old.group(1);
                if (!head.equals(prior) && !(confirmed && head.equals(prior + "(᠊ᠨ)"))) continue;
                if (matched) return null;
                matched = true;
                int priorHom = CrossReferences.homograph(old.group(2));
                if (priorHom != homograph && !(confirmed && homograph == 0
                        && target.optString("transliteration").trim().endsWith("/" + priorHom))) return null;
                String priorPos = old.group(3), priorNumbers = CrossReferences.marks(old.group(4));
                if (priorPos != null) {
                    if (!pos.isEmpty() && !pos.equals(priorPos)) return null;
                    pos = priorPos;
                }
                if (!priorNumbers.isEmpty()) {
                    if (!numbers.isEmpty() && !numbers.equals(priorNumbers)) return null;
                    numbers = priorNumbers;
                }
            }
            if (hasRedirect && !matched) return null;
        }
        if (!numbers.isEmpty()) return select(senses(text), pos, numbers, excerpt);
        if (!singleBlock || excerpt == null || excerpt.isEmpty()) return null;
        // Do not guess from the first part of a compound gloss.
        String body = LEAD.matcher(excerpt).replaceFirst("");
        Matcher boundary = STOP.matcher(body);
        if (boundary.find() && "；;".contains(boundary.group())) return null;
        String value = gloss(body);
        if (value.isEmpty() || value.startsWith("（同") || value.startsWith("(同")) return null;
        Sense found = null;
        for (Sense s : senses(text)) {
            if (value.equals(s.gloss) && (pos.isEmpty() || pos.equals(s.pos))) {
                if (found != null) return null;
                found = s;
            }
        }
        return found == null ? null : new int[]{found.start, found.end};
    }
}

package org.example.mongoldictionary;

import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** A portable word list. No CSV value is ever written into a dictionary entry. */
final class FavoritesCsv {
    private static final List<String> HEADER = Arrays.asList(
            "id", "mongolian", "transliteration", "cyrillic", "ipa", "definition");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,100}");
    private static final int MAX_ROWS = 100_000, MAX_CHARS = 32 * 1024 * 1024, MAX_RECORD = 1_500_000;

    // Keep formulas inert when the word list is opened in a spreadsheet.
    private static String safe(String value) {
        int i = 0;
        while (i < value.length() && value.charAt(i) <= ' ') i++;
        return i < value.length() && "=+-@'".indexOf(value.charAt(i)) >= 0 ? "'" + value : value;
    }

    private static String original(String value) {
        return value.startsWith("'") && safe(value.substring(1)).equals(value) ? value.substring(1) : value;
    }

    static void write(OutputStream out, Map<String,JSONObject> catalog, Set<String> favorites) throws IOException {
        if (favorites.size() > MAX_ROWS) throw new IOException("Too many favorites");
        Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        StringBuilder line = new StringBuilder("\ufeff");
        DictionaryStore.appendRow(line, HEADER);
        writer.write(line.toString());
        int remaining = MAX_CHARS - line.length();
        for (String id : new TreeSet<>(favorites)) {
            if (!ID.matcher(id).matches()) throw new IOException("Invalid favorite ID");
            JSONObject row = catalog.get(id);
            if (row == null) row = new JSONObject(); // Retain the ID of a missing custom entry.
            line.setLength(0);
            DictionaryStore.appendRow(line, Arrays.asList(safe(id), safe(row.optString("mongolian")),
                    safe(row.optString("transliteration")), safe(row.optString("pronunciation_extra")),
                    safe(ReferenceDefinitions.ipa(row)), safe(ReferenceDefinitions.text(row))));
            if (line.length() > MAX_RECORD || (remaining -= line.length()) < 0) throw new IOException("Favorites file too large");
            writer.write(line.toString());
        }
        writer.flush();
    }

    static final class Plan {
        final Set<String> additions = new HashSet<>();
        int duplicates, unmatched;

        void match(String id, Set<String> saved) {
            if (id == null || id.isEmpty()) unmatched++;
            else if (saved.contains(id) || !additions.add(id)) duplicates++;
        }
    }

    static Plan preview(InputStream in, IndexedDictionary dictionary, ImportCompatibility compatibility,
                        Set<String> saved) throws IOException {
        Plan plan = new Plan();
        Map<String,JSONObject> catalog = dictionary.byId();
        DictionaryStore.readCsv(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder())),
                HEADER.size(), MAX_CHARS, MAX_RECORD, new DictionaryStore.CsvRow() {
            int rows;
            @Override public void accept(List<String> cells) throws IOException {
                if (cells.size() == 1 && cells.get(0).isEmpty()) return;
                if (rows++ == 0) {
                    if (!cells.equals(HEADER)) throw new IOException("Invalid favorites header");
                    return;
                }
                if (rows > MAX_ROWS + 1 || cells.size() != HEADER.size())
                    throw new IOException("Invalid favorites row");
                String id = original(cells.get(0));
                if (id.isEmpty()) {
                    String head = original(cells.get(1)), latin = original(cells.get(2));
                    if (head.trim().isEmpty() || latin.trim().isEmpty()) plan.unmatched++;
                    else plan.match(dictionary.uniqueFavoriteId(head, latin), saved);
                    return;
                }
                if (!ID.matcher(id).matches()) throw new IOException("Invalid favorite ID");
                if (catalog.containsKey(id)) {
                    plan.match(id, saved);
                    return;
                }
                id = compatibility.currentId(id);
                plan.match(catalog.containsKey(id) ? id : null, saved);
            }
        });
        if (plan.additions.isEmpty() && plan.duplicates == 0 && plan.unmatched == 0)
            throw new IOException("Empty favorites file");
        return plan;
    }
}

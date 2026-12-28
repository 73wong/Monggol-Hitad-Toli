package org.example.mongoldictionary;

import android.content.Context;
import android.util.JsonReader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Upgrade imported snapshots by ID. Only the finished SQLite catalog supplies text. */
final class ImportCompatibility {
    private final JSONObject aliases, favorites, fields, chains;
    private final JSONArray supplements;
    private static ImportCompatibility instance;

    static synchronized ImportCompatibility get(Context context) throws Exception {
        if (instance == null) {
            try (JsonReader reader = new JsonReader(new InputStreamReader(
                    context.getAssets().open("import-compat.json"), StandardCharsets.UTF_8))) {
                instance = new ImportCompatibility((JSONObject) DictionaryStore.readValue(reader));
            }
        }
        return instance;
    }

    private ImportCompatibility(JSONObject data) throws JSONException {
        aliases = data.getJSONObject("aliases");
        favorites = data.getJSONObject("favorites");
        fields = data.getJSONObject("fields");
        chains = data.getJSONObject("chains");
        supplements = data.getJSONArray("supplements");
    }

    private static String hash(String value) throws Exception {
        return DictionaryStore.hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    String currentId(String id) { return aliases.optString(id, id); }

    void migrateFavorites(Set<String> ids) throws Exception {
        for (String id : new ArrayList<>(ids)) {
            String target = id.indexOf('\u0001') >= 0 ? favorites.optString(hash(id)) : aliases.optString(id);
            if (!target.isEmpty()) {
                ids.remove(id);
                ids.add(target);
            }
        }
    }

    private static void copy(JSONObject src, JSONObject dst, String field) throws JSONException {
        dst.put(field, src.opt(field));
    }

    private static boolean matches(JSONObject previous, JSONObject row, String name) throws Exception {
        return previous != null && previous.has(name)
                && previous.getString(name).equals(hash(row.optString(name)));
    }

    private void reconcile(JSONObject row, JSONObject canonical, Set<String> edited) throws Exception {
        String id = row.getString("id");
        JSONObject previous = fields.optJSONObject(id);
        boolean unchanged = row.optString("definition").equals(canonical.optString("definition"));
        if (!unchanged) edited.add(id);
        boolean sameHead = true;
        for (String f : new String[]{"mongolian", "transliteration"}) {
            if (!row.optString(f).equals(canonical.optString(f)) && !matches(previous, row, f))
                sameHead = false;
        }
        if (!sameHead) return;
        copy(canonical, row, "mongolian");
        copy(canonical, row, "transliteration");
        copy(canonical, row, "transliteration_aliases");
        for (String f : new String[]{"pronunciation", "pronunciation_extra"}) {
            if (row.optString(f).trim().isEmpty() || matches(previous, row, f))
                copy(canonical, row, f);
        }
        if (unchanged) {
            copy(canonical, row, "resolved_definition");
            copy(canonical, row, "with_n");
            if (row.optString("pronunciation").trim().isEmpty()) copy(canonical,row,"resolved_pronunciation");
            if (row.optString("audio_file").trim().isEmpty()) copy(canonical,row,"resolved_audio_file");
        }
    }

    private static void clearReference(JSONObject row) {
        row.remove("resolved_definition");
        row.remove("resolved_pronunciation");
        row.remove("resolved_audio_file");
    }

    void reconcile(List<JSONObject> rows, IndexedDictionary catalog) throws Exception {
        Map<String,JSONObject> imported = new HashMap<>();
        Set<String> edited = new HashSet<>();
        Set<String> missingHeads = new HashSet<>();
        List<JSONObject> additions = new ArrayList<>();
        for (JSONObject row : rows) {
            imported.put(row.getString("id"),row);
            clearReference(row);
            row.remove("with_n");
            row.remove("definition_reference");
            row.remove("definition_reference_id");
            row.remove("definition_reference_note");
        }
        for (int i=0; i<supplements.length(); i++) {
            String id = supplements.getString(i);
            if (!imported.containsKey(id)) {
                JSONObject extra = catalog.byId().get(id);
                if (extra == null) throw new IOException("Missing supplemental ID " + id);
                missingHeads.add(head(extra));
                additions.add(extra);
            }
        }
        for (JSONObject row : rows) {
            missingHeads.remove(head(row));
            String id = row.getString("id");
            if (id.startsWith("entry-")) {
                JSONObject canonical = catalog.byId().get(id);
                if (canonical != null) reconcile(row, canonical, edited);
            }
            OptionalNForms.deriveIfAbsent(row);
        }
        for (JSONObject extra : additions) {
            if (missingHeads.remove(head(extra))) {
                JSONObject copy = new JSONObject(extra.toString());
                rows.add(copy);
                imported.put(copy.getString("id"),copy);
            }
        }
        // Never resolve through a user-edited intermediate. Already merged alias nodes
        // are omitted from the graph by the lab and need not exist on the phone.
        for (JSONObject row : rows) {
            JSONArray path = chains.optJSONArray(row.getString("id"));
            if (path == null) continue;
            for (int i=0; i<path.length(); i++) {
                String target = path.getString(i);
                if (!imported.containsKey(target) || edited.contains(target)) {
                    clearReference(row);
                    break;
                }
            }
        }
        rows.removeIf(row -> {
            String keep = aliases.optString(row.optString("id"));
            return !keep.isEmpty() && imported.containsKey(keep);
        });
    }

    private static String head(JSONObject row) {
        return row.optString("mongolian") + "\u0001" + row.optString("transliteration");
    }

    int supplementalCount() { return supplements.length(); }
}

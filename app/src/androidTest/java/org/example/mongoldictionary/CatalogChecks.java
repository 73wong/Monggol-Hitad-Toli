package org.example.mongoldictionary;

import android.content.Context;
import java.util.*;
import java.io.*;
import org.json.JSONObject;

/** Compare an old snapshot with the shipped database, including removed intermediate IDs. */
final class CatalogChecks {
    static List<JSONObject> replay(Context context, IndexedDictionary catalog) throws Exception {
        List<JSONObject> snapshot = new ArrayList<>(catalog.size());
        for (JSONObject original : catalog) {
            JSONObject row = new JSONObject(original.toString());
            row.remove("resolved_definition");
            row.remove("resolved_pronunciation");
            row.remove("resolved_audio_file");
            row.remove("with_n");
            snapshot.add(row);
        }
        ImportCompatibility.get(context).reconcile(snapshot, catalog);
        return snapshot;
    }

    // Optional fixture kept outside the APK. Run only on a disposable test device.
    static String oldSnapshot(Context app) throws Exception {
        File file = new File(app.getExternalFilesDir(null), "legacy.json");
        List<JSONObject> rows = new ArrayList<>();
        try (android.util.JsonReader in = new android.util.JsonReader(
                new InputStreamReader(new FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
            in.beginArray();
            while (in.hasNext()) rows.add((JSONObject)DictionaryStore.readValue(in));
            in.endArray();
        }
        int count = rows.size();
        IndexedDictionary catalog = IndexedDictionary.open(app);
        ImportCompatibility.get(app).reconcile(rows, catalog);
        ImportChecks.require(rows.size() == catalog.size(), "old snapshot size: " + rows.size());
        int resolved = 0;
        for (int i = 0; i < rows.size(); i++) {
            JSONObject expected = catalog.get(i), actual = rows.get(i);
            for (String key : new String[]{"id","mongolian","transliteration","pronunciation","pronunciation_extra",
                    "with_n","definition","resolved_definition","resolved_audio_file","resolved_pronunciation",
                    "audio_file","transliteration_aliases"}) {
                ImportChecks.require(expected.optString(key).equals(actual.optString(key)),
                        "old snapshot: " + expected.optString("id") + " field " + key);
            }
            if (actual.has("resolved_definition")) resolved++;
        }
        return "Legacy snapshot " + count + " -> " + rows.size() + ", resolved " + resolved;
    }

    static String run(Context app) throws Exception {
        IndexedDictionary catalog = IndexedDictionary.open(app);
        ImportCompatibility migration = ImportCompatibility.get(app);
        String source = "entry-07162d95-b6b4-54bf-aee1-ee07a9fe2c47";
        String middle = "entry-5b675b9f-108b-50ee-89e2-78aaa857bfbd";
        String target = "entry-eb846e52-8bc2-5ca4-99e4-368abaf2df43";
        List<JSONObject> rows = new ArrayList<>();
        for (String id : new String[]{source, middle, target})
            rows.add(new JSONObject(catalog.byId().get(id).toString()));
        migration.reconcile(rows,catalog);
        ImportChecks.require(rows.get(0).has("resolved_definition"),"intact reference chain");
        rows.get(1).put("definition","CUSTOM").put("pronunciation","USER");
        migration.reconcile(rows,catalog);
        ImportChecks.require(!rows.get(0).has("resolved_definition"),"edited chain");
        ImportChecks.require("CUSTOM".equals(ReferenceDefinitions.text(rows.get(1)))
                && "USER".equals(ReferenceDefinitions.ipa(rows.get(1))),"preserve edits");
        Set<String> favorites = new HashSet<>(Arrays.asList("user-1","entry-34f37f2a-a4d8-5577-bdf5-79dd1684271c"));
        migration.migrateFavorites(favorites);
        ImportChecks.require(favorites.size()==2 && favorites.contains("entry-f655db43-3670-55ae-b3f6-3307a1a9dee7")
                && favorites.contains("user-1"),"favorite migration");
        return "Catalog chain, edits and favorites passed";
    }
}

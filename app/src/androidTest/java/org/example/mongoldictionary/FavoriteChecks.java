package org.example.mongoldictionary;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;
import static org.example.mongoldictionary.SearchUiChecks.*;

final class FavoriteChecks {
    private static ByteArrayInputStream csv(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    static void run(Instrumentation i) throws Exception {
        Context context = i.getTargetContext();
        IndexedDictionary dictionary = IndexedDictionary.open(context);
        Map<String,JSONObject> catalog = dictionary.byId();
        ImportCompatibility compat = ImportCompatibility.get(context);
        List<JSONObject> samples = dictionary.subList(0, 3);
        String a = samples.get(0).getString("id"), b = samples.get(1).getString("id");
        String c = samples.get(2).getString("id");
        Set<String> saved = Collections.singleton(a);
        Set<String> incoming = new HashSet<>(Arrays.asList(a,b,c));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        FavoritesCsv.write(output, catalog, incoming);
        String text = output.toString("UTF-8");
        String header = text.substring(0, text.indexOf('\n') + 1);
        check(text.startsWith("\ufeff") && DictionaryStore.parseCsv(text).size() == 4, "CSV shape");
        FavoritesCsv.Plan plan = FavoritesCsv.preview(csv(text), dictionary, compat, saved);
        check(plan.additions.size()==2 && plan.duplicates==1 && plan.unmatched==0, "Merge counts");
        check(FavoritesCsv.preview(csv(text),dictionary,compat,incoming).additions.isEmpty(),"Repeated import");
        JSONObject synthetic = new JSONObject().put("id", b).put("mongolian", "\u1820\u180b\u202f\u1822\u180e\u1820")
                .put("transliteration","x").put("pronunciation_extra","ө").put("resolved_pronunciation","[i]")
                .put("definition","=1,\"quoted\"\nsecond");
        output.reset();
        FavoritesCsv.write(output, Collections.singletonMap(b,synthetic), Collections.singleton(b));
        List<String> fields = DictionaryStore.parseCsv(output.toString("UTF-8")).get(1);
        check(fields.get(1).equals(synthetic.getString("mongolian")) && fields.get(3).equals("ө") &&
                fields.get(4).equals("[i]") && fields.get(5).equals("'" + synthetic.getString("definition")), "Unicode or quoting");
        String before = catalog.get(b).toString();
        check(FavoritesCsv.preview(csv(output.toString("UTF-8")),dictionary,compat,saved).additions.contains(b)
                && before.equals(catalog.get(b).toString()),"Must never modify dictionary text");
        String old = "entry-000acbb3-7799-5e58-a78c-1fe8191e6ecb";
        String alias = compat.currentId(old);
        String rows = old + ",,,,,\r\n" + alias + ",,,,,\r\nunknown-custom-id,,,,,\r\n";
        FavoritesCsv.Plan aliases = FavoritesCsv.preview(csv(header+rows), dictionary, compat, Collections.emptySet());
        check(aliases.additions.equals(Collections.singleton(alias)) && aliases.duplicates==1 && aliases.unmatched==1,
                "Missing ID migration or deduplication");
        JSONObject unique = null;
        for (JSONObject row : dictionary.subList(0,100)) {
            if (dictionary.uniqueFavoriteId(row.optString("mongolian"), row.optString("transliteration")) != null) {
                unique = row;
                break;
            }
        }
        check(unique!=null,"Expected an unambiguous entry");
        StringBuilder exact = new StringBuilder(header);
        for (String suffix : new String[]{"","\u180b"}) DictionaryStore.appendRow(exact,Arrays.asList("",
                unique.optString("mongolian")+suffix,unique.optString("transliteration"),"","",""));
        FavoritesCsv.Plan fallback = FavoritesCsv.preview(csv(exact.toString()),dictionary,compat,Collections.emptySet());
        check(fallback.additions.contains(unique.optString("id")) && fallback.unmatched==1,"Loose script match");
        for (String bad : Arrays.asList("",header,"id,mongolian\nx,y",text+"\"broken",text+"a,b\n",text+"bad id,,,,,\n")) {
            try {
                FavoritesCsv.preview(csv(bad),dictionary,compat,saved);
                throw new AssertionError("Accepted bad CSV");
            } catch (IOException expected) { }
        }
        Uri uri = FavoriteShareProvider.create(context,catalog,incoming);
        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor = resolver.query(uri,null,null,null,null); InputStream in=resolver.openInputStream(uri)) {
            check(cursor.moveToFirst() && cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    .endsWith(".csv") && "text/csv".equals(resolver.getType(uri)), "Share metadata");
            check(text.equals(new String(DictionaryStore.read(in, 1024*1024), StandardCharsets.UTF_8)), "Shared CSV differs");
        }
        try (OutputStream ignored = resolver.openOutputStream(uri)) { throw new AssertionError("Writable share"); }
        catch (FileNotFoundException expected) { }
        uiCheck(i, context, plan, saved, incoming);
    }

    private static void uiCheck(Instrumentation i, Context context, FavoritesCsv.Plan plan,
                                Set<String> saved, Set<String> merged) throws Exception {
        MainActivity a=(MainActivity)i.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        NavigationChecks.await(i,()->a.loaded);
        Set<String> original = new HashSet<>(a.favorites);
        List<String> history = new ArrayList<>(a.history);
        try {
            ui(i,()->{
                a.favorites.clear();
                ((View)field(a.results,"favoritesChip")).performClick();
                check(a.results.isFavoritesOnly() && desc(a.root,a.tr("收藏管理"))==null,
                        "Favorites actions should be in settings only");
                a.results.startupMenu.performClick();
                View row=(View)text(a.root,a.tr("收藏管理")).getParent();
                check(row.isClickable() && text(row,"0")!=null, "Empty favorites must allow import");
                check(row.getParent()==text(a.root,a.tr("词库导入与导出")).getParent().getParent(),
                        "Favorites and dictionary actions must share the data section");
                Dialog empty=a.favoriteTransfers.menu();
                View panel=empty.getWindow().getDecorView();
                check(text(panel,a.tr("导入收藏"))!=null && text(panel,a.tr("分享全部收藏"))==null,"Empty actions");
                empty.dismiss();
                a.favorites.addAll(saved);
                a.settings.refreshFavorites();
                check(text(row,"1")!=null,"Missing current favorites count");
                Dialog choices=a.favoriteTransfers.menu();
                panel=choices.getWindow().getDecorView();
                check(text(panel,a.tr("导出全部收藏"))!=null && text(panel,a.tr("分享全部收藏"))!=null,"Missing export or share");
                choices.dismiss();
                a.favoriteTransfers.preview(plan).cancel();
                check(a.favorites.equals(saved),"Cancellation updated favorites");
                Dialog confirm=a.favoriteTransfers.preview(plan);
                click(confirm.getWindow().getDecorView(),a.tr("导入"));
                check(a.favorites.equals(merged) && a.prefs.getStringSet("entries",Collections.emptySet()).equals(merged)
                        && a.history.equals(history),"Merge changed history or did not persist");
                check(a.settingsOpen && text(row,String.valueOf(merged.size()))!=null,
                        "Settings count did not update after merge");
                clickDesc(a.root,a.tr("返回"));
                check(!a.settingsOpen && a.results.isFavoritesOnly(),"Lost favorites filter on return");
            });
            NavigationChecks.await(i,()->((List<?>)field(a.results,"visible")).size()==merged.size());
        } finally {
            ui(i,()->{
                a.favorites.clear();
                a.favorites.addAll(original);
                a.prefs.edit().putStringSet("entries", original).apply();
                a.finish();
            });
        }
    }
}

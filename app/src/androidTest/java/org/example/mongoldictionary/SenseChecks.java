package org.example.mongoldictionary;

import android.content.Context;
import org.json.*;
import java.util.*;
import java.io.*;

/** Exercise the runtime resolver against the packaged catalog, not a duplicate parser. */
final class SenseChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static CrossReferences.ResolvedRef only(String text, JSONObject src, List<JSONObject> rows) {
        List<CrossReferences.ResolvedRef> refs = CrossReferences.findAll(text,src,rows);
        check(refs.size() == 1, "Link count " + refs.size() + " for " + text);
        return refs.get(0);
    }

    static CrossReferences.ResolvedRef example(IndexedDictionary db, String id, String... labels) {
        JSONObject source = db.byId().get(id);
        CrossReferences.ResolvedRef ref = only(ReferenceDefinitions.text(source),source,db);
        int[] focus = ref.focus;
        String text = ReferenceDefinitions.text(ref.target);
        check((focus == null ? 0 : focus.length) == labels.length*2, id + " " + Arrays.toString(focus));
        for (int n=0;n<labels.length;n++)
            check(text.startsWith(labels[n],focus[n*2]),"Wrong sense " + id + " " + Arrays.toString(focus));
        return ref;
    }

    static void regression(IndexedDictionary db) throws Exception {
        example(db,"entry-099c1f60-07c1-5be6-9c95-f9942ff79b99","⑥〈转〉炊");
        example(db,"entry-df204d9e-92d0-566e-8848-969c081fce82","①聪明的");
        example(db,"entry-b125fb5b-2da9-544f-af6d-a6dc682f2adb","③〔名〕进展");
        example(db,"entry-fd38a40f-e5a7-47d4-96b0-cd942bd71c49","①事","②祸");
        example(db,"entry-a431fa51-6ae6-52b4-a287-7fede6f21385");
        JSONObject dst = new JSONObject().put("id","test-2").put("mongolian","ᠠ")
                .put("transliteration","a /2").put("definition","〔名〕①甲 ②乙 ③丙〔形〕①丁");
        List<JSONObject> one = Collections.singletonList(dst);
        String see = "参见 ᠠ /2 〔形〕①。";
        CrossReferences.ResolvedRef ref = only(see,null,one);
        check(ref.focus != null && dst.getString("definition").startsWith("①丁",ref.focus[0])
                && ref.hitEnd == see.length()-1,"POS / homograph / link boundary");
        ref = only("（同 ᠠ /2 〔名〕① ③）",null,one);
        check(ref.focus != null && ref.focus.length==4 && ref.focus[1]<ref.focus[2],"Disconnected ranges");
        check(only("①参见 ᠠ /2 ②下一义",null,one).focus==null,"Absorbed source sense");
        check(only("（同 ᠠ /2 ①）",null,one).focus==null,"Duplicate sense number");
        check(only("（同 ᠠ /2 ②）甲。",null,one).focus==null,"Conflicting gloss");
        check(CrossReferences.findAll("参见 ᠠ /1",null,one).isEmpty(),"Wrong homograph");
        check(SenseTargets.numbered("（同 ᠠ ②）甲","","②")==null,"Nested number");
        String west = "〔时位〕①西，西边 ②西部。";
        JSONArray region = new JSONArray().put("〔时位〕②西部");
        check(SenseTargets.locative(new JSONArray(),west)==null,"Whole entry");
        check(SenseTargets.locative(region,west)[0]==west.indexOf("②"),"West region");
        check(SenseTargets.locative(region,"〔时位〕①西部 ②西。")==null,"Renumbered sense");
        check(SenseTargets.locative(region,west+"②西部。")==null,"Ambiguous sense");
        check(SenseTargets.locative(region,"〔名〕②西部。")==null,"Wrong part of speech");
        check(SenseTargets.locative(new JSONArray().put("〔时位〕①西，西边").put("〔时位〕②旧义"),west)==null,
                "Partial set of senses");
        JSONArray section = new JSONArray().put("〔时位〕那边的，对面的");
        check(SenseTargets.locative(section,"〔时位〕那边的，对面的〔名〕那个。")[1]==section.getString(0).length(),
                "Unnumbered block");
        check(SenseTargets.locative(section,"〔时位〕那边的，对面的，旧义〔名〕那个。")==null,
                "Incomplete block");
    }

    static String audit(Context context) throws Exception {
        IndexedDictionary db = IndexedDictionary.open(context);
        int total=0, precise=0, multiple=0;
        File file = new File(context.getCacheDir(),"sense-links.jsonl");
        try (BufferedWriter out = new BufferedWriter(new FileWriter(file))) {
            for (JSONObject row : db) {
                String text = ReferenceDefinitions.text(row);
                for (CrossReferences.ResolvedRef ref : CrossReferences.findAll(text,row,db)) {
                    total++;
                    if (ref.focus != null) {
                        precise++;
                        if (ref.focus.length > 2) multiple++;
                    }
                    out.write(new JSONArray().put(row.getString("id")).put(ref.drawStart)
                            .put(ref.drawEnd).put(ref.target.getString("id"))
                            .put(ref.focus == null ? new JSONArray() : new JSONArray(ref.focus)).toString());
                    out.newLine();
                }
            }
        }
        return "Checked " + db.size() + " entries, links=" + total + ", focused=" + precise + ", multi=" + multiple;
    }
}

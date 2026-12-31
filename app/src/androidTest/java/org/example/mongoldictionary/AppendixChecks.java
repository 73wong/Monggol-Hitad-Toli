package org.example.mongoldictionary;

import android.app.Instrumentation;
import android.content.Intent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;
import org.json.*;

final class AppendixChecks {
    private static View find(View v, String label) {
        if (v instanceof VerticalTextView && label.equals(((VerticalTextView)v).source)) return v;
        if (label.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())
                || v instanceof TextView && label.contentEquals(((TextView)v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup)v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = find(g.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static void checkSenses(MainActivity main, JSONArray strokes) throws Exception {
        int links = 0;
        for (int n = 0; n < strokes.length(); n++) {
            JSONObject s = strokes.getJSONObject(n);
            for (String key : new String[]{"entry_id", "alias_entry_id"}) {
                String id = s.optString(key);
                if (id.isEmpty()) continue;
                String text = ReferenceDefinitions.text(main.findById(id));
                int[] hit = AppendixActivity.strokeSense(main,n,id,text);
                if (hit == null || !text.substring(hit[1]).startsWith("(蒙古文字母笔画名称。参见附录)"))
                    throw new AssertionError("Missing sense for " + id);
                if (AppendixActivity.strokeSense(main,n,id,text + text) != null
                        || AppendixActivity.strokeSense(main,n,id,"〔名〕参见附录") != null
                        || AppendixActivity.strokeSense(main,n,"unknown",text) != null)
                    throw new AssertionError("Unsafe sense match for " + id);
                links++;
            }
        }
        if (links != 41) throw new AssertionError("Unexpected link count " + links);
    }

    private static AppendixActivity openSense(Instrumentation i, MainActivity main, AppendixActivity page,
            JSONObject stroke, boolean alias, String expected) throws Exception {
        int index = stroke.getInt("index") - 1;
        String id = stroke.getString(alias ? "alias_entry_id" : "entry_id");
        String label = stroke.getString(alias ? "alias" : "mon").split(" · ")[0];
        String def = ReferenceDefinitions.text(main.findById(id));
        i.runOnMainSync(() -> {
            View v = target(page,label);
            while (!v.isClickable()) v = (View)v.getParent();
            v.performClick();
        });
        NavigationChecks.await(i, () -> main.hasWindowFocus() && id.equals(main.detailId));
        i.waitForIdleSync();
        NavigationChecks.await(i, () -> {
            VerticalTextView v = (VerticalTextView)find(main.root,def);
            if (v == null || v.getWidth() == 0) return false;
            int start = (int)NavigationChecks.field(v,"highlightStart");
            int end = (int)NavigationChecks.field(v,"highlightEnd");
            if (start < 0 || !expected.equals(def.substring(start,end)))
                throw new AssertionError("Wrong highlight for " + expected);
            android.graphics.Rect visible = new android.graphics.Rect();
            return v.getLocalVisibleRect(visible) && v.getHighlightX() >= visible.left
                    && v.getHighlightX() < visible.right;
        });
        AppendixActivity back = launch(i, main::onBackPressed);
        if (back.selection != index) throw new AssertionError("Lost selection after " + expected);
        return back;
    }

    private static View target(AppendixActivity a, String label) {
        View v = find(a.findViewById(android.R.id.content), label);
        if (v == null) throw new AssertionError("Missing " + label);
        return v;
    }

    private static void gesture(DirectionGesture g, int endAction, boolean vertical) {
        long time = android.os.SystemClock.uptimeMillis();
        float y = g.left.getY() + g.left.getHeight()/2f;
        float from = g.left.getX() + g.left.getWidth()/2f;
        float to = g.right.getX() + g.right.getWidth()/2f;
        int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_MOVE, endAction};
        for (int n = 0; n < actions.length; n++) {
            float x = vertical ? from : from + (to-from)*n/3;
            MotionEvent event = MotionEvent.obtain(time, time+50*n, actions[n], x,
                    vertical ? y - n*g.left.getHeight() : y, 0);
            g.dial.dispatchTouchEvent(event);
            event.recycle();
            if (n < 3 && g.page.selection != 1) throw new AssertionError("Committed during drag");
        }
    }

    private static class DirectionGesture {
        final AppendixActivity page;
        final View left, right;
        final DirectionDial dial;
        DirectionGesture(AppendixActivity page, boolean en) {
            this.page = page;
            left = target(page, en ? "East · Left" : "东 · 左");
            right = target(page, en ? "West · Right" : "西 · 右");
            dial = (DirectionDial)left.getParent();
        }
    }

    private static int visibleNames(View view) {
        if (view instanceof VerticalTextView) {
            if (!((View)view.getParent()).isClickable()) throw new AssertionError("Missing word link");
            return 1;
        }
        int count = 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) count += visibleNames(group.getChildAt(i));
        }
        return count;
    }

    private static void choose(AppendixActivity a, String label, int index) {
        View v = target(a,label);
        if (!v.performClick() || a.selection != index || !v.isSelected())
            throw new AssertionError("Wrong selection for " + label);
    }

    private static AppendixActivity launch(Instrumentation i, Runnable action) {
        Instrumentation.ActivityMonitor monitor = i.addMonitor(AppendixActivity.class.getName(),null,false);
        i.runOnMainSync(action);
        AppendixActivity a = (AppendixActivity)i.waitForMonitorWithTimeout(monitor, 6000);
        if (a == null) throw new AssertionError("Missing appendix");
        i.waitForIdleSync();
        return a;
    }

    static String run(Instrumentation i) throws Exception {
        MainActivity main = (MainActivity)i.startActivitySync(new Intent(i.getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        NavigationChecks.await(i, () -> main.loaded);
        boolean en = "en".equals(UiText.language(main));
        try {
            AppendixActivity guide = launch(i, () -> main.openAppendixTab(AppendixActivity.TAB_SYMBOLS));
            i.runOnMainSync(() -> {
                target(guide, "参见");
                choose(guide, en ? "Classes" : "词类", 1);
                target(guide, "〔语〕");
                choose(guide, en ? "Usage" : "语体与地区", 2);
                target(guide, "〈蒙古国〉");
                choose(guide, en ? "Fields" : "学科", 3);
                target(guide, "〈语〉");
                target(guide, en ? "Psychology" : "心理学");
                if (find(guide.findViewById(android.R.id.content), "〔语〕") != null)
                    throw new AssertionError("Stale label from previous tab");
                guide.onBackPressed();
            });
            NavigationChecks.await(i, main::hasWindowFocus);
            AppendixActivity page = launch(i, () -> main.openAppendixTab(AppendixActivity.TAB_LOCATIVES));
            i.runOnMainSync(() -> {
                choose(page,en ? "South · Front" : "南 · 前",0);
                choose(page,en ? "West · Right" : "西 · 右",3);
                choose(page,en ? "North · Back" : "北 · 后",1);
                choose(page,en ? "East · Left" : "东 · 左",2);
                choose(page,en ? "Space" : "位置",4);
                String[] names = en ? new String[]{"Below","Middle","Outside","Inside","Here","There","Behind"}
                        : new String[]{"下","中","外","内","这边","那边","背后"};
                for (int n=0;n<names.length;n++) choose(page,names[n],n==6 ? 12 : n+5);
                choose(page,en ? "Suffixes" : "词缀",14);
                target(page,en ? "Suffix Derivation Rules" : "附加成分与变化规律");
                choose(page,en ? "Time" : "时间",11);
                choose(page,en ? "After" : "后",13);
                choose(page,en ? "Directions" : "方位",0);
                choose(page,en ? "North · Back" : "北 · 后",1);
            });
            i.waitForIdleSync();
            i.runOnMainSync(() -> {
                DirectionGesture g = new DirectionGesture(page, en);
                if (g.left.getX() < g.right.getX()) {
                    gesture(g, MotionEvent.ACTION_CANCEL, false);
                    if (page.selection != 1) throw new AssertionError("Drag cancel changed group");
                    gesture(g, MotionEvent.ACTION_UP, true);
                    if (page.selection != 1) throw new AssertionError("Scroll changed group");
                    gesture(g, MotionEvent.ACTION_UP, false);
                    if (page.selection != 3) throw new AssertionError("Swipe did not select west");
                    choose(page,en ? "North · Back" : "北 · 后",1);
                }
            });
            ScrollView scroll = (ScrollView)NavigationChecks.field(page,"scroll");
            JSONObject data = (JSONObject)NavigationChecks.field(page,"appendixData");
            JSONArray strokes = data.getJSONArray("strokes");
            checkSenses(main,strokes);
            JSONArray loc = data.getJSONArray("locatives");
            i.runOnMainSync(() -> {
                int total = 0;
                String[] labels = en
                        ? new String[]{"South · Front","North · Back","East · Left","West · Right",
                            "Space","Below","Middle","Outside","Inside","Here","There","Behind","Time","After"}
                        : new String[]{"南 · 前","北 · 后","东 · 左","西 · 右",
                            "位置","下","中","外","内","这边","那边","背后","时间","后"};
                int[] ids = {0,1,2,3,4,5,6,7,8,9,10,12,11,13};
                for (int n = 0; n < labels.length; n++) {
                    choose(page,labels[n],ids[n]);
                    int expected = 0;
                    JSONArray forms = loc.optJSONObject(ids[n]).optJSONArray("forms");
                    for (int f = 0; f < forms.length(); f++)
                        expected += forms.optJSONObject(f).optJSONArray("words").length();
                    if (visibleNames(scroll) != expected) throw new AssertionError("Lost names in " + labels[n]);
                    total += expected;
                }
                if (total != 117) throw new AssertionError("Missing locative links");
                choose(page,en ? "Directions" : "方位",0);
                choose(page,en ? "North · Back" : "北 · 后",1);
            });
            i.waitForIdleSync();
            int reached=0, focused=0, multi=0;
            for (int g=0;g<loc.length();g++) {
                JSONArray forms = loc.getJSONObject(g).getJSONArray("forms");
                for (int f=0;f<forms.length();f++) {
                    JSONObject form = forms.getJSONObject(f);
                    JSONArray words = form.getJSONArray("words");
                    for (int n=0;n<words.length();n++) {
                        JSONObject word = words.getJSONObject(n);
                        JSONObject row = main.findById(word.getString("id"));
                        JSONArray expected = word.getJSONArray("focus");
                        String text = ReferenceDefinitions.text(row);
                        int[] hit = AppendixActivity.locativeSense(main,g,f,row);
                        reached++;
                        if ((hit == null ? 0 : hit.length) != expected.length()*2)
                            throw new AssertionError("Bad target for " + word.getString("tr") + " " + expected);
                        if (hit != null) {
                            focused++;
                            if (hit.length > 2) multi++;
                            for (int k=0; k<expected.length(); k++) {
                                String key = expected.getString(k);
                                int from = hit[2*k], to = hit[2*k+1];
                                String mark = key.substring(key.indexOf('〕')+1);
                                if (from >= to || (k>0 && hit[2*k-1]>from)
                                        || !(text.startsWith(key,from) || text.startsWith(mark,from)))
                                    throw new AssertionError("Wrong highlight for " + key);
                            }
                            JSONObject edited = new JSONObject(row.toString()).put("resolved_definition","〔时位〕①已更改。");
                            if (AppendixActivity.locativeSense(main,g,f,edited) != null)
                                throw new AssertionError("Stale target " + expected);
                        }
                        String label = form.getString("zh");
                        if (label.equals("东部") && hit != null) throw new AssertionError("Unverified East");
                        if ((label.equals("西") || label.equals("西部")) && (hit == null ||
                                !ReferenceDefinitions.text(row).startsWith(label.equals("西") ? "①西" : "②西部",hit[0])))
                            throw new AssertionError("Wrong sense for " + label);
                    }
                }
            }
            if (reached != 117 || focused != 68 || multi != 14) throw new AssertionError("Locative catalog changed");
            android.util.Log.i("ToliChecks", "Locative focus " + focused + "/" + reached);
            JSONObject first = data.getJSONArray("locatives").getJSONObject(1)
                    .getJSONArray("forms").getJSONObject(0).getJSONArray("words").getJSONObject(0);
            i.runOnMainSync(() -> {
                scroll.scrollTo(0,120);
                View row = target(page,first.optString("mon"));
                while (!row.isClickable()) row = (View)row.getParent();
                row.performClick();
            });
            NavigationChecks.await(i, () -> main.hasWindowFocus() && main.details && first.optString("id").equals(main.detailId));
            NavigationChecks.await(i, () -> {
                VerticalTextView view = (VerticalTextView)NavigationChecks.field(main.detailScreen,"definition");
                int[] highlights = (int[])NavigationChecks.field(view,"extraHighlights");
                return highlights != null && highlights.length == 4 && view.source.startsWith("①北",highlights[0])
                        && view.source.startsWith("③后",highlights[2]) && highlights[1] <= view.source.indexOf("②");
            });
            AppendixActivity restored = launch(i, main::onBackPressed);
            NavigationChecks.await(i, () -> restored.selection == 1
                    && ((ScrollView)NavigationChecks.field(restored,"scroll")).getScrollY()==120);
            JSONObject full = loc.getJSONObject(1).getJSONArray("forms").getJSONObject(3)
                    .getJSONArray("words").getJSONObject(0);
            i.runOnMainSync(() -> {
                View row = target(restored,full.optString("mon"));
                while (!row.isClickable()) row = (View)row.getParent();
                row.performClick();
            });
            NavigationChecks.await(i, () -> main.hasWindowFocus() && full.optString("id").equals(main.detailId));
            VerticalTextView fullView = (VerticalTextView)NavigationChecks.field(main.detailScreen,"definition");
            if ((int)NavigationChecks.field(fullView,"highlightStart") != -1)
                throw new AssertionError("Whole entry retained a sense highlight");
            AppendixActivity again = launch(i, main::onBackPressed);
            i.runOnMainSync(again::onBackPressed);
            NavigationChecks.await(i,main::hasWindowFocus);
            AppendixActivity plate = launch(i, () -> main.openAppendix("stroke_34"));
            i.runOnMainSync(() -> {
                if (plate.selection != 33) throw new AssertionError("Deep link lost");
                for (int k=0;k<strokes.length();k++) {
                    String label = strokes.optJSONObject(k).optString(en ? "en" : "zh");
                    choose(plate,String.format(Locale.ROOT,"%02d ",k+1)+label,k);
                    target(plate,label);
                    JSONObject item = strokes.optJSONObject(k);
                    View primary = target(plate,item.optString("mon"));
                    if (!primary.isClickable()) throw new AssertionError("Unlinked main name " + k);
                    if (!item.optString("alias_entry_id").isEmpty()) {
                        View alias = target(plate,item.optString("alias").split(" · ")[0]);
                        if (!alias.isClickable() || alias == primary) throw new AssertionError("Lost alias " + k);
                    }
                    if (find(plate.findViewById(android.R.id.content), item.optString("cyr")) != null)
                        throw new AssertionError("Repeated pronunciation " + k);
                }
                target(plate,en ? "Previous stroke" : "上一笔画").performClick();
                if (plate.selection != 32) throw new AssertionError("Stroke step failed");
                choose(plate,en ? "03 Tooth" : "03 字牙",2);
            });
            AppendixActivity tooth = openSense(i,main,plate,strokes.getJSONObject(2),false,"⑤字牙");
            i.runOnMainSync(() -> choose(tooth,en ? "17 Ear" : "17 字耳",16));
            AppendixActivity ear = openSense(i,main,tooth,strokes.getJSONObject(16),true,"②字耳");
            i.runOnMainSync(() -> {
                choose(ear,en ? "09 Hooked tail / Claw" : "09 字胫（字腔）",8);
                View alternate = target(ear,"ᠮᠣᠬᠣᠷ ᠰᠡᠭᠦᠯ");
                if (alternate.isClickable() || ((View)alternate.getParent()).isClickable()) throw new AssertionError("Unlinked alias opens wrong entry");
            });
            AppendixActivity claw = openSense(i,main,ear,strokes.getJSONObject(8),true,"字腔");
            i.runOnMainSync(claw::finish);
        } finally {
            i.runOnMainSync(main::finish);
        }
        return "PASS: 14 locative groups (68 focused, 49 whole), 34 plates, 41 stroke links, visible highlights and return";
    }
}

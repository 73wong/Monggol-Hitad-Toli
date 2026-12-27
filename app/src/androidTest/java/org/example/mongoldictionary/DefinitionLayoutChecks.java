package org.example.mongoldictionary;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

final class DefinitionLayoutChecks {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static VerticalTextView.Piece find(VerticalTextView view, String source) {
        for (VerticalTextView.Piece piece : view.pieces) if (piece.text.equals(source)) return piece;
        throw new AssertionError("Missing separate piece " + source);
    }

    private static boolean sameColumn(VerticalTextView.Piece a, VerticalTextView.Piece b) {
        return Math.abs((a.x + a.breadth / 2) - (b.x + b.breadth / 2)) < 0.1f;
    }

    private static void checkSenses(VerticalTextView view) {
        float top = view.pieces.get(0).y;
        float lastX = -1;
        for (VerticalTextView.Piece p : view.pieces) {
            if (!p.isCircled) continue;
            check(p.x > lastX && Math.abs(p.y - top) < 1f, "Sense out of line: " + p.text);
            lastX = p.x;
        }
    }

    private static void checkHighlights(Context context) {
        HomeScreen.HighlightTextView view = new HomeScreen.HighlightTextView(context);
        view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        view.setTextSize(14);
        view.setLineSpacing(0, 1.34f);
        String word = "ᠮᠣᠷᠢ";
        for (String text : new String[]{"①拴马 " + word, word + " 马\n②马", "①马\n②" + word}) {
            int start = text.indexOf(word);
            view.setText(DictionaryFont.apply(context, text, 1.14f));
            view.setHighlight(start, start + word.length(), Color.MAGENTA);
            view.measure(View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
            RectF mark = new RectF();
            view.draw(new Canvas() {
                @Override public void drawRoundRect(RectF r, float rx, float ry, Paint paint) {
                    if (paint.getColor() == Color.MAGENTA) mark.set(r);
                }
            });
            float em = view.getTextSize();
            int line = view.getLayout().getLineForOffset(start);
            float baseline = view.getLayout().getLineBaseline(line);
            check(Math.abs(mark.height() - 1.24f * em) < 1f, "Highlight height varies by line");
            check(Math.abs(mark.centerY() - baseline + 0.35f * em) < 0.12f * em, "Off-center highlight");
        }
    }

    static void run(Context context) {
        checkHighlights(context);
        for (int h : new int[]{120, 480}) {
            checkSenses(new VerticalTextView(context, "〔名〕〈史〉①甲 ②乙 ③丙 ◇例句 ④丁。", 19, h, true));
        }
        String mix = "啊! 吗? ᠡ！ ᠲᠠ \u200dᠤᠤ? (本段:16b) [ʊː] 1.2";
        String glyphs = "啊！ 吗？ ᠡ! ᠲᠠ \u200dᠤᠤ? (本段:16b) [ʊː] 1.2";
        check(VerticalTextView.definitionSymbols(mix).equals(glyphs), "mixed punctuation");
        VerticalTextView mixed = new VerticalTextView(context, mix, 20, 280, true);
        check(!find(mixed, "!").sideways && find(mixed, "ᠡ！").sideways, "language orientation");
        check(find(mixed, "\u200dᠤᠤ?").sideways, "Mongolian question");
        check(find(mixed, "[ʊː]").sideways && find(mixed, "1.2").sideways, "IPA and decimal");
        VerticalTextRange full = new VerticalTextRange(mixed);
        check(full.select(0, mix.length()) && mix.equals(full.selected()), "unmodified mixed copy");
        String word = "ᠮᠠᠯ";
        String example = "ᠮᠣᠷᠢᠨ\u202fᠤ";
        for (int h : new int[]{88, 156, 350}) {
            VerticalTextView.Piece baseline = null;
            for (String separator : new String[]{"；", ";", " ; ", " ；", "; "}) {
                String source = "名词参见 " + word + separator + "ᠭᠡᠭᠦᠦ 骒马 ◇" + example + " ᠰᠠᠢᠨ 谚。";
                VerticalTextView view = new VerticalTextView(context, source, 20, h, true);
                VerticalTextView.Piece sep = find(view, separator.trim());
                VerticalTextView.Piece diamond = find(view, "◇");
                check(!sep.sideways && "；".equals(sep.display) && sep.layout == null, "semicolon orientation");
                check(sameColumn(find(view, word), sep), "orphaned semicolon");
                check(!diamond.sideways && sameColumn(diamond, find(view, example)), "orphaned proverb");
                check(!sameColumn(find(view, "马"), diamond), "proverb merged with last sense");
                if (baseline == null) baseline = sep;
                check(sep.advance == baseline.advance && sep.y == baseline.y
                        && sep.drawDy == baseline.drawDy && sep.drawDx == baseline.drawDx, "inconsistent punctuation");
                VerticalTextRange range = new VerticalTextRange(view);
                check(range.select(0, source.length()) && source.equals(range.selected()), "source copy");
                check(view.highlightRange(source.indexOf(example), source.indexOf(example) + example.length())
                        .getHighlightX() == find(view, example).x, "highlight shifted");
                check(HomeScreen.formatListDefinition(source).contains(word + "；ᠭᠡᠭᠦᠦ 骒马 ◇ " + example),
                        "list typography");
            }
        }
    }

    private static VerticalTextView findText(View v, String source) {
        if (v instanceof VerticalTextView && source.equals(((VerticalTextView)v).source))
            return (VerticalTextView)v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup)v;
            for (int i = 0; i < g.getChildCount(); i++) {
                VerticalTextView result = findText(g.getChildAt(i), source);
                if (result != null) return result;
            }
        }
        return null;
    }

    // Optional visual snapshots on the isolated test device, outside the APK.
    static String render(Instrumentation i) throws Exception {
        MainActivity a = (MainActivity)i.startActivitySync(new Intent(i.getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            NavigationChecks.await(i, () -> (Boolean)NavigationChecks.field(a, "loaded"));
            IndexedDictionary db = IndexedDictionary.open(a);
            checkGlossSearch(db);
            SearchUiChecks.ui(i, () -> run(a));
            for (String[] sample : new String[][] {
                    {"mori", "entry-f655db43-3670-55ae-b3f6-3307a1a9dee7"},
                    {"nom", "entry-caee3808-a32a-5f57-b44d-e22598f750c7"},
                    {"mal", "entry-7db7c166-f72d-59b9-9ad7-2c64dbed2693"},
                    {"sulde", "entry-3ac4e8e7-04b8-5894-a0e3-cb46c77f4ef6"},
                    {"camel", "entry-fff3ada5-0864-5982-a719-b73f8086d6bf"},
                    {"adage", "entry-cb397359-dbf7-5d9c-9cde-12d49f56218e"},
                    {"age", "entry-supplement-149-siduleng-mori"}}) {
                JSONObject row = db.byId().get(sample[1]);
                SearchUiChecks.ui(i, () -> a.detailScreen.detail(row));
                SearchUiChecks.settle(i);
                SearchUiChecks.ui(i, () -> {
                    VerticalTextView view = findText(a.root, ReferenceDefinitions.text(row));
                    check(view != null && view.getWidth() > 0, "missing definition " + sample[0]);
                    checkSenses(view);
                    SearchUiChecks.screenshot(a, a.getWindow().getDecorView(), sample[0]+".png");
                    if (view.source.contains("◇")) {
                        HorizontalScrollView panel = (HorizontalScrollView)view.getParent();
                        panel.scrollTo(view.getWidth(), 0);
                        SearchUiChecks.screenshot(a, a.getWindow().getDecorView(), sample[0]+"-end.png");
                    }
                });
            }
        } finally {
            i.runOnMainSync(a::finish);
        }
        return "PASS: punctuation, source ranges, age search and detail snapshots";
    }

    static void checkGlossSearch(IndexedDictionary db) throws Exception {
        String mori = "entry-f655db43-3670-55ae-b3f6-3307a1a9dee7";
        for (String term : new String[]{"二岁马", "三岁马", "四岁马", "五岁马", "三岁公马", "四岁公马", "五岁公马"}) {
            List<JSONObject> hits = db.search(term, 0, 3, false, false, Collections.emptySet(), false, () -> false);
            boolean found = false;
            for (JSONObject row : hits) {
                String id = row.getString("id");
                if (id.equals(mori)) throw new AssertionError("Old age list still indexed: " + term);
                if (id.startsWith("entry-supplement-149-") || id.equals("entry-d676a880-66d2-5a93-a5ac-e19d7c724c71"))
                    found |= ReferenceDefinitions.text(row).contains(term);
            }
            check(found, "Missing standalone age gloss: " + term);
        }
        String camel = "entry-fff3ada5-0864-5982-a719-b73f8086d6bf";
        String world = "entry-0e044612-31bc-55f5-9da9-7ad198cd7d35";
        JSONObject head = db.byId().get(camel);
        String definition = ReferenceDefinitions.text(head);
        for (String text : new String[]{definition, HomeScreen.formatListDefinition(definition)}) {
            check(SearchRules.findDefinitionMatch(text, "temege", 0, false, false) != null, "missing example");
            for (String term : new String[]{"temege", "ᠲᠡᠮᠡᠭᠡ", "temegen", "ᠲᠡᠮᠡᠭᠡᠨ"}) {
                check(SearchRules.definitionFocus(head, text, term, 0, false, false) == null,
                        "headword scrolled past first sense: " + term);
            }
            check(SearchRules.definitionFocus(head, text, "temege", 2, false, true) == null, "Latin head");
            check(SearchRules.definitionFocus(head, text, "ᠲᠡᠮᠡᠭᠡ", 1, false, false) == null, "Mongolian head");
            check(SearchRules.definitionFocus(head, text, "驼羊之别", 0, false, false)[0]
                    == text.indexOf("驼羊之别"), "lost Chinese example focus");
            check(SearchRules.definitionFocus(head, text, "ᠢᠮᠠᠭᠠᠨ", 1, false, false) != null,
                    "lost Mongolian example focus");
        }
        for (String[] pair : new String[][] {
                {"三岁母骆驼", "entry-supplement-150-gunjin-temege"},
                {"四岁母骆驼", "entry-supplement-150-donjin-temege"},
                {"гунжин тэмээ", "entry-supplement-150-gunjin-temege"},
                {"дөнжин тэмээ", "entry-supplement-150-donjin-temege"},
                {"未骟的公骆驼", "entry-fcea27d6-320f-59e5-a2b6-32253d9739ca"},
                {"天下", world},
                {"中国", "entry-5567423e-1748-5a39-b5a8-e104dbef4563"}}) {
            List<JSONObject> hits = db.search(pair[0], 0, 3, false, false, Collections.emptySet(), false, () -> false);
            boolean found = false;
            for (JSONObject row : hits) {
                String id = row.getString("id");
                check(!id.equals(camel), "Stale camel note: " + pair[0]);
                check(!id.equals(world) || !pair[0].equals("中国"), "Stale country sense");
                found |= id.equals(pair[1]);
            }
            check(found, "Missing dictionary match: " + pair[0]);
        }
    }
}

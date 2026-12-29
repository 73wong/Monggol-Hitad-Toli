package org.example.mongoldictionary;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.*;

/** Borderless Swiss-editorial transliteration and search reference guide. */
public class InputGuideActivity extends Activity {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private LinearLayout body;
    private ScrollView scroll;
    private String language;
    private int savedY;

    private int dp(int n) { return UiTheme.dp(this, n); }
    private String tr(String zh, String en) { return language.equals("en") ? en : zh; }

    private void addSectionHeading(String title, boolean first) {
        UiTheme.Palette c = UiTheme.colors(this);
        TextView h = new TextView(this);
        h.setText(title);
        h.setTextSize(15.5f);
        h.setTypeface(MEDIUM);
        h.setLetterSpacing(0.02f);
        h.setTextColor(c.INK);
        h.setPadding(0, first ? dp(10) : dp(24), 0, dp(8));
        body.addView(h, new LinearLayout.LayoutParams(-1, -2));

        View rule = new View(this);
        rule.setBackgroundColor(c.BORDER_STRONG);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(1));
        rlp.bottomMargin = dp(8);
        body.addView(rule, rlp);
    }

    private void addEditorialSection(JSONObject section, boolean first) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addSectionHeading(section.getString("title_" + language), first);
        JSONArray items = section.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            String lead = item.getString("lead_" + language);
            String desc = item.getString(language);

            SpannableStringBuilder sb = new SpannableStringBuilder();
            sb.append(lead);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, lead.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(c.INK), 0, lead.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(language.equals("en") ? "  " : "　");
            int descStart = sb.length();
            sb.append(desc);
            sb.setSpan(new ForegroundColorSpan(c.INK_BODY), descStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            TextView line = new TextView(this);
            line.setText(sb);
            line.setTextSize(14f);
            line.setTextIsSelectable(true);
            line.setLineSpacing(0, 1.48f);
            line.setPadding(0, dp(4), 0, dp(8));
            body.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void addMarksSection(String title, JSONArray marks) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addSectionHeading(title, false);
        for (int i = 0; i < marks.length(); i++) {
            if (i > 0) body.addView(UiTheme.hairline(this));
            JSONObject m = marks.getJSONObject(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(9), 0, dp(9));

            TextView sym = new TextView(this);
            sym.setText(m.getString("sym"));
            sym.setTextSize(15.5f);
            sym.setTypeface(Typeface.MONOSPACE);
            sym.setTextColor(c.INK);
            sym.setGravity(Gravity.START);
            row.addView(sym, new LinearLayout.LayoutParams(dp(44), -2));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView label = new TextView(this);
            label.setText(m.getString("title_" + language));
            label.setTextSize(13.5f);
            label.setTypeface(MEDIUM);
            label.setTextColor(c.INK);
            col.addView(label);
            TextView desc = new TextView(this);
            desc.setText(m.getString(language));
            desc.setTextSize(13f);
            desc.setLineSpacing(0, 1.38f);
            desc.setTextColor(c.INK_SECONDARY);
            desc.setPadding(0, dp(2), 0, 0);
            col.addView(desc);

            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void addGroupTable(JSONObject group) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addSectionHeading(group.getString("title_" + language), false);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(4), 0, dp(7));
        head.addView(colHeader(tr("蒙古文字", "Script")), new LinearLayout.LayoutParams(0, -2, 1.15f));
        head.addView(colHeader(tr("阿尔泰转写", "Altaic")), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(colHeader(tr("栗林均转写", "Kuribayashi")), new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));
        body.addView(UiTheme.hairline(this));

        JSONArray rows = group.getJSONArray("rows");
        for (int i = 0; i < rows.length(); i++) {
            if (i > 0) body.addView(UiTheme.hairline(this));
            JSONObject r = rows.getJSONObject(i);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(40));
            row.setPadding(0, dp(6), 0, dp(6));

            String mon = r.getString("mon");
            String note = r.optString("note_" + language, "");
            LinearLayout monCell = new LinearLayout(this);
            monCell.setOrientation(LinearLayout.HORIZONTAL);
            monCell.setGravity(Gravity.CENTER);
            VerticalTextView vtv = VerticalTextView.createHeadRail(this, mon, 23, 38, 1, 2f, 2f, 0.3f)
                    .setInteractive(false)
                    .setCenterVertically(true);
            monCell.addView(vtv);
            if (!note.isEmpty()) {
                TextView tag = new TextView(this);
                tag.setText(note);
                tag.setTextSize(11);
                tag.setTextColor(c.INK_MUTED);
                tag.setPaddingRelative(dp(6), 0, 0, 0);
                monCell.addView(tag);
            }
            row.addView(monCell, new LinearLayout.LayoutParams(0, -2, 1.15f));

            TextView alt = new TextView(this);
            alt.setText(r.getString("altaic"));
            alt.setTextSize(17f);
            alt.setTypeface(UiTheme.serif(this));
            alt.setTextColor(c.INK);
            alt.setGravity(Gravity.CENTER);
            row.addView(alt, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView kuri = new TextView(this);
            kuri.setText(r.getString("kuri"));
            kuri.setTextSize(14.5f);
            kuri.setTypeface(Typeface.MONOSPACE);
            kuri.setTextColor(c.INK_SECONDARY);
            kuri.setGravity(Gravity.CENTER);
            row.addView(kuri, new LinearLayout.LayoutParams(0, -2, 1f));

            body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private TextView colHeader(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setTypeface(MEDIUM);
        t.setLetterSpacing(0.03f);
        t.setTextColor(UiTheme.colors(this).INK_MUTED);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        savedY = state == null ? 0 : state.getInt("guideY");
        render();
    }

    @Override public void onResume() {
        super.onResume();
        if (!UiText.language(this).equals(language)) {
            savedY = scroll.getScrollY();
            render();
        }
    }

    @Override public void onSaveInstanceState(Bundle out) {
        out.putInt("guideY", scroll.getScrollY());
        super.onSaveInstanceState(out);
    }

    private void render() {
        language = UiText.language(this);
        UiTheme.Palette c = UiTheme.colors(this);
        FrameLayout host = new FrameLayout(this);
        host.setBackgroundColor(c.BG);
        LinearLayout root = UiTheme.wrapResponsive(this, host);
        root.setPadding(dp(20), dp(10), dp(20), dp(10));
        setContentView(host);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topBar, new LinearLayout.LayoutParams(-1, dp(50)));
        ImageButton back = UiTheme.backButton(this, tr("返回", "Back"), this::finish);
        back.setPaddingRelative(0, 0, dp(16), 0);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView barTitle = new TextView(this);
        barTitle.setText(tr("转写与检索指南", "Transliteration & search guide"));
        barTitle.setTextSize(19);
        barTitle.setTypeface(MEDIUM);
        barTitle.setTextColor(c.INK);
        topBar.addView(barTitle, new LinearLayout.LayoutParams(0, -2, 1));

        scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(2), 0, dp(32));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        try (java.io.InputStream in = getAssets().open("input-guide.json")) {
            JSONObject guide = new JSONObject(new String(DictionaryStore.read(in, 200000), java.nio.charset.StandardCharsets.UTF_8));
            JSONArray sections = guide.getJSONArray("sections");
            for (int i = 0; i < sections.length(); i++) {
                addEditorialSection(sections.getJSONObject(i), i == 0);
            }
            if (guide.has("marks")) {
                addMarksSection(guide.getString("marks_title_" + language), guide.getJSONArray("marks"));
            }
            JSONArray groups = guide.getJSONArray("groups");
            for (int i = 0; i < groups.length(); i++) {
                addGroupTable(groups.getJSONObject(i));
            }
        } catch (Exception e) {
            TextView err = new TextView(this);
            err.setText(tr("指南暂时无法读取。", "Could not load the guide."));
            err.setTextSize(15);
            err.setTextColor(c.INK_SECONDARY);
            body.addView(err);
        }
        scroll.post(() -> scroll.scrollTo(0, savedY));
    }
}

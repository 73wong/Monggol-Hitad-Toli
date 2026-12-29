package org.example.mongoldictionary;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.*;

/** Swiss International Monochrome transliteration and search specimen guide. */
public class InputGuideActivity extends Activity {
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
        h.setTextSize(17f);
        h.setTypeface(UiTheme.cjkBold(this));
        h.setTextColor(c.INK);
        h.setPadding(0, first ? dp(10) : dp(28), 0, dp(8));
        body.addView(h, new LinearLayout.LayoutParams(-1, -2));

        View rule = UiTheme.rule(this, 1.5f, c.BORDER_STRONG);
        ((LinearLayout.LayoutParams) rule.getLayoutParams()).bottomMargin = dp(10);
        body.addView(rule);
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
            sb.setSpan(UiTheme.cjkBoldSpan(this), 0, lead.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(c.INK), 0, lead.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(language.equals("en") ? "  " : "　");
            int descStart = sb.length();
            sb.append(desc);
            sb.setSpan(new ForegroundColorSpan(c.INK_BODY), descStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            TextView line = new TextView(this);
            line.setText(sb);
            line.setTextSize(14.5f);
            line.setTypeface(UiTheme.cjk(this));
            line.setTextIsSelectable(true);
            line.setLineSpacing(0, 1.56f);
            line.setPadding(0, dp(4), 0, dp(10));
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
            row.setPadding(0, dp(12), 0, dp(12));

            TextView sym = new TextView(this);
            sym.setText(m.getString("sym"));
            sym.setTextSize(16.5f);
            sym.setTypeface(Typeface.MONOSPACE);
            sym.setTextColor(c.INK);
            sym.setGravity(Gravity.START);
            row.addView(sym, new LinearLayout.LayoutParams(dp(48), -2));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView label = new TextView(this);
            label.setText(m.getString("title_" + language));
            label.setTextSize(14.5f);
            label.setTypeface(UiTheme.cjkBold(this));
            label.setTextColor(c.INK);
            col.addView(label);
            TextView desc = new TextView(this);
            desc.setText(m.getString(language));
            desc.setTextSize(13.5f);
            desc.setTypeface(UiTheme.cjk(this));
            desc.setLineSpacing(0, 1.44f);
            desc.setTextColor(c.INK_SECONDARY);
            desc.setPadding(0, dp(3), 0, 0);
            col.addView(desc);

            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void addGroupTable(JSONObject group) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addSectionHeading(group.getString("title_" + language), false);

        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        table.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, 12));
        UiTheme.clipRounded(table, 12);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(11), dp(8), dp(11));
        head.setBackgroundColor(c.SURFACE_SUBTLE);
        head.addView(colHeader(tr("蒙古文字", "SCRIPT")), new LinearLayout.LayoutParams(0, -2, 1.2f));
        head.addView(colHeader(tr("阿尔泰转写", "ALTAIC")), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(colHeader(tr("栗林均转写", "KURIBAYASHI")), new LinearLayout.LayoutParams(0, -2, 1f));
        table.addView(head, new LinearLayout.LayoutParams(-1, -2));
        table.addView(UiTheme.hairline(this));

        JSONArray rows = group.getJSONArray("rows");
        for (int i = 0; i < rows.length(); i++) {
            if (i > 0) table.addView(UiTheme.hairline(this));
            JSONObject r = rows.getJSONObject(i);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(48));
            row.setPadding(dp(8), dp(8), dp(8), dp(8));

            String mon = r.getString("mon");
            String note = r.optString("note_" + language, "");
            LinearLayout monCell = new LinearLayout(this);
            monCell.setOrientation(LinearLayout.HORIZONTAL);
            monCell.setGravity(Gravity.CENTER);
            VerticalTextView vtv = VerticalTextView.createHeadRail(this, mon, 26, 44, 1, 2f, 2f, 0.3f)
                    .setInteractive(false)
                    .setCenterVertically(true);
            monCell.addView(vtv);
            if (!note.isEmpty()) {
                TextView tag = new TextView(this);
                tag.setText(note);
                tag.setTextSize(11.5f);
                tag.setTypeface(UiTheme.cjk(this));
                tag.setTextColor(c.INK_MUTED);
                tag.setPaddingRelative(dp(7), 0, 0, 0);
                monCell.addView(tag);
            }
            row.addView(monCell, new LinearLayout.LayoutParams(0, -2, 1.2f));

            TextView alt = new TextView(this);
            alt.setText(r.getString("altaic"));
            alt.setTextSize(18f);
            alt.setTypeface(UiTheme.serif(this));
            alt.setTextColor(c.INK);
            alt.setGravity(Gravity.CENTER);
            row.addView(alt, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView kuri = new TextView(this);
            kuri.setText(r.getString("kuri"));
            kuri.setTextSize(14f);
            kuri.setTypeface(Typeface.MONOSPACE);
            kuri.setTextColor(c.INK_SECONDARY);
            kuri.setGravity(Gravity.CENTER);
            row.addView(kuri, new LinearLayout.LayoutParams(0, -2, 1f));

            table.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
        tLp.topMargin = dp(2);
        body.addView(table, tLp);
    }

    private TextView colHeader(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setTypeface(SANS_MEDIUM);
        t.setLetterSpacing(0.05f);
        t.setTextColor(UiTheme.colors(this).INK_SECONDARY);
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
        root.addView(topBar, new LinearLayout.LayoutParams(-1, dp(52)));
        ImageButton back = UiTheme.backButton(this, tr("返回", "Back"), this::finish);
        back.setPaddingRelative(0, 0, dp(16), 0);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView barTitle = new TextView(this);
        barTitle.setText(tr("转写与检索指南", "Transliteration & search guide"));
        barTitle.setTextSize(20f);
        barTitle.setTypeface(UiTheme.cjkBold(this));
        barTitle.setTextColor(c.INK);
        topBar.addView(barTitle, new LinearLayout.LayoutParams(0, -2, 1));

        scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(36));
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
            err.setTypeface(UiTheme.cjk(this));
            err.setTextColor(c.INK_SECONDARY);
            body.addView(err);
        }
        scroll.post(() -> scroll.scrollTo(0, savedY));
    }
}

package org.example.mongoldictionary;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.json.*;

/** Scalable two-level Swiss-editorial dictionary appendix: directory index -> full-screen topic sub-pages. */
public class AppendixActivity extends Activity {
    public static final String EXTRA_TAB = "tab";
    public static final String EXTRA_STROKE_ID = "stroke_id";
    public static final int SECTION_INDEX = -1;
    public static final int TAB_STROKES = 0;
    public static final int TAB_SYMBOLS = 1;
    public static final int TAB_LOCATIVES = 2;

    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static JSONObject cachedAppendixData;
    private static Map<String, String> cachedEntryToStroke;
    private static final Map<String, Bitmap> STROKE_BITMAPS = new HashMap<>();

    private String language;
    private String translitStyle;
    private int activeSection = SECTION_INDEX;
    private boolean openedDirectly;
    private String focusStrokeId;
    private int savedY;
    private JSONObject appendixData;
    private TextView barTitle;
    private LinearLayout body;
    private ScrollView scroll;
    private View focusRowView;

    private int dp(int n) { return UiTheme.dp(this, n); }
    private String tr(String zh, String en) { return language.equals("en") ? en : zh; }

    private static JSONObject loadCachedData(Context context) {
        if (cachedAppendixData != null) return cachedAppendixData;
        try (InputStream in = context.getAssets().open("appendix.json")) {
            cachedAppendixData = new JSONObject(new String(DictionaryStore.read(in, 400000), StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            cachedAppendixData = null;
        }
        return cachedAppendixData;
    }

    private Bitmap strokeBitmap(String imgName) {
        Bitmap cached = STROKE_BITMAPS.get(imgName);
        if (cached != null) return cached;
        try (InputStream imgIn = getAssets().open("appendix-strokes/" + imgName)) {
            Bitmap bmp = BitmapFactory.decodeStream(imgIn);
            if (bmp != null) {
                STROKE_BITMAPS.put(imgName, bmp);
                return bmp;
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** O(1) lookup from any stroke-name dictionary entry ID to its stroke_XX row ID. */
    static String strokeIdForEntry(Context context, String entryId) {
        if (entryId == null || entryId.isEmpty()) return null;
        if (cachedEntryToStroke == null) {
            Map<String, String> map = new HashMap<>();
            JSONObject root = loadCachedData(context);
            JSONObject obj = root == null ? null : root.optJSONObject("entry_to_stroke");
            if (obj != null) {
                Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    map.put(k, obj.optString(k, ""));
                }
            }
            cachedEntryToStroke = map;
        }
        return cachedEntryToStroke.get(entryId);
    }

    private void openEntry(String entryId) {
        if (entryId == null || entryId.isEmpty()) return;
        Intent intent = new Intent(this, MainActivity.class)
                .putExtra("open_entry_id", entryId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void handleBack() {
        if (activeSection != SECTION_INDEX && !openedDirectly) {
            activeSection = SECTION_INDEX;
            focusStrokeId = null;
            renderSection();
            scroll.fling(0);
            scroll.scrollTo(0, 0);
        } else {
            finish();
        }
    }

    @Override public void onBackPressed() {
        handleBack();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            activeSection = state.getInt("section", SECTION_INDEX);
            openedDirectly = state.getBoolean("openedDirectly", false);
            focusStrokeId = state.getString("focusStrokeId");
            savedY = state.getInt("scrollY", 0);
        } else {
            focusStrokeId = getIntent().getStringExtra(EXTRA_STROKE_ID);
            if (focusStrokeId != null && !focusStrokeId.isEmpty()) {
                activeSection = TAB_STROKES;
                openedDirectly = true;
            } else if (getIntent().hasExtra(EXTRA_TAB)) {
                activeSection = getIntent().getIntExtra(EXTRA_TAB, SECTION_INDEX);
                openedDirectly = activeSection != SECTION_INDEX;
            } else {
                activeSection = SECTION_INDEX;
                openedDirectly = false;
            }
        }
        appendixData = loadCachedData(this);
        renderShell();
    }

    @Override public void onResume() {
        super.onResume();
        if (language != null && (!UiText.language(this).equals(language)
                || !TransliterationDisplay.style(this).equals(translitStyle))) {
            savedY = scroll == null ? 0 : scroll.getScrollY();
            renderShell();
        }
    }

    @Override public void onSaveInstanceState(Bundle out) {
        out.putInt("section", activeSection);
        out.putBoolean("openedDirectly", openedDirectly);
        out.putString("focusStrokeId", focusStrokeId);
        out.putInt("scrollY", scroll == null ? 0 : scroll.getScrollY());
        super.onSaveInstanceState(out);
    }

    private void renderShell() {
        language = UiText.language(this);
        translitStyle = TransliterationDisplay.style(this);
        UiTheme.Palette c = UiTheme.colors(this);

        FrameLayout host = new FrameLayout(this);
        host.setBackgroundColor(c.BG);
        LinearLayout root = UiTheme.wrapResponsive(this, host);
        root.setPadding(dp(20), dp(10), dp(20), dp(10));
        setContentView(host);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topBar, new LinearLayout.LayoutParams(-1, dp(50)));
        ImageButton back = UiTheme.backButton(this, tr("返回", "Back"), this::handleBack);
        back.setPaddingRelative(0, 0, dp(16), 0);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        barTitle = new TextView(this);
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

        renderSection();
        if (savedY > 0 && focusRowView == null) {
            final int y = savedY;
            savedY = 0;
            scroll.post(() -> scroll.scrollTo(0, y));
        }
    }

    private String sectionTitle(int sec) {
        if (sec == TAB_STROKES) return tr("蒙古文基本笔画", "Basic Strokes");
        if (sec == TAB_SYMBOLS) return tr("词典符号与略语", "Symbols & Labels");
        if (sec == TAB_LOCATIVES) return tr("时位词派生表", "Locative Paradigms");
        return tr("词典附录", "Dictionary Appendix");
    }

    private void addEditorialHeading(String title, boolean first) {
        UiTheme.Palette c = UiTheme.colors(this);
        TextView h = new TextView(this);
        h.setText(title);
        h.setTextSize(15f);
        h.setTypeface(MEDIUM);
        h.setLetterSpacing(0.02f);
        h.setTextColor(c.INK);
        h.setPadding(0, first ? dp(8) : dp(22), 0, dp(7));
        body.addView(h, new LinearLayout.LayoutParams(-1, -2));

        View rule = new View(this);
        rule.setBackgroundColor(c.BORDER_STRONG);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(1));
        rlp.bottomMargin = dp(4);
        body.addView(rule, rlp);
    }

    private void addSubNote(String note) {
        UiTheme.Palette c = UiTheme.colors(this);
        TextView s = new TextView(this);
        s.setText(note);
        s.setTextSize(12.5f);
        s.setTextColor(c.INK_MUTED);
        s.setLineSpacing(0, 1.35f);
        s.setPadding(0, dp(4), 0, dp(10));
        body.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderSection() {
        barTitle.setText(sectionTitle(activeSection));
        body.removeAllViews();
        focusRowView = null;
        if (appendixData == null) {
            TextView err = new TextView(this);
            err.setText(tr("附录数据暂时无法读取。", "Could not load appendix data."));
            err.setTextSize(15);
            err.setTextColor(UiTheme.colors(this).INK_SECONDARY);
            body.addView(err);
            return;
        }
        try {
            if (activeSection == SECTION_INDEX) renderDirectory();
            else if (activeSection == TAB_STROKES) renderStrokes();
            else if (activeSection == TAB_SYMBOLS) renderSymbols();
            else renderLocatives();
        } catch (Exception e) {
            TextView err = new TextView(this);
            err.setText(tr("附录渲染异常。", "Failed to display appendix."));
            err.setTextSize(15);
            err.setTextColor(UiTheme.colors(this).INK_SECONDARY);
            body.addView(err);
        }
    }

    /** Scalable directory landing page: supports any number of future appendix modules cleanly. */
    private void renderDirectory() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        int strokeCount = appendixData.getJSONArray("strokes").length();
        int locCount = appendixData.getJSONArray("locatives").length();
        int abbrCount = appendixData.getJSONArray("symbols").length()
                + appendixData.getJSONArray("pos").length()
                + appendixData.getJSONArray("register").length()
                + appendixData.getJSONArray("domains").length();

        View topRule = new View(this);
        topRule.setBackgroundColor(c.BORDER_STRONG);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, dp(1));
        trLp.topMargin = dp(8);
        body.addView(topRule, trLp);

        addDirectoryRow(
            TAB_STROKES,
            tr("蒙古文基本笔画", "Basic Strokes"),
            tr("传统蒙文笔画名称、西里尔与音标及例字图解", "Stroke names, Cyrillic, IPA, and illustrated plates"),
            tr(strokeCount + " 项", String.valueOf(strokeCount))
        );
        body.addView(UiTheme.hairline(this));
        addDirectoryRow(
            TAB_SYMBOLS,
            tr("词典符号与略语", "Symbols & Labels"),
            tr("结构符号、词类、语体地区与学科略语速查", "Structural notation, POS, register, and domain tags"),
            tr(abbrCount + " 项", String.valueOf(abbrCount))
        );
        body.addView(UiTheme.hairline(this));
        addDirectoryRow(
            TAB_LOCATIVES,
            tr("时位词派生表", "Locative Paradigms"),
            tr("方位与时间词根派生对照，含转写、西里尔与音标", "Spatial & temporal root derivations with Cyrillic and IPA"),
            tr(locCount + " 组", String.valueOf(locCount))
        );
        body.addView(UiTheme.hairline(this));
    }

    private void addDirectoryRow(final int targetSection, String title, String subtitle, String badge) {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(16), 0, dp(16));
        row.setBackground(UiTheme.rippleGhost(this, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            activeSection = targetSection;
            focusStrokeId = null;
            renderSection();
            scroll.fling(0);
            scroll.scrollTo(0, 0);
        });

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPaddingRelative(0, 0, dp(12), 0);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16.5f);
        t.setTypeface(MEDIUM);
        t.setTextColor(c.INK);
        textCol.addView(t);

        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextSize(13f);
        sub.setLineSpacing(0, 1.32f);
        sub.setTextColor(c.INK_SECONDARY);
        sub.setPadding(0, dp(3), 0, 0);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

        TextView count = new TextView(this);
        count.setText(badge);
        count.setTextSize(12.5f);
        count.setTextColor(c.INK_MUTED);
        count.setPaddingRelative(0, 0, dp(6), 0);
        row.addView(count);

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron_right);
        chev.setColorFilter(c.INK_MUTED);
        row.addView(chev, new LinearLayout.LayoutParams(dp(16), dp(16)));

        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderStrokes() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addSubNote(tr("实心处为该笔画在例字中的位置", "Filled portions mark each stroke"));
        View topRule = new View(this);
        topRule.setBackgroundColor(c.BORDER_STRONG);
        body.addView(topRule, new LinearLayout.LayoutParams(-1, dp(1)));

        JSONArray strokes = appendixData.getJSONArray("strokes");
        for (int i = 0; i < strokes.length(); i++) {
            if (i > 0) body.addView(UiTheme.hairline(this));
            JSONObject s = strokes.getJSONObject(i);
            String sid = s.getString("id");
            boolean isFocus = sid.equals(focusStrokeId);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(isFocus ? dp(8) : 0, dp(12), isFocus ? dp(8) : 0, dp(12));
            if (isFocus) {
                row.setBackground(UiTheme.rounded(this, c.SURFACE_SUBTLE, 8));
                focusRowView = row;
            }
            final String entryId = s.optString("entry_id", "");
            if (!entryId.isEmpty()) {
                row.setClickable(true);
                row.setFocusable(true);
                if (!isFocus) row.setBackground(UiTheme.rippleGhost(this, 0));
                row.setOnClickListener(v -> openEntry(entryId));
            }

            // Left: index + upright Traditional Mongolian
            LinearLayout monCol = new LinearLayout(this);
            monCol.setOrientation(LinearLayout.VERTICAL);
            monCol.setGravity(Gravity.CENTER);
            TextView num = new TextView(this);
            num.setText(String.format("%02d", s.getInt("index")));
            num.setTextSize(10.5f);
            num.setTypeface(Typeface.MONOSPACE);
            num.setTextColor(c.INK_MUTED);
            num.setPadding(0, 0, 0, dp(3));
            monCol.addView(num);

            VerticalTextView vtv = VerticalTextView.createHeadRail(this, s.getString("mon"), 20, 102, 2, 2f, 4f, 0.34f)
                    .setInteractive(false)
                    .setCenterVertically(true);
            monCol.addView(vtv);
            row.addView(monCol, new LinearLayout.LayoutParams(dp(50), -2));

            // Middle: Chinese + Transliteration + Cyrillic & IPA + upright alias
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPaddingRelative(dp(10), 0, dp(10), 0);

            TextView title = new TextView(this);
            title.setText(language.equals("en") ? s.getString("en") + " · " + s.getString("zh") : s.getString("zh"));
            title.setTextSize(16f);
            title.setTypeface(MEDIUM);
            title.setTextColor(c.INK);
            info.addView(title);

            String rawTr = s.optString("tr", "");
            if (!rawTr.isEmpty()) {
                TextView trView = new TextView(this);
                trView.setText(TransliterationDisplay.format(this, rawTr));
                trView.setTextSize(13.5f);
                trView.setTypeface(UiTheme.serif(this));
                trView.setTextColor(c.INK_SECONDARY);
                trView.setPadding(0, dp(2), 0, 0);
                info.addView(trView);
            }

            String cyr = s.optString("cyr", "");
            String ipa = s.optString("ipa", "");
            if (!cyr.isEmpty() || !ipa.isEmpty()) {
                SpannableStringBuilder meta = new SpannableStringBuilder();
                if (!cyr.isEmpty()) {
                    meta.append(cyr);
                    meta.setSpan(new ForegroundColorSpan(c.INK_BODY), 0, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!cyr.isEmpty() && !ipa.isEmpty()) {
                    int sepStart = meta.length();
                    meta.append("  ·  ");
                    meta.setSpan(new ForegroundColorSpan(c.INK_MUTED), sepStart, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!ipa.isEmpty()) {
                    int ipaStart = meta.length();
                    meta.append(PronunciationDisplay.format(ipa));
                    meta.setSpan(new ForegroundColorSpan(c.INK_MUTED), ipaStart, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                TextView metaView = new TextView(this);
                metaView.setText(meta);
                metaView.setTextSize(12.5f);
                metaView.setLineSpacing(0, 1.25f);
                metaView.setPadding(0, dp(3), 0, 0);
                info.addView(metaView);
            }

            String alias = s.optString("alias", "");
            String aliasTr = s.optString("alias_tr", "");
            if (!alias.isEmpty() || !aliasTr.isEmpty()) {
                LinearLayout aliasRow = new LinearLayout(this);
                aliasRow.setOrientation(LinearLayout.HORIZONTAL);
                aliasRow.setGravity(Gravity.CENTER_VERTICAL);
                aliasRow.setPadding(0, dp(4), 0, 0);

                TextView aliasPrefix = new TextView(this);
                aliasPrefix.setText(tr("又名 ", "Alt "));
                aliasPrefix.setTextSize(11.5f);
                aliasPrefix.setTextColor(c.INK_MUTED);
                aliasRow.addView(aliasPrefix);

                if (!alias.isEmpty()) {
                    VerticalTextView aliasMon = VerticalTextView.createHeadRail(this, alias, 14, 54, 3, 1f, 3f, 0.3f)
                            .setInteractive(false)
                            .setCenterVertically(true);
                    aliasRow.addView(aliasMon);
                }

                if (!aliasTr.isEmpty()) {
                    TextView aliasTrView = new TextView(this);
                    aliasTrView.setText(TransliterationDisplay.format(this, aliasTr));
                    aliasTrView.setTextSize(12f);
                    aliasTrView.setTypeface(UiTheme.serif(this));
                    aliasTrView.setTextColor(c.INK_MUTED);
                    aliasTrView.setPaddingRelative(dp(6), 0, 0, 0);
                    aliasRow.addView(aliasTrView, new LinearLayout.LayoutParams(0, -2, 1));
                }
                info.addView(aliasRow, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

            // Right: clean monochrome stroke illustration
            String imgName = s.optString("image", "");
            if (!imgName.isEmpty()) {
                FrameLayout plate = new FrameLayout(this);
                plate.setBackground(UiTheme.rounded(this, c.SURFACE_SUBTLE, 8));
                plate.setPadding(dp(6), dp(6), dp(6), dp(6));
                plate.setMinimumHeight(dp(80));
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setAdjustViewBounds(true);
                Bitmap bmp = strokeBitmap(imgName);
                if (bmp != null) {
                    iv.setImageBitmap(bmp);
                    iv.setColorFilter(c.INK, PorterDuff.Mode.SRC_IN);
                }
                iv.setMaxWidth(dp(70));
                iv.setMaxHeight(dp(124));
                plate.addView(iv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                row.addView(plate, new LinearLayout.LayoutParams(dp(82), -2));
            }

            body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        if (focusRowView != null) {
            final View target = focusRowView;
            scroll.post(() -> {
                int y = target.getTop();
                View p = (View) target.getParent();
                while (p != null && p != body) {
                    y += p.getTop();
                    p = (View) p.getParent();
                }
                scroll.smoothScrollTo(0, Math.max(0, y - dp(24)));
            });
        }
    }

    private void renderSymbols() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);

        addEditorialHeading(tr("词典常用符号", "Dictionary Symbols"), true);
        JSONArray syms = appendixData.getJSONArray("symbols");
        for (int i = 0; i < syms.length(); i++) {
            if (i > 0) body.addView(UiTheme.hairline(this));
            JSONObject item = syms.getJSONObject(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));

            TextView tag = new TextView(this);
            tag.setText(item.getString("sym"));
            tag.setTextSize(14f);
            tag.setTypeface(MEDIUM);
            tag.setTextColor(c.INK);
            row.addView(tag, new LinearLayout.LayoutParams(dp(76), -2));

            TextView desc = new TextView(this);
            desc.setText(item.getString(language));
            desc.setTextSize(14f);
            desc.setLineSpacing(0, 1.35f);
            desc.setTextColor(c.INK_BODY);
            row.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        addAbbrGrid(tr("一、词类略语", "I. Part-of-Speech Labels"), appendixData.getJSONArray("pos"));
        addAbbrGrid(tr("二、语体与地区略语", "II. Register & Regional Labels"), appendixData.getJSONArray("register"));
        addAbbrGrid(tr("三、学科略语", "III. Domain & Subject Labels"), appendixData.getJSONArray("domains"));
    }

    private void addAbbrGrid(String title, JSONArray items) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addEditorialHeading(title, false);

        for (int i = 0; i < items.length(); i += 2) {
            if (i > 0) body.addView(UiTheme.hairline(this));
            LinearLayout pair = new LinearLayout(this);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            pair.setBaselineAligned(false);
            pair.addView(abbrCell(items.getJSONObject(i), false), new LinearLayout.LayoutParams(0, -2, 1));

            View vDiv = new View(this);
            vDiv.setBackgroundColor(c.HAIRLINE);
            pair.addView(vDiv, new LinearLayout.LayoutParams(dp(1), -1));

            if (i + 1 < items.length()) {
                pair.addView(abbrCell(items.getJSONObject(i + 1), true), new LinearLayout.LayoutParams(0, -2, 1));
            } else {
                pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            }
            body.addView(pair, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private LinearLayout abbrCell(JSONObject item, boolean rightCol) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(rightCol ? dp(12) : 0, dp(9), rightCol ? 0 : dp(10), dp(9));

        TextView tag = new TextView(this);
        tag.setText(item.getString("tag"));
        tag.setTextSize(13.5f);
        tag.setTypeface(MEDIUM);
        tag.setTextColor(c.INK);
        cell.addView(tag);

        TextView desc = new TextView(this);
        desc.setText(item.getString(language));
        desc.setTextSize(12.5f);
        desc.setLineSpacing(0, 1.3f);
        desc.setTextColor(c.INK_SECONDARY);
        desc.setPadding(0, dp(2), 0, 0);
        cell.addView(desc);
        return cell;
    }

    private void renderLocatives() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);

        JSONArray groups = appendixData.getJSONArray("locatives");
        for (int g = 0; g < groups.length(); g++) {
            JSONObject grp = groups.getJSONObject(g);
            String heading = language.equals("en")
                    ? grp.getString("root_en") + " · " + grp.getString("root_zh")
                    : grp.getString("root_zh");
            addEditorialHeading(heading, g == 0);

            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setBaselineAligned(false);

            JSONArray forms = grp.getJSONArray("forms");
            int colCount = 0;
            for (int f = 0; f < forms.length(); f++) {
                JSONObject form = forms.getJSONObject(f);
                String roleText = form.getString("role");
                String zhText = form.getString("zh");
                JSONArray words = form.getJSONArray("words");
                for (int w = 0; w < words.length(); w++) {
                    if (colCount > 0) {
                        View vDiv = new View(this);
                        vDiv.setBackgroundColor(c.HAIRLINE);
                        strip.addView(vDiv, new LinearLayout.LayoutParams(dp(1), -1));
                    }
                    colCount++;
                    JSONObject word = words.getJSONObject(w);
                    final String eid = word.getString("id");

                    LinearLayout col = new LinearLayout(this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setGravity(Gravity.CENTER_HORIZONTAL);
                    col.setMinimumWidth(dp(96));
                    col.setPadding(dp(10), dp(8), dp(10), dp(10));
                    col.setBackground(UiTheme.rippleGhost(this, 0));
                    col.setClickable(true);
                    col.setFocusable(true);
                    col.setOnClickListener(v -> openEntry(eid));

                    TextView role = new TextView(this);
                    role.setText(roleText);
                    role.setTextSize(10.5f);
                    role.setTextColor(c.INK_MUTED);
                    role.setGravity(Gravity.CENTER);
                    col.addView(role);

                    FrameLayout monBox = new FrameLayout(this);
                    VerticalTextView mv = VerticalTextView.createHeadRail(this, word.getString("mon"), 18, 76, 1, 1f, 2f, 0.3f)
                            .setInteractive(false)
                            .setCenterVertically(true);
                    monBox.addView(mv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                    LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-2, dp(80));
                    mbLp.setMargins(0, dp(4), 0, dp(5));
                    col.addView(monBox, mbLp);

                    TextView trLabel = new TextView(this);
                    trLabel.setText(TransliterationDisplay.format(this, word.getString("tr")));
                    trLabel.setTextSize(12.5f);
                    trLabel.setTypeface(UiTheme.serif(this));
                    trLabel.setTextColor(c.INK);
                    trLabel.setGravity(Gravity.CENTER);
                    trLabel.setSingleLine(true);
                    col.addView(trLabel);

                    String cyr = word.optString("cyr", "");
                    if (!cyr.isEmpty()) {
                        TextView cyrLabel = new TextView(this);
                        cyrLabel.setText(cyr);
                        cyrLabel.setTextSize(11.5f);
                        cyrLabel.setTextColor(c.INK_BODY);
                        cyrLabel.setGravity(Gravity.CENTER);
                        cyrLabel.setSingleLine(true);
                        cyrLabel.setPadding(0, dp(2), 0, 0);
                        col.addView(cyrLabel);
                    }

                    String ipa = word.optString("ipa", "");
                    if (!ipa.isEmpty()) {
                        TextView ipaLabel = new TextView(this);
                        ipaLabel.setText(PronunciationDisplay.format(ipa));
                        ipaLabel.setTextSize(11f);
                        ipaLabel.setTypeface(UiTheme.serif(this));
                        ipaLabel.setTextColor(c.INK_MUTED);
                        ipaLabel.setGravity(Gravity.CENTER);
                        ipaLabel.setSingleLine(true);
                        ipaLabel.setPadding(0, dp(1), 0, 0);
                        col.addView(ipaLabel);
                    }

                    TextView gloss = new TextView(this);
                    gloss.setText(zhText);
                    gloss.setTextSize(11.5f);
                    gloss.setTextColor(c.INK_SECONDARY);
                    gloss.setGravity(Gravity.CENTER);
                    gloss.setMaxLines(2);
                    gloss.setMaxWidth(dp(92));
                    gloss.setLineSpacing(0, 1.2f);
                    gloss.setPadding(0, dp(4), 0, 0);
                    col.addView(gloss);

                    strip.addView(col, new LinearLayout.LayoutParams(-2, -2));
                }
            }
            hs.addView(strip);
            body.addView(hs, new LinearLayout.LayoutParams(-1, -2));
            body.addView(UiTheme.hairline(this));
        }
    }
}

package org.example.mongoldictionary;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.*;

/** Swiss International Monochrome dictionary appendix: unified cards, exact back-stack return, and p.1574-1576 fidelity. */
public class AppendixActivity extends Activity {
    public static final String EXTRA_TAB = "tab";
    public static final String EXTRA_STROKE_ID = "stroke_id";
    public static final String EXTRA_SCROLL_Y = "scroll_y";
    public static final String EXTRA_OPENED_DIRECTLY = "opened_directly";
    public static final int SECTION_NONE = -2;
    public static final int SECTION_INDEX = -1;
    public static final int TAB_STROKES = 0;
    public static final int TAB_SYMBOLS = 1;
    public static final int TAB_LOCATIVES = 2;

    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
    static final String EXTRA_SELECTION = "appendix_selection";
    int selection;
    private LinearLayout pinned;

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

    Bitmap strokeBitmap(String imgName) {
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

    // Resolve against the displayed definition. Sense numbers and offsets can
    // change when the dictionary is revised, even when the entry ID is stable.
    static int[] strokeSense(Context context, int selection, String entryId, String definition) {
        JSONObject data = loadCachedData(context);
        JSONArray strokes = data == null ? null : data.optJSONArray("strokes");
        JSONObject stroke = strokes == null ? null : strokes.optJSONObject(selection);
        if (stroke == null || entryId == null || entryId.isEmpty()
                || !(entryId.equals(stroke.optString("entry_id"))
                || entryId.equals(stroke.optString("alias_entry_id")))) return null;
        Matcher m = STROKE_SENSE.matcher(definition);
        if (!m.find()) return null;
        String name = m.group(1);
        String label = stroke.optString("zh");
        if (!Arrays.asList(label.split("[（）、]")).contains(name)) return null;
        int[] range = {m.start(), m.end(1)};
        return m.find() ? null : range;
    }

    private static final Pattern STROKE_SENSE = Pattern.compile(
            "[①-⑳]?([\\p{IsHan}]+)[（(]蒙古文字母笔[画划]名称[。，]参见附录[）)]");

    static final String EXTRA_FORM = "locative_form";

    static int[] locativeSense(Context context, int groupIndex, int formIndex, JSONObject target) {
        JSONObject data = loadCachedData(context);
        JSONArray groups = data == null ? null : data.optJSONArray("locatives");
        JSONObject group = groups == null ? null : groups.optJSONObject(groupIndex);
        if (group == null) return null;
        JSONObject form = group.optJSONArray("forms").optJSONObject(formIndex);
        if (form == null) return null;
        JSONArray words = form.optJSONArray("words");
        for (int i=0; i<words.length(); i++) {
            JSONObject word = words.optJSONObject(i);
            if (word.optString("id").equals(target.optString("id"))
                    && word.optString("mon").equals(target.optString("mongolian")))
                return SenseTargets.locative(word.optJSONArray("focus"), ReferenceDefinitions.text(target));
        }
        return null;
    }

    void openEntry(String entryId, int formIndex) {
        if (entryId == null || entryId.isEmpty()) return;
        Intent intent = new Intent(this, MainActivity.class)
                .putExtra("open_entry_id", entryId)
                .putExtra(EXTRA_FORM, formIndex)
                .putExtra("return_appendix_tab", activeSection)
                .putExtra(EXTRA_SELECTION, selection)
                .putExtra("return_appendix_scroll", scroll == null ? 0 : scroll.getScrollY())
                .putExtra("return_appendix_direct", openedDirectly)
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
        selection = state == null ? getIntent().getIntExtra(EXTRA_SELECTION, 0)
                : state.getInt(EXTRA_SELECTION, 0);
        if (state != null) {
            activeSection = state.getInt("section", SECTION_INDEX);
            openedDirectly = state.getBoolean("openedDirectly", false);
            focusStrokeId = state.getString("focusStrokeId");
            savedY = state.getInt("scrollY", 0);
        } else {
            Intent in = getIntent();
            focusStrokeId = in.getStringExtra(EXTRA_STROKE_ID);
            savedY = in.getIntExtra(EXTRA_SCROLL_Y, 0);
            if (focusStrokeId != null && !focusStrokeId.isEmpty()) {
                activeSection = TAB_STROKES;
                openedDirectly = true;
            } else if (in.hasExtra(EXTRA_TAB)) {
                activeSection = in.getIntExtra(EXTRA_TAB, SECTION_INDEX);
                openedDirectly = in.hasExtra(EXTRA_OPENED_DIRECTLY)
                        ? in.getBooleanExtra(EXTRA_OPENED_DIRECTLY, false)
                        : activeSection != SECTION_INDEX;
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
        out.putInt(EXTRA_SELECTION, selection);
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
        root.setPadding(dp(18), dp(10), dp(18), dp(10));
        setContentView(host);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topBar, new LinearLayout.LayoutParams(-1, dp(52)));
        ImageButton back = UiTheme.backButton(this, tr("返回", "Back"), this::handleBack);
        back.setPaddingRelative(0, 0, dp(16), 0);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        barTitle = new TextView(this);
        barTitle.setTextSize(20f);
        barTitle.setTypeface(UiTheme.cjkBold(this));
        barTitle.setTextColor(c.INK);
        topBar.addView(barTitle, new LinearLayout.LayoutParams(0, -2, 1));

        pinned = new LinearLayout(this);
        pinned.setOrientation(LinearLayout.VERTICAL);
        root.addView(pinned, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(36));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        renderSection();
        if (savedY > 0) {
            final int y = savedY;
            savedY = 0;
            scroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    scroll.scrollTo(0, y);
                }
            });
        }
    }

    private String sectionTitle(int sec) {
        if (sec == TAB_STROKES) return tr("蒙古文基本笔画", "Basic Strokes");
        if (sec == TAB_SYMBOLS) return tr("词典符号与略语", "Symbols & Labels");
        if (sec == TAB_LOCATIVES) return tr("时位词", "Locatives");
        return tr("词典附录", "Dictionary Appendix");
    }

    private void renderSection() {
        barTitle.setText(sectionTitle(activeSection));
        body.removeAllViews();
        pinned.removeAllViews();
        if (appendixData == null) {
            TextView err = new TextView(this);
            err.setText(tr("附录数据暂时无法读取。", "Could not load appendix data."));
            err.setTextSize(15);
            err.setTypeface(UiTheme.cjk(this));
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
            err.setTypeface(UiTheme.cjk(this));
            err.setTextColor(UiTheme.colors(this).INK_SECONDARY);
            body.addView(err);
        }
    }

    /** Unified Swiss directory card matching Settings & Locatives surface geometry. */
    private void renderDirectory() {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, UiTheme.RADIUS_CARD));
        UiTheme.clipRounded(card, UiTheme.RADIUS_CARD);

        addDirectoryRow(card, TAB_STROKES, "ᠵᠢᠷᠤᠯᠭ᠎ᠠ",
                tr("名称与图例", "Names and illustrations"));
        card.addView(UiTheme.hairline(this));
        addDirectoryRow(card, TAB_SYMBOLS, "ᠲᠡᠮᠳᠡᠭ",
                tr("符号、词类、语体与地区、学科", "Notation, word classes, usage and fields"));
        card.addView(UiTheme.hairline(this));
        addDirectoryRow(card, TAB_LOCATIVES, "ᠪᠠᠢᠷᠢ",
                tr("方位、位置、时间、词缀", "Directions, space, time and suffixes"));

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = dp(8);
        body.addView(card, cLp);
    }

    private void addDirectoryRow(LinearLayout parent, int targetSection, String monEmblem, String subtitle) {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(18), dp(14), dp(18));
        row.setBackground(UiTheme.rippleGhost(this, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            activeSection = targetSection;
            selection = 0;
            focusStrokeId = null;
            renderSection();
            scroll.fling(0);
            scroll.scrollTo(0, 0);
        });

        FrameLayout emblemBox = new FrameLayout(this);
        VerticalTextView mv = VerticalTextView.createHeadRail(this, monEmblem, 19, 64, 1, 1f, 2f, 0.3f)
                .setInteractive(false)
                .setCenterVertically(true);
        emblemBox.addView(mv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(emblemBox, new LinearLayout.LayoutParams(dp(34), dp(66)));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPaddingRelative(dp(14), 0, dp(10), 0);

        TextView t = new TextView(this);
        t.setText(sectionTitle(targetSection));
        t.setIncludeFontPadding(false);
        t.setTextSize(18f);
        t.setTypeface(UiTheme.cjkBold(this));
        t.setTextColor(c.INK);
        t.setPadding(0, dp(2), 0, 0);
        textCol.addView(t);

        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setIncludeFontPadding(false);
        sub.setTextSize(13f);
        sub.setTypeface(UiTheme.cjk(this));
        sub.setLineSpacing(0, 1.35f);
        sub.setTextColor(c.INK_SECONDARY);
        sub.setPadding(0, dp(4), 0, 0);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron_right);
        chev.setColorFilter(c.INK_MUTED);
        row.addView(chev, new LinearLayout.LayoutParams(dp(16), dp(16)));

        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderStrokes() throws JSONException {
        JSONArray items = appendixData.getJSONArray("strokes");
        boolean jump = focusStrokeId != null && !focusStrokeId.isEmpty();
        if (jump) {
            for (int i = 0; i < items.length(); i++) {
                if (focusStrokeId.equals(items.getJSONObject(i).getString("id"))) selection = i;
            }
            focusStrokeId = null;
        }
        new StrokeGallery(this, scroll, pinned, body).show(items, jump);
    }

    private void renderSymbols() {
        new SymbolGuide(this, scroll, pinned, body).show(appendixData);
    }

    private void renderLocatives() throws JSONException {
        new LocativeExplorer(this, scroll, pinned, body).show(appendixData.getJSONArray("locatives"));
    }

    void renderRules() {
        try {
            addRules();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void addRules() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);

        JSONArray rules = appendixData.optJSONArray("locative_rules");
        if (rules != null && rules.length() > 0) {
            TextView heading = new TextView(this);
            heading.setText(tr("附加成分与变化规律", "Suffix Derivation Rules"));
            heading.setTextSize(17);
            heading.setTypeface(UiTheme.cjkBold(this));
            heading.setTextColor(c.INK);
            heading.setPadding(dp(2), dp(10), dp(2), dp(12));
            body.addView(heading);

            LinearLayout table = new LinearLayout(this);
            table.setOrientation(LinearLayout.VERTICAL);
            table.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, 12));
            UiTheme.clipRounded(table, 12);

            for (int rIdx = 0; rIdx < rules.length(); rIdx++) {
                if (rIdx > 0) table.addView(UiTheme.hairline(this));
                JSONObject cat = rules.getJSONObject(rIdx);

                TextView catHead = new TextView(this);
                catHead.setText(cat.getString("type_" + language));
                catHead.setTextSize(11.5f);
                catHead.setTypeface(SANS_MEDIUM);
                catHead.setLetterSpacing(0.06f);
                catHead.setTextColor(c.INK_SECONDARY);
                catHead.setBackgroundColor(c.SURFACE_SUBTLE);
                catHead.setPadding(dp(14), dp(8), dp(14), dp(8));
                table.addView(catHead, new LinearLayout.LayoutParams(-1, -2));
                table.addView(UiTheme.hairline(this));

                JSONArray rows = cat.getJSONArray("rows");
                for (int i = 0; i < rows.length(); i++) {
                    if (i > 0) table.addView(UiTheme.hairline(this));
                    JSONObject item = rows.getJSONObject(i);

                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(dp(58));
                    row.setPadding(dp(14), dp(10), dp(14), dp(10));

                    TextView role = new TextView(this);
                    role.setText(item.getString("role_" + language));
                    role.setTextSize(15.5f);
                    role.setTypeface(UiTheme.cjkBold(this));
                    role.setTextColor(c.INK);
                    row.addView(role, new LinearLayout.LayoutParams(dp(58), -2));

                    LinearLayout affixRow = new LinearLayout(this);
                    affixRow.setOrientation(LinearLayout.HORIZONTAL);
                    affixRow.setGravity(Gravity.CENTER_VERTICAL);
                    JSONArray affixes = item.getJSONArray("affixes");
                    for (int a = 0; a < affixes.length(); a++) {
                        VerticalTextView av = VerticalTextView.createHeadRail(this, affixes.getString(a), 22, 54, 1, 2f, 2f, 0.3f)
                                .setInteractive(false)
                                .setCenterVertically(true);
                        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, -2);
                        if (a > 0) aLp.setMarginStart(dp(8));
                        affixRow.addView(av, aLp);
                    }
                    row.addView(affixRow, new LinearLayout.LayoutParams(-2, -2));

                    TextView trView = new TextView(this);
                    trView.setText(TransliterationDisplay.format(this, item.getString("tr")));
                    trView.setTextSize(13.5f);
                    trView.setTypeface(UiTheme.serif(this));
                    trView.setTextColor(c.INK_SECONDARY);
                    trView.setGravity(Gravity.END);
                    trView.setPaddingRelative(dp(10), 0, 0, 0);
                    row.addView(trView, new LinearLayout.LayoutParams(0, -2, 1));

                    table.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
            }
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
            tLp.topMargin = dp(4);
            body.addView(table, tLp);
        }
    }
}

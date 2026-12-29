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
import android.view.ViewTreeObserver;
import android.widget.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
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
                .putExtra("return_appendix_tab", activeSection)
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

        scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(36));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        renderSection();
        if (savedY > 0 && focusRowView == null) {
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
        if (sec == TAB_LOCATIVES) return tr("时位词派生表", "Locative Paradigms");
        return tr("词典附录", "Dictionary Appendix");
    }

    private void addEditorialHeading(String title, String trailingMeta, boolean first) {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.BOTTOM);
        header.setPadding(dp(2), first ? dp(8) : dp(26), dp(2), dp(8));

        TextView h = new TextView(this);
        h.setText(title);
        h.setTextSize(17f);
        h.setTypeface(UiTheme.cjkBold(this));
        h.setTextColor(c.INK);
        header.addView(h, new LinearLayout.LayoutParams(0, -2, 1));

        if (trailingMeta != null && !trailingMeta.isEmpty()) {
            TextView m = new TextView(this);
            m.setText(trailingMeta);
            m.setTextSize(11.5f);
            m.setTypeface(Typeface.MONOSPACE);
            m.setTextColor(c.INK_MUTED);
            m.setPaddingRelative(dp(8), 0, 0, dp(2));
            header.addView(m);
        }
        body.addView(header, new LinearLayout.LayoutParams(-1, -2));

        View rule = UiTheme.rule(this, 1.5f, c.BORDER_STRONG);
        ((LinearLayout.LayoutParams) rule.getLayoutParams()).bottomMargin = dp(8);
        body.addView(rule);
    }

    private void renderSection() {
        barTitle.setText(sectionTitle(activeSection));
        body.removeAllViews();
        focusRowView = null;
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
    private void renderDirectory() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        int strokeCount = appendixData.getJSONArray("strokes").length();
        int locCount = appendixData.getJSONArray("locatives").length();
        int abbrCount = appendixData.getJSONArray("symbols").length()
                + appendixData.getJSONArray("pos").length()
                + appendixData.getJSONArray("register").length()
                + appendixData.getJSONArray("domains").length();

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, UiTheme.RADIUS_CARD));
        UiTheme.clipRounded(card, UiTheme.RADIUS_CARD);

        addDirectoryRow(card, TAB_STROKES, "01", "ᠵᠢᠷᠤᠯᠭ᠎ᠠ",
                tr("蒙古文基本笔画", "Basic Strokes"),
                tr("34 项传统蒙文笔画名称、西里尔与音标", "34 traditional stroke names, Cyrillic and IPA"),
                String.valueOf(strokeCount));
        card.addView(UiTheme.hairline(this));
        addDirectoryRow(card, TAB_SYMBOLS, "02", "ᠲᠡᠮᠳᠡᠭ",
                tr("词典符号与略语", "Symbols & Labels"),
                tr("结构符号、词类、语体地区与学科略语", "Notation, POS, register, and domain tags"),
                String.valueOf(abbrCount));
        card.addView(UiTheme.hairline(this));
        addDirectoryRow(card, TAB_LOCATIVES, "03", "ᠪᠠᠢᠷᠢ",
                tr("时位词派生表", "Locative Paradigms"),
                tr("词缀变化规律与方位时间词根派生矩阵", "Suffix rules & spatial/temporal derivation matrix"),
                String.valueOf(locCount));

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = dp(8);
        body.addView(card, cLp);
    }

    private void addDirectoryRow(LinearLayout parent, final int targetSection, String indexCode, String monEmblem,
                                 String title, String subtitle, String countText) {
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

        View vDiv = new View(this);
        vDiv.setBackgroundColor(c.HAIRLINE);
        LinearLayout.LayoutParams vdLp = new LinearLayout.LayoutParams(dp(1), dp(46));
        vdLp.setMargins(dp(10), 0, dp(14), 0);
        row.addView(vDiv, vdLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPaddingRelative(0, 0, dp(10), 0);

        TextView idx = new TextView(this);
        idx.setText(indexCode);
        idx.setTextSize(11f);
        idx.setTypeface(Typeface.MONOSPACE);
        idx.setLetterSpacing(0.08f);
        idx.setTextColor(c.INK_MUTED);
        textCol.addView(idx);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(18f);
        t.setTypeface(UiTheme.cjkBold(this));
        t.setTextColor(c.INK);
        t.setPadding(0, dp(2), 0, 0);
        textCol.addView(t);

        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextSize(13f);
        sub.setTypeface(UiTheme.cjk(this));
        sub.setLineSpacing(0, 1.35f);
        sub.setTextColor(c.INK_SECONDARY);
        sub.setPadding(0, dp(4), 0, 0);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

        TextView count = new TextView(this);
        count.setText(countText);
        count.setTextSize(12.5f);
        count.setTypeface(Typeface.MONOSPACE);
        count.setTextColor(c.INK_MUTED);
        count.setPaddingRelative(0, 0, dp(6), 0);
        row.addView(count);

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron_right);
        chev.setColorFilter(c.INK_MUTED);
        row.addView(chev, new LinearLayout.LayoutParams(dp(16), dp(16)));

        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Unified full-width Swiss stroke cards: natural left-to-right editorial text | open right Mongolian + diagram. */
    private void renderStrokes() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        JSONArray strokes = appendixData.getJSONArray("strokes");

        for (int i = 0; i < strokes.length(); i++) {
            JSONObject s = strokes.getJSONObject(i);
            String sid = s.getString("id");
            boolean isFocus = sid.equals(focusStrokeId);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(isFocus
                    ? UiTheme.cardStroke(this, c.SURFACE, c.BORDER_STRONG, 1.8f, UiTheme.RADIUS_CARD)
                    : UiTheme.card(this, c.SURFACE, c.BORDER, UiTheme.RADIUS_CARD));
            UiTheme.clipRounded(card, UiTheme.RADIUS_CARD);
            if (isFocus) focusRowView = card;

            LinearLayout mainRow = new LinearLayout(this);
            mainRow.setOrientation(LinearLayout.HORIZONTAL);
            mainRow.setGravity(Gravity.CENTER_VERTICAL);
            mainRow.setPadding(dp(16), dp(14), dp(14), dp(14));
            final String entryId = s.optString("entry_id", "");
            if (!entryId.isEmpty()) {
                mainRow.setBackground(UiTheme.rippleGhost(this, 0));
                mainRow.setClickable(true);
                mainRow.setFocusable(true);
                mainRow.setOnClickListener(v -> openEntry(entryId));
            }

            // Left: calm editorial text block (index + title on top row -> translit -> Cyrillic · IPA)
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPaddingRelative(0, 0, dp(12), 0);

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView num = new TextView(this);
            num.setText(String.format("%02d", s.getInt("index")));
            num.setTextSize(11.5f);
            num.setTypeface(Typeface.MONOSPACE);
            num.setTextColor(c.INK_MUTED);
            num.setPaddingRelative(0, dp(1), dp(8), 0);
            titleRow.addView(num);

            TextView title = new TextView(this);
            title.setText(language.equals("en") ? s.getString("en") : s.getString("zh"));
            title.setTextSize(18.5f);
            title.setTypeface(UiTheme.cjkBold(this));
            title.setTextColor(c.INK);
            titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            info.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));

            if (language.equals("en")) {
                TextView zhSub = new TextView(this);
                zhSub.setText(s.getString("zh"));
                zhSub.setTextSize(13.5f);
                zhSub.setTypeface(UiTheme.cjk(this));
                zhSub.setTextColor(c.INK_SECONDARY);
                zhSub.setPadding(0, dp(2), 0, 0);
                info.addView(zhSub);
            }

            String rawTr = s.optString("tr", "");
            if (!rawTr.isEmpty()) {
                TextView trView = new TextView(this);
                trView.setText(TransliterationDisplay.format(this, rawTr));
                trView.setTextSize(15.5f);
                trView.setTypeface(UiTheme.serif(this));
                trView.setTextColor(c.INK_BODY);
                trView.setPadding(0, dp(5), 0, 0);
                info.addView(trView);
            }

            String cyr = s.optString("cyr", "");
            String ipa = s.optString("ipa", "");
            if (!cyr.isEmpty() || !ipa.isEmpty()) {
                SpannableStringBuilder meta = new SpannableStringBuilder();
                if (!cyr.isEmpty()) {
                    meta.append(cyr);
                    meta.setSpan(new ForegroundColorSpan(c.INK_SECONDARY), 0, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!cyr.isEmpty() && !ipa.isEmpty()) {
                    int sepStart = meta.length();
                    meta.append("  ·  ");
                    meta.setSpan(new ForegroundColorSpan(c.INK_FAINT), sepStart, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (!ipa.isEmpty()) {
                    int ipaStart = meta.length();
                    meta.append(PronunciationDisplay.format(ipa));
                    meta.setSpan(new ForegroundColorSpan(c.INK_MUTED), ipaStart, meta.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                TextView metaView = new TextView(this);
                metaView.setText(meta);
                metaView.setTextSize(13.5f);
                metaView.setTypeface(UiTheme.serif(this));
                metaView.setLineSpacing(0, 1.25f);
                metaView.setPadding(0, dp(3), 0, 0);
                info.addView(metaView);
            }
            mainRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

            // Right: open unboxed vertical Mongolian word + hairline + subtle diagram directly on card surface
            LinearLayout rightVisual = new LinearLayout(this);
            rightVisual.setOrientation(LinearLayout.HORIZONTAL);
            rightVisual.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout monSlot = new FrameLayout(this);
            VerticalTextView vtv = VerticalTextView.createHeadRail(this, s.getString("mon"), 21, 92, 2, 2f, 4f, 0.34f)
                    .setInteractive(false)
                    .setCenterVertically(true);
            monSlot.addView(vtv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            rightVisual.addView(monSlot, new LinearLayout.LayoutParams(dp(44), -2));

            String imgName = s.optString("image", "");
            if (!imgName.isEmpty()) {
                View plateDiv = new View(this);
                plateDiv.setBackgroundColor(c.HAIRLINE);
                LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(dp(1), dp(62));
                pdLp.setMargins(dp(8), 0, dp(8), 0);
                rightVisual.addView(plateDiv, pdLp);

                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setAdjustViewBounds(true);
                Bitmap bmp = strokeBitmap(imgName);
                if (bmp != null) {
                    iv.setImageBitmap(bmp);
                    iv.setColorFilter(c.INK, PorterDuff.Mode.SRC_IN);
                    iv.setAlpha(0.86f);
                }
                iv.setMaxWidth(dp(48));
                iv.setMaxHeight(dp(84));
                rightVisual.addView(iv, new LinearLayout.LayoutParams(dp(46), dp(84)));
            }

            mainRow.addView(rightVisual, new LinearLayout.LayoutParams(-2, -2));
            card.addView(mainRow, new LinearLayout.LayoutParams(-1, -2));

            // Optional alias footer: independently clickable to the alias dictionary entry
            String alias = s.optString("alias", "");
            String aliasTr = s.optString("alias_tr", "");
            final String aliasEntryId = s.optString("alias_entry_id", "");
            if (!alias.isEmpty() || !aliasTr.isEmpty()) {
                View subRule = UiTheme.hairline(this);
                ((LinearLayout.LayoutParams) subRule.getLayoutParams()).setMarginStart(dp(16));
                card.addView(subRule);

                LinearLayout aliasBand = new LinearLayout(this);
                aliasBand.setOrientation(LinearLayout.HORIZONTAL);
                aliasBand.setGravity(Gravity.CENTER_VERTICAL);
                aliasBand.setPadding(dp(16), dp(10), dp(14), dp(10));
                if (!aliasEntryId.isEmpty()) {
                    aliasBand.setBackground(UiTheme.rippleGhost(this, 0));
                    aliasBand.setClickable(true);
                    aliasBand.setFocusable(true);
                    aliasBand.setOnClickListener(v -> openEntry(aliasEntryId));
                }

                TextView aliasLabel = new TextView(this);
                aliasLabel.setText(tr("又名", "Alt"));
                aliasLabel.setTextSize(12f);
                aliasLabel.setTypeface(UiTheme.cjk(this));
                aliasLabel.setTextColor(c.INK_MUTED);
                aliasLabel.setPaddingRelative(0, 0, dp(10), 0);
                aliasBand.addView(aliasLabel);

                if (!aliasTr.isEmpty()) {
                    TextView aliasTrView = new TextView(this);
                    aliasTrView.setText(TransliterationDisplay.format(this, aliasTr));
                    aliasTrView.setTextSize(13.5f);
                    aliasTrView.setTypeface(UiTheme.serif(this));
                    aliasTrView.setTextColor(c.INK_BODY);
                    aliasTrView.setLineSpacing(0, 1.25f);
                    aliasBand.addView(aliasTrView, new LinearLayout.LayoutParams(0, -2, 1));
                } else {
                    aliasBand.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
                }

                if (!alias.isEmpty()) {
                    VerticalTextView aliasMon = VerticalTextView.createHeadRail(this, alias, 14, 48, 3, 2f, 3f, 0.3f)
                            .setInteractive(false)
                            .setCenterVertically(true);
                    LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(-2, -2);
                    amLp.setMarginStart(dp(8));
                    aliasBand.addView(aliasMon, amLp);
                }

                if (!aliasEntryId.isEmpty()) {
                    ImageView chev = new ImageView(this);
                    chev.setImageResource(R.drawable.ic_chevron_right);
                    chev.setColorFilter(c.INK_MUTED);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(14), dp(14));
                    cLp.setMarginStart(dp(6));
                    aliasBand.addView(chev, cLp);
                }
                card.addView(aliasBand, new LinearLayout.LayoutParams(-1, -2));
            }

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
            cardLp.topMargin = dp(i == 0 ? 6 : 9);
            body.addView(card, cardLp);
        }

        if (focusRowView != null) {
            final View target = focusRowView;
            scroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    int y = target.getTop();
                    View p = (View) target.getParent();
                    while (p != null && p != body) {
                        y += p.getTop();
                        p = (View) p.getParent();
                    }
                    scroll.scrollTo(0, Math.max(0, y - dp(16)));
                }
            });
        }
    }

    private void renderSymbols() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);

        JSONArray syms = appendixData.getJSONArray("symbols");
        addEditorialHeading(tr("词典常用符号", "Dictionary Symbols"), String.valueOf(syms.length()), true);
        LinearLayout symCard = new LinearLayout(this);
        symCard.setOrientation(LinearLayout.VERTICAL);
        symCard.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, 12));
        UiTheme.clipRounded(symCard, 12);
        for (int i = 0; i < syms.length(); i++) {
            if (i > 0) symCard.addView(UiTheme.hairline(this));
            JSONObject item = syms.getJSONObject(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView tag = new TextView(this);
            tag.setText(item.getString("sym"));
            tag.setTextSize(15.5f);
            tag.setTypeface(UiTheme.cjkBold(this));
            tag.setTextColor(c.INK);
            row.addView(tag, new LinearLayout.LayoutParams(dp(68), -2));

            TextView desc = new TextView(this);
            desc.setText(item.getString(language));
            desc.setTextSize(14.5f);
            desc.setTypeface(UiTheme.cjk(this));
            desc.setLineSpacing(0, 1.45f);
            desc.setTextColor(c.INK_BODY);
            row.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
            symCard.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        body.addView(symCard, new LinearLayout.LayoutParams(-1, -2));

        addAbbrGrid(tr("一、词类略语", "I. Part-of-Speech Labels"), appendixData.getJSONArray("pos"));
        addAbbrGrid(tr("二、语体与地区略语", "II. Register & Regional Labels"), appendixData.getJSONArray("register"));
        addAbbrGrid(tr("三、学科略语", "III. Domain & Subject Labels"), appendixData.getJSONArray("domains"));
    }

    private void addAbbrGrid(String title, JSONArray items) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        addEditorialHeading(title, String.valueOf(items.length()), false);

        LinearLayout gridCard = new LinearLayout(this);
        gridCard.setOrientation(LinearLayout.VERTICAL);
        gridCard.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, 12));
        UiTheme.clipRounded(gridCard, 12);

        for (int i = 0; i < items.length(); i += 2) {
            if (i > 0) gridCard.addView(UiTheme.hairline(this));
            LinearLayout pair = new LinearLayout(this);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            pair.setBaselineAligned(false);
            pair.addView(abbrCell(items.getJSONObject(i)), new LinearLayout.LayoutParams(0, -2, 1));

            View vDiv = new View(this);
            vDiv.setBackgroundColor(c.HAIRLINE);
            pair.addView(vDiv, new LinearLayout.LayoutParams(dp(1), -1));

            if (i + 1 < items.length()) {
                pair.addView(abbrCell(items.getJSONObject(i + 1)), new LinearLayout.LayoutParams(0, -2, 1));
            } else {
                pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            }
            gridCard.addView(pair, new LinearLayout.LayoutParams(-1, -2));
        }
        body.addView(gridCard, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout abbrCell(JSONObject item) throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(dp(14), dp(12), dp(12), dp(12));

        TextView tag = new TextView(this);
        tag.setText(item.getString("tag"));
        tag.setTextSize(14.5f);
        tag.setTypeface(UiTheme.cjkBold(this));
        tag.setTextColor(c.INK);
        cell.addView(tag);

        TextView desc = new TextView(this);
        desc.setText(item.getString(language));
        desc.setTextSize(13f);
        desc.setTypeface(UiTheme.cjk(this));
        desc.setLineSpacing(0, 1.38f);
        desc.setTextColor(c.INK_SECONDARY);
        desc.setPadding(0, dp(3), 0, 0);
        cell.addView(desc);
        return cell;
    }

    /** Breathing Swiss architectural paradigm matrix: p.1574 Mongolian affix rules -> 14 root paradigm cards. */
    private void renderLocatives() throws JSONException {
        UiTheme.Palette c = UiTheme.colors(this);

        JSONArray rules = appendixData.optJSONArray("locative_rules");
        if (rules != null && rules.length() > 0) {
            addEditorialHeading(tr("附加成分与变化规律", "Suffix Derivation Rules"), "06", true);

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

        JSONArray groups = appendixData.getJSONArray("locatives");
        for (int g = 0; g < groups.length(); g++) {
            JSONObject grp = groups.getJSONObject(g);
            JSONArray forms = grp.getJSONArray("forms");
            int totalWords = 0;
            for (int f = 0; f < forms.length(); f++) totalWords += forms.getJSONObject(f).getJSONArray("words").length();
            String heading = language.equals("en")
                    ? grp.getString("root_en") + " · " + grp.getString("root_zh")
                    : grp.getString("root_zh");
            addEditorialHeading(heading, String.format("%02d", totalWords), g == 0 && (rules == null || rules.length() == 0));

            FrameLayout sheetFrame = new FrameLayout(this);
            sheetFrame.setBackground(UiTheme.card(this, c.SURFACE, c.BORDER, 12));
            UiTheme.clipRounded(sheetFrame, 12);

            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setBaselineAligned(false);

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
                    col.setMinimumWidth(dp(118));
                    col.setPadding(dp(13), dp(14), dp(13), dp(14));
                    col.setBackground(UiTheme.rippleGhost(this, 0));
                    col.setClickable(true);
                    col.setFocusable(true);
                    col.setOnClickListener(v -> openEntry(eid));

                    TextView role = new TextView(this);
                    role.setText(roleText);
                    role.setTextSize(11f);
                    role.setTypeface(SANS_MEDIUM);
                    role.setLetterSpacing(0.04f);
                    role.setTextColor(c.INK_MUTED);
                    role.setGravity(Gravity.CENTER);
                    col.addView(role);

                    FrameLayout monBox = new FrameLayout(this);
                    VerticalTextView mv = VerticalTextView.createHeadRail(this, word.getString("mon"), 21, 94, 1, 2f, 2f, 0.3f)
                            .setInteractive(false)
                            .setCenterVertically(true);
                    monBox.addView(mv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                    LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-2, dp(98));
                    mbLp.setMargins(0, dp(8), 0, dp(8));
                    col.addView(monBox, mbLp);

                    TextView gloss = new TextView(this);
                    gloss.setText(zhText);
                    gloss.setTextSize(14f);
                    gloss.setTypeface(UiTheme.cjkBold(this));
                    gloss.setTextColor(c.INK);
                    gloss.setGravity(Gravity.CENTER);
                    gloss.setMaxLines(2);
                    gloss.setMaxWidth(dp(104));
                    gloss.setLineSpacing(0, 1.24f);
                    col.addView(gloss);

                    View microRule = new View(this);
                    microRule.setBackgroundColor(c.HAIRLINE);
                    LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(dp(20), dp(1));
                    mrLp.setMargins(0, dp(8), 0, dp(7));
                    col.addView(microRule, mrLp);

                    TextView trLabel = new TextView(this);
                    trLabel.setText(TransliterationDisplay.format(this, word.getString("tr")));
                    trLabel.setTextSize(13.5f);
                    trLabel.setTypeface(UiTheme.serif(this));
                    trLabel.setTextColor(c.INK_BODY);
                    trLabel.setGravity(Gravity.CENTER);
                    trLabel.setSingleLine(true);
                    col.addView(trLabel);

                    String cyr = word.optString("cyr", "");
                    if (!cyr.isEmpty()) {
                        TextView cyrLabel = new TextView(this);
                        cyrLabel.setText(cyr);
                        cyrLabel.setTextSize(13f);
                        cyrLabel.setTypeface(UiTheme.serif(this));
                        cyrLabel.setTextColor(c.INK_SECONDARY);
                        cyrLabel.setGravity(Gravity.CENTER);
                        cyrLabel.setSingleLine(true);
                        cyrLabel.setPadding(0, dp(2), 0, 0);
                        col.addView(cyrLabel);
                    }

                    String ipa = word.optString("ipa", "");
                    if (!ipa.isEmpty()) {
                        TextView ipaLabel = new TextView(this);
                        ipaLabel.setText(PronunciationDisplay.format(ipa));
                        ipaLabel.setTextSize(11.5f);
                        ipaLabel.setTypeface(UiTheme.serif(this));
                        ipaLabel.setTextColor(c.INK_MUTED);
                        ipaLabel.setGravity(Gravity.CENTER);
                        ipaLabel.setSingleLine(true);
                        ipaLabel.setPadding(0, dp(2), 0, 0);
                        col.addView(ipaLabel);
                    }

                    strip.addView(col, new LinearLayout.LayoutParams(-2, -2));
                }
            }
            hs.addView(strip);
            sheetFrame.addView(hs, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams sfLp = new LinearLayout.LayoutParams(-1, -2);
            sfLp.topMargin = dp(4);
            body.addView(sheetFrame, sfLp);
        }
    }
}

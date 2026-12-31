package org.example.mongoldictionary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import android.view.MotionEvent;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** High-speed vertical Mongolian + CJK view with kinsoku line-breaking, vertical punctuation, and editorial accents. */
public final class VerticalTextView extends View {
    private static final String OPEN_BRACKETS = "(（〔【〈《「『“‘［｛";
    private static final String CLOSE_BRACKETS = ")）〕】〉》」』”’］｝";
    private static final String NO_COL_START = "，、。：；！？)）〕】〉》」』”’］｝,.;:!?";
    private static final String PAUSE_PUNCT = "，、。";
    private static final String VERT_PAUSE =  "︐︑︒";
    private static final String UPRIGHT_PUNCT = "：；！？◇";
    private final float mongolSpineShift;
    private final boolean highlightSyntax;

    private final TextPaint paint;
    private final TextPaint mongolPaint;
    private final TextPaint circlePaint;
    private final Paint ipaMarkerPaint;
    private final Rect drawClip = new Rect();
    private final float textSizePx;
    private final float baselineOffset;
    private final float uprightHeight;
    final String source;
    private float downX, downY;
    private boolean dismissing;
    private VerticalSelection selection;
    final List<Piece> pieces = new ArrayList<>();
    private final float inset, gap;
    private float contentWidth, contentHeight;
    private float maxColumnBottom;
    private float minTrimHeight;
    private boolean centerVertically;
    private boolean interactive = true;
    private final boolean useVertPunct;
    private int highlightStart = -1, highlightEnd = -1;
    private int[] extraHighlights;
    private Paint searchHighlightPaint;
    private static final class InlineLink {
        final Runnable action;
        InlineLink(Runnable action) { this.action = action; }
    }
    private boolean hasInlineLinks;
    private InlineLink tappedLink;
    private Paint linkLinePaint;

    static final class Piece {
        final String text;
        final String display;
        final boolean sideways;
        final boolean isCircled;
        final String mongolianMark;
        final Layout layout;
        final float advance, breadth;
        final float drawDx, drawDy; // Offset from (x, y) to drawText origin for upright glyphs
        final int color;
        final boolean bold;
        float x, y;
        int start;
        String ipa;
        InlineLink drawnLink;
        InlineLink hitLink;

        Piece(Context context, String text, String glyphs, String mongolianMark, float markShift, boolean sideways, TextPaint paint, TextPaint mongolPaint, TextPaint circlePaint,
              float uprightHeight, float baselineOffset, float circleUprightH, float circleBaseline, float textSizePx, int color, boolean bold, boolean useVertPunct) {
            this.text = text;
            this.sideways = sideways;
            this.mongolianMark = mongolianMark;
            this.isCircled = !sideways && !glyphs.isEmpty() && DictionaryFont.isCircledSense(glyphs.codePointAt(0));
            this.color = color;
            this.bold = bold;
            this.display = toVerticalGlyph(glyphs, useVertPunct);

            if (isCircled) {
                this.layout = null;
                this.advance = circleUprightH;
                this.breadth = Math.max(1f, circlePaint.measureText(this.display));
                this.drawDx = 0f;
                this.drawDy = circleBaseline;
            } else if (mongolianMark != null) {
                // The dot is on the right in this font. A quarter turn puts it below the stem.
                // Ink extends past the font advance, so position by the rotated bounds.
                this.layout = null;
                Rect ink = new Rect();
                mongolPaint.getTextBounds(mongolianMark, 0, 1, ink);
                this.advance = Math.max(0.68f * uprightHeight, ink.width() + 0.24f * textSizePx);
                this.breadth = textSizePx;
                this.drawDx = advance * 0.5f - ink.exactCenterX();
                this.drawDy = -breadth * 0.5f - ink.exactCenterY() - markShift;
            } else if (!sideways) {
                this.layout = null;
                float w = Math.max(1f, paint.measureText(this.display));
                Rect b = new Rect();
                paint.getTextBounds(this.display, 0, this.display.length(), b);
                boolean hasInk = b.height() > 0 && b.width() > 0;

                if (text.length() == 1 && OPEN_BRACKETS.indexOf(text.charAt(0)) >= 0 && hasInk) {
                    // Trim top empty space of vertical opening brackets (︹ ︵ ︿) so col-1 aligns flush at top.
                    float pad = 0.14f * textSizePx;
                    this.advance = b.height() + pad;
                    this.breadth = w;
                    this.drawDx = 0f;
                    this.drawDy = -b.top + pad * 0.35f;
                } else if (text.length() == 1 && CLOSE_BRACKETS.indexOf(text.charAt(0)) >= 0 && hasInk) {
                    // Trim bottom empty space of vertical closing brackets (︺ ︶ ﹀) so tags stay compact.
                    float pad = 0.16f * textSizePx;
                    this.advance = b.height() + pad;
                    this.breadth = w;
                    this.drawDx = 0f;
                    this.drawDy = -b.top + pad * 0.25f;
                } else if (text.length() == 1 && PAUSE_PUNCT.indexOf(text.charAt(0)) >= 0 && hasInk) {
                    if (useVertPunct) {
                        // Native vertical pause form (︐ ︑ ︒): authentic upper-right placement, compact bottom.
                        float inkBottomFromTop = baselineOffset + b.bottom;
                        float pad = 0.18f * textSizePx;
                        this.advance = Math.max(0.54f * uprightHeight, Math.min(uprightHeight, inkBottomFromTop + pad));
                        this.breadth = w;
                        this.drawDx = 0f;
                        this.drawDy = baselineOffset;
                    } else {
                        this.advance = 0.56f * uprightHeight;
                        this.breadth = w;
                        this.drawDx = Math.max(0f, 0.44f * w - b.left);
                        this.drawDy = -b.top + 0.08f * textSizePx;
                    }
                } else if (display.length() == 1 && UPRIGHT_PUNCT.indexOf(display.charAt(0)) >= 0 && hasInk) {
                    // Center the visible ink of the displayed punctuation.
                    float pad = (display.equals("◇") ? 0.4f : 0.24f) * textSizePx;
                    this.advance = Math.max(0.68f * uprightHeight, b.height() + pad);
                    this.breadth = w;
                    this.drawDx = (w - b.width()) * 0.5f - b.left;
                    this.drawDy = (this.advance - b.height()) * 0.5f - b.top;
                } else {
                    this.advance = uprightHeight;
                    this.breadth = w;
                    this.drawDx = 0f;
                    this.drawDy = baselineOffset;
                }
            } else {
                boolean pureMongol = mongolian(this.display);
                TextPaint activePaint = pureMongol ? mongolPaint : paint;
                CharSequence styled = pureMongol ? this.display : DictionaryFont.apply(context, this.display);
                int width = Math.max(1, (int) Math.ceil(Layout.getDesiredWidth(styled, activePaint)) + 1);
                StaticLayout sl = StaticLayout.Builder.obtain(styled, 0, styled.length(), activePaint, width)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setIncludePad(false)
                        .build();
                this.layout = sl;
                this.advance = width;
                this.breadth = sl.getHeight();
                this.drawDx = 0f;
                this.drawDy = 0f;
            }
        }
    }

    public VerticalTextView(Context context, String text, int sizeSp, int heightDp) {
        this(context, text, sizeSp, heightDp, false);
    }

    public VerticalTextView(Context context, String text, int sizeSp, int heightDp, boolean highlightSyntax) {
        this(context, text, sizeSp, heightDp, highlightSyntax, 12f, highlightSyntax ? 13.5f : 10f, 0, 0f);
    }

    /** Creates a compact, balanced-column vertical Mongolian rail for list and detail headers. */
    static VerticalTextView createHeadRail(Context context, String text, int sizeSp, int maxHeightDp, int maxCols, float insetDp, float gapDp, float wordGapRatio) {
        return new VerticalTextView(context, text, sizeSp, Math.round(maxHeightDp), false, insetDp, gapDp, maxCols, wordGapRatio);
    }

    private VerticalTextView(Context context, String text, int sizeSp, int heightDp, boolean highlightSyntax,
                             float insetDp, float gapDp, int balancedMaxCols, float customWordGapRatio) {
        super(context);
        this.highlightSyntax = highlightSyntax;
        source = text;
        textSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, getResources().getDisplayMetrics());
        paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTypeface(UiTheme.cjk(context));
        paint.setTextSize(textSizePx);
        paint.setColor(UiTheme.colors(getContext()).INK);

        mongolPaint = new TextPaint(paint);
        mongolPaint.setTypeface(DictionaryFont.get(context));
        Paint.FontMetrics mFm = mongolPaint.getFontMetrics();
        mongolSpineShift = Math.max(0f, (-mFm.ascent - mFm.descent) * 0.14f);

        circlePaint = new TextPaint(paint);
        circlePaint.setTypeface(DictionaryFont.circled(context));
        Paint.FontMetrics cFm = circlePaint.getFontMetrics();
        float circleBaseline = -cFm.ascent;
        float circleUprightH = Math.max(textSizePx, cFm.descent - cFm.ascent);

        // Calibrated to Source Han Serif CN's OS/2 ideographic em-box (asc 0.880, desc -0.120)
        // instead of its tall 1.437em horizontal hhea line box, preserving crisp vertical rhythm.
        uprightHeight = textSizePx * 1.12f;
        baselineOffset = textSizePx * 0.94f;
        useVertPunct = paint.hasGlyph("\uFE10") && paint.hasGlyph("\uFE12");

        float density = getResources().getDisplayMetrics().density;
        ipaMarkerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ipaMarkerPaint.setColor(UiTheme.colors(getContext()).INK_MUTED);
        ipaMarkerPaint.setStrokeWidth(density);
        ipaMarkerPaint.setPathEffect(new DashPathEffect(new float[]{5, 4}, 0));

        inset = insetDp * density;
        gap = gapDp * density;

        boolean inPos = false, inDomain = false, inExample = false;
        int annotationParenDepth = 0;
        int offset = 0;
        float niruguCenter = Float.NaN;
        String typeset = highlightSyntax ? definitionSymbols(text) : text;
        int primaryColor = UiTheme.colors(getContext()).INK;
        int secondaryColor = UiTheme.colors(getContext()).INK_SECONDARY;
        List<String> tokenList = balancedMaxCols > 0 ? headRailTokens(text) : tokens(typeset);
        for (int ti = 0; ti < tokenList.size(); ti++) {
            String token = tokenList.get(ti);
            int cp = token.codePointAt(0);
            boolean senseNum = isSenseNumber(token);
            boolean pureMongolToken = mongolian(token);

            if (highlightSyntax) {
                if (token.equals("〔")) {
                    inPos = true;
                    inExample = false;
                } else if (token.equals("〈")) {
                    inDomain = true;
                } else if (senseNum || token.equals("\n")) {
                    inExample = false;
                } else if (token.equals("◇")) {
                    inExample = true;
                } else if (token.equals("(") || token.equals("（")) {
                    if (annotationParenDepth > 0 || isAnnotationParen(tokenList, ti)) {
                        annotationParenDepth++;
                    }
                }
            }

            int color = primaryColor;
            boolean bold = false;
            if (highlightSyntax) {
                if (senseNum) {
                    color = primaryColor;
                    bold = false;
                } else if (inPos || inDomain || token.equals("◇") || annotationParenDepth > 0) {
                    color = secondaryColor;
                } else if (inExample && !pureMongolToken) {
                    color = secondaryColor;
                }
            }

            boolean sideways = balancedMaxCols > 0
                    ? (!"\n".equals(token) && !isWhitespace(token))
                    : isSideways(cp);
            // Each replacement starts an upright token. Reuse all untouched slices.
            String original = typeset == text || token.charAt(0) == text.charAt(offset)
                    ? token : text.substring(offset, offset + token.length());
            String mark = highlightSyntax && token.length() == 1
                    ? DictionaryFont.sentenceMark(text, offset) : null;
            float markShift = 0;
            if (mark != null && !pieces.isEmpty()) {
                Piece word = pieces.get(pieces.size() - 1);
                if (word.sideways && word.layout != null) {
                    // U+180A is the connecting stroke. After rotation its baseline offset
                    // determines the word's spine, independently of loops and side bearings.
                    if (Float.isNaN(niruguCenter)) {
                        Rect stroke = new Rect();
                        mongolPaint.getTextBounds("\u180A", 0, 1, stroke);
                        niruguCenter = stroke.exactCenterY();
                    }
                    markShift = word.breadth * .5f + spineShift(word)
                            - word.layout.getLineBaseline(0) - niruguCenter;
                }
            }
            Piece piece = new Piece(context, original, token, mark, markShift, sideways, paint, mongolPaint, circlePaint,
                    uprightHeight, baselineOffset, circleUprightH, circleBaseline, textSizePx, color, bold, useVertPunct);
            piece.start = offset;
            offset += token.length();
            pieces.add(piece);

            if (highlightSyntax) {
                if (token.equals("〕")) inPos = false;
                else if (token.equals("〉")) inDomain = false;
                else if (token.equals("：") || token.equals(":")) inExample = true;
                else if ((token.equals(")") || token.equals("）")) && annotationParenDepth > 0) {
                    annotationParenDepth--;
                }
            }
        }

        if (balancedMaxCols > 0) {
            arrangeBalanced(heightDp * density, balancedMaxCols,
                    customWordGapRatio > 0f ? textSizePx * customWordGapRatio : paint.measureText(" "));
        } else {
            contentHeight = heightDp * density;
            for (Piece piece : pieces) contentHeight = Math.max(contentHeight, piece.advance + 2 * inset);
            for (int i = 0; i < pieces.size();) {
                int end = groupEnd(i);
                float height = 0;
                for (int j = i; j < end; j++) height += flowAdvance(j);
                contentHeight = Math.max(contentHeight, height + 2 * inset);
                i = end;
            }
            arrange();
        }
        setOnLongClickListener(v -> interactive && selectWord(downX, downY));
        setContentDescription(text);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** Disables selection gestures when embedded inside clickable list rows. */
    VerticalTextView setInteractive(boolean interactive) {
        this.interactive = interactive;
        if (!interactive) {
            setOnLongClickListener(null);
            setLongClickable(false);
            setClickable(false);
            setFocusable(false);
        }
        return this;
    }

    public VerticalTextView setCenterVertically(boolean center) {
        this.centerVertically = center;
        invalidate();
        return this;
    }

    /** Trims vertical card height to fit short entries cleanly while preserving column wrap height for long ones. */
    public VerticalTextView setTrimHeight(int minHeightDp) {
        this.minTrimHeight = minHeightDp * getResources().getDisplayMetrics().density;
        requestLayout();
        return this;
    }

    /** Highlights a matched source character range [start, end) inside the vertical view. */
    public VerticalTextView highlightRange(int start, int end) {
        extraHighlights = null;
        this.highlightStart = start;
        this.highlightEnd = end;
        invalidate();
        return this;
    }

    void highlightRanges(int[] ranges) {
        highlightRange(ranges[0], ranges[1]);
        if (ranges.length > 2) extraHighlights = ranges;
    }

    private boolean highlighted(Piece piece) {
        int end = piece.start + piece.text.length();
        if (piece.start < highlightEnd && end > highlightStart) return true;
        if (extraHighlights != null) {
            for (int i = 2; i < extraHighlights.length; i += 2)
                if (piece.start < extraHighlights[i+1] && end > extraHighlights[i]) return true;
        }
        return false;
    }

    // Anchor at the first legible column, even after a font or viewport change.
    int readingAnchor(int x) {
        Rect visible = new Rect();
        boolean onScreen = getLocalVisibleRect(visible);
        if (!onScreen && x == 0) return -1;
        for (Piece p : pieces) {
            if (p.x + offsetX() + p.breadth / 2 < x || p.text.trim().isEmpty()) continue;
            if (!onScreen || p.y + offsetY() + p.advance / 2 >= visible.top) return p.start;
        }
        return -1;
    }

    Rect anchorBounds(int anchor) {
        if (anchor < 0) return null;
        for (Piece p : pieces) {
            if (p.start <= anchor && anchor < p.start + p.text.length()) {
                int x = Math.round(p.x + offsetX()), y = Math.round(p.y + offsetY());
                return new Rect(x, y, x + Math.round(p.breadth), y + Math.round(p.advance));
            }
        }
        return null;
    }

    /** Returns the left X coordinate of the first highlighted piece, or -1 if none. */
    public float getHighlightX() {
        if (highlightStart < 0 || highlightEnd <= highlightStart) return -1f;
        for (Piece p : pieces) {
            if (p.text.trim().isEmpty()) continue;
            int pEnd = p.start + p.text.length();
            if (p.start < highlightEnd && pEnd > highlightStart) return p.x + offsetX();
        }
        return -1f;
    }

    /** Bring the sense label into both scroll containers, even on short screens. */
    void revealTemporaryHighlight() {
        Rect bounds = new Rect();
        for (Piece p : pieces) {
            if (p.start >= highlightEnd || p.start + p.text.length() <= highlightStart) continue;
            int x = Math.round(p.x + offsetX()), y = Math.round(p.y + offsetY());
            bounds.union(x, y, x + Math.round(p.breadth), y + Math.round(p.advance));
        }
        if (!bounds.isEmpty()) {
            int pad = Math.round(textSizePx * .4f);
            bounds.inset(-pad, -pad);
            requestRectangleOnScreen(bounds, true);
        }
        postDelayed(() -> highlightRange(-1, -1), 2600);
    }

    public float getContentWidth() {
        return contentWidth;
    }

    public float getContentHeight() {
        return Math.max(maxColumnBottom + inset, contentHeight);
    }

    float spineShift(Piece p) { return p.sideways && mongolian(p.display) ? mongolSpineShift : 0f; }

    float offsetX() { return centerVertically ? Math.max(0f, (getWidth() - contentWidth) / 2f) : 0f; }
    float offsetY() { return centerVertically ? Math.max(0f, (getHeight() - maxColumnBottom - inset) / 2f) : 0f; }

    boolean selectWord(float x, float y) {
        if (!isAttachedToWindow()) return false;
        if (pronunciationPopup != null) pronunciationPopup.dismiss();
        if (selection == null) selection = new VerticalSelection(this);
        return selection.selectWord(x, y);
    }

    boolean selecting() { return selection != null && selection.active(); }

    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(source);
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_SELECTION);
        if (selecting()) selection.describe(info);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_COPY && selecting()) {
            selection.copy();
            return true;
        }
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_SELECTION && isAttachedToWindow()) {
            if (selection == null) selection = new VerticalSelection(this);
            return selection.accessibleRange(args);
        }
        return super.performAccessibilityAction(action, args);
    }

    private void ensureClickHandler() {
        setOnClickListener(v -> {
            if (tappedLink != null) {
                tappedLink.action.run();
            } else if (tapped != null) {
                showPronunciation(tapped);
            }
        });
    }

    /** Adds an inline clickable span with separate visual draw range and generous tap hit range (stamped O(1) onto pieces). */
    public VerticalTextView addInlineLink(int drawStart, int drawEnd, int hitStart, int hitEnd, Runnable action) {
        if (action == null || drawEnd <= drawStart || hitEnd <= hitStart) return this;
        InlineLink link = new InlineLink(action);
        boolean matched = false;
        for (Piece p : pieces) {
            int pEnd = p.start + p.text.length();
            if (p.start < drawEnd && pEnd > drawStart) {
                p.drawnLink = link;
                matched = true;
            }
            if (p.start < hitEnd && pEnd > hitStart) {
                p.hitLink = link;
                matched = true;
            }
        }
        if (matched) {
            hasInlineLinks = true;
            ensureClickHandler();
            invalidate();
        }
        return this;
    }

    /** Marks all occurrences of a phrase inside vertical text as directly tappable (e.g. "参见附录") with a crisp vertical underline. */
    public VerticalTextView setInlineLink(String phrase, Runnable action) {
        if (phrase == null || phrase.isEmpty() || action == null) return this;
        int idx = source.indexOf(phrase);
        while (idx >= 0) {
            addInlineLink(idx, idx + phrase.length(), idx, idx + phrase.length(), action);
            idx = source.indexOf(phrase, idx + phrase.length());
        }
        return this;
    }

    private Piece tapped;
    private android.widget.PopupWindow pronunciationPopup;
    public VerticalTextView annotate(org.json.JSONObject row) {
        org.json.JSONArray notes = row.optJSONArray("pronunciation_annotations");
        if (notes == null) return this;
        for (int i = 0; i < notes.length(); i++) {
            org.json.JSONObject note = notes.optJSONObject(i);
            if (note == null) continue;
            for (Piece piece : pieces) if (piece.text.equals(note.optString("text"))) piece.ipa = note.optString("ipa");
        }
        ensureClickHandler();
        return this;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!interactive) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dismissing = selecting();
            downX = event.getX();
            downY = event.getY();
            tapped = null;
            tappedLink = null;
            float bestLinkDist = Float.MAX_VALUE;
            float padding = 10 * getResources().getDisplayMetrics().density;
            float dx = offsetX();
            float dy = offsetY();
            for (Piece p : pieces) {
                float px = p.x + dx, py = p.y + dy;
                boolean inBox = event.getX() >= px - padding && event.getX() <= px + p.breadth + padding
                        && event.getY() >= py - padding * 0.4f && event.getY() <= py + p.advance + padding * 0.4f;
                if (!inBox) continue;
                InlineLink hit = p.hitLink;
                if (hit != null) {
                    float cx = px + p.breadth * 0.5f;
                    float cy = py + p.advance * 0.5f;
                    float dist = (event.getX() - cx) * (event.getX() - cx) + (event.getY() - cy) * (event.getY() - cy);
                    if (dist < bestLinkDist) {
                        bestLinkDist = dist;
                        tappedLink = hit;
                    }
                    continue;
                }
                if (p.ipa != null) {
                    tapped = p;
                }
            }
        }
        if (dismissing && event.getActionMasked() == MotionEvent.ACTION_UP) {
            // Dismiss a previous selection without also opening the copy sheet or IPA popup.
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
            dismissing = false;
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void showPronunciation(Piece piece) {
        if (pronunciationPopup != null) pronunciationPopup.dismiss();
        float density = getResources().getDisplayMetrics().density;
        TextView label = new TextView(getContext());
        label.setText(PronunciationDisplay.format(piece.ipa));
        label.setTypeface(UiTheme.serif(getContext()));
        label.setTextSize(22);
        label.setTextColor(UiTheme.colors(getContext()).INK);
        int pad = (int) (14 * density);
        label.setPadding(pad, pad / 2, pad, pad / 2);
        android.graphics.drawable.GradientDrawable background = UiTheme.card(getContext(), UiTheme.colors(getContext()).SURFACE, UiTheme.colors(getContext()).BORDER_STRONG, 10);
        label.setBackground(background);
        label.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        pronunciationPopup = new android.widget.PopupWindow(label, -2, -2, true);
        pronunciationPopup.setBackgroundDrawable(background);
        pronunciationPopup.setOutsideTouchable(true);
        pronunciationPopup.setElevation(8 * density);
        int[] location = new int[2];
        getLocationOnScreen(location);
        Rect visible = new Rect();
        getWindowVisibleDisplayFrame(visible);
        int x = Math.max(visible.left, Math.min(location[0] + (int) piece.x, visible.right - label.getMeasuredWidth()));
        int y = Math.max(visible.top, Math.min(location[1] + (int) piece.y - label.getMeasuredHeight(), visible.bottom - label.getMeasuredHeight()));
        pronunciationPopup.showAtLocation(this, android.view.Gravity.TOP | android.view.Gravity.LEFT, x, y);
    }

    @Override protected void onDetachedFromWindow() {
        if (pronunciationPopup != null) pronunciationPopup.dismiss();
        if (selection != null) selection.finish();
        super.onDetachedFromWindow();
    }

    static String verticalPunctuation(String text) {
        return toVerticalGlyph(text, false);
    }

    /** One-to-one substitutions only. The original string still owns every selection offset. */
    static String definitionSymbols(String text) {
        return definitionSymbols(text, true);
    }

    static String definitionSymbols(String text, boolean vertical) {
        StringBuilder changed = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char shown = c;
            if (c == ';') {
                shown = '；';
            } else if (i > 0 && (c == '?' || c == '!' || c == '？' || c == '！')) {
                String mark = DictionaryFont.sentenceMark(text, i);
                int prev = text.codePointBefore(i);
                // Fullwidth tokens allow vertical wrapping to bind a separate mark to the word.
                // In a horizontal preview the font span draws the original Baiti outline directly.
                if (mark != null && !vertical) shown = mark.charAt(0);
                else if (mark != null || Character.isIdeographic(prev) || prev == ')' || prev == '）')
                    shown = c == '?' || c == '？' ? '？' : '！';
            }
            if (c != shown) {
                if (changed == null) changed = new StringBuilder(text);
                changed.setCharAt(i, shown);
            }
        }
        return changed == null ? text : changed.toString();
    }

    private static String toVerticalGlyph(String text, boolean useVertPunct) {
        if (text.length() == 1) {
            char ch = text.charAt(0);
            if (ch == ';') return "；";
            String horizontal = "()（）〔〕【】〈〉《》「」『』“”‘’［］｛｝";
            String vertical =   "︵︶︵︶︹︺︻︼︿﹀︽︾﹁﹂﹃﹄﹁﹂﹃﹄﹇﹈︷︸";
            int index = horizontal.indexOf(ch);
            if (index >= 0) return String.valueOf(vertical.charAt(index));
            if (useVertPunct) {
                int pIdx = PAUSE_PUNCT.indexOf(ch);
                if (pIdx >= 0) return String.valueOf(VERT_PAUSE.charAt(pIdx));
            }
        }
        return text;
    }

    static boolean isSideways(int cp) {
        if (cp == ';' || cp == '◇') return false;
        if (DictionaryFont.isCircledSense(cp) || (cp >= 0x2460 && cp <= 0x24ff) || "()（）〔〕【】〈〉《》「」『』“”‘’［］｛｝".indexOf(cp) >= 0) return false;
        return (cp >= 0x1800 && cp <= 0x18af) || cp == 0x202f || cp == 0x200d || cp == 0x200c
                || (cp < 0x2e80 && !Character.isWhitespace(cp));
    }

    /** ASCII spaces allow wrapping; NNBSP, MVS and selectors stay with the word. */
    static List<String> tokens(String text) {
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int cp = text.codePointAt(start);
            int end = start + Character.charCount(cp);
            if (isSideways(cp)) {
                while (end < text.length()) {
                    int next = text.codePointAt(end);
                    if (!isSideways(next) || next == '\n' || next == ' ') break;
                    end += Character.charCount(next);
                }
            } else {
                while (end < text.length()) {
                    int next = text.codePointAt(end);
                    int type = Character.getType(next);
                    if (type != Character.NON_SPACING_MARK && type != Character.COMBINING_SPACING_MARK
                            && next != 0xfe0f) break;
                    end += Character.charCount(next);
                }
            }
            result.add(text.substring(start, end));
            start = end;
        }
        return result;
    }

    private static boolean isAnnotationParen(List<String> tokens, int openIdx) {
        int depth = 1, cjkOrWordCount = 0;
        for (int i = openIdx + 1; i < tokens.size() && i < openIdx + 64; i++) {
            String t = tokens.get(i);
            if (t.equals("(") || t.equals("（")) depth++;
            else if (t.equals(")") || t.equals("）")) {
                if (--depth == 0) return cjkOrWordCount >= 4;
            } else if (!isWhitespace(t) && !mongolian(t)) {
                cjkOrWordCount++;
            }
        }
        return false;
    }

    /** Keeps Mongolian headwords and optional -(᠊n) endings in single MongolianBaiti shaping runs. */
    private static List<String> headRailTokens(String text) {
        List<String> result = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            char ch = text.charAt(start);
            if (ch == ' ' || ch == '\t' || ch == '\n') {
                result.add(String.valueOf(ch));
                start++;
            } else {
                int end = start + 1;
                while (end < text.length()) {
                    char next = text.charAt(end);
                    if (next == ' ' || next == '\t' || next == '\n') break;
                    end++;
                }
                result.add(text.substring(start, end));
                start = end;
            }
        }
        return result;
    }

    private static boolean mongolian(String value) {
        boolean letter = false;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (cp >= 0x1800 && cp <= 0x18af) letter = true;
            else if (cp != 0x202f && cp != 0x200d && cp != 0x200c && cp != '(' && cp != ')') return false;
            i += Character.charCount(cp);
        }
        return letter;
    }

    private static boolean isSenseNumber(String token) {
        return !token.isEmpty() && DictionaryFont.isCircledSense(token.codePointAt(0));
    }

    private static boolean isNoColStart(String token) {
        return token.length() == 1 && NO_COL_START.indexOf(token.charAt(0)) >= 0;
    }

    private static boolean isWhitespace(String token) {
        return token.equals(" ") || token.equals("\t");
    }

    // Spaces surrounding a separator in old entries are editing conventions, not word gaps.
    // Keep the pieces and their source offsets for selection and search.
    private float flowAdvance(int index) {
        Piece p = pieces.get(index);
        if (!isWhitespace(p.text)) return p.advance;
        if (highlightSyntax && ((index > 0 && pieces.get(index - 1).display.equals("；"))
                || (index + 1 < pieces.size() && pieces.get(index + 1).display.equals("；")))) return 0;
        return paint.measureText(" ");
    }

    /** Kinsoku grouping: keep sense markers (①-⑩), tags (〔名〕/〈法〉), opening brackets, and optional -(n) bound to their content; keep trailing punctuation attached. */
    private int groupEnd(int start) {
        int n = pieces.size();
        int i = start;
        if (i >= n) return i;
        String first = pieces.get(i).text;
        if (first.equals("\n") || isWhitespace(first)) return i + 1;

        // 1. Consume any non-line-ending prefix tokens: sense numbers, 〔...〕, 〈...〉, opening brackets
        if (highlightSyntax && first.equals("〔")) {
            int j = i + 1;
            int limit = Math.min(n, start + 12);
            while (j < limit && !pieces.get(j).text.equals("〕")) j++;
            if (j < limit && pieces.get(j).text.equals("〕")) {
                return j + 1;
            }
        }
        boolean consumedPrefix = false;
        int prefixLimit = Math.min(n, start + 12);
        while (i < prefixLimit) {
            String t = pieces.get(i).text;
            // Do not absorb a new sense into a preceding domain tag (e.g. 〈史〉①).
            if (highlightSyntax && i > start && isSenseNumber(t)) return i;
            if (isSenseNumber(t) || (highlightSyntax && t.equals("◇"))) {
                i++;
                consumedPrefix = true;
                while (i < prefixLimit && isWhitespace(pieces.get(i).text)) i++;
            } else if (t.equals("〔") || t.equals("〈")) {
                String close = t.equals("〔") ? "〕" : "〉";
                int j = i + 1;
                while (j < prefixLimit && !pieces.get(j).text.equals(close)) j++;
                if (j < prefixLimit && pieces.get(j).text.equals(close)) {
                    i = j + 1;
                    consumedPrefix = true;
                    while (i < prefixLimit && isWhitespace(pieces.get(i).text)) i++;
                } else {
                    break;
                }
            } else if (t.length() == 1 && OPEN_BRACKETS.indexOf(t.charAt(0)) >= 0) {
                i++;
                consumedPrefix = true;
            } else {
                break;
            }
        }

        // 2. Bind at least one content unit (Mongolian 1-2 word phrase + optional (᠊n), or 1 CJK char)
        if (i < n && !pieces.get(i).text.equals("\n")) {
            int opening = i;
            if (mongolian(pieces.get(i).text)) {
                opening++;
                // Keep short 2-word Mongolian phrases intact in definitions/examples (not in headword boxes, where words wrap cleanly across columns).
                if (highlightSyntax && opening + 1 < n && isWhitespace(pieces.get(opening).text) && mongolian(pieces.get(opening + 1).text)) {
                    float combined = pieces.get(i).advance + paint.measureText(" ") + pieces.get(opening + 1).advance;
                    if (combined <= textSizePx * 8.5f) {
                        opening += 2;
                    }
                }
            }
            if (opening + 2 < n) {
                String left = pieces.get(opening).text, right = pieces.get(opening + 2).text;
                if (((left.equals("(") && right.equals(")")) || (left.equals("（") && right.equals("）")))
                        && mongolian(pieces.get(opening + 1).text)) {
                    i = opening + 3;
                } else {
                    i = Math.max(i + 1, opening);
                }
            } else {
                i = Math.max(i + 1, opening);
            }
        } else if (!consumedPrefix) {
            i = start + 1;
        }

        // 3. Keep immediately following non-line-start punctuation attached (避头)
        if (highlightSyntax && i + 1 < n && isWhitespace(pieces.get(i).text)
                && pieces.get(i + 1).display.equals("；")) i++;
        while (i < n && i < start + 16 && isNoColStart(pieces.get(i).text)) {
            i++;
        }
        return Math.max(start + 1, i);
    }

    private void arrangeBalanced(float targetHeightPx, int maxCols, float wordGap) {
        List<List<Piece>> segments = new ArrayList<>();
        List<Piece> current = new ArrayList<>();
        for (Piece p : pieces) {
            if (isWhitespace(p.text) || p.text.equals("\n")) {
                if (!current.isEmpty()) {
                    segments.add(current);
                    current = new ArrayList<>();
                }
            } else {
                current.add(p);
            }
        }
        if (!current.isEmpty()) segments.add(current);
        if (segments.isEmpty()) {
            maxColumnBottom = inset;
            contentHeight = Math.max(inset * 2, textSizePx + inset * 2);
            contentWidth = textSizePx + inset * 2;
            return;
        }
        int n = segments.size();
        float[] segH = new float[n];
        float[] segW = new float[n];
        for (int i = 0; i < n; i++) {
            float h = 0f, w = 0f;
            for (Piece p : segments.get(i)) {
                h += p.advance;
                w = Math.max(w, p.breadth);
            }
            segH[i] = h;
            segW[i] = w;
        }

        int capCols = Math.max(1, Math.min(maxCols, n));
        int[] bestSplit = null;
        float bestMaxH = Float.MAX_VALUE;
        for (int cols = 1; cols <= capCols; cols++) {
            int[] split = partitionBalanced(segH, cols, wordGap);
            float maxH = 0f;
            for (int c = 0; c < cols; c++) {
                float ch = spanHeight(segH, split[c], split[c + 1], wordGap);
                if (ch > maxH) maxH = ch;
            }
            bestSplit = split;
            bestMaxH = maxH;
            if (maxH <= targetHeightPx - 2 * inset) break;
        }

        float density = getResources().getDisplayMetrics().density;
        Paint.FontMetrics mFm = mongolPaint.getFontMetrics();
        float leftOverhang = Math.max(0f, (mFm.bottom - mFm.descent) - mongolSpineShift);
        float rightOverhang = Math.max(0f, (mFm.ascent - mFm.top) + mongolSpineShift);
        float hInset = Math.max(inset, Math.max(leftOverhang, rightOverhang) + 3f * density);

        int colsCount = bestSplit.length - 1;
        float x = hInset;
        maxColumnBottom = inset;
        for (int c = 0; c < colsCount; c++) {
            float y = inset;
            float breadth = textSizePx;
            List<Piece> colPieces = new ArrayList<>();
            for (int s = bestSplit[c]; s < bestSplit[c + 1]; s++) {
                if (s > bestSplit[c]) y += wordGap;
                for (Piece p : segments.get(s)) {
                    p.y = y;
                    y += p.advance;
                    breadth = Math.max(breadth, p.breadth);
                    colPieces.add(p);
                }
            }
            center(colPieces, x, breadth);
            maxColumnBottom = Math.max(maxColumnBottom, y);
            x += breadth + (c + 1 < colsCount ? gap : hInset);
        }
        contentWidth = x;
        contentHeight = Math.max(maxColumnBottom + inset, bestMaxH + 2 * inset);
    }

    private static float spanHeight(float[] segH, int from, int to, float wordGap) {
        float h = 0f;
        for (int i = from; i < to; i++) {
            if (i > from) h += wordGap;
            h += segH[i];
        }
        return h;
    }

    private static int[] partitionBalanced(float[] segH, int cols, float wordGap) {
        int n = segH.length;
        int[] best = new int[cols + 1];
        if (cols == 1) {
            best[1] = n;
            return best;
        }
        double[] bestScore = {Double.MAX_VALUE};
        int[] cur = new int[cols + 1];
        cur[cols] = n;
        searchPartitions(segH, wordGap, 0, 1, cols, cur, best, bestScore);
        return best;
    }

    private static void searchPartitions(float[] segH, float wordGap, int start, int colIdx, int cols,
                                         int[] cur, int[] best, double[] bestScore) {
        int n = segH.length;
        if (colIdx == cols) {
            float maxH = 0f, minH = Float.MAX_VALUE;
            for (int c = 0; c < cols; c++) {
                float ch = spanHeight(segH, cur[c], cur[c + 1], wordGap);
                if (ch > maxH) maxH = ch;
                if (ch < minH) minH = ch;
            }
            double score = maxH * 1000.0 + (maxH - minH) * 60.0;
            if (score < bestScore[0]) {
                bestScore[0] = score;
                System.arraycopy(cur, 0, best, 0, cols + 1);
            }
            return;
        }
        int remainingCols = cols - colIdx;
        for (int end = start + 1; end <= n - remainingCols; end++) {
            cur[colIdx] = end;
            searchPartitions(segH, wordGap, end, colIdx + 1, cols, cur, best, bestScore);
        }
    }

    private float exampleClauseAdvance(int clauseStart, float maxBudget) {
        float sum = 0f;
        for (int j = clauseStart; j < pieces.size(); j++) {
            Piece p = pieces.get(j);
            if (j > clauseStart && (p.text.equals("\n") || p.text.equals("〔") || p.text.equals("◇") || isSenseNumber(p.text))) {
                break;
            }
            sum += flowAdvance(j);
            if (p.display.equals("；") || sum > maxBudget) break;
        }
        return sum;
    }

    private void arrange() {
        float x = inset, y = inset, breadth = 0;
        maxColumnBottom = inset;
        List<Piece> column = new ArrayList<>();
        int groupLimit = 0;
        boolean inExample = false;
        boolean justExampleSep = false;
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            boolean beginning = i >= groupLimit;
            float required = piece.advance;
            if (beginning) {
                groupLimit = groupEnd(i);
                required = 0;
                for (int j = i; j < groupLimit; j++) {
                    required += flowAdvance(j);
                }
            }
            boolean newline = piece.text.equals("\n");
            if (newline || isWhitespace(piece.text)) {
                if (newline) {
                    center(column, x, breadth);
                    maxColumnBottom = Math.max(maxColumnBottom, y);
                    x += Math.max(breadth, textSizePx) + gap;
                    y = inset;
                    breadth = 0;
                    column.clear();
                    inExample = false;
                    justExampleSep = false;
                } else if (y > inset) {
                    y += flowAdvance(i);
                }
                continue;
            }

            boolean isPosStart = highlightSyntax && beginning && piece.text.equals("〔");
            boolean isDiamond = highlightSyntax && beginning && piece.text.equals("◇");
            boolean isSenseStart = highlightSyntax && beginning && isSenseNumber(piece.text);
            if (isPosStart || isSenseStart) {
                inExample = false;
                justExampleSep = false;
            } else if (isDiamond) {
                inExample = true;
                justExampleSep = false;
            }

            boolean startPosSection = isPosStart && y > inset;
            boolean breakForDiamond = isDiamond && y > inset;
            // The POS tag heads a numbered block. Even short senses start at the same top edge.
            boolean breakForSense = isSenseStart && y > inset;

            boolean breakForExampleClause = false;
            if (highlightSyntax && beginning && justExampleSep && inExample && !isPosStart && !isSenseStart && !isDiamond) {
                float contTop = inset + textSizePx * 0.85f;
                float exAdvance = exampleClauseAdvance(i, contentHeight - inset);
                if (y > inset + textSizePx * 2.0f
                        && y + exAdvance > contentHeight - inset
                        && contTop + exAdvance <= contentHeight - inset) {
                    breakForExampleClause = true;
                }
            }
            if (beginning) justExampleSep = false;

            boolean overflowBreak = beginning && y > inset && y + required > contentHeight - inset;
            if (startPosSection || breakForDiamond || breakForSense || breakForExampleClause || overflowBreak) {
                center(column, x, breadth);
                maxColumnBottom = Math.max(maxColumnBottom, y);
                float columnGap = startPosSection ? gap * 1.75f : (breakForDiamond ? gap * 1.35f : gap);
                x += Math.max(breadth, textSizePx) + columnGap;
                boolean hangContinuation = highlightSyntax && !(isPosStart || isSenseStart || isDiamond);
                y = hangContinuation ? (inset + textSizePx * 0.85f) : inset;
                breadth = 0;
                column.clear();
            }

            piece.y = y;
            y += piece.advance;
            breadth = Math.max(breadth, piece.breadth);
            column.add(piece);

            if (highlightSyntax) {
                if (piece.text.equals("〕")) {
                    y += textSizePx * 0.32f;
                } else if (piece.text.equals("：") || piece.text.equals(":")) {
                    inExample = true;
                    justExampleSep = true;
                    y += textSizePx * 0.2f;
                } else if (piece.display.equals("；") && inExample) {
                    justExampleSep = true;
                    y += textSizePx * 0.34f;
                }
            }
        }
        center(column, x, breadth);
        maxColumnBottom = Math.max(maxColumnBottom, y);
        contentWidth = x + Math.max(breadth, textSizePx) + inset;
    }

    private static void center(List<Piece> column, float x, float width) {
        for (Piece piece : column) piece.x = x + (width - piece.breadth) / 2f;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int desiredW = (int) Math.ceil(contentWidth);
        float h;
        if (minTrimHeight > 0f) {
            h = Math.max(minTrimHeight, maxColumnBottom + inset);
        } else if (centerVertically) {
            h = Math.max(maxColumnBottom + inset, contentHeight);
        } else {
            h = contentHeight;
        }
        int desiredH = (int) Math.ceil(h);
        setMeasuredDimension(resolveSize(desiredW, widthSpec), resolveSize(desiredH, heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (selecting()) selection.draw(canvas);
        boolean clipped = canvas.getClipBounds(drawClip);
        float dx = offsetX();
        float dy = offsetY();
        if (highlightStart >= 0 && highlightEnd > highlightStart) {
            float density = getResources().getDisplayMetrics().density;
            float hlPadX = 3f * density;
            float hlPadY = 2f * density;
            float hlRadius = 5.5f * density;
            if (searchHighlightPaint == null) {
                searchHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                searchHighlightPaint.setColor(UiTheme.colors(getContext()).MATCH_HIGHLIGHT);
            }
            float segL = 0f, segT = 0f, segR = 0f, segB = 0f;
            boolean hasSeg = false;
            for (Piece piece : pieces) {
                if (piece.text.trim().isEmpty()) continue;
                boolean hit = highlighted(piece);
                if (!hit) continue;
                float px = piece.x + dx;
                float py = piece.y + dy;
                float pr = px + piece.breadth;
                float pb = py + piece.advance;
                // Merge adjacent highlighted tokens in the same vertical column into one seamless pill.
                if (hasSeg && Math.abs(px - segL) < textSizePx * 0.6f && py >= segT && (py - segB) < textSizePx * 0.6f) {
                    segL = Math.min(segL, px);
                    segR = Math.max(segR, pr);
                    segB = Math.max(segB, pb);
                } else {
                    if (hasSeg && (!clipped || (segR + hlPadX >= drawClip.left && segL - hlPadX <= drawClip.right))) {
                        canvas.drawRoundRect(segL - hlPadX, segT - hlPadY, segR + hlPadX, segB + hlPadY, hlRadius, hlRadius, searchHighlightPaint);
                    }
                    segL = px; segT = py; segR = pr; segB = pb;
                    hasSeg = true;
                }
            }
            if (hasSeg && (!clipped || (segR + hlPadX >= drawClip.left && segL - hlPadX <= drawClip.right))) {
                canvas.drawRoundRect(segL - hlPadX, segT - hlPadY, segR + hlPadX, segB + hlPadY, hlRadius, hlRadius, searchHighlightPaint);
            }
        }
        float density = getResources().getDisplayMetrics().density;
        int inkColor = UiTheme.colors(getContext()).INK;
        if (hasInlineLinks && linkLinePaint == null) {
            linkLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            linkLinePaint.setColor(inkColor);
            linkLinePaint.setStrokeWidth(1.35f * density);
        }
        InlineLink activeRuleLink = null;
        float ruleColX = 0f, ruleLx = 0f, ruleT = 0f, ruleB = 0f;
        for (Piece piece : pieces) {
            if (piece.text.trim().isEmpty()) continue;
            float px = piece.x + dx;
            float py = piece.y + dy;
            if (clipped && (px + piece.breadth < drawClip.left || px > drawClip.right)) continue;
            InlineLink drawnLink = piece.drawnLink;
            boolean isLink = drawnLink != null;
            int drawColor = isLink ? inkColor : piece.color;
            if (piece.isCircled) {
                circlePaint.setColor(drawColor);
                canvas.drawText(piece.display, px + piece.drawDx, py + piece.drawDy, circlePaint);
            } else if (piece.mongolianMark != null) {
                mongolPaint.setColor(drawColor);
                canvas.save();
                canvas.translate(px, py);
                canvas.rotate(90);
                canvas.drawText(piece.mongolianMark, piece.drawDx, piece.drawDy, mongolPaint);
                canvas.restore();
            } else if (piece.layout != null) {
                paint.setColor(drawColor);
                mongolPaint.setColor(drawColor);
                canvas.save();
                if (piece.sideways) {
                    float spineDx = spineShift(piece);
                    canvas.translate(px + piece.breadth + spineDx, py);
                    canvas.rotate(90);
                } else {
                    canvas.translate(px, py);
                }
                piece.layout.draw(canvas);
                canvas.restore();
            } else {
                paint.setColor(drawColor);
                paint.setTypeface(piece.bold ? UiTheme.cjkBold(getContext()) : UiTheme.cjk(getContext()));
                canvas.drawText(piece.display, px + piece.drawDx, py + piece.drawDy, paint);
            }
            if (isLink) {
                float lx = px + piece.breadth + spineShift(piece) + 1.5f * density;
                if (activeRuleLink == drawnLink && Math.abs(px - ruleColX) < textSizePx * 0.6f && py >= ruleT) {
                    ruleLx = Math.max(ruleLx, lx);
                    ruleB = Math.max(ruleB, py + piece.advance);
                } else {
                    if (activeRuleLink != null) {
                        canvas.drawLine(ruleLx, ruleT + density, ruleLx, ruleB - density, linkLinePaint);
                    }
                    activeRuleLink = drawnLink;
                    ruleColX = px;
                    ruleLx = lx;
                    ruleT = py;
                    ruleB = py + piece.advance;
                }
            } else {
                if (activeRuleLink != null) {
                    canvas.drawLine(ruleLx, ruleT + density, ruleLx, ruleB - density, linkLinePaint);
                    activeRuleLink = null;
                }
                if (piece.ipa != null) {
                    canvas.drawLine(px + piece.breadth, py, px + piece.breadth, py + piece.advance, ipaMarkerPaint);
                }
            }
        }
        if (activeRuleLink != null) {
            canvas.drawLine(ruleLx, ruleT + density, ruleLx, ruleB - density, linkLinePaint);
        }
        paint.setTypeface(UiTheme.cjk(getContext()));
        paint.setColor(UiTheme.colors(getContext()).INK);
        mongolPaint.setColor(UiTheme.colors(getContext()).INK);
    }
}

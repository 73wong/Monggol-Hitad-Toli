package org.example.mongoldictionary;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

final class DictionaryFont {
    private static Typeface mongolian, circled;
    static Typeface get(Context context) {
        if (mongolian == null) mongolian = Typeface.createFromAsset(context.getAssets(), "fonts/MongolianBaiti.ttf");
        return mongolian;
    }
    static Typeface circled(Context context) {
        if (circled == null) circled = Typeface.createFromAsset(context.getAssets(), "fonts/CircledNumbers.otf");
        return circled;
    }
    static boolean part(char c) {
        return (c >= '\u1800' && c <= '\u18af') || c == '\u202f' || c == '\u200c' || c == '\u200d';
    }
    // Mongolian Baiti for TH-Fonts stores these two pre-turned outlines at ASCII positions.
    // Keep punctuation out of part(): that predicate also controls spelling and selection.
    static String sentenceMark(String text, int index) {
        char c = text.charAt(index);
        if (c != '?' && c != '!' && c != '？' && c != '！') return null;
        if (index == 0 || !part(text.charAt(index - 1))) return null;
        return c == '?' || c == '？' ? "?" : "!";
    }

    static boolean isCircledSense(int cp) {
        return (cp >= 0x2460 && cp <= 0x2473)
                || (cp >= 0x3251 && cp <= 0x325f)
                || (cp >= 0x32b1 && cp <= 0x32bf);
    }
    static CharSequence apply(Context context, String text) {
        return apply(context, text, 1f);
    }
    static CharSequence apply(Context context, String text, float monScale) {
        return applyHighlightedRange(context, text, monScale, -1, -1, 0, 0);
    }
    static CharSequence applyHighlightedRange(Context context, String text, float monScale, int matchStart, int matchEnd, int highlightTextColor, int highlightBgColor) {
        if (text == null || text.isEmpty()) return "";
        int firstMon = -1, firstCircle = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (firstMon < 0 && part(c)) firstMon = i;
            if (firstCircle < 0 && isCircledSense(c)) firstCircle = i;
            if (firstMon >= 0 && firstCircle >= 0) break;
        }
        boolean hasHighlight = matchStart >= 0 && matchEnd > matchStart && matchEnd <= text.length();
        if (firstMon < 0 && firstCircle < 0 && !hasHighlight) return text;
        SpannableString result = new SpannableString(text);
        if (firstMon >= 0) {
            Typeface face = get(context);
            for (int i = firstMon; i < text.length();) {
                if (!part(text.charAt(i))) { i++; continue; }
                int start = i++;
                while (i < text.length() && part(text.charAt(i))) i++;
                if (i < text.length() && (text.charAt(i) == '?' || text.charAt(i) == '!')) i++;
                result.setSpan(new FontSpan(face), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (Math.abs(monScale - 1f) > 0.01f) {
                    result.setSpan(new RelativeSizeSpan(monScale), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        if (firstCircle >= 0) {
            Typeface circleFace = circled(context);
            for (int i = firstCircle; i < text.length();) {
                if (!isCircledSense(text.charAt(i))) { i++; continue; }
                int start = i++;
                while (i < text.length() && isCircledSense(text.charAt(i))) i++;
                result.setSpan(new FontSpan(circleFace), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (hasHighlight) {
            if (highlightBgColor != 0) {
                result.setSpan(new BackgroundColorSpan(highlightBgColor), matchStart, matchEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (highlightTextColor != 0) {
                result.setSpan(new ForegroundColorSpan(highlightTextColor), matchStart, matchEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            // Bold only non-Mongolian matched segments; use true Source Han Serif CN SemiBold for CJK.
            for (int i = matchStart; i < matchEnd;) {
                char c = text.charAt(i);
                if (part(c) || sentenceMark(text, i) != null) { i++; continue; }
                boolean cjk = c >= '\u2e80';
                int start = i++;
                while (i < matchEnd && !part(text.charAt(i)) && ((text.charAt(i) >= '\u2e80') == cjk)) i++;
                result.setSpan(cjk ? UiTheme.cjkBoldSpan(context) : new StyleSpan(Typeface.BOLD),
                        start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return result;
    }
    private static final class FontSpan extends MetricAffectingSpan {
        private final Typeface face;
        FontSpan(Typeface face) { this.face = face; }
        @Override public void updateDrawState(TextPaint paint) { paint.setTypeface(face); }
        @Override public void updateMeasureState(TextPaint paint) { paint.setTypeface(face); }
    }
}

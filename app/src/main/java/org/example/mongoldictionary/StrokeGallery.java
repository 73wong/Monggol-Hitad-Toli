package org.example.mongoldictionary;

import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.HashMap;
import org.json.*;

/** The index uses the same plates as the specimen. No inferred stroke order. */
final class StrokeGallery extends AppendixPanel {
    private JSONArray items;
    private LinearLayout[] tiles;
    private TextView counter;
    private ImageView previous, next;
    private LinearLayout specimen;
    private boolean compact;

    StrokeGallery(AppendixActivity host, ScrollView scroll, LinearLayout pinned, LinearLayout body) {
        super(host, scroll, pinned, body);
    }

    void show(JSONArray items, boolean jump) {
        this.items = items;
        if (host.selection < 0 || host.selection >= items.length()) host.selection = 0;
        Configuration cfg = host.getResources().getConfiguration();
        compact = cfg.screenHeightDp < 570 || cfg.fontScale > 1.35f;
        LinearLayout area = compact ? body : pinned;
        specimen = stack(true);
        specimen.setBackground(UiTheme.rounded(host,c.SURFACE,UiTheme.RADIUS_CARD));
        UiTheme.clipRounded(specimen,UiTheme.RADIUS_CARD);
        area.addView(specimen,-1,-2);

        LinearLayout bar = stack(false);
        bar.setGravity(Gravity.CENTER);
        previous = step(-1);
        next = step(1);
        counter = text("",13,c.INK_BODY,Typeface.MONOSPACE);
        counter.setGravity(Gravity.CENTER);
        counter.setMinWidth(dp(70));
        bar.addView(previous,dp(48),dp(48));
        bar.addView(counter);
        bar.addView(next,dp(48),dp(48));
        area.addView(bar,-1,-2);

        tiles = new LinearLayout[items.length()];
        int tileWidth = Math.round((en ? 82 : 66) * Math.max(1, cfg.fontScale));
        int columns = Math.max(2, Math.min(8, (cfg.screenWidthDp - 36) / tileWidth));
        LinearLayout line = null;
        for (int i = 0; i < tiles.length; i++) {
            if (i % columns == 0) {
                line = stack(false);
                line.setWeightSum(columns);
                body.addView(line,-1,-2);
            }
            JSONObject item = items.optJSONObject(i);
            LinearLayout key = tiles[i] = stack(true);
            key.setGravity(Gravity.CENTER);
            key.setContentDescription(number(i) + " " + item.optString(en ? "en" : "zh"));
            key.setFocusable(true);
            key.addView(plate(item),-1,dp(54));
            TextView name = text(item.optString(en ? "en" : "zh").split("（", 2)[0],12,c.INK_BODY,UiTheme.cjk(host));
            name.setGravity(Gravity.CENTER);
            name.setPadding(dp(2),dp(6),dp(2),0);
            key.addView(name,-1,-2);
            key.setPadding(dp(3),dp(10),dp(3),dp(9));
            int index = i;
            key.setOnClickListener(v -> select(index));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-1,1);
            lp.setMargins(dp(2),dp(3),dp(2),dp(3));
            line.addView(key,lp);
            tint(i);
        }
        bind();
        if (jump && !compact) scroll.post(() -> ensureVisible(false));
    }

    private ImageView step(int delta) {
        String desc = delta < 0 ? (en ? "Previous stroke" : "上一笔画") : (en ? "Next stroke" : "下一笔画");
        ImageView btn = UiTheme.headerIcon(host, R.drawable.ic_back, desc, () -> select(host.selection + delta));
        if (delta > 0) btn.setRotation(180);
        return btn;
    }

    private String number(int index) {
        return String.format(Locale.ROOT, "%02d", index + 1);
    }

    private final HashMap<String, Bitmap> previews = new HashMap<>();

    // The source plates stack multiple specimens. The first full example ends
    // at a wide blank run. Short gaps within a glyph must remain intact.
    private static Bitmap firstExample(Bitmap plate, String name) {
        int width = plate.getWidth(), height = plate.getHeight();
        // On these two 110px scans, columns 10–11 contain the isolated page rule.
        int left = width == 110 && (name.equals("stroke_01.png") || name.equals("stroke_20.png")) ? 13 : 0;
        int[] row = new int[width];
        int gap = 0;
        for (int y = 0; y < height; y++) {
            plate.getPixels(row,0,width,0,y,width,1);
            boolean blank = true;
            for (int pixel : row) if (Color.alpha(pixel) > 35) { blank = false; break; }
            gap = blank ? gap+1 : 0;
            if (gap >= 9 && y-gap > 48 && y < height-30)
                return Bitmap.createBitmap(plate,left,0,width-left,y+1);
        }
        return plate;
    }

    private ImageView plate(JSONObject item) {
        ImageView v = new ImageView(host);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageBitmap(previews.computeIfAbsent(item.optString("image"), name -> {
            Bitmap original = host.strokeBitmap(name);
            return original == null ? null : firstExample(original,name);
        }));
        v.setColorFilter(c.INK,PorterDuff.Mode.SRC_IN);
        return v;
    }

    private void openPlate(JSONObject item) {
        Bitmap original = host.strokeBitmap(item.optString("image"));
        if (original == null) return;
        BottomSheet sheet = new BottomSheet(host);
        LinearLayout titleBar = stack(false);
        titleBar.setPadding(dp(20),0,dp(8),dp(6));
        titleBar.addView(title(item.optString(en ? "en" : "zh"),20),flex());
        titleBar.addView(UiTheme.headerIcon(host,R.drawable.ic_close,en ? "Close" : "关闭",
                sheet.dialog::dismiss),dp(48),dp(48));
        sheet.pinHeader(titleBar);
        ImageView full = new ImageView(host);
        full.setImageBitmap(original);
        full.setColorFilter(c.INK,PorterDuff.Mode.SRC_IN);
        full.setScaleType(ImageView.ScaleType.FIT_CENTER);
        full.setContentDescription(item.optString(en ? "en" : "zh"));
        full.setBackground(UiTheme.rounded(host,c.SURFACE,12));
        full.setPadding(dp(16),dp(16),dp(16),dp(16));
        int height = Math.max(240, 32 + (plateWidth()-32)*original.getHeight()/original.getWidth());
        LinearLayout content = stack(false);
        content.setGravity(Gravity.TOP);
        content.addView(names(item, sheet.dialog::dismiss), flex());
        content.addView(full, dp(plateWidth()), dp(height));
        sheet.content.addView(content, -1, -2);
        sheet.open();
        reveal(full);
    }

    private void tint(int index) {
        boolean on = host.selection == index;
        LinearLayout tile = tiles[index];
        tile.setSelected(on);
        tile.setBackground(UiTheme.ripplePill(host,on ? c.INK : c.SURFACE,0,8,on));
        ((ImageView) tile.getChildAt(0)).setColorFilter(on ? c.SURFACE : c.INK, PorterDuff.Mode.SRC_IN);
        ((TextView) tile.getChildAt(1)).setTextColor(on ? c.SURFACE : c.INK_BODY);
    }

    private void ensureVisible(boolean animate) {
        View tile = tiles[host.selection];
        if (!tile.isAttachedToWindow()) return;
        Rect bounds = new Rect();
        tile.getDrawingRect(bounds);
        body.offsetDescendantRectToMyCoords(tile,bounds);
        int y = scroll.getScrollY();
        int dest = Math.max(0,Math.min(bounds.top,Math.max(y,bounds.bottom-scroll.getHeight())));
        if (y != dest) {
            if (animate) scroll.smoothScrollTo(0,dest);
            else scroll.scrollTo(0,dest);
        }
    }

    private void select(int index) {
        if (index < 0 || index >= items.length()) return;
        int last = host.selection;
        if (last != index) {
            host.selection = index;
            tint(last);
            tint(index);
            bind();
            View panel = specimen.getChildAt(0);
            panel.setTranslationX(dp(index > last ? 18 : -18));
            panel.setAlpha(.35f);
            panel.animate().alpha(1f).translationX(0).setDuration(170).start();
        }
        if (compact) scroll.smoothScrollTo(0,0);
        else scroll.post(() -> ensureVisible(true));
    }

    private void bind() {
        int i = host.selection;
        JSONObject s = items.optJSONObject(i);
        counter.setText(number(i) + " / " + items.length());
        previous.setEnabled(i > 0);
        next.setEnabled(i+1 < items.length());
        previous.setAlpha(previous.isEnabled() ? 1f : .25f);
        next.setAlpha(next.isEnabled() ? 1f : .25f);
        specimen.removeAllViews();
        LinearLayout row = new SwipeRow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        row.setPadding(dp(12),dp(14),dp(10),dp(14));
        ImageView large = plate(s);
        FrameLayout zoom = new FrameLayout(host);
        zoom.setContentDescription(en ? "View full plate" : "查看完整笔画图");
        zoom.setFocusable(true);
        zoom.setOnClickListener(v -> openPlate(s));
        zoom.addView(large,-1,-1);
        ImageView magnify = new ImageView(host);
        magnify.setImageResource(R.drawable.ic_search);
        magnify.setColorFilter(c.INK_MUTED);
        FrameLayout.LayoutParams icon = new FrameLayout.LayoutParams(dp(14),dp(14),Gravity.BOTTOM|Gravity.END);
        icon.setMargins(0,0,dp(6),dp(6));
        zoom.addView(magnify,icon);
        large.setPadding(dp(6),dp(14),dp(6),dp(18));
        large.setBackground(UiTheme.rounded(host,c.SURFACE_SUBTLE,8));
        LinearLayout info = stack(true);
        info.addView(names(s, null), -1, -2);
        TextView label = title(s.optString(en ? "en" : "zh"), en ? 17 : 19);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(6), 0, 0);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        info.addView(label, -1, -2);
        row.addView(info, flex());
        row.addView(zoom, dp(plateWidth()), dp(166));
        specimen.addView(row, -1, -2);
    }

    private int plateWidth() {
        int width = host.getResources().getConfiguration().screenWidthDp;
        return Math.max(68, Math.min(134, width - 36 - 24 - 168));
    }

    private LinearLayout names(JSONObject item, Runnable beforeOpen) {
        LinearLayout line = stack(false);
        line.setGravity(Gravity.CENTER);
        String alias = item.optString("alias");
        String[] names = alias.isEmpty() ? new String[0] : alias.split(" · ");
        int height = compact ? 96 : 120;
        line.setMinimumHeight(dp(height + 16));
        line.addView(nameCell(item.optString("mon"), 25, height, item.optString("entry_id"),
                -1, beforeOpen), new LinearLayout.LayoutParams(0, -1, 1));
        // Plate 09 has two aliases but the catalog links only the first one.
        for (int i = 0; i < names.length; i++) {
            String id = i == 0 ? item.optString("alias_entry_id") : "";
            line.addView(nameCell(names[i], 25, height, id, -1, beforeOpen),
                    new LinearLayout.LayoutParams(0, -1, 1));
        }
        return line;
    }

    /** Intercept horizontal motion over both the zoom target and the entry link. */
    private final class SwipeRow extends LinearLayout {
        private float x,y;
        private boolean swiping;
        SwipeRow() { super(host); }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            float dx = event.getX()-x, dy = event.getY()-y;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = event.getX();
                    y = event.getY();
                    swiping = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!swiping && Math.abs(dx)>dp(12) && Math.abs(dx)>Math.abs(dy)*1.5f) {
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        swiping = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (swiping) setTranslationX(dx*.2f);
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    if (swiping) {
                        setTranslationX(0);
                        getParent().requestDisallowInterceptTouchEvent(false);
                        if (event.getActionMasked()==MotionEvent.ACTION_UP && Math.abs(dx)>dp(36))
                            select(host.selection+(dx<0 ? 1 : -1));
                    }
                    break;
            }
            return swiping || super.dispatchTouchEvent(event);
        }
    }
}

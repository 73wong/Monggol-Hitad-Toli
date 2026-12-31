package org.example.mongoldictionary;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.function.IntConsumer;

/** Plan view. The reader faces south outside the door. Only the labels change. */
final class DirectionDial extends ViewGroup {
    private final UiTheme.Palette colors;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path roof = new Path(), observer = new Path();
    private final LinearLayout[] keys = new LinearLayout[4];
    private final View[] marks = new View[4];
    private final TextView caption;
    private final IntConsumer onSelect;
    private final int slop;
    private final float density;
    private int selected, keyW, keyH, captionH, centerY;
    private boolean stacked, dragging;
    private int pressed = -1, preview = -1;
    private float downX, downY;

    DirectionDial(Context context, boolean en, int initial, IntConsumer onSelect) {
        super(context);
        colors = UiTheme.colors(context);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.onSelect = onSelect;
        selected = initial;
        setWillNotDraw(false);
        caption = label(en ? "Facing south" : "面南而立", 12, false);
        addView(caption);
        String[] names = en ? new String[]{"South", "West", "North", "East"} : new String[]{"南", "西", "北", "东"};
        String[] sides = en ? new String[]{"Front", "Right", "Back", "Left"} : new String[]{"前", "右", "后", "左"};
        for (int i = 0; i < keys.length; i++) {
            int index = i;
            LinearLayout key = keys[i] = new LinearLayout(context);
            key.setOrientation(LinearLayout.VERTICAL);
            key.setGravity(Gravity.CENTER);
            key.setContentDescription(names[i] + " · " + sides[i]);
            key.setMinimumWidth(dp(en ? 88 : 64));
            key.setMinimumHeight(dp(48));
            key.setBackground(UiTheme.rippleGhost(context, 6));
            key.setFocusable(true);
            key.setOnClickListener(v -> select(index));
            key.addView(label(names[i], en ? 16 : 20, true));
            key.addView(label(sides[i], 13, false));
            addView(key);
            View mark = marks[i] = new View(context);
            mark.setBackgroundColor(colors.INK);
            addView(mark);
        }
        tint(initial, false);
        // Paths are in dp, with the origin midway between the shoulders.
        observer.addCircle(0, -4, 7, Path.Direction.CW);
        observer.moveTo(-7, -8);
        observer.lineTo(-5, -14);
        observer.lineTo(5, -14);
        observer.lineTo(7, -8);
        observer.close();
        observer.moveTo(-15, 9);
        observer.quadTo(-14, 1, -8, 0);
        observer.quadTo(0, 11, 8, 0);
        observer.quadTo(14, 1, 15, 9);
        observer.quadTo(0, 16, -15, 9);
        observer.close();
        roof.addArc(-30, 26, 30, 86, -76, 332);
        roof.addCircle(0, 56, 7, Path.Direction.CW);
        for (int x : new int[]{-7, 7}) {
            roof.moveTo(x, 23);
            roof.lineTo(x, 31);
        }
        for (int i = 0; i < 8; i++) {
            double a = (i + .5) * Math.PI / 4;
            float x = (float)Math.cos(a), y = (float)Math.sin(a);
            roof.moveTo(10*x, 56+10*y);
            roof.lineTo(27*x, 56+27*y);
        }
    }

    private TextView label(String text, int size, boolean primary) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(primary ? colors.INK : colors.INK_MUTED);
        label.setIncludeFontPadding(false);
        label.setTypeface(UiTheme.cjk(getContext()));
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private int dp(int value) { return Math.round(value*density); }

    private void tint(int preview, boolean animate) {
        if (this.preview == preview && !animate) return;
        this.preview = preview;
        for (int i = 0; i < keys.length; i++) {
            keys[i].setSelected(i == selected);
            TextView label = (TextView)keys[i].getChildAt(0);
            label.setTypeface(i == preview ? UiTheme.cjkBold(getContext()) : UiTheme.cjk(getContext()));
            float alpha = i == preview ? 1 : 0;
            marks[i].animate().cancel();
            if (animate && ValueAnimator.areAnimatorsEnabled()) {
                marks[i].animate().alpha(alpha).setDuration(110).setInterpolator(new DecelerateInterpolator()).start();
            } else marks[i].setAlpha(alpha);
        }
    }

    private void select(int index) {
        if (selected == index) {
            tint(selected, false);
            return;
        }
        selected = index;
        tint(selected, true);
        onSelect.accept(index);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int max = MeasureSpec.makeMeasureSpec(Math.max(0, w - dp(12)), MeasureSpec.AT_MOST);
        caption.measure(max, 0);
        keyW = keyH = 0;
        for (LinearLayout key : keys) {
            key.measure(max, 0);
            keyW = Math.max(keyW, key.getMeasuredWidth());
            keyH = Math.max(keyH, key.getMeasuredHeight());
        }
        stacked = 2*keyW + dp(96) > w;
        captionH = stacked || caption.getMeasuredWidth()+dp(10) > (w-keyW)/2
                ? caption.getMeasuredHeight()+dp(6) : 0;
        int h = dp(Math.min(306, Math.max(238, getResources().getConfiguration().screenHeightDp/3)));
        h = stacked ? dp(124) + 4*keyH : Math.max(h, 2*keyH + dp(140));
        centerY = captionH + (stacked ? dp(22) : h/2 - dp(35));
        for (int i = 0; i < keys.length; i++) {
            keys[i].measure(MeasureSpec.makeMeasureSpec(stacked ? w : keyW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(keyH, MeasureSpec.EXACTLY));
            boolean side = stacked || i%2 == 1;
            marks[i].measure(MeasureSpec.makeMeasureSpec(dp(side ? 2 : 18), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(side ? 18 : 2), MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h + captionH);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r-l, h = b-t;
        caption.layout(0, 0, caption.getMeasuredWidth(), caption.getMeasuredHeight());
        for (int i = 0; i < keys.length; i++) {
            int x = i == 1 ? w-keyW : i == 3 ? 0 : (w-keyW)/2;
            int y = i == 0 ? captionH : i == 2 ? h-keyH : centerY-keyH/2;
            if (stacked) {
                x = 0;
                y = h - (4-i)*keyH;
            }
            keys[i].layout(x, y, x+keys[i].getMeasuredWidth(), y+keyH);
            View m = marks[i];
            int mx = stacked ? dp(6) : i == 1 ? x-dp(4) : i == 3 ? keyW+dp(4) : w/2;
            int my = stacked ? y+keyH/2 : i == 0 ? y+keyH+dp(3) : i == 2 ? y-dp(3) : centerY;
            mx -= m.getMeasuredWidth()/2;
            my -= m.getMeasuredHeight()/2;
            m.layout(mx, my, mx+m.getMeasuredWidth(), my+m.getMeasuredHeight());
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(getWidth()/2f, centerY);
        canvas.scale(density, density);
        ink.setColor(colors.INK);
        ink.setStyle(Paint.Style.FILL);
        canvas.drawPath(observer, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.35f);
        canvas.drawPath(roof, ink);
        canvas.restore();
    }

    private int hit(float x, float y) {
        for (int i = 0; i < keys.length; i++) {
            View k = keys[i];
            if (x >= k.getLeft() && x < k.getRight() && y >= k.getTop() && y < k.getBottom()) return i;
        }
        return -1;
    }

    // Leave ordinary taps to the native buttons. A vertical gesture belongs to ScrollView.
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = x;
            downY = y;
            pressed = hit(x,y);
            dragging = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pressed >= 0 && !stacked) {
            float dx = Math.abs(x-downX), dy = Math.abs(y-downY);
            if (dy > slop && dy >= dx) pressed = -1;
            else if (dx > slop && dx > dy) {
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                tint(hit(x,y), false);
            }
        }
        return dragging;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return false;
        int target = hit(e.getX(), e.getY());
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) tint(target, false);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            getParent().requestDisallowInterceptTouchEvent(false);
            if (action == MotionEvent.ACTION_UP && target >= 0) keys[target].performClick();
            else tint(selected, false);
        }
        return true;
    }
}

package org.example.mongoldictionary;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;

abstract class AppendixPanel {
    final AppendixActivity host;
    final UiTheme.Palette c;
    final ScrollView scroll;
    final LinearLayout pinned, body;
    final boolean en;

    AppendixPanel(AppendixActivity host, ScrollView scroll, LinearLayout pinned, LinearLayout body) {
        this.host = host;
        this.scroll = scroll;
        this.pinned = pinned;
        this.body = body;
        c = UiTheme.colors(host);
        en = "en".equals(UiText.language(host));
    }

    int dp(int value) { return UiTheme.dp(host, value); }

    LinearLayout stack(boolean vertical) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBaselineAligned(false);
        return box;
    }

    TextView text(String value, float size, int color, Typeface face) {
        TextView label = new TextView(host);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(face);
        label.setIncludeFontPadding(false);
        return label;
    }

    TextView title(String value, int size) {
        return text(value, size, c.INK, UiTheme.cjkBold(host));
    }

    View rail(String mon, int size, int height) {
        return VerticalTextView.createHeadRail(host, mon, size, height, 1, 2f, 3f, .34f)
                .setInteractive(false).setCenterVertically(true);
    }

    ImageView arrow() {
        ImageView arrow = new ImageView(host);
        arrow.setImageResource(R.drawable.ic_chevron_right);
        arrow.setColorFilter(c.INK_MUTED);
        return arrow;
    }

    // The arrow belongs to this exact name. An unlinked alias keeps the same baseline.
    LinearLayout nameCell(String mon, int size, int height, String id, int form, Runnable beforeOpen) {
        LinearLayout cell = stack(true);
        cell.setGravity(Gravity.CENTER);
        cell.setMinimumHeight(dp(48));
        cell.addView(rail(mon, size, height), new LinearLayout.LayoutParams(-2, -2, 1));
        cell.setContentDescription(mon);
        if (id.isEmpty()) {
            cell.addView(new Space(host), dp(16), dp(16));
        } else {
            cell.setBackground(UiTheme.rippleGhost(host, 6));
            cell.setFocusable(true);
            cell.setOnClickListener(v -> {
                if (beforeOpen != null) beforeOpen.run();
                host.openEntry(id, form);
            });
            cell.addView(arrow(), dp(16), dp(16));
        }
        return cell;
    }

    private TextView[] tabs;
    private View underline;
    private int activeTab;

    void addTabs(String[] labels, int selected, java.util.function.IntConsumer change) {
        LinearLayout bar = stack(false);
        tabs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            TextView tab = tabs[i] = title(labels[i], en ? 14 : 16);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(2), 0, dp(2), 0);
            tab.setSingleLine();
            tab.setHeight(dp(48));
            tab.setAutoSizeTextTypeUniformWithConfiguration(10, en ? 14 : 16, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
            tab.setBackground(UiTheme.rippleGhost(host, 8));
            tab.setFocusable(true);
            tab.setOnClickListener(v -> {
                scroll.fling(0);
                scroll.scrollTo(0, 0);
                if (index == activeTab) return;
                selectTab(index);
                change.accept(index);
            });
            bar.addView(tab, flex());
        }
        pinned.addView(bar, -1, -2);
        LinearLayout track = stack(false);
        track.setBackgroundColor(c.BORDER);
        track.setWeightSum(tabs.length);
        underline = new View(host);
        underline.setBackgroundColor(c.INK);
        track.addView(underline, new LinearLayout.LayoutParams(0, -1, 1));
        pinned.addView(track, -1, dp(2));
        track.addOnLayoutChangeListener((v,l,t,r,b,pl,pt,pr,pb) -> {
            if (r-l != pr-pl) underline.setTranslationX(tabs[activeTab].getLeft());
        });
        selectTab(selected);
    }

    private void selectTab(int index) {
        activeTab = index;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(index == i);
            tabs[i].setTextColor(index == i ? c.INK : c.INK_MUTED);
            tabs[i].setTypeface(index == i ? UiTheme.cjkBold(host) : UiTheme.cjk(host));
        }
        if (underline.isLaidOut()) {
            underline.animate().translationX(tabs[index].getLeft()).setDuration(150).start();
        }
    }

    LinearLayout.LayoutParams flex() { return new LinearLayout.LayoutParams(0, -2, 1); }

    void reveal(View v) {
        v.animate().cancel();
        UiTheme.animateEnter(v);
    }
}

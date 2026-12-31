package org.example.mongoldictionary;

import android.view.*;
import android.widget.*;
import org.json.*;

/** Each group in appendix.json is shown once. Index 14 opens the original suffix table. */
final class LocativeExplorer extends AppendixPanel {
    private static final int[] COMPASS = {0, 3, 1, 2}; // clockwise from south
    private static final int[] SPACE = {4, 6, 5, 12, 8, 7, 9, 10};
    private static final int[] TIME = {11, 13};
    private static final int RULES = 14;
    private final TextView[] options = new TextView[RULES];
    private JSONArray groups;
    private LinearLayout words;

    LocativeExplorer(AppendixActivity host, ScrollView scroll, LinearLayout pinned, LinearLayout body) {
        super(host, scroll, pinned, body);
    }

    private int page() {
        if (host.selection == RULES) return 3;
        if (host.selection < COMPASS.length) return 0;
        return host.selection == TIME[0] || host.selection == TIME[1] ? 2 : 1;
    }

    void show(JSONArray groups) {
        this.groups = groups;
        if (host.selection < 0 || host.selection > RULES) host.selection = 0;
        String[] labels = en ? new String[]{"Directions", "Space", "Time", "Suffixes"}
                             : new String[]{"方位", "位置", "时间", "词缀"};
        int[] first = {COMPASS[0], SPACE[0], TIME[0], RULES};
        addTabs(labels, page(), index -> {
            host.selection = first[index];
            render();
        });
        render();
    }

    private void render() {
        body.removeAllViews();
        java.util.Arrays.fill(options, null);
        int page = page();
        if (page == 3) {
            host.renderRules();
            return;
        }
        if (page == 0) {
            int current = 0;
            for (int i = 0; i < COMPASS.length; i++) if (COMPASS[i] == host.selection) current = i;
            DirectionDial dial = new DirectionDial(host, en, current, n -> select(COMPASS[n]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0,dp(12),0,dp(10));
            body.addView(dial, lp);
        } else {
            int[] choices = page == 1 ? SPACE : TIME;
            String[] shortNames = en ? new String[]{"Above","Below","Middle","Outside","Inside","Here","There","Before","Behind","After"}
                    : new String[]{"上","下","中","外","内","这边","那边","先","背后","后"};
            int columns = page == 2 || host.getResources().getConfiguration().screenWidthDp < 360
                    || host.getResources().getConfiguration().fontScale > 1.25f ? 2 : 4;
            LinearLayout row = null;
            for (int i = 0; i < choices.length; i++) {
                if (i % columns == 0) {
                    row = stack(false);
                    row.setPadding(0,dp(6),0,0);
                    body.addView(row,-1,-2);
                }
                int group = choices[i];
                TextView option = options[group] = title(shortNames[group - 4], en ? 14 : 16);
                option.setMinimumHeight(dp(48));
                option.setGravity(Gravity.CENTER);
                option.setFocusable(true);
                option.setOnClickListener(v -> select(group));
                LinearLayout.LayoutParams lp = flex();
                lp.setMargins(dp(2),0,dp(2),0);
                row.addView(option,lp);
            }
        }
        words = stack(true);
        body.addView(words,-1,-2);
        showWords();
    }

    private void style(TextView tab, boolean active) {
        tab.setSelected(active);
        tab.setTextColor(active ? c.SURFACE : c.INK_BODY);
        tab.setBackground(UiTheme.ripplePill(host, active ? c.INK : c.SURFACE, 0, 8, active));
    }

    private void select(int group) {
        if (host.selection == group) return;
        host.selection = group;
        showWords();
    }

    private void showWords() {
        int index = host.selection;
        for (int i = 0; i < options.length; i++) if (options[i] != null) style(options[i], index == i);
        words.removeAllViews();
        JSONObject group = groups.optJSONObject(index);
        JSONArray forms = group.optJSONArray("forms");
        int count = 0;
        int maxNames = 1;
        for (int f = 0; f < forms.length(); f++) {
            int n = forms.optJSONObject(f).optJSONArray("words").length();
            count += n;
            maxNames = Math.max(maxNames, n);
        }
        int width = host.getResources().getConfiguration().screenWidthDp;
        float scale = Math.max(1, host.getResources().getConfiguration().fontScale);
        int cellWidth = Math.max(56, Math.round(40 * scale));
        int columns = Math.max(1, Math.min(maxNames, (width - 36 - Math.round(126 * scale)) / cellWidth));
        LinearLayout heading = stack(false);
        heading.setPadding(dp(3),dp(14),dp(3),dp(10));
        TextView label = title(group.optString(en ? "root_en" : "root_zh"), 21);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heading.addView(label,flex());
        heading.addView(text(count + (en ? " forms" : " 个词形"), 13, c.INK_MUTED, UiTheme.cjk(host)));
        words.addView(heading,-1,-2);
        words.addView(UiTheme.rule(host, 1.5f, c.INK));
        for (int f = 0; f < forms.length(); f++) {
            JSONObject form = forms.optJSONObject(f);
            JSONArray entries = form.optJSONArray("words");
            LinearLayout row = stack(false);
            row.setPadding(0, dp(8), 0, dp(8));
            LinearLayout names = stack(true);
            LinearLayout line = null;
            for (int w = 0; w < entries.length(); w++) {
                if (w % columns == 0) {
                    line = stack(false);
                    names.addView(line, -1, -2);
                }
                JSONObject word = entries.optJSONObject(w);
                LinearLayout cell = nameCell(word.optString("mon"), 23, 102, word.optString("id"), f, null);
                line.addView(cell, dp(cellWidth), -1);
            }
            row.addView(names, dp(cellWidth * columns), -2);
            LinearLayout info = stack(true);
            info.setPadding(dp(12), 0, dp(4), 0);
            info.addView(title(form.optString("zh"), 16));
            TextView role = text(roleLabel(form.optString("role")), 13, c.INK_MUTED, UiTheme.cjk(host));
            role.setPadding(0, dp(4), 0, 0);
            info.addView(role);
            row.addView(info, flex());
            words.addView(row, -1, -2);
            words.addView(UiTheme.hairline(host));
        }
    }

    private String roleLabel(String role) {
        if (!en) return role;
        switch (role) {
            case "时位": return "Base";
            case "处位": return "Location";
            case "部位": return "Part";
            case "属位": return "Attributive";
            case "方位": return "Proximity";
            case "方向": return "Direction";
            case "其他形式": return "Other forms";
            default: return role;
        }
    }
}

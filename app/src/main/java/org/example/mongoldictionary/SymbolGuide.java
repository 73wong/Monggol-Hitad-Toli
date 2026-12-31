package org.example.mongoldictionary;

import android.content.res.Configuration;
import android.view.Gravity;
import android.widget.*;
import org.json.*;

/** Read-only legend. Short labels share a line with their meaning. */
final class SymbolGuide extends AppendixPanel {
    private static final String[] SECTIONS = {"symbols", "pos", "register", "domains"};

    SymbolGuide(AppendixActivity host, ScrollView scroll, LinearLayout pinned, LinearLayout body) {
        super(host, scroll, pinned, body);
    }

    void show(JSONObject data) {
        if (host.selection < 0 || host.selection >= SECTIONS.length) host.selection = 0;
        String[] tabs = en ? new String[]{"Symbols", "Classes", "Usage", "Fields"}
                : new String[]{"符号", "词类", "语体与地区", "学科"};
        addTabs(tabs, host.selection, index -> {
            host.selection = index;
            render(data);
        });
        render(data);
    }

    private void render(JSONObject data) {
        body.removeAllViews();
        int section = host.selection;
        JSONArray items = data.optJSONArray(SECTIONS[section]);
        Configuration cfg = host.getResources().getConfiguration();
        boolean pairs = section != 0 && !en && cfg.screenWidthDp >= 360 && cfg.fontScale <= 1.1f;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            LinearLayout line = stack(false);
            line.addView(cell(item), flex());
            if (pairs && shortItem(item)) {
                if (shortItem(items.optJSONObject(i + 1))) {
                    line.addView(cell(items.optJSONObject(++i)), flex());
                } else {
                    line.setWeightSum(2);
                }
            }
            body.addView(line, -1, -2);
            body.addView(UiTheme.hairline(host));
        }
    }

    private boolean shortItem(JSONObject item) {
        return item != null && item.optString("tag").length() + item.optString("zh").length() <= 8;
    }

    private LinearLayout cell(JSONObject item) {
        LinearLayout row = stack(false);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(2), dp(9), dp(4), dp(9));
        TextView mark = title(item.optString(host.selection == 0 ? "sym" : "tag"), 15);
        mark.setGravity(Gravity.START);
        mark.setMinWidth(dp(host.selection == 0 ? 76 : 62));
        mark.setPadding(0, 0, dp(6), 0);
        row.addView(mark);
        TextView meaning = text(item.optString(en ? "en" : "zh"), 15, c.INK_BODY, UiTheme.cjk(host));
        meaning.setLineSpacing(0, 1.15f);
        row.addView(meaning, flex());
        return row;
    }
}

package org.example.mongoldictionary;

import android.widget.*;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import java.text.NumberFormat;
import java.util.*;
import org.json.*;

/** Common context and display helpers for the dictionary screens. */
abstract class DictionaryScreen {
    final MainActivity host;

    DictionaryScreen(MainActivity host) { this.host = host; }

    int dp(int n) { return UiTheme.dp(host, n); }
    String tr(String text) { return UiText.get(host, text); }
    String field(JSONObject e, String name) { return host.field(e, name); }
    String key(JSONObject e) { return host.key(e); }

    TextView metric(LinearLayout parent, String name, int count) {
        if (parent.getChildCount() > 0) {
            View divider = new View(host);
            divider.setBackgroundColor(UiTheme.colors(host).HAIRLINE);
            parent.addView(divider, new LinearLayout.LayoutParams(dp(1), dp(32)));
        }
        LinearLayout column = new LinearLayout(host);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView value = new TextView(host);
        value.setText(count < 0 ? "…" : number(count));
        value.setTextSize(25f);
        value.setTextColor(UiTheme.colors(host).INK);
        value.setTypeface(UiTheme.serif(host));
        value.setFontFeatureSettings("tnum");
        value.setGravity(Gravity.CENTER);
        column.addView(value);
        TextView caption = new TextView(host);
        caption.setText(name);
        caption.setTextSize(12.5f);
        caption.setTypeface(UiTheme.cjk(host));
        caption.setTextColor(UiTheme.colors(host).INK_SECONDARY);
        caption.setPadding(0, dp(3), 0, 0);
        caption.setGravity(Gravity.CENTER);
        column.addView(caption);
        parent.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        return value;
    }

    static String number(int n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }
}

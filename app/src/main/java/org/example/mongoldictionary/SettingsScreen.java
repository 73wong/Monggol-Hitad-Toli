package org.example.mongoldictionary;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.List;
import org.json.JSONObject;

final class SettingsScreen extends DictionaryScreen {
    private static final String PROJECT = "https://github.com/73wong/mongolian-chinese-dictionary";
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Object FAVORITES_COUNT = new Object();
    int audioCount = -1;

    SettingsScreen(MainActivity host) { super(host); }

    private TextView label(String text, float size, int color) {
        TextView t = new TextView(host);
        t.setText(text);
        t.setTextSize(size);
        t.setTypeface(UiTheme.cjk(host));
        t.setTextColor(color);
        return t;
    }

    private LinearLayout header(LinearLayout parent, String title, String value) {
        LinearLayout line = new LinearLayout(host);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(3), dp(22), dp(3), dp(8));
        TextView name = new TextView(host);
        name.setText(title);
        name.setTextSize(12f);
        name.setTextColor(UiTheme.colors(host).INK_MUTED);
        name.setTypeface(MEDIUM);
        name.setLetterSpacing(0.08f);
        line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null) {
            TextView val = new TextView(host);
            val.setText(value);
            val.setTextSize(12f);
            val.setTypeface(Typeface.MONOSPACE);
            val.setTextColor(UiTheme.colors(host).INK_MUTED);
            line.addView(val);
        }
        parent.addView(line, new LinearLayout.LayoutParams(-1, -2));
        return host.cardContainer(parent, 0);
    }

    private LinearLayout row(LinearLayout card, Runnable action, boolean external) {
        if (card.getChildCount() > 0) {
            View divider = UiTheme.hairline(host);
            ((LinearLayout.LayoutParams)divider.getLayoutParams()).setMarginStart(dp(16));
            card.addView(divider);
        }
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(54));
        row.setPadding(dp(16), dp(12), dp(14), dp(12));
        if (action != null) {
            row.setBackground(UiTheme.rippleGhost(host, 0));
            row.setFocusable(true);
            row.setOnClickListener(v -> action.run());
            ImageView icon = new ImageView(host);
            icon.setImageResource(external ? R.drawable.ic_external : R.drawable.ic_chevron_right);
            icon.setColorFilter(UiTheme.colors(host).INK_SECONDARY);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(16), dp(16));
            lp.setMarginStart(dp(9));
            row.addView(icon, lp);
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView setting(LinearLayout card, String name, String value, Runnable action) {
        LinearLayout line = row(card, action, false);
        line.addView(label(name, 16, UiTheme.colors(host).INK), 0, new LinearLayout.LayoutParams(0, -2, 1));
        if (value == null) return null;
        TextView detail = label(value, 14, UiTheme.colors(host).INK_SECONDARY);
        detail.setGravity(Gravity.END);
        detail.setMaxWidth(dp(134));
        detail.setPaddingRelative(dp(8), 0, 0, 0);
        line.addView(detail, 1);
        return detail;
    }

    void refreshFavorites() {
        TextView count = host.root.findViewWithTag(FAVORITES_COUNT);
        if (count != null) count.setText(number(host.favorites.size()));
    }

    private void description(LinearLayout card, String title, String note, String url) {
        LinearLayout line = row(card, url == null ? null : () -> openLink(url), url != null);
        LinearLayout text = new LinearLayout(host);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView name = label(title, 15.5f, UiTheme.colors(host).INK);
        name.setTypeface(UiTheme.cjkBold(host));
        text.addView(name);
        TextView detail = label(note, 13.5f, UiTheme.colors(host).INK_SECONDARY);
        detail.setPadding(0, dp(4), 0, 0);
        detail.setLineSpacing(0, 1.42f);
        text.addView(detail);
        line.addView(text, 0, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void openLink(String url) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException e) {
            TextCopy.copy(host, url);
        }
    }

    void show() {
        UiTheme.Palette colors = UiTheme.colors(host);
        LinearLayout bar = new LinearLayout(host);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(50));
        ImageButton back = UiTheme.backButton(host, tr("返回"), host::closeSettings);
        back.setPaddingRelative(0, 0, dp(16), 0);
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = label(tr("设置"), 20f, colors.INK);
        title.setTypeface(UiTheme.cjkBold(host));
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(0, dp(8), 0, dp(8));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        host.root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(host);
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(24));
        scroll.addView(content);
        host.root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout pref = header(content, tr("偏好"), null);
        String lang = host.getSharedPreferences("ui", 0).getString("language", "zh");
        setting(pref, tr("界面语言"), "system".equals(lang) ? tr("跟随系统") :
                "en".equals(lang) ? "English" : "简体中文", this::languagePicker);
        boolean ascii = TransliterationDisplay.STYLE_ASCII.equals(TransliterationDisplay.style(host));
        setting(pref, tr("转写显示"), tr(ascii ? "栗林均转写" : "阿尔泰转写"), this::transliterationPicker);

        LinearLayout guide = header(content, tr("指南与附录"), null);
        setting(guide, tr("转写与检索指南"), null, host::openInputGuide);
        setting(guide, tr("词典附录"), null, () -> host.openAppendix(null));

        LinearLayout data = header(content, tr("数据管理"), null);
        inventory(data);
        setting(data, tr("收藏管理"), number(host.favorites.size()), host.favoriteTransfers::menu)
                .setTag(FAVORITES_COUNT);
        setting(data, tr("词库导入与导出"), null, host.transfers::packages);
        if (BuildConfig.LITE) {
            int version = host.store.voice.version();
            setting(data, tr(version == 0 ? "导入离线语音包" : "更换离线语音包"),
                    version == 0 ? "ZIP · v2 / v1" : "v" + version, host.transfers::chooseVoicePack);
        }
        LinearLayout about = header(content, tr("关于 Toli"), BuildConfig.VERSION_NAME);
        setting(about, tr("数据来源与致谢"), null, this::sources);
        description(about, tr("GitHub 项目"), "73wong / mongolian-chinese-dictionary", PROJECT);
    }

    private void inventory(LinearLayout data) {
        LinearLayout counts = row(data, null, false);
        counts.setPadding(0, dp(16), 0, dp(16));
        metric(counts, tr("全部词条"), host.entries.size());
        TextView audioLabel = metric(counts, tr("有声词条"), audioCount);
        if (audioCount < 0) {
            List<JSONObject> snapshot = host.entries;
            boolean complete = !BuildConfig.LITE || host.store.voice.installed();
            new Thread(() -> {
                int n = 0;
                if (complete && snapshot instanceof IndexedDictionary) n = ((IndexedDictionary) snapshot).countAudio();
                else if (new File(host.getFilesDir(), "audio").exists()) for (JSONObject e : snapshot) if (host.store.hasAudio(e)) n++;
                final int total = n;
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    if (snapshot != host.entries || audioLabel.getRootView() != host.root.getRootView()
                            || complete != (!BuildConfig.LITE || host.store.voice.installed())) return;
                    audioCount = total;
                    audioLabel.setText(number(total));
                });
            }, "audio-count").start();
        }
    }

    Dialog sources() {
        BottomSheet sheet = new BottomSheet(host);
        LinearLayout list = sheet.content;
        LinearLayout bar = new LinearLayout(host);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(tr("数据来源与致谢"), 20f, UiTheme.colors(host).INK);
        title.setTypeface(UiTheme.cjkBold(host));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton close = new ImageButton(host, null, 0);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImageResource(R.drawable.ic_close);
        close.setColorFilter(UiTheme.colors(host).INK);
        close.setContentDescription(tr("关闭"));
        close.setBackground(UiTheme.rippleGhost(host, 24));
        close.setOnClickListener(v -> sheet.dialog.dismiss());
        bar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        bar.setPadding(dp(22), dp(4), dp(8), 0);
        sheet.pinHeader(bar);
        list.setPadding(dp(20), 0, dp(20), dp(22));

        LinearLayout base = header(list, tr("底本与电子化"), null);
        description(base, tr("《蒙汉词典》· 增订本"),
                tr("内蒙古大学蒙古学研究院蒙古语文研究所编\n内蒙古大学出版社，1999 年"), null);
        description(base, tr("《蒙汉词典》· 网络版"),
                tr("日本东北大学东北亚研究中心与内蒙古大学蒙古学学院共同研发，ALMAS 提供技术支持。Toli 的主要词条、转写、音标、释义和录音来自该版。"),
                "http://hkuri.cneas.tohoku.ac.jp/p01/mongol/list?groupId=12");

        LinearLayout refs = header(list, tr("校勘与释义参考"), null);
        description(refs, tr("《蒙汉词典》· 第三版"), tr("内蒙古大学蒙古学学院蒙古语文研究所编著\n内蒙古大学出版社，2024 年 10 月\nISBN 978-7-5665-2225-2\n用于核对部分词形、转写、音标和释义。"), null);
        description(refs, tr("《蒙古语大详解词典》"), tr("蒙古国科学院语言文学研究所 · 西里尔拼写及词义"), "https://mongoltoli.mn/");
        description(refs, tr("Bolor Toli"), tr("Bolorsoft · 多语释义与现代用法"), "https://bolor-toli.com/");
        description(refs, tr("蒙古语维基词典"), tr("蒙古语词条 · 拼写与例证"), "https://mn.wiktionary.org/");

        LinearLayout repos = header(list, tr("校对数据与工具"), null);
        description(repos, "suragch / mongolian-datasets", tr("Greg Eck 与 Mazaalai 数据集 · 传统蒙古文与西里尔文对照"),
                "https://github.com/suragch/mongolian-datasets");
        description(repos, "bataak / dict-mn", tr("Batmunkh Dorjgotov · 西里尔蒙古文拼写词表"),
                "https://github.com/bataak/dict-mn");
        description(repos, "Kaikki.org · Wiktextract", tr("从英语维基词典提取的蒙古语词形与释义"),
                "https://kaikki.org/dictionary/Mongolian/index.html");
        description(repos, "mongol-surah / toli-audios", tr("仅用词头编号表定位词条，未采用该项目的录音。"),
                "https://github.com/mongol-surah/toli-audios");
        description(repos, "nyambayar0118 / artificial_intelligence_project", tr("蒙古语释义快照 · 核对义项与例证"),
                "https://github.com/nyambayar0118/artificial_intelligence_project");
        TextView thanks = label(tr("感谢栗林均先生、各词典编者、录音者及数据整理者。Toli 为独立开源项目。"), 13, UiTheme.colors(host).INK_SECONDARY);
        thanks.setPadding(dp(4), dp(16), dp(4), 0);
        list.addView(thanks);
        sheet.open();
        return sheet.dialog;
    }

    Dialog languagePicker() {
        String[] names = {"跟随系统 / System", "简体中文", "English"};
        String selected = host.getSharedPreferences("ui", host.MODE_PRIVATE).getString("language", "zh");
        int index = selected.equals("zh") ? 1 : selected.equals("en") ? 2 : 0;
        return BottomSheet.choices(host, tr("界面语言"), names, index, w -> {
                host.getSharedPreferences("ui", host.MODE_PRIVATE).edit().putString("language", new String[]{"system", "zh", "en"}[w]).apply();
                host.settingsPage();
            });
    }

    Dialog transliterationPicker() {
        String[] names = {tr("阿尔泰转写（mongɣol · mönggö · χaɣan）"), tr("栗林均转写（mongGol · mOnggO · qaGan）")};
        int index = TransliterationDisplay.STYLE_ASCII.equals(TransliterationDisplay.style(host)) ? 1 : 0;
        return BottomSheet.choices(host, tr("转写显示"), names, index, w -> {
                host.getSharedPreferences("ui", host.MODE_PRIVATE).edit()
                    .putString(TransliterationDisplay.PREF_KEY, w == 1 ? TransliterationDisplay.STYLE_ASCII : TransliterationDisplay.STYLE_ALTAIC).apply();
                host.settingsPage();
            });
    }

}

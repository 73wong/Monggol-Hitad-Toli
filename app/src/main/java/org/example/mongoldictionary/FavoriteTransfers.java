package org.example.mongoldictionary;

import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.net.Uri;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import org.json.JSONObject;

final class FavoriteTransfers extends DictionaryScreen {
    private static final int OPEN = 45, SAVE = 46;
    private Runnable pending;

    FavoriteTransfers(MainActivity host) { super(host); }

    static String filename() { return "toli-favorites-" + LocalDate.now() + ".csv"; }

    Dialog menu() {
        host.hideKeyboard();
        BottomSheet sheet = new BottomSheet(host, tr("收藏管理") + "  " + number(host.favorites.size()));
        sheet.action(tr("导入收藏"), false, () -> choose(OPEN));
        if (!host.favorites.isEmpty()) {
            sheet.action(tr("导出全部收藏"), false, () -> choose(SAVE));
            sheet.action(tr("分享全部收藏"), false, this::share);
        }
        sheet.cancel();
        sheet.open();
        return sheet.dialog;
    }

    private void choose(int request) {
        boolean save = request == SAVE;
        Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if (save) intent.setType(FavoriteShareProvider.MIME).putExtra(Intent.EXTRA_TITLE, filename());
        // Document providers sometimes label CSV as plain text or a generic binary.
        else intent.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/csv", "text/plain", "text/comma-separated-values", "application/csv",
                "application/vnd.ms-excel", "application/octet-stream"});
        try { host.startActivityForResult(intent, request); }
        catch (ActivityNotFoundException | SecurityException e) { unavailable(); }
    }

    private void unavailable() {
        Toast.makeText(host, tr("无法打开系统文件或分享菜单"), Toast.LENGTH_LONG).show();
    }

    boolean accept(int request, int result, Intent data) {
        if (request != OPEN && request != SAVE) return false;
        if (result == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            pending = () -> transfer(request, uri);
            if (host.loaded) onLoaded();
        }
        return true;
    }

    void onLoaded() {
        Runnable task = pending;
        pending = null;
        if (task != null) task.run();
    }

    private void transfer(int request, Uri uri) {
        Set<String> stars = new HashSet<>(host.favorites);
        IndexedDictionary dictionary = (IndexedDictionary)host.entries;
        ContentResolver resolver = host.getContentResolver();
        if (request == OPEN) {
            host.transfers.background(tr("正在检查收藏…"), () -> {
                ImportCompatibility compatibility = ImportCompatibility.get(host);
                try (InputStream in = resolver.openInputStream(uri)) {
                    if (in == null) throw new IOException();
                    FavoritesCsv.Plan plan = FavoritesCsv.preview(in, dictionary, compatibility, stars);
                    return () -> preview(plan);
                } catch (IOException | SecurityException e) {
                    throw new IOException(tr("无法导入，请选择 Toli 导出的收藏 CSV 文件。"), e);
                }
            });
        } else {
            host.transfers.background(tr("正在导出…"), () -> {
                try (OutputStream out = resolver.openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException();
                    FavoritesCsv.write(out, dictionary.byId(), stars);
                } catch (IOException | SecurityException e) {
                    throw new IOException(tr("无法保存收藏文件，请检查存储位置和空间。"), e);
                }
                return () -> Toast.makeText(host, tr("收藏已导出"), Toast.LENGTH_SHORT).show();
            });
        }
    }

    Dialog preview(FavoritesCsv.Plan plan) {
        boolean changed = !plan.additions.isEmpty();
        BottomSheet sheet = new BottomSheet(host, tr(changed ? "导入收藏" : "没有新增收藏"));
        LinearLayout counts = new LinearLayout(host);
        counts.setGravity(Gravity.CENTER_VERTICAL);
        counts.setPadding(0, dp(18), 0, dp(4));
        metric(counts, tr("新增收藏"), plan.additions.size());
        metric(counts, tr("已有或重复"), plan.duplicates);
        metric(counts, tr("未匹配"), plan.unmatched);
        sheet.content.addView(counts, new LinearLayout.LayoutParams(-1, -2));
        String summary = tr("保留现有收藏，不修改词库。");
        if (plan.unmatched > 0) summary += "\n" + tr("未匹配项将跳过。自建词条请先导入原词库。");
        sheet.label(summary, 14).setTextColor(UiTheme.colors(host).INK_SECONDARY);
        if (changed) {
            sheet.action(tr("导入"), true, () -> {
                host.favorites.addAll(plan.additions);
                host.prefs.edit().putStringSet("entries", new HashSet<>(host.favorites)).apply();
                host.settings.refreshFavorites();
                host.results.refreshFavorites();
                Toast.makeText(host, tr("收藏已合并"), Toast.LENGTH_SHORT).show();
            });
            sheet.cancel();
        } else sheet.action(tr("知道了"), true, () -> {});
        sheet.open();
        return sheet.dialog;
    }

    private void share() {
        Set<String> stars = new HashSet<>(host.favorites);
        IndexedDictionary dictionary = (IndexedDictionary)host.entries;
        host.transfers.background(tr("正在导出…"), () -> {
            Uri uri = FavoriteShareProvider.create(host, dictionary.byId(), stars);
            return () -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType(FavoriteShareProvider.MIME)
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri(uri.getLastPathSegment(), uri));
                try { host.startActivity(Intent.createChooser(send, tr("分享全部收藏"))); }
                catch (ActivityNotFoundException | SecurityException e) { unavailable(); }
            };
        });
    }
}

package org.example.mongoldictionary;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
    List<JSONObject> entries = new ArrayList<>();
    Set<String> favorites;
    final List<String> history = new ArrayList<>();
    SharedPreferences prefs, historyPrefs;
    DictionaryStore store;

    final HomeScreen results = new HomeScreen(this);
    final DetailScreen detailScreen = new DetailScreen(this);
    final SettingsScreen settings = new SettingsScreen(this);
    final EntryAudio audio = new EntryAudio(this);
    final DictionaryTransfers transfers = new DictionaryTransfers(this);
    final FavoriteTransfers favoriteTransfers = new FavoriteTransfers(this);
    boolean details, settingsOpen;
    String detailId;
    // Only small view-state snapshots go into savedInstanceState. Never retain
    // an Activity, the definition string or the full JSON for every visit.
    private final ArrayDeque<Bundle> detailBackStack = new ArrayDeque<>();
    private Bundle pendingDetail;
    LinearLayout root;
    View beforeSettingsView;
    LinearLayout beforeSettings;
    private String beforeSettingsLanguage, beforeSettingsTranslit;
    private Bundle beforeSettingsDetail;
    boolean loaded;

    int dp(int n) { return UiTheme.dp(this, n); }
    String tr(String zh) { return UiText.get(this, zh); }
    String field(JSONObject e, String name) { return name.equals("definition") ? ReferenceDefinitions.text(e) : e.optString(name, ""); }
    String key(JSONObject e) { return field(e, "id"); }
    private String legacyKey(JSONObject e) {
        return field(e, "mongolian") + "\u0001" + field(e, "transliteration") + "\u0001" + field(e, "source_page") + "\u0001" + e.optString("definition");
    }
    void hideKeyboard() {
        if (root == null) return;
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    void closeSettings() {
        settingsOpen = false;
        getIntent().removeExtra("destination");
        Bundle prior = beforeSettingsDetail;
        beforeSettingsDetail = null;
        JSONObject entry = prior == null ? null : findById(prior.getString("id"));
        if (entry != null) {
            detailScreen.restore(entry, prior);
        } else if (beforeSettingsView != null && beforeSettings != null
                && UiText.language(this).equals(beforeSettingsLanguage)
                && TransliterationDisplay.style(this).equals(beforeSettingsTranslit)) {
            hostFrame = (FrameLayout) beforeSettingsView;
            root = beforeSettings;
            details = false;
            setContentView(beforeSettingsView);
            results.resumeAfterSettings();
        } else {
            home();
        }
        beforeSettings = null;
        beforeSettingsView = null;
    }

    private void loadHistory() {
        history.clear();
        String raw = historyPrefs.getString("ids", "");
        if (raw.isEmpty()) return;
        for (String id : raw.split("\n")) if (!id.isEmpty() && !history.contains(id)) history.add(id);
    }

    void recordHistory(String id) {
        if (id == null || id.isEmpty()) return;
        history.remove(id);
        history.add(0, id);
        while (history.size() > 30) history.remove(history.size() - 1);
        historyPrefs.edit().putString("ids", String.join("\n", history)).apply();
    }

    void clearHistory() {
        history.clear();
        historyPrefs.edit().remove("ids").apply();
        results.refresh();
    }

    JSONObject findById(String id) {
        if (entries instanceof IndexedDictionary) return ((IndexedDictionary) entries).byId().get(id);
        for (JSONObject e : entries) if (id.equals(key(e))) return e;
        return null;
    }

    private boolean openRequestedEntry(android.content.Intent intent) {
        String openId = intent.getStringExtra("open_entry_id");
        if (openId == null || openId.isEmpty()) return false;
        intent.removeExtra("open_entry_id");
        JSONObject target = findById(openId);
        if (target == null) return false;
        int tab = intent.getIntExtra("return_appendix_tab", AppendixActivity.SECTION_NONE);
        int selection = intent.getIntExtra(AppendixActivity.EXTRA_SELECTION, 0);
        int form = intent.getIntExtra(AppendixActivity.EXTRA_FORM, -1);
        intent.removeExtra(AppendixActivity.EXTRA_FORM);
        if (details) push(detailScreen.position());
        else if (beforeSettingsDetail != null) push(beforeSettingsDetail);
        else if (pendingDetail != null) push(pendingDetail);
        else detailBackStack.clear();
        pendingDetail = null;
        beforeSettingsDetail = null;
        settingsOpen = false;
        beforeSettings = null;
        beforeSettingsView = null;
        if (tab >= AppendixActivity.SECTION_INDEX && tab <= AppendixActivity.TAB_LOCATIVES) {
            Bundle frame = new Bundle();
            frame.putInt(AppendixActivity.EXTRA_TAB, tab);
            frame.putInt(AppendixActivity.EXTRA_SELECTION, selection);
            frame.putInt(AppendixActivity.EXTRA_SCROLL_Y, intent.getIntExtra("return_appendix_scroll", 0));
            frame.putBoolean(AppendixActivity.EXTRA_OPENED_DIRECTLY, intent.getBooleanExtra("return_appendix_direct", false));
            push(frame);
        }
        intent.removeExtra(AppendixActivity.EXTRA_SELECTION);
        intent.removeExtra("return_appendix_tab");
        intent.removeExtra("return_appendix_scroll");
        intent.removeExtra("return_appendix_direct");
        int[] focus = null;
        if (tab == AppendixActivity.TAB_STROKES)
            focus = AppendixActivity.strokeSense(this, selection, openId, ReferenceDefinitions.text(target));
        else if (tab == AppendixActivity.TAB_LOCATIVES)
            focus = AppendixActivity.locativeSense(this, selection, form, target);
        detailScreen.open(target, focus);
        return true;
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (loaded && openRequestedEntry(intent)) return;
        if ("settings".equals(intent.getStringExtra("destination"))) {
            if (loaded) settingsPage();
        } else if (settingsOpen) {
            closeSettings();
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("favorites", MODE_PRIVATE);
        historyPrefs = getSharedPreferences("history", MODE_PRIVATE);
        favorites = new HashSet<>(prefs.getStringSet("entries", Collections.emptySet()));
        loadHistory();
        results.restore(state);
        settingsOpen = state != null && state.getBoolean("settingsOpen");
        if (state != null) {
            ArrayList<Bundle> saved = state.getParcelableArrayList("detailFrames");
            if (saved != null) detailBackStack.addAll(saved);
            pendingDetail = state.getBundle("currentDetail");
        }
        String restoreDetail = pendingDetail == null ? null : pendingDetail.getString("id");
        store = new DictionaryStore(this);
        final boolean restoreSettings = settingsOpen;
        final Set<String> startupFavorites = new HashSet<>(favorites);
        final boolean needsMigration = !prefs.getBoolean("migratedV1", false);
        // Keep the restored navigation stack and appendix selection until the DB is ready.
        results.show();
        new Thread(() -> {
            try {
                List<JSONObject> loadedRows = store.load();
                JSONObject restoredEntry = restoreDetail == null ? null : ((IndexedDictionary) loadedRows).byId().get(restoreDetail);
                if (!startupFavorites.isEmpty()) ImportCompatibility.get(this).migrateFavorites(startupFavorites);
                if (needsMigration) {
                    boolean hasLegacyFavorites = false;
                    for (String favorite : startupFavorites) if (favorite.indexOf('\u0001') >= 0) { hasLegacyFavorites = true; break; }
                    if (hasLegacyFavorites) {
                        for (JSONObject entry : loadedRows) {
                            if (startupFavorites.remove(legacyKey(entry))) startupFavorites.add(key(entry));
                        }
                    }
                    prefs.edit().putStringSet("entries", new HashSet<>(startupFavorites)).putBoolean("migratedV1", true).apply();
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    try {
                        entries = loadedRows;
                        favorites.clear();
                        favorites.addAll(startupFavorites);
                        MainActivity.this.loaded = true;
                        if (results.startupMenu != null) results.startupMenu.setEnabled(true);
                        boolean showSettings = restoreSettings || "settings".equals(getIntent().getStringExtra("destination"));
                        if (!openRequestedEntry(getIntent())) {
                            if (restoredEntry != null) detailScreen.restore(restoredEntry, pendingDetail);
                            else {
                                detailBackStack.clear();
                                results.refresh();
                            }
                            if (showSettings) settingsPage();
                        }
                        pendingDetail = null;
                        favoriteTransfers.onLoaded();
                    } catch (Exception e) { loadError(); }
                });
            } catch (Exception e) { runOnUiThread(() -> loadError()); }
        }, "dictionary-loader").start();
    }

    private void loadError() {
        if (isFinishing() || isDestroyed()) return;
        shell();
        label(tr("词库未能加载。请保留应用数据，检查存储空间后重试。"), 18);
    }

    private FrameLayout hostFrame;
    void shell() {
        detailScreen.detach();
        results.cancel();
        hostFrame = new FrameLayout(this);
        hostFrame.setBackgroundColor(UiTheme.colors(this).BG);
        root = UiTheme.wrapResponsive(this, hostFrame);
        root.setPadding(dp(18), dp(10), dp(18), dp(10));
        setContentView(hostFrame);
    }

    private TextView label(String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(UiTheme.colors(this).INK);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(6), 0, dp(6));
        root.addView(t);
        return t;
    }

    LinearLayout cardContainer(LinearLayout parent, int topMarginDp) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.card(this, UiTheme.colors(this).SURFACE, UiTheme.colors(this).BORDER, UiTheme.RADIUS_CARD));
        UiTheme.clipRounded(card, UiTheme.RADIUS_CARD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topMarginDp);
        parent.addView(card, lp);
        return card;
    }

    void openInputGuide() { hideKeyboard(); startActivity(new android.content.Intent(this, InputGuideActivity.class)); }
    void openAppendix(String strokeId) {
        hideKeyboard();
        android.content.Intent intent = new android.content.Intent(this, AppendixActivity.class);
        if (strokeId != null && !strokeId.isEmpty()) intent.putExtra(AppendixActivity.EXTRA_STROKE_ID, strokeId);
        startActivity(intent);
    }

    void openAppendixTab(int tab) {
        hideKeyboard();
        android.content.Intent intent = new android.content.Intent(this, AppendixActivity.class);
        intent.putExtra(AppendixActivity.EXTRA_TAB, tab);
        startActivity(intent);
    }

    void home() {
        detailBackStack.clear();
        beforeSettingsDetail = null;
        pendingDetail = null;
        results.show();
    }

    private void push(Bundle frame) {
        if (detailBackStack.size() >= 32) detailBackStack.removeFirst();
        detailBackStack.addLast(frame);
    }

    void openLinkedEntry(JSONObject target, int[] focus) {
        if (target == null || key(target).equals(detailId)) return;
        push(detailScreen.position());
        detailScreen.open(target, focus);
    }

    private boolean restorePreviousEntry() {
        while (!detailBackStack.isEmpty() && detailBackStack.peekLast().containsKey("id")) {
            Bundle frame = detailBackStack.removeLast();
            JSONObject previous = findById(frame.getString("id"));
            if (previous != null) {
                detailScreen.restore(previous, frame);
                return true;
            }
        }
        return false;
    }

    void navigateBackFromDetail() {
        if (restorePreviousEntry()) return;
        if (detailBackStack.isEmpty()) { home(); return; }
        Bundle appendix = detailBackStack.removeLast();
        // Restore the page underneath the appendix too (entry -> plate -> entry).
        if (!restorePreviousEntry()) home();
        if (!appendix.getBoolean(AppendixActivity.EXTRA_OPENED_DIRECTLY)) settingsPage();
        startActivity(new android.content.Intent(this, AppendixActivity.class).putExtras(appendix));
    }

    void settingsPage() {
        if (!settingsOpen) {
            beforeSettingsView = details ? null : hostFrame;
            beforeSettings = details ? null : root;
            beforeSettingsLanguage = UiText.language(this);
            beforeSettingsTranslit = TransliterationDisplay.style(this);
            beforeSettingsDetail = details ? detailScreen.position() : null;
        }
        audio.stopAudio();
        results.closeDrawerImmediately();
        details = false;
        settingsOpen = true;
        hideKeyboard();
        shell();

        settings.show();
    }

    @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (!favoriteTransfers.accept(request, result, data)) transfers.accept(request, result, data);
    }

    @Override protected void onDestroy() {
        results.destroy();
        transfers.dismiss();
        super.onDestroy();
    }
    @Override protected void onStop() { audio.stopAudio(); super.onStop(); }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        VerticalSelection.observeTouch(this, event);
        return super.dispatchTouchEvent(event);
    }

    @Override public void onBackPressed() {
        if (VerticalSelection.dismiss(this)) return;
        if (!details && !settingsOpen && results.isDrawerOpen()) { results.closeDrawer(); return; }
        if (!details && !settingsOpen && results.isFavoritesOnly()) { results.exitFavorites(); return; }
        if (settingsOpen) closeSettings();
        else if (details) navigateBackFromDetail();
        else if (results.searching) results.exitSearch();
        else moveTaskToBack(true);
    }
    @Override public void onSaveInstanceState(Bundle out) {
        results.save(out);
        out.putBoolean("settingsOpen", settingsOpen);
        Bundle current = details ? detailScreen.position() :
                (settingsOpen ? beforeSettingsDetail : pendingDetail);
        if (current != null) {
            out.putBundle("currentDetail", current);
            out.putParcelableArrayList("detailFrames", new ArrayList<>(detailBackStack));
        }
        super.onSaveInstanceState(out);
    }
}

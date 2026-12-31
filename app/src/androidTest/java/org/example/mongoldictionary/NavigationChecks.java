package org.example.mongoldictionary;

import android.app.*;
import android.os.*;
import android.widget.EditText;
import java.lang.reflect.*;

final class NavigationChecks {
    static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    static void call(Object target, String name) throws Exception {
        Method m = target.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(target);
    }

    interface Check {
        boolean ready() throws Exception;
    }

    static void await(Instrumentation i, Check check) throws Exception {
        long end = SystemClock.uptimeMillis() + 30000;
        while (SystemClock.uptimeMillis() < end) {
            boolean[] ready = {false};
            Throwable[] error = {null};
            i.runOnMainSync(() -> {
                try {
                    ready[0] = check.ready();
                } catch (Throwable e) {
                    error[0] = e;
                }
            });
            if (error[0] != null) throw new AssertionError(error[0]);
            if (ready[0]) return;
            SystemClock.sleep(25);
        }
        throw new AssertionError("Navigation timed out");
    }

    static String run(Instrumentation i) throws Exception {
        long start = SystemClock.uptimeMillis();
        MainActivity main = (MainActivity) i.startActivitySync(
                new android.content.Intent(i.getTargetContext(), MainActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        await(i, () -> (Boolean) field(main, "loaded"));
        long readyMs = SystemClock.uptimeMillis() - start;

        // Search state must survive settings open/close and detail open/back cleanly.
        i.runOnMainSync(() -> {
            try {
                main.results.searching = true;
                call(main, "home");
                ((EditText) field(main.results, "search")).setText("kereg");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        await(i, () -> !((java.util.List<?>) field(main.results, "visible")).isEmpty());
        Object mainRoot = field(main, "root");

        // Settings open and back must restore the existing home tree and query without rebuilding.
        i.runOnMainSync(main::settingsPage);
        await(i, () -> (Boolean) field(main, "settingsOpen"));
        i.runOnMainSync(main::onBackPressed);
        await(i, () -> !(Boolean) field(main, "settingsOpen"));
        if (field(main, "root") != mainRoot || !"kereg".equals(field(main.results, "query"))) {
            throw new AssertionError("Settings lost dictionary state");
        }

        // Detail -> Back must restore the search query and ListView scroll offset.
        i.runOnMainSync(() -> {
            try {
                android.widget.ListView list = (android.widget.ListView) field(main.results, "list");
                list.setSelectionFromTop(2, -8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        i.waitForIdleSync();
        int[] position = {0};
        int[] top = {0};
        i.runOnMainSync(() -> {
            try {
                android.widget.ListView list = (android.widget.ListView) field(main.results, "list");
                position[0] = list.getFirstVisiblePosition();
                top[0] = list.getChildAt(0).getTop();
                list.performItemClick(list.getChildAt(0), position[0], position[0]);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        await(i, () -> main.details);
        i.runOnMainSync(main::onBackPressed);
        await(i, () -> !main.details
                && ((android.widget.ListView) field(main.results, "list")).getChildCount() > 0
                && ((android.widget.ListView) field(main.results, "list")).getFirstVisiblePosition() == position[0]);
        if (!"kereg".equals(field(main.results, "query"))) {
            throw new AssertionError("Back lost query");
        }
        i.runOnMainSync(() -> {
            try {
                android.widget.ListView list = (android.widget.ListView) field(main.results, "list");
                if (Math.abs(list.getChildAt(0).getTop() - top[0]) > 2) {
                    throw new AssertionError("Back lost list offset");
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        // A settings round trip during the debounce interval must resume the query.
        EditText search = (EditText)field(main.results,"search");
        i.runOnMainSync(() -> {
            search.setText("mori");
            main.settingsPage();
            main.closeSettings();
        });
        await(i, () -> !((java.util.List<?>)field(main.results,"visible")).isEmpty()
                && !(Boolean)field(main.results,"pendingSearch"));
        deepReturn(i, main);
        return "Main ready=" + readyMs + " ms; PASS: settings round-trip and detail back preserved search, reading positions and history across recreation";
    }

    private static void deepReturn(Instrumentation i, MainActivity main) throws Exception {
        String first = "entry-843d2283-d35d-5f8b-930a-1e603aa73b0e";
        String second = "entry-c3b86b66-ac7e-5bea-9fe0-5211a8700b66";
        CrossReferences.ResolvedRef last = SenseChecks.example((IndexedDictionary)main.entries,
                "entry-099c1f60-07c1-5be6-9c95-f9942ff79b99","⑥〈转〉炊");
        i.runOnMainSync(() -> main.detailScreen.detail(main.findById(first)));
        Bundle a = scrollDetail(i,main,177);
        i.runOnMainSync(() -> main.openLinkedEntry(main.findById(second),null));
        Bundle b = scrollDetail(i,main,281);
        i.runOnMainSync(() -> main.openLinkedEntry(last.target,last.focus));
        await(i, () -> {
            VerticalTextView text = (VerticalTextView)field(main.detailScreen,"definition");
            int start = (int)field(text,"highlightStart");
            return start >= 0 && text.source.startsWith("⑥〈转〉炊",start);
        });
        java.util.List<String> history = new java.util.ArrayList<>(main.history);
        i.runOnMainSync(main::onBackPressed);
        await(i, () -> atPosition(main,b));
        if (!history.equals(main.history)) throw new AssertionError("Back rewrote history");
        Instrumentation.ActivityMonitor monitor = i.addMonitor(MainActivity.class.getName(), null, false);
        i.runOnMainSync(main::recreate);
        MainActivity restored = (MainActivity)i.waitForMonitorWithTimeout(monitor,12000);
        if (restored == null || restored == main) throw new AssertionError("Missing recreated activity");
        await(i, () -> restored.loaded && atPosition(restored,b));
        if (!history.equals(restored.history)) throw new AssertionError("Recreation rewrote history");
        i.runOnMainSync(restored::settingsPage);
        await(i, () -> restored.settingsOpen);
        i.runOnMainSync(restored::onBackPressed);
        await(i, () -> atPosition(restored,b));
        if (!history.equals(restored.history)) throw new AssertionError("Settings rewrote history");
        i.runOnMainSync(restored::onBackPressed);
        await(i, () -> atPosition(restored,a));
        if (!history.equals(restored.history)) throw new AssertionError("Nested back rewrote history");
        i.runOnMainSync(restored::finish);
    }

    // Run separately on a phone emulator that permits orientation changes.
    static void rotation(Instrumentation i) throws Exception {
        MainActivity main = (MainActivity)i.startActivitySync(new android.content.Intent(
                i.getTargetContext(), MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        await(i, () -> main.loaded);
        i.runOnMainSync(() -> main.detailScreen.detail(main.findById("entry-843d2283-d35d-5f8b-930a-1e603aa73b0e")));
        Bundle a = scrollDetail(i, main, 723);
        i.runOnMainSync(() -> main.openLinkedEntry(main.findById("entry-c3b86b66-ac7e-5bea-9fe0-5211a8700b66"), null));
        Bundle b = scrollDetail(i, main, 1026);
        java.util.List<String> history = new java.util.ArrayList<>(main.history);
        int orientation = main.getResources().getConfiguration().orientation;
        int requested = orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        Instrumentation.ActivityMonitor monitor = i.addMonitor(MainActivity.class.getName(), null, false);
        i.runOnMainSync(() -> main.setRequestedOrientation(requested));
        MainActivity rotated = (MainActivity)i.waitForMonitorWithTimeout(monitor, 12000);
        if (rotated == null || rotated == main || rotated.getResources().getConfiguration().orientation == orientation)
            throw new AssertionError("Device did not rotate");
        await(i, () -> rotated.loaded && anchorVisible(rotated,b));
        i.runOnMainSync(rotated::onBackPressed);
        await(i, () -> anchorVisible(rotated,a));
        if (!history.equals(rotated.history)) throw new AssertionError("Rotation changed history");
        i.runOnMainSync(rotated::finish);
    }

    private static boolean anchorVisible(MainActivity main, Bundle saved) throws Exception {
        if (!saved.getString("id").equals(main.detailId) || field(main.detailScreen,"restoring") != null) return false;
        VerticalTextView text = (VerticalTextView)field(main.detailScreen,"definition");
        android.graphics.Rect visible = new android.graphics.Rect();
        int anchor = saved.getInt("anchor");
        if (anchor <= 0 || !text.getLocalVisibleRect(visible)) return false;
        android.graphics.Rect bounds = text.anchorBounds(anchor);
        return bounds != null && visible.contains(bounds.centerX(), bounds.centerY());
    }

    private static Bundle scrollDetail(Instrumentation i, MainActivity main, int x) throws Exception {
        await(i, () -> ((android.view.View)field(main.detailScreen,"definition")).getWidth()>0);
        android.widget.HorizontalScrollView columns =
                (android.widget.HorizontalScrollView)field(main.detailScreen,"columns");
        android.widget.ScrollView page = (android.widget.ScrollView)field(main.detailScreen,"page");
        Bundle[] state = new Bundle[1];
        i.runOnMainSync(() -> {
            columns.scrollTo(x,0);
            page.scrollTo(0,90);
            state[0] = main.detailScreen.position();
        });
        if (state[0].getInt("x")<=0) throw new AssertionError("Expected long definition");
        return state[0];
    }

    private static boolean atPosition(MainActivity main, Bundle expected) throws Exception {
        if (!expected.getString("id").equals(main.detailId) || field(main.detailScreen,"restoring")!=null)
            return false;
        Bundle actual = main.detailScreen.position();
        return expected.getInt("x")==actual.getInt("x") && expected.getInt("y")==actual.getInt("y");
    }
}

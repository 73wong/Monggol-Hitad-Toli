package org.example.mongoldictionary;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/** Private cache, exposed only by a read grant for one random URI in the share sheet. */
public final class FavoriteShareProvider extends ContentProvider {
    static final String MIME = "text/csv";
    private static final long LIFETIME = 24L * 60 * 60 * 1000;
    private static final String[] COLUMNS = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};

    private static File folder(Context context) { return new File(context.getCacheDir(), "favorite-shares"); }

    static Uri create(Context context, Map<String,JSONObject> catalog, Set<String> stars) throws IOException {
        File dir = folder(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create share folder");
        File[] files = dir.listFiles();
        if (files != null) for (File file : files)
            if (file.lastModified() < System.currentTimeMillis() - LIFETIME) file.delete();
        String token = UUID.randomUUID().toString();
        File file = new File(dir, token);
        try (OutputStream stream = new FileOutputStream(file)) {
            FavoritesCsv.write(stream, catalog, stars);
        } catch (IOException e) {
            file.delete();
            throw e;
        }
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".favorites")
                .appendPath(token).appendPath(FavoriteTransfers.filename()).build();
    }

    private File resolve(Uri uri) {
        List<String> parts = uri.getPathSegments();
        if (parts.size() != 2 || !parts.get(0).matches("[0-9a-f-]{36}") ||
                !parts.get(1).matches("toli-favorites-[0-9]{4}-[0-9]{2}-[0-9]{2}\\.csv")) return null;
        File file = new File(folder(getContext()), parts.get(0));
        return file.isFile() && file.lastModified() >= System.currentTimeMillis() - LIFETIME ? file : null;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return MIME; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (file == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
        File file = resolve(uri);
        if (file == null) return null;
        String[] columns = projection == null ? COLUMNS : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(uri.getLastPathSegment());
            else if (OpenableColumns.SIZE.equals(column)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}

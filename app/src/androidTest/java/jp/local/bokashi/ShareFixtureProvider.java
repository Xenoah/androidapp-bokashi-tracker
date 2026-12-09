package jp.local.bokashi;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class ShareFixtureProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        if ("video".equals(uri.getLastPathSegment())) return "video/mp4";
        if ("text".equals(uri.getLastPathSegment())) return "text/plain";
        return "image/jpeg";
    }

    private synchronized File file(Uri uri) throws FileNotFoundException {
        Context ctx = getContext();
        String kind = uri.getLastPathSegment();
        if (!Arrays.asList("photo", "slowphoto", "video", "invalid", "revoked", "multiple", "text").contains(kind)) {
            throw new FileNotFoundException("Unknown synthetic fixture");
        }
        File output = new File(ctx.getCacheDir(), "fixture-" + kind);
        if (output.isFile()) return output;
        try (FileOutputStream sink = new FileOutputStream(output)) {
            if ("video".equals(kind) || "photo".equals(kind) || "slowphoto".equals(kind) || "revoked".equals(kind)) {
                boolean video = "video".equals(kind);
                Context assets = video ? ctx : ctx.createPackageContext("jp.local.bokashi", 0);
                try (InputStream source = assets.getAssets().open(video ? "initial-faces.mp4" : "sample/studio.jpg")) {
                    byte[] buffer = new byte[65536];
                    int size;
                    while ((size = source.read(buffer)) != -1) sink.write(buffer, 0, size);
                }
            } else {
                sink.write("unsupported synthetic fixture".getBytes(StandardCharsets.UTF_8));
            }
            return output;
        } catch (Exception e) {
            output.delete();
            FileNotFoundException failure = new FileNotFoundException("Synthetic fixture unavailable");
            failure.initCause(e);
            throw failure;
        }
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only");
        if ("slowphoto".equals(uri.getLastPathSegment()) && "jp.local.bokashi".equals(getCallingPackage())) {
            android.os.SystemClock.sleep(8000);
        }
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String col : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                row.add("video/mp4".equals(getType(uri)) ? "共有サンプル.mp4" : "共有サンプル.jpg");
            } else if (OpenableColumns.SIZE.equals(col)) {
                try { row.add(file(uri).length()); } catch (FileNotFoundException e) { row.add(null); }
            } else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
}

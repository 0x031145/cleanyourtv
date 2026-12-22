package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lets tools/theme.sh write the theme files into {@link Config#dir} on firmware where the adb shell is
 * locked out of Android/data (TCL G07, Android 11). Only the files {@link ThemeFiles} allows, and only for
 * callers holding WRITE_SECURE_SETTINGS, which the adb shell has and ordinary apps cannot get.
 *
 *   content write --uri content://com.gathin.tvhome.theme/config.json < /data/local/tmp/config.json
 *   content write --uri content://com.gathin.tvhome.theme/wallpapers/dusk.jpg < /data/local/tmp/dusk.jpg
 *   content delete --uri content://com.gathin.tvhome.theme/config.json
 *   content delete --uri content://com.gathin.tvhome.theme/wallpapers      (every image in the collection)
 *   content read --uri content://com.gathin.tvhome.theme/order.txt         (the owner's tile order, read-only)
 *   content read --uri content://com.gathin.tvhome.theme/tile/com.netflix.ninja.png   (that app's tile, 320x180)
 *   content read --uri content://com.gathin.tvhome.theme/labels.tsv        (package TAB name, apps with a launcher entry)
 */
public class ThemeProvider extends ContentProvider {

    static final String LABELS = "labels.tsv";
    static final String TILE_DIR = "tile";
    static final String TILE_SUFFIX = ".png";
    private static final int TILE_WIDTH = 320, TILE_HEIGHT = 180;
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");

    private File file(Uri uri) throws FileNotFoundException {
        String path = ThemeFiles.path(uri.getPathSegments());
        File dir = Config.dir(getContext());
        if (dir == null || path == null) throw new FileNotFoundException(String.valueOf(uri));
        File f = new File(dir, path);
        File parent = f.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new FileNotFoundException(String.valueOf(uri));
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        // The owner's tile order (reorder mode, dock edits) is private; a config editor may read it, never write it.
        if (isOrder(uri)) {
            if (!"r".equals(mode)) throw new FileNotFoundException(String.valueOf(uri));
            return ParcelFileDescriptor.open(Order.file(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
        }
        if (isLabels(uri)) {
            if (!"r".equals(mode)) throw new FileNotFoundException(String.valueOf(uri));
            return labels();
        }
        // A tile's artwork for a config editor; drawn off screen, nothing shows on the TV.
        String tilePkg = tilePackage(uri.getPathSegments());
        if (tilePkg != null) {
            if (!"r".equals(mode)) throw new FileNotFoundException(String.valueOf(uri));
            return tile(tilePkg);
        }
        File f = file(uri);
        if (mode.contains("w")) {
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_WRITE_ONLY
                    | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** tile/&lt;package&gt;.png: the package name, or null when the uri is not a tile request. */
    static String tilePackage(List<String> segments) {
        if (segments.size() != 2 || !TILE_DIR.equals(segments.get(0))) return null;
        String name = segments.get(1);
        if (!name.endsWith(TILE_SUFFIX)) return null;
        String pkg = name.substring(0, name.length() - TILE_SUFFIX.length());
        return PACKAGE.matcher(pkg).matches() ? pkg : null;
    }

    /**
     * The app's banner, or its icon on a dark tile when it has none, as a 320x180 PNG in a temporary file. Home's
     * own choices (app_banners, icon_tiles, uniform_tiles) are not applied: the editor shows the app, not the theme.
     */
    private ParcelFileDescriptor tile(String pkg) throws FileNotFoundException {
        Context ctx = getContext();
        PackageManager pm = ctx.getPackageManager();
        ResolveInfo ri = launchEntry(pm, pkg, Intent.CATEGORY_LEANBACK_LAUNCHER);
        if (ri == null) ri = launchEntry(pm, pkg, Intent.CATEGORY_LAUNCHER);
        if (ri == null) throw new FileNotFoundException(pkg);
        Drawable banner = AppAdapter.loadBanner(ctx, pm, ri);
        if (banner == null) banner = AppAdapter.iconBanner(ctx, ri.loadIcon(pm));
        Bitmap bitmap = Bitmap.createBitmap(TILE_WIDTH, TILE_HEIGHT, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            banner.setBounds(0, 0, TILE_WIDTH, TILE_HEIGHT);
            banner.draw(new Canvas(bitmap));
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, png);
        } catch (RuntimeException e) {
            // Another app's drawable can throw while drawing; the caller gets "no tile", not a crash.
            throw new FileNotFoundException(pkg + ": " + e);
        } finally {
            bitmap.recycle();
        }
        return readOnly(png.toByteArray(), pkg);
    }

    /**
     * labels.tsv: "package&lt;TAB&gt;name" for every app with a TV or a phone launcher entry, the name as Home shows it
     * before app_labels (the TV entry's name when an app has both).
     */
    private ParcelFileDescriptor labels() throws FileNotFoundException {
        PackageManager pm = getContext().getPackageManager();
        Map<String, String> names = new LinkedHashMap<>();
        for (String category : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (!names.containsKey(pkg)) names.put(pkg, Cards.cleanLabel(String.valueOf(ri.loadLabel(pm)), pkg));
            }
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : names.entrySet()) {
            text.append(entry.getKey()).append('\t').append(entry.getValue()).append('\n');
        }
        return readOnly(text.toString().getBytes(StandardCharsets.UTF_8), LABELS);
    }

    /** Hands bytes to the caller through a temporary file that is gone once the descriptor is open. */
    private ParcelFileDescriptor readOnly(byte[] data, String what) throws FileNotFoundException {
        File out = null;
        try {
            out = File.createTempFile("provider", ".tmp", getContext().getCacheDir());
            try (FileOutputStream stream = new FileOutputStream(out)) {
                stream.write(data);
            }
            return ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException e) {
            throw new FileNotFoundException(what + ": " + e.getMessage());
        } finally {
            // The open descriptor keeps the data readable; the name is never needed again, even after a failure.
            if (out != null && !out.delete()) Log.w("TvHome.Theme", "Could not delete " + out.getName());
        }
    }

    private static boolean isLabels(Uri uri) {
        List<String> segments = uri.getPathSegments();
        return segments.size() == 1 && LABELS.equals(segments.get(0));
    }

    private static ResolveInfo launchEntry(PackageManager pm, String pkg, String category) {
        List<ResolveInfo> found = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(pkg), 0);
        return found.isEmpty() ? null : found.get(0);
    }

    private static boolean isOrder(Uri uri) {
        List<String> segments = uri.getPathSegments();
        return segments.size() == 1 && Order.FILE_NAME.equals(segments.get(0));
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        if (isOrder(uri) || isLabels(uri) || tilePackage(uri.getPathSegments()) != null) return 0;
        File dir = Config.dir(getContext());
        if (dir != null && ThemeFiles.isCollection(uri.getPathSegments())) {
            File[] images = new File(dir, ThemeFiles.WALLPAPERS).listFiles((d, name) -> ThemeFiles.collectionImage(name));
            int n = 0;
            if (images != null) for (File f : images) if (f.delete()) n++;
            return n;
        }
        try {
            return file(uri).delete() ? 1 : 0;
        } catch (FileNotFoundException e) {
            return 0;
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}

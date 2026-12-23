package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Displays and rotates a theme's local wallpaper images while Home is visible. */
final class WallpaperPlayer {
    private final FrameLayout root;
    private final WallpaperStage image;
    /** wallpaper_crossfade_ms: how long a new picture fades in over the last one; 0 swaps at once. */
    private final long crossfadeMs;
    /** idle_wallpaper_seconds: the picture again, over all of Home, while Home is idle; null until first used. */
    private WallpaperStage cover;
    /** Views drawn over the picture on the cover, such as the clock (idle_wallpaper_clock). */
    private View[] onCover = new View[0];
    private boolean covered;
    private final int backgroundColor;
    private final List<File> files;
    private final long interval;
    private final String order;
    private final SharedPreferences preferences;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    /** The tick for a rotation shorter than Home's minute tick (wallpaper_rotation_seconds). */
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!active || closed) return;
            update();
            ticker.postDelayed(this, interval);
        }
    };
    private final Random random = new Random();
    /** shuffle_all: the seed of the round in progress, kept in the rotation's preferences. */
    private static final String ROUND_SEED = "round_seed";
    /** How long the cover takes to come and go: calmer with reduced_motion, at once without animations. */
    private final long coverInMs, coverOutMs;
    /** A dropped picture is recycled this much later: a frame already queued may still draw it. */
    private static final long RECYCLE_DELAY_MS = 500;
    private final int width;
    /** config wallpaper_true_color: ARGB_8888 instead of RGB_565. */
    private final Bitmap.Config bitmapConfig;
    private final int height;
    /** wallpaper_dim as an ARGB black, painted into each picture once instead of a full-screen shade view. */
    private final int dimColor;
    /** The picture on screen, released once the next one has been drawn. */
    private Bitmap current;
    private boolean active;
    private boolean closed;
    private boolean loading;
    private String displayed = "";
    /** wallpaper_captions: the shown picture's name from wallpapers/captions.txt; null when off or there are none. */
    private final TextView caption;
    private final Map<String, String> names;
    /** The grid is scrolled away from the dock, so the caption is faded out (scrolledAway). */
    private boolean captionAway;
    /** wallpaper_moods: the collection's groups by time of day; empty rotates through all of it. */
    private final Map<String, Set<String>> moods;
    /** config.xml latitude and longitude for the sun's times, and today's {sunrise, sunset} once worked out. */
    private final String latitude, longitude;
    private LocalDate sunDay;
    private int[] sun;

    WallpaperPlayer(Context context, FrameLayout root, Config config) {
        this.root = root;
        backgroundColor = config.backgroundColor;
        files = new ArrayList<>(config.wallpapers);
        interval = config.wallpaperIntervalMs();
        crossfadeMs = config.animations ? config.wallpaperCrossfadeMs : 0;
        coverInMs = !config.animations ? 0 : config.reducedMotion ? 200 : 1200;
        coverOutMs = !config.animations ? 0 : config.reducedMotion ? 100 : 250;
        bitmapConfig = config.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        // The dim is painted into the picture (decode), so no full-screen shade layer is drawn on every frame.
        dimColor = config.wallpaperDim > 0 ? (config.wallpaperDim * 255 / 100) << 24 : 0;
        order = config.wallpaperOrder;
        preferences = context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        moods = config.wallpaperMoods;
        latitude = moods.isEmpty() ? "" : context.getString(R.string.latitude);
        longitude = moods.isEmpty() ? "" : context.getString(R.string.longitude);
        // Playback state belongs to one collection. Changing the collection starts from its first
        // picture instead of resuming a filename that belonged to the previous one.
        String collection = collectionKey(files);
        if (!collection.equals(preferences.getString("collection", ""))) {
            preferences.edit().putString("collection", collection)
                    .remove("image").remove("changed").apply();
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        width = metrics.widthPixels;
        height = metrics.heightPixels;
        image = new WallpaperStage(context, this::dropped);
        names = config.wallpaperCaptions && config.wallpaperEnabled && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        caption = names.isEmpty() ? null : makeCaption(context, root);
        if (config.wallpaperEnabled && !files.isEmpty()) {
            root.addView(image, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            showFirst();
        }
    }

    /**
     * The picture Home opens with is decoded right here, on the main thread, as the single wallpaper always was:
     * Home's first frame already has it instead of drawing the plain colour and the picture popping in later.
     * Only the later changes of a rotation decode in the background.
     */
    private void showFirst() {
        String previous = preferences.getString("image", "");
        List<File> playable = playable();
        File first = WallpaperRotation.find(playable, previous);
        if (first == null) first = pickNext(playable, previous);
        while (first != null) {
            Bitmap bitmap = decode(first);
            if (bitmap != null) {
                show(bitmap);
                // The picture covers the whole screen: the root's plain colour under it is overdraw.
                root.setBackground(null);
                displayed = first.getName();
                showCaption(false);
                long now = System.currentTimeMillis();
                if (!displayed.equals(previous) && WallpaperRotation.clockSet(now)) {
                    preferences.edit().putString("image", displayed).putLong("changed", now).apply();
                }
                return;
            }
            files.remove(first);   // unreadable or over 4K: try another, or keep the plain colour
            playable = playable();
            first = pickNext(playable, previous);
        }
    }

    /** The next picture for wallpaper_order; shuffle_all keeps its round's seed with the last picture shown. */
    private File pickNext(List<File> playable, String previous) {
        if (!WallpaperRotation.ORDER_SHUFFLE_ALL.equals(order)) {
            return WallpaperRotation.pick(playable, previous, order, random);
        }
        long seed = preferences.getLong(ROUND_SEED, 0);
        File next = seed == 0 ? null : WallpaperRotation.nextInRound(playable, previous, seed);
        if (next != null) return next;
        seed = random.nextLong() | 1;   // 0 means "no round yet"
        preferences.edit().putLong(ROUND_SEED, seed).apply();
        return WallpaperRotation.firstOfRound(playable, previous, seed);
    }

    void start() {
        active = true;
        update();
        // Home's minute tick drives a rotation of a minute or more; a shorter one (wallpaper_rotation_seconds) has
        // its own tick, which runs only while Home is visible.
        ticker.removeCallbacks(tick);
        if (interval > 0 && interval < 60_000L) ticker.postDelayed(tick, interval);
    }

    void stop() {
        active = false;
        ticker.removeCallbacks(tick);
    }

    /** Drops the wallpaper texture when Home is hidden and Android asks the process to free memory. */
    void releaseForMemoryPressure() {
        if (current == null) return;
        uncover(false);
        image.clear();
        // The renderer may still have a queued frame that references this hardware bitmap. Drop our references and
        // let Android reclaim its native buffer after rendering releases it instead of recycling it mid-frame.
        current = null;
        displayed = "";
        root.setBackgroundColor(backgroundColor);
    }

    /** The pictures the rotation picks from now: wallpaper_moods' group for the time of day, or the whole collection. */
    private List<File> playable() {
        if (moods.isEmpty()) return files;
        LocalDateTime now = LocalDateTime.now();
        if (!now.toLocalDate().equals(sunDay)) {
            sunDay = now.toLocalDate();
            sun = WallpaperMood.sun(sunDay, latitude, longitude, ZoneId.systemDefault());
        }
        return WallpaperMood.select(files, moods, WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    void close() {
        active = false;
        ticker.removeCallbacks(tick);
        closed = true;
        decoder.shutdownNow();
    }

    void update() {
        if (!active || closed || loading || files.isEmpty()) return;
        // Before network time arrives a TV without a clock battery reads 1970: changing now would flip the picture
        // at boot and again once the clock is set. The picture from showFirst stays until the time is real.
        if (!WallpaperRotation.clockSet(System.currentTimeMillis()) && !displayed.isEmpty()) return;
        String previous = preferences.getString("image", "");
        // A picture outside the time of day's group (the group changed) is replaced at once, not after the interval.
        List<File> playable = playable();
        File selected = WallpaperRotation.find(playable, previous);
        long changed = preferences.getLong("changed", 0);
        if (selected == null || WallpaperRotation.due(changed, System.currentTimeMillis(), interval)) {
            selected = pickNext(playable, previous);
        }
        if (selected == null || selected.getName().equals(displayed)) return;
        File next = selected;
        loading = true;
        decoder.execute(() -> {
            Bitmap bitmap = decode(next);
            root.post(() -> {
                loading = false;
                if (closed || !active) {
                    if (bitmap != null) bitmap.recycle();
                    return;
                }
                if (bitmap == null) {
                    files.remove(next);
                    Log.w("TvHome.Wallpaper", "Skipping unreadable image: " + next.getName());
                    update();
                    return;
                }
                show(bitmap);
                displayed = next.getName();
                showCaption(true);
                // The next change is due an interval after this one, not after the tick that asked for it: with
                // the decode in between, the tick would come early and skip a turn.
                if (interval > 0 && interval < 60_000L) {
                    ticker.removeCallbacks(tick);
                    ticker.postDelayed(tick, interval);
                }
                long now = System.currentTimeMillis();
                if ((!displayed.equals(previous) || changed == 0) && WallpaperRotation.clockSet(now)) {
                    preferences.edit().putString("image", displayed).putLong("changed", now).apply();
                }
            });
        });
    }

    /**
     * Small light text under the top-right buttons, above everything else and never focusable. It sits a gap
     * below the buttons' row rather than flush against it; the offset is fixed, so a taller top bar (font scale,
     * an extra date line) eats into that gap — and it has to stay clear of the clock block and of the tiles.
     */
    private static TextView makeCaption(Context context, FrameLayout root) {
        float dp = context.getResources().getDisplayMetrics().density;
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setTextColor(0xD9FFFFFF);
        text.setShadowLayer(6 * dp, 0, dp, 0xCC000000);
        // Room for the shadow (6 dp of blur, 1 dp down) inside the view: Home's root, and the layer a fade draws
        // through, cut everything at the view's edges, which left a hard-edged dark box around the text. The
        // margins below take the padding back, so the text stays where it was.
        int pad = Math.round(8 * dp);
        text.setPadding(pad, pad, pad, pad);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxWidth(Math.round(520 * dp) + 2 * pad);
        text.setFocusable(false);
        text.setAlpha(0f);
        try {
            text.setTypeface(UiFont.get(context, R.string.font_regular));
        } catch (Exception ignored) {
            // the system font is fine
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        params.topMargin = Math.round(137 * dp) - pad;
        params.setMarginEnd(Math.round(62 * dp) - pad);
        // In a holder of its own, so scrolling can fade it (scrolledAway) without fighting the picture-change fade.
        FrameLayout holder = new FrameLayout(context);
        holder.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(holder, params);
        return text;
    }

    /**
     * Home scrolled away from the dock (true) or back to it (false). The caption sits on the screen, not in the
     * grid, so rows scrolled up under it would put the text over the tiles: it fades out while the grid is scrolled.
     */
    void scrolledAway(boolean away) {
        if (caption == null || away == captionAway) return;
        captionAway = away;
        View holder = (View) caption.getParent();
        holder.animate().cancel();
        holder.animate().alpha(away ? 0f : 1f).setDuration(away ? 150 : 300).start();
    }

    /** The displayed picture's name, faded across a change; a picture without a name hides the caption. */
    private void showCaption(boolean fade) {
        if (caption == null) return;
        String name = names.get(displayed);
        caption.animate().cancel();
        if (name == null) {
            caption.setAlpha(0f);
            return;
        }
        caption.setContentDescription(name);
        if (!fade || caption.getAlpha() == 0f) {
            caption.setText(name);
            caption.setAlpha(1f);
            return;
        }
        caption.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            caption.setText(name);
            caption.animate().alpha(1f).setDuration(350).start();
        }).start();
    }

    /** Names plus sizes: enough to notice a different collection without hashing every image. */
    private static String collectionKey(List<File> images) {
        StringBuilder key = new StringBuilder();
        for (File file : images) key.append(file.getName()).append(':').append(file.length()).append(';');
        return key.toString();
    }

    /** Puts a picture on screen and releases the previous one once the fade has ended and a frame has drawn it. */
    private void show(Bitmap bitmap) {
        Bitmap old = current;
        current = bitmap;
        // The wallpaper covers the whole root; avoid drawing the fallback colour under it.
        root.setBackground(null);
        boolean coverShown = cover != null && cover.getVisibility() == View.VISIBLE;
        // Under a cover that hides it the change need not fade: one full-screen fade is drawn, not two.
        image.show(bitmap, coverShown && covered && cover.getAlpha() == 1f ? 0 : crossfadeMs);
        if (coverShown) cover.show(bitmap, crossfadeMs);
        // The stages hand the old picture to dropped() once no fade draws it any more.
    }

    /**
     * A stage stopped drawing a picture. It is recycled a little later if nothing shows it by then; while Home is
     * hidden (releaseForMemoryPressure) or gone, Android reclaims it instead, as a queued frame may still use it.
     */
    private void dropped(Bitmap bitmap) {
        root.postDelayed(() -> {
            if (active && !closed && bitmap != current && !image.holds(bitmap)
                    && (cover == null || !cover.holds(bitmap))) {
                bitmap.recycle();
            }
        }, RECYCLE_DELAY_MS);
    }

    /** Views to keep on screen over the cover, in drawing order; set before the first cover(). */
    void keepOnCover(View... views) {
        onCover = views;
    }

    /** Whether Home shows only the picture (cover). */
    boolean covered() {
        return covered;
    }

    /** Fades the picture in over all of Home's tiles and text; the rotation goes on underneath and on it. */
    void cover() {
        if (covered || closed || current == null) return;
        covered = true;
        if (cover == null) {
            cover = new WallpaperStage(root.getContext(), this::dropped);
            for (View view : onCover) cover.addView(view);
            cover.setAlpha(0f);
            root.addView(cover, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        cover.animate().cancel();
        // Over anything added to Home since; moving it lays Home out again, so only when something is above it.
        if (root.getChildAt(root.getChildCount() - 1) != cover) cover.bringToFront();
        if (cover.getVisibility() != View.VISIBLE) {
            cover.setAlpha(0f);
            cover.setVisibility(View.VISIBLE);
        }
        cover.show(current, 0);
        // Once the cover is opaque, the wallpaper under it need not be drawn: one full-screen picture less per frame.
        cover.animate().alpha(1f).setDuration(coverInMs).withEndAction(() -> {
            if (covered) image.setVisibility(View.INVISIBLE);
        }).start();
    }

    /** Brings Home's tiles and text back, faded (a key) or at once (Home leaves the screen). */
    void uncover(boolean fade) {
        if (cover == null || cover.getVisibility() != View.VISIBLE) return;
        covered = false;
        image.setVisibility(View.VISIBLE);
        cover.animate().cancel();
        if (!fade) {
            hideCover();
            return;
        }
        cover.animate().alpha(0f).setDuration(coverOutMs).withEndAction(this::hideCover).start();
    }

    /** Kept in place but not drawn, so the next cover needs no layout pass; its pictures are let go. */
    private void hideCover() {
        cover.setVisibility(View.INVISIBLE);
        cover.clear();
    }

    private Bitmap decode(File file) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int width = options.outWidth, height = options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, this.width, this.height);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, this.width, this.height);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            // Into sRGB once, here. A photo with an Adobe RGB or Display P3 profile otherwise keeps that colour space
            // and the GPU converts the full-screen picture on every frame: ~90% late frames on a MiTV-MOOQ1 (Mali,
            // Android 10) against 0% for the same picture without the profile.
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            options.inMutable = dimColor != 0;
            Bitmap decoded = BitmapFactory.decodeFile(file.getPath(), options);
            if (decoded == null) return null;
            if (dimColor != 0) new Canvas(decoded).drawColor(dimColor);
            // One copy in GPU memory instead of a software bitmap plus its texture; the decode stays off the UI
            // thread for rotations, and Home's return no longer uploads 4-8 MB to the GPU.
            Bitmap gpu = decoded.copy(Bitmap.Config.HARDWARE, false);
            if (gpu == null) return decoded;
            decoded.recycle();
            return gpu;
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }
}

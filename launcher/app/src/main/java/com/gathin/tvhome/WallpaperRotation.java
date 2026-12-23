package com.gathin.tvhome;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;

final class WallpaperRotation {
    /** Playback orders persisted in config.json (wallpaper_order). */
    static final String ORDER_SEQUENTIAL = "sequential";
    static final String ORDER_SHUFFLE = "shuffle";
    /** Every picture once per round, in a shuffled order that outlives a restart, then a fresh shuffle. */
    static final String ORDER_SHUFFLE_ALL = "shuffle_all";

    /** How many pictures a collection holds by default (wallpaper_limit), and at most. */
    static final int DEFAULT_LIMIT = 100, MAX_LIMIT = 5000;

    static boolean validOrder(String order) {
        return ORDER_SEQUENTIAL.equals(order) || ORDER_SHUFFLE.equals(order) || ORDER_SHUFFLE_ALL.equals(order);
    }

    static List<File> images(File directory) {
        return images(directory, DEFAULT_LIMIT);
    }

    /** The collection's pictures in filename order, the first {@code limit} of them (wallpaper_limit). */
    static List<File> images(File directory, int limit) {
        List<File> result = new ArrayList<>();
        File[] entries = directory == null ? null : directory.listFiles();
        if (entries == null) return result;
        Arrays.sort(entries, Comparator.comparing(File::getName));
        for (File entry : entries) {
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (entry.isFile() && entry.length() > 0 && entry.length() <= 10 * 1024 * 1024
                    && (name.endsWith(".jpg") || name.endsWith(".jpeg")
                    || name.endsWith(".png") || name.endsWith(".webp"))) {
                result.add(entry);
                if (result.size() == limit) break;
            }
        }
        return result;
    }

    static File find(List<File> images, String name) {
        for (File image : images) if (image.getName().equals(name)) return image;
        return null;
    }

    /** The on-TV choice (Launcher settings, Wallpaper) that turns the wallpaper off. */
    static final String CHOICE_NONE = "none";

    /**
     * What an on-TV wallpaper choice puts on Home in place of the theme's rotation: null when the theme decides
     * (no choice, or a picture that is no longer there), an empty list for {@link #CHOICE_NONE}, or the one picture
     * chosen from the theme's collection or its single {@code single} wallpaper.
     */
    static List<File> chosen(List<File> collection, File single, String choice) {
        if (choice == null) return null;
        if (CHOICE_NONE.equals(choice)) return Collections.emptyList();
        File picked = find(collection, choice);
        if (picked == null && single != null && choice.equals(single.getName())) picked = single;
        return picked == null ? null : Collections.singletonList(picked);
    }

    static File pick(List<File> images, String previous, Random random) {
        List<File> candidates = new ArrayList<>(images);
        if (candidates.size() > 1) candidates.removeIf(image -> image.getName().equals(previous));
        return candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
    }

    /**
     * The next picture in the sorted collection, wrapping to the first at the end. The list from
     * {@link #images(File)} is sorted by filename, so this is a stable order across restarts. A
     * previous name that is no longer in the collection starts again at the first picture.
     */
    static File next(List<File> images, String previous) {
        if (images.isEmpty()) return null;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getName().equals(previous)) {
                return images.get((i + 1) % images.size());
            }
        }
        return images.get(0);
    }

    /** The order a round of shuffle_all walks: the collection shuffled by {@code seed}, the same for the same seed. */
    static List<File> round(List<File> images, long seed) {
        List<File> order = new ArrayList<>(images);
        Collections.shuffle(order, new Random(seed));
        return order;
    }

    /**
     * shuffle_all: the picture after {@code previous} in the round {@code seed} shuffles, or null when previous was
     * the round's last picture and a new round (a new seed) must start. A previous name that is not in the
     * collection starts the round at its first picture.
     */
    static File nextInRound(List<File> images, String previous, long seed) {
        if (images.isEmpty()) return null;
        List<File> order = round(images, seed);
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).getName().equals(previous)) return i + 1 < order.size() ? order.get(i + 1) : null;
        }
        return order.get(0);
    }

    /** The first picture of a new round, never the one just shown while there is another. */
    static File firstOfRound(List<File> images, String previous, long seed) {
        List<File> order = round(images, seed);
        if (order.isEmpty()) return null;
        return order.size() > 1 && order.get(0).getName().equals(previous) ? order.get(1) : order.get(0);
    }

    /** Picks the next picture for {@code order}; an unknown order keeps the historical shuffle. shuffle_all, which
     * needs its stored round, is WallpaperPlayer's; anywhere else (the screensaver) it picks as shuffle does. */
    static File pick(List<File> images, String previous, String order, Random random) {
        return ORDER_SEQUENTIAL.equals(order) ? next(images, previous) : pick(images, previous, random);
    }

    /**
     * Whether the wall clock holds a real time yet (MainActivity.TIME_VALID_AFTER_MS). A TV without a clock battery
     * boots at the epoch: a rotation must neither change the picture then (the clock looks like it went back) nor
     * save that 1970 time, or the picture changes again as soon as network time arrives.
     */
    static boolean clockSet(long now) {
        return now >= MainActivity.TIME_VALID_AFTER_MS;
    }

    static boolean due(long previous, long now, long interval) {
        // The minute tick is a Handler postDelayed, so it drifts by tens of milliseconds and often lands a few
        // hundred short of the interval. Compared exactly, that pass is skipped and the picture waits a whole
        // extra interval - a one-minute collection then changes every two. Two seconds of slack absorbs the
        // drift without letting a genuinely early call advance the picture.
        long slack = Math.min(2_000L, interval / 10);
        return interval > 0 && (previous == 0 || now < previous || now - previous >= interval - slack);
    }
}

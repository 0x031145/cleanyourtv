package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.function.Consumer;

/** A full-screen wallpaper with a second picture above it, so a change can fade in (wallpaper_crossfade_ms). */
final class WallpaperStage extends FrameLayout {
    private final ImageView back;
    private final ImageView front;
    /** Told about a picture this stage no longer draws, once the fade that replaced it has really ended. */
    private final Consumer<Bitmap> dropped;
    /** The picture on the back, and the one fading in on the front until it moves to the back. */
    private Bitmap shown;
    private Bitmap fading;

    WallpaperStage(Context context, Consumer<Bitmap> dropped) {
        super(context);
        this.dropped = dropped;
        back = picture(context);
        front = picture(context);
        front.setAlpha(0f);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
    }

    private ImageView picture(Context context) {
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(view);
        return view;
    }

    /** Fading this view (the idle cover) fades each picture on its own, without a full-screen offscreen layer. */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    /** Shows a picture, faded in over the current one for fadeMs; at once when 0 or nothing is shown yet. */
    void show(Bitmap bitmap, long fadeMs) {
        settle();
        if (fadeMs <= 0 || shown == null) {
            setBack(bitmap);
            return;
        }
        fading = bitmap;
        front.setImageBitmap(bitmap);
        front.animate().alpha(1f).setDuration(fadeMs).withEndAction(this::settle).start();
    }

    /** Whether this stage still draws the picture, on the back or fading in. */
    boolean holds(Bitmap bitmap) {
        return bitmap == shown || bitmap == fading;
    }

    /** Ends a fade at once: its picture goes to the back and the front is empty again. */
    private void settle() {
        front.animate().cancel();
        if (fading != null) setBack(fading);
        fading = null;
        front.setImageDrawable(null);
        front.setAlpha(0f);
    }

    private void setBack(Bitmap bitmap) {
        Bitmap old = shown;
        shown = bitmap;
        back.setImageBitmap(bitmap);
        if (old != null && old != bitmap) dropped.accept(old);
    }

    void clear() {
        settle();
        Bitmap old = shown;
        shown = null;
        back.setImageDrawable(null);
        if (old != null) dropped.accept(old);
    }
}

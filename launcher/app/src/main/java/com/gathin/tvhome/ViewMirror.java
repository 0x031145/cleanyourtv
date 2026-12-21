package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

/**
 * Draws another view where that view is on screen, so it can show through a layer above it (idle_wallpaper_clock:
 * the clock over the idle cover). A text source redraws the copy whenever its text changes.
 */
final class ViewMirror extends View implements TextWatcher {
    private final View source;
    private final int[] sourceAt = new int[2];
    private final int[] mirrorAt = new int[2];

    ViewMirror(Context context, View source) {
        super(context);
        this.source = source;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (source instanceof TextView) ((TextView) source).addTextChangedListener(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!source.isShown() || source.getWidth() == 0) return;
        source.getLocationInWindow(sourceAt);
        getLocationInWindow(mirrorAt);
        int saved = canvas.save();
        canvas.translate(sourceAt[0] - mirrorAt[0], sourceAt[1] - mirrorAt[1]);
        source.draw(canvas);
        canvas.restoreToCount(saved);
    }

    @Override
    public void beforeTextChanged(CharSequence text, int start, int count, int after) {
    }

    @Override
    public void onTextChanged(CharSequence text, int start, int before, int count) {
    }

    @Override
    public void afterTextChanged(Editable text) {
        invalidate();
    }
}

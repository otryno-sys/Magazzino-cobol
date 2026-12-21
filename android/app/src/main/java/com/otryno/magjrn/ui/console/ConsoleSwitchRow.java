package com.otryno.magjrn.ui.console;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * Recessed hardware segmented selector row with illuminated top indicator bar
 * for active selection (e.g., movement type I/C/U/R or material code).
 */
public final class ConsoleSwitchRow extends LinearLayout {
    public interface OnSelectListener {
        void onSelected(int index);
    }

    private final Button[] buttons;
    private final PhysicalKeyButton.Accent accent;
    private int selectedIndex = 0;

    public ConsoleSwitchRow(Context ctx, String[] labels, PhysicalKeyButton.Accent accent,
                            int initialIndex, OnSelectListener listener) {
        super(ctx);
        this.accent = accent;
        this.buttons = new Button[labels.length];
        this.selectedIndex = Math.max(0, Math.min(labels.length - 1, initialIndex));

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(ConsolePalette.makeBeveledBox(
                ctx, ConsolePalette.TRACK_BG, ConsolePalette.BEVEL_MID, 3f, 1f));
        int pad = ConsolePalette.dp(ctx, 3);
        setPadding(pad, pad, pad, pad);

        LinearLayout.LayoutParams outerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outerLp.setMargins(0, ConsolePalette.dp(ctx, 3), 0, ConsolePalette.dp(ctx, 6));
        setLayoutParams(outerLp);

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = PhysicalKeyButton.create(ctx, labels[i], accent, v -> {
                setSelectedIndex(idx);
                if (listener != null) {
                    listener.onSelected(idx);
                }
            });
            b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            b.setTextSize(10.5f);
            b.setPadding(ConsolePalette.dp(ctx, 4), ConsolePalette.dp(ctx, 6),
                    ConsolePalette.dp(ctx, 4), ConsolePalette.dp(ctx, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(ConsolePalette.dp(ctx, 2), 0, ConsolePalette.dp(ctx, 2), 0);
            addView(b, lp);
            buttons[i] = b;
        }
        refreshStyles();
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int idx) {
        if (idx >= 0 && idx < buttons.length) {
            selectedIndex = idx;
            refreshStyles();
        }
    }

    private void refreshStyles() {
        for (int i = 0; i < buttons.length; i++) {
            PhysicalKeyButton.applyActiveState(getContext(), buttons[i], i == selectedIndex, accent);
        }
    }
}

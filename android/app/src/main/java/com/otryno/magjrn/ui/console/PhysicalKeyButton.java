package com.otryno.magjrn.ui.console;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * Tactile console keycap button (>= 48dp touch height) with beveled border
 * and a colored top indicator bar matching the 1959 IBM 7090 aesthetic.
 */
public final class PhysicalKeyButton {
    public enum Accent { NEUTRAL, GREEN, AMBER, RED }

    private PhysicalKeyButton() {}

    public static Button create(Context ctx, String label, Accent accent, View.OnClickListener listener) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextSize(11.5f);
        b.setLetterSpacing(0.04f);
        b.setMinHeight(ConsolePalette.dp(ctx, 48));
        b.setMinimumHeight(ConsolePalette.dp(ctx, 48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setPadding(
                ConsolePalette.dp(ctx, 10), ConsolePalette.dp(ctx, 8),
                ConsolePalette.dp(ctx, 10), ConsolePalette.dp(ctx, 8));
        b.setStateListAnimator(null);
        b.setElevation(0);

        int barColor = accentBarColor(accent);
        int txtColor = accentTextColor(accent);
        b.setTextColor(txtColor);
        b.setBackground(makeKeycapDrawable(ctx, ConsolePalette.KEY_IDLE, barColor, ConsolePalette.BEVEL_LIGHT));
        b.setOnClickListener(listener);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ConsolePalette.dp(ctx, 2), ConsolePalette.dp(ctx, 4),
                ConsolePalette.dp(ctx, 2), ConsolePalette.dp(ctx, 4));
        b.setLayoutParams(lp);
        return b;
    }

    public static void applyActiveState(Context ctx, Button b, boolean active, Accent accent) {
        int barColor = active ? accentBarColor(accent) : ConsolePalette.BEVEL_MID;
        int fill = active ? ConsolePalette.PANEL_ELEVATED : ConsolePalette.KEY_IDLE;
        int border = active ? barColor : ConsolePalette.BEVEL_LIGHT;
        b.setTextColor(active ? accentTextColor(accent) : ConsolePalette.TEXT_LABEL);
        b.setBackground(makeKeycapDrawable(ctx, fill, barColor, border));
    }

    private static Drawable makeKeycapDrawable(Context ctx, int idleFill, int barColor, int borderColor) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{ android.R.attr.state_pressed },
                layerKey(ctx, ConsolePalette.KEY_PRESSED, barColor, barColor, true));
        sld.addState(new int[]{ -android.R.attr.state_enabled },
                layerKey(ctx, ConsolePalette.PANEL_INNER, ConsolePalette.RULE_LINE, ConsolePalette.RULE_LINE, false));
        sld.addState(new int[]{},
                layerKey(ctx, idleFill, barColor, borderColor, false));
        return sld;
    }

    private static Drawable layerKey(Context ctx, int fill, int barColor, int borderColor, boolean pressed) {
        GradientDrawable base = new GradientDrawable();
        base.setColor(fill);
        base.setCornerRadius(ConsolePalette.dp(ctx, 3));
        base.setStroke(Math.max(1, ConsolePalette.dp(ctx, 1)), borderColor);

        GradientDrawable strip = new GradientDrawable();
        strip.setColor(barColor);
        strip.setCornerRadii(new float[]{
                ConsolePalette.dp(ctx, 2), ConsolePalette.dp(ctx, 2),
                ConsolePalette.dp(ctx, 2), ConsolePalette.dp(ctx, 2),
                0, 0, 0, 0
        });

        LayerDrawable ld = new LayerDrawable(new Drawable[]{ base, strip });
        int topH = ConsolePalette.dp(ctx, pressed ? 4 : 3);
        int side = Math.max(1, ConsolePalette.dp(ctx, 1));
        ld.setLayerInset(1, side, side, side, ConsolePalette.dp(ctx, 42));
        ld.setLayerHeight(1, topH);
        ld.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        return ld;
    }

    private static int accentBarColor(Accent a) {
        switch (a) {
            case GREEN: return ConsolePalette.GREEN;
            case AMBER: return ConsolePalette.AMBER;
            case RED:   return ConsolePalette.RED;
            default:    return Color.parseColor("#4C5953");
        }
    }

    private static int accentTextColor(Accent a) {
        switch (a) {
            case GREEN: return ConsolePalette.TEXT_PHOSPHOR;
            case AMBER: return Color.parseColor("#EED096");
            case RED:   return Color.parseColor("#F0B0AC");
            default:    return ConsolePalette.TEXT_PRIMARY;
        }
    }
}

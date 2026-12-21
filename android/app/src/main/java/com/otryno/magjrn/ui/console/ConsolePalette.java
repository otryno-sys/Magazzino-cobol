package com.otryno.magjrn.ui.console;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;

/**
 * Palette and surface helpers inspired by an IBM 7090 (1959) computing console.
 * Restrained dark matte metal, muted phosphor green, warm tungsten amber,
 * and controlled alarm crimson — zero neon or modern gradients.
 */
public final class ConsolePalette {
    // Chassis & panel surfaces
    public static final int CHASSIS_BG      = Color.parseColor("#0B0D0C");
    public static final int PANEL_BG        = Color.parseColor("#141816");
    public static final int PANEL_INNER     = Color.parseColor("#0F1211");
    public static final int PANEL_ELEVATED  = Color.parseColor("#1C2220");
    public static final int NAMEPLATE_BG    = Color.parseColor("#252C28");
    public static final int BEVEL_LIGHT     = Color.parseColor("#313B36");
    public static final int BEVEL_MID       = Color.parseColor("#232A26");
    public static final int BEVEL_DARK      = Color.parseColor("#060707");
    public static final int RULE_LINE       = Color.parseColor("#2A332E");
    public static final int SCREW_FILL      = Color.parseColor("#1E2421");
    public static final int SCREW_RIM       = Color.parseColor("#3C4742");

    // Keycaps & tracks
    public static final int KEY_IDLE        = Color.parseColor("#202724");
    public static final int KEY_PRESSED     = Color.parseColor("#131816");
    public static final int TRACK_BG        = Color.parseColor("#0C0F0E");

    // Indicator lamps (muted historic phosphor / tungsten / alarm)
    public static final int LAMP_OFF_CORE   = Color.parseColor("#1E2320");
    public static final int LAMP_OFF_EDGE   = Color.parseColor("#0D100E");

    public static final int GREEN           = Color.parseColor("#6FD18C");
    public static final int GREEN_DIM       = Color.parseColor("#2A4D36");
    public static final int GREEN_GLOW      = Color.parseColor("#446FD18C");
    public static final int GREEN_TINT_BG   = Color.parseColor("#122117");

    public static final int AMBER           = Color.parseColor("#D9A14A");
    public static final int AMBER_DIM       = Color.parseColor("#4F3B1B");
    public static final int AMBER_GLOW      = Color.parseColor("#44D9A14A");
    public static final int AMBER_TINT_BG   = Color.parseColor("#241B0F");

    public static final int RED             = Color.parseColor("#D45B54");
    public static final int RED_DIM         = Color.parseColor("#4D201E");
    public static final int RED_GLOW        = Color.parseColor("#44D45B54");
    public static final int RED_TINT_BG     = Color.parseColor("#251211");

    // High-contrast typography
    public static final int TEXT_PRIMARY    = Color.parseColor("#DCE5DC");
    public static final int TEXT_PHOSPHOR   = Color.parseColor("#9CE0AE");
    public static final int TEXT_LABEL      = Color.parseColor("#8B9990");
    public static final int TEXT_MUTED      = Color.parseColor("#66736B");

    private ConsolePalette() {}

    public static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }

    public static Drawable makeBeveledBox(Context ctx, int fill, int border, float radiusDp, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        d.setStroke(Math.max(1, dp(ctx, strokeDp)), border);
        return d;
    }

    public static Drawable makeRecessedField(Context ctx) {
        GradientDrawable outer = new GradientDrawable();
        outer.setColor(BEVEL_DARK);
        outer.setCornerRadius(dp(ctx, 2));
        outer.setStroke(Math.max(1, dp(ctx, 1)), BEVEL_LIGHT);

        GradientDrawable inner = new GradientDrawable();
        inner.setColor(PANEL_INNER);
        inner.setCornerRadius(dp(ctx, 1.5f));
        inner.setStroke(Math.max(1, dp(ctx, 1)), Color.parseColor("#1B211E"));

        LayerDrawable ld = new LayerDrawable(new Drawable[]{ outer, inner });
        int inset = Math.max(1, dp(ctx, 1));
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    public static Drawable makeDivider(Context ctx, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setSize(1, Math.max(1, dp(ctx, 1)));
        return d;
    }
}

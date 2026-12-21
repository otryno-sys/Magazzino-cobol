package com.otryno.magjrn.ui.console;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Custom Canvas indicator lamp modeled after a recessed 1959 mainframe jewel lamp.
 * Features a dark metallic bezel, glass dome specular glint, subtle radial glow
 * (non-neon), optional discrete breathing pulse, and an engraved caption below.
 */
public final class LampIndicatorView extends View {
    public enum State { OFF, GREEN, AMBER, RED }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private State state = State.OFF;
    private String label;
    private boolean pulsing = false;
    private float pulseAlpha = 1f;
    private ValueAnimator animator;

    private final float bezelRadius;
    private final float lampRadius;
    private final float captionGap;

    public LampIndicatorView(Context ctx, String label) {
        super(ctx);
        this.label = label == null ? "" : label;
        this.bezelRadius = ConsolePalette.dp(ctx, 9.5f);
        this.lampRadius = ConsolePalette.dp(ctx, 6.8f);
        this.captionGap = ConsolePalette.dp(ctx, 5f);

        textPaint.setColor(ConsolePalette.TEXT_LABEL);
        textPaint.setTextSize(ConsolePalette.dp(ctx, 8.5f));
        textPaint.setTypeface(Typeface.MONOSPACE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setLetterSpacing(0.06f);
    }

    public void setLabel(String label) {
        this.label = label == null ? "" : label;
        invalidate();
    }

    public void setState(State newState, boolean pulse) {
        boolean changed = (this.state != newState) || (this.pulsing != pulse);
        this.state = newState == null ? State.OFF : newState;
        this.pulsing = pulse && this.state != State.OFF;
        if (changed) {
            updateAnimator();
            invalidate();
        }
    }

    public State getState() {
        return state;
    }

    private void updateAnimator() {
        if (pulsing && isAttachedToWindow()) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0.66f, 1.0f);
                animator.setDuration(1100);
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.setRepeatMode(ValueAnimator.REVERSE);
                animator.setInterpolator(new LinearInterpolator());
                animator.addUpdateListener(a -> {
                    pulseAlpha = (float) a.getAnimatedValue();
                    invalidate();
                });
            }
            if (!animator.isRunning()) {
                animator.start();
            }
        } else {
            stopAnimator();
            pulseAlpha = 1f;
        }
    }

    private void stopAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimator();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredW = ConsolePalette.dp(getContext(), 58);
        int desiredH = ConsolePalette.dp(getContext(), 39);
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = bezelRadius + ConsolePalette.dp(getContext(), 4f);

        // Soft ambient glow halo behind lit lamp
        if (state != State.OFF) {
            int glowColor = colorGlowFor(state);
            float haloR = bezelRadius * 1.65f;
            int alpha = Math.round(Color.alpha(glowColor) * pulseAlpha);
            int modulated = Color.argb(alpha, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor));
            paint.setShader(new RadialGradient(cx, cy, haloR, modulated, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, haloR, paint);
            paint.setShader(null);
        }

        // Recessed outer dark metallic bezel
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ConsolePalette.BEVEL_DARK);
        canvas.drawCircle(cx, cy, bezelRadius + 1.5f, paint);

        paint.setColor(ConsolePalette.BEVEL_MID);
        canvas.drawCircle(cx, cy, bezelRadius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, ConsolePalette.dp(getContext(), 1)));
        paint.setColor(ConsolePalette.SCREW_RIM);
        canvas.drawCircle(cx, cy, bezelRadius - 0.5f, paint);

        // Glass dome
        paint.setStyle(Paint.Style.FILL);
        if (state == State.OFF) {
            paint.setShader(new RadialGradient(
                    cx - lampRadius * 0.25f, cy - lampRadius * 0.28f, lampRadius * 1.15f,
                    ConsolePalette.LAMP_OFF_CORE, ConsolePalette.LAMP_OFF_EDGE, Shader.TileMode.CLAMP));
        } else {
            int base = colorMainFor(state);
            int dim = colorDimFor(state);
            int centerCore = blendWithWhite(base, 0.42f * pulseAlpha);
            int edge = blendColors(dim, base, 0.35f * pulseAlpha);
            paint.setShader(new RadialGradient(
                    cx - lampRadius * 0.18f, cy - lampRadius * 0.22f, lampRadius * 1.1f,
                    centerCore, edge, Shader.TileMode.CLAMP));
        }
        canvas.drawCircle(cx, cy, lampRadius, paint);
        paint.setShader(null);

        // Subtle glass specular dot
        paint.setColor(state == State.OFF ? Color.argb(45, 220, 230, 220) : Color.argb(115, 255, 255, 240));
        canvas.drawCircle(cx - lampRadius * 0.32f, cy - lampRadius * 0.32f, lampRadius * 0.22f, paint);

        // Caption underneath
        textPaint.setColor(state == State.OFF ? ConsolePalette.TEXT_MUTED : ConsolePalette.TEXT_LABEL);
        float baseline = cy + bezelRadius + captionGap + textPaint.getTextSize() * 0.85f;
        canvas.drawText(label, cx, baseline, textPaint);
    }

    private static int colorMainFor(State s) {
        switch (s) {
            case GREEN: return ConsolePalette.GREEN;
            case AMBER: return ConsolePalette.AMBER;
            case RED:   return ConsolePalette.RED;
            default:    return ConsolePalette.LAMP_OFF_CORE;
        }
    }

    private static int colorDimFor(State s) {
        switch (s) {
            case GREEN: return ConsolePalette.GREEN_DIM;
            case AMBER: return ConsolePalette.AMBER_DIM;
            case RED:   return ConsolePalette.RED_DIM;
            default:    return ConsolePalette.LAMP_OFF_EDGE;
        }
    }

    private static int colorGlowFor(State s) {
        switch (s) {
            case GREEN: return ConsolePalette.GREEN_GLOW;
            case AMBER: return ConsolePalette.AMBER_GLOW;
            case RED:   return ConsolePalette.RED_GLOW;
            default:    return Color.TRANSPARENT;
        }
    }

    private static int blendWithWhite(int c, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int r = Math.round(Color.red(c) + (255 - Color.red(c)) * t);
        int g = Math.round(Color.green(c) + (255 - Color.green(c)) * t);
        int b = Math.round(Color.blue(c) + (255 - Color.blue(c)) * t);
        return Color.rgb(r, g, b);
    }

    private static int blendColors(int c1, int c2, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k);
        int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k);
        int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k);
        return Color.rgb(r, g, b);
    }
}

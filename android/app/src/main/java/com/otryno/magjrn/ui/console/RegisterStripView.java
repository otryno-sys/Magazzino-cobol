package com.otryno.magjrn.ui.console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Compact IBM 7090-style binary register lamp strip driven by REAL COBOL outputs:
 *  - 8 phosphor-green lamps representing the low 8 bits of JRS-SEQ
 *  - 4 amber/red lamps representing the low 4 bits of JRS-RC (red when RC != 0)
 */
public final class RegisterStripView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    private long seqValue = 0;
    private int rcValue = 0;
    private boolean hasResponse = false;

    public RegisterStripView(Context ctx) {
        super(ctx);
        labelPaint.setColor(ConsolePalette.TEXT_MUTED);
        labelPaint.setTypeface(Typeface.MONOSPACE);
        labelPaint.setTextSize(ConsolePalette.dp(ctx, 8f));
        labelPaint.setLetterSpacing(0.08f);

        bitPaint.setColor(ConsolePalette.TEXT_MUTED);
        bitPaint.setTypeface(Typeface.MONOSPACE);
        bitPaint.setTextSize(ConsolePalette.dp(ctx, 7.2f));
        bitPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void update(long seq, int rc, boolean validResponse) {
        this.seqValue = seq;
        this.rcValue = rc;
        this.hasResponse = validResponse;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredH = ConsolePalette.dp(getContext(), 40);
        setMeasuredDimension(
                resolveSize(ConsolePalette.dp(getContext(), 320), widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float padX = ConsolePalette.dp(getContext(), 8);
        float padY = ConsolePalette.dp(getContext(), 3);

        // Recessed register housing
        trackRect.set(padX, padY, w - padX, h - padY);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ConsolePalette.PANEL_INNER);
        canvas.drawRoundRect(trackRect, ConsolePalette.dp(getContext(), 2), ConsolePalette.dp(getContext(), 2), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, ConsolePalette.dp(getContext(), 1)));
        paint.setColor(ConsolePalette.BEVEL_LIGHT);
        canvas.drawRoundRect(trackRect, ConsolePalette.dp(getContext(), 2), ConsolePalette.dp(getContext(), 2), paint);

        float innerLeft = trackRect.left + ConsolePalette.dp(getContext(), 10);
        float innerRight = trackRect.right - ConsolePalette.dp(getContext(), 10);
        float availW = Math.max(100f, innerRight - innerLeft);

        // Split: 64% SEQ (8 bits), 6% divider, 30% RC (4 bits)
        float seqAreaW = availW * 0.62f;
        float divX = innerLeft + availW * 0.655f;
        float rcStartX = innerLeft + availW * 0.69f;
        float rcAreaW = innerRight - rcStartX;

        // Top labels
        float labelY = trackRect.top + ConsolePalette.dp(getContext(), 10.5f);
        String seqHex = hasResponse ? String.format("REG. SEQ  [%02X]", (int) (seqValue & 0xFF)) : "REG. SEQ  [--]";
        String rcHex = hasResponse ? String.format("RC [%02d]", rcValue) : "RC [--]";
        canvas.drawText(seqHex, innerLeft, labelY, labelPaint);
        canvas.drawText(rcHex, rcStartX, labelY, labelPaint);

        // Vertical etched divider
        paint.setColor(ConsolePalette.RULE_LINE);
        canvas.drawLine(divX, trackRect.top + ConsolePalette.dp(getContext(), 4),
                divX, trackRect.bottom - ConsolePalette.dp(getContext(), 4), paint);

        float lampY = trackRect.top + ConsolePalette.dp(getContext(), 22.5f);
        float bitY = trackRect.bottom - ConsolePalette.dp(getContext(), 3.2f);
        float r = Math.min(ConsolePalette.dp(getContext(), 4.2f), seqAreaW / 24f);

        // Draw 8 SEQ bits (MSB -> LSB)
        float seqStep = seqAreaW / 8f;
        for (int i = 0; i < 8; i++) {
            int bit = 7 - i;
            boolean on = hasResponse && (((seqValue >> bit) & 1L) == 1L);
            float cx = innerLeft + seqStep * (i + 0.5f);
            drawMiniLamp(canvas, cx, lampY, r, on, ConsolePalette.GREEN, ConsolePalette.GREEN_GLOW);
            canvas.drawText(String.valueOf(bit), cx, bitY, bitPaint);
        }

        // Draw 4 RC bits (MSB -> LSB) — crimson if RC != 0, dim phosphor/amber otherwise
        float rcStep = rcAreaW / 4f;
        int rcColor = (hasResponse && rcValue != 0) ? ConsolePalette.RED : ConsolePalette.AMBER;
        int rcGlow = (hasResponse && rcValue != 0) ? ConsolePalette.RED_GLOW : ConsolePalette.AMBER_GLOW;
        for (int i = 0; i < 4; i++) {
            int bit = 3 - i;
            boolean on = hasResponse && (((rcValue >> bit) & 1) == 1);
            float cx = rcStartX + rcStep * (i + 0.5f);
            drawMiniLamp(canvas, cx, lampY, r, on, rcColor, rcGlow);
            canvas.drawText(String.valueOf(bit), cx, bitY, bitPaint);
        }
    }

    private void drawMiniLamp(Canvas canvas, float cx, float cy, float r, boolean on, int lit, int glow) {
        paint.setStyle(Paint.Style.FILL);
        if (on) {
            paint.setColor(glow);
            canvas.drawCircle(cx, cy, r * 1.75f, paint);
        }
        paint.setColor(ConsolePalette.BEVEL_DARK);
        canvas.drawCircle(cx, cy, r + ConsolePalette.dp(getContext(), 1.1f), paint);
        paint.setColor(on ? lit : ConsolePalette.LAMP_OFF_CORE);
        canvas.drawCircle(cx, cy, r, paint);
        if (on) {
            paint.setColor(Color.argb(120, 255, 255, 240));
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.28f, r * 0.26f, paint);
        }
    }
}

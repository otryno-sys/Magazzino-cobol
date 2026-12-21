package com.otryno.magjrn.ui.console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Hardware bay container with beveled dark frame, subtle corner mounting rivets,
 * and an engraved anodized metallic nameplate bar.
 */
public final class ConsolePanelView extends LinearLayout {
    private final Paint rivetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearLayout body;

    public ConsolePanelView(Context ctx, String leftTitle, String rightTag) {
        super(ctx);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setBackground(ConsolePalette.makeBeveledBox(
                ctx, ConsolePalette.PANEL_BG, ConsolePalette.BEVEL_LIGHT, 3f, 1f));

        LinearLayout.LayoutParams outerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outerLp.setMargins(0, ConsolePalette.dp(ctx, 4), 0, ConsolePalette.dp(ctx, 8));
        setLayoutParams(outerLp);

        // Engraved nameplate header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(ConsolePalette.NAMEPLATE_BG);
        header.setPadding(
                ConsolePalette.dp(ctx, 16), ConsolePalette.dp(ctx, 6),
                ConsolePalette.dp(ctx, 16), ConsolePalette.dp(ctx, 6));

        TextView titleView = new TextView(ctx);
        titleView.setText(leftTitle);
        titleView.setTextColor(ConsolePalette.TEXT_PRIMARY);
        titleView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        titleView.setTextSize(11);
        titleView.setLetterSpacing(0.08f);
        header.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (rightTag != null && !rightTag.isEmpty()) {
            TextView tagView = new TextView(ctx);
            tagView.setText(rightTag);
            tagView.setTextColor(ConsolePalette.TEXT_MUTED);
            tagView.setTypeface(Typeface.MONOSPACE);
            tagView.setTextSize(9.5f);
            tagView.setLetterSpacing(0.06f);
            header.addView(tagView);
        }
        addView(header);

        // Bottom hairline under nameplate
        View rule = new View(ctx);
        rule.setBackgroundColor(ConsolePalette.BEVEL_LIGHT);
        addView(rule, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ConsolePalette.dp(ctx, 1))));

        // Inner panel body
        body = new LinearLayout(ctx);
        body.setOrientation(VERTICAL);
        body.setPadding(
                ConsolePalette.dp(ctx, 12), ConsolePalette.dp(ctx, 10),
                ConsolePalette.dp(ctx, 12), ConsolePalette.dp(ctx, 12));
        addView(body);
    }

    public LinearLayout getBody() {
        return body;
    }

    public void addBodyView(View v) {
        body.addView(v);
    }

    public void addBodyView(View v, LinearLayout.LayoutParams lp) {
        body.addView(v, lp);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        float inset = ConsolePalette.dp(getContext(), 7.5f);
        float r = ConsolePalette.dp(getContext(), 2.6f);
        float w = getWidth();
        float h = getHeight();

        // Corner chassis screws / rivets
        drawRivet(canvas, inset, ConsolePalette.dp(getContext(), 12.5f), r);
        drawRivet(canvas, w - inset, ConsolePalette.dp(getContext(), 12.5f), r);
        drawRivet(canvas, inset, h - inset, r);
        drawRivet(canvas, w - inset, h - inset, r);
    }

    private void drawRivet(Canvas canvas, float cx, float cy, float r) {
        rivetPaint.setStyle(Paint.Style.FILL);
        rivetPaint.setColor(ConsolePalette.SCREW_FILL);
        canvas.drawCircle(cx, cy, r, rivetPaint);
        rivetPaint.setStyle(Paint.Style.STROKE);
        rivetPaint.setStrokeWidth(Math.max(1f, ConsolePalette.dp(getContext(), 0.7f)));
        rivetPaint.setColor(ConsolePalette.SCREW_RIM);
        canvas.drawCircle(cx, cy, r, rivetPaint);
        canvas.drawLine(cx - r * 0.55f, cy, cx + r * 0.55f, cy, rivetPaint);
    }
}

package dev.motedeck.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.IntConsumer;
import static android.view.KeyEvent.*;

/** The artwork and touch regions share a 144 by 390 coordinate space. */
final class RemotePad extends View {
    private static final int PURPLE = 0xff5145d9, INK = 0xff222433, WHITE = 0xffffffff;
    private static final int[] RING = {
            KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT
    };
    private static final int[] FACE = {
            KEYCODE_BACK, KEYCODE_VOICE_ASSIST,
            KEYCODE_HOME, KEYCODE_VOLUME_MUTE,
            Keys.YOUTUBE, Keys.NETFLIX,
            KEYCODE_POWER, KEYCODE_TV_INPUT
    };
    private static final int CX = 63, CY = 59, FIRST_ROW = 132, ROW_STEP = 48;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final IntConsumer choose;
    private final Shader body = new LinearGradient(5, 0, 121, 0,
            new int[]{0xffcdd0dc, 0xfff6f7fc, WHITE, 0xfff1f2f8, 0xffd4d6e1, 0xffb8bccc},
            new float[]{0, .055f, .32f, .84f, .98f, 1}, Shader.TileMode.CLAMP);
    private final Shader keycap = gradient(-19, 20, WHITE, 0xffe2e4ed);
    private final Shader wheel = gradient(-50, 50, WHITE, 0xffe1e4ed);
    private final Shader dark = gradient(-20, 20, 0xff383949, 0xff11121b);
    private final Shader accent = gradient(-20, 20, 0xff7669f5, PURPLE);
    private float scale, left, top;
    private int selected, pressed = KEYCODE_UNKNOWN;

    public RemotePad(Context context) { this(context,KEYCODE_DPAD_DOWN,k->{}); }

    RemotePad(Context context, int selected, IntConsumer choose) {
        super(context);
        this.choose = choose;
        setClickable(true);
        setSelectedKey(selected);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
    }

    void setSelectedKey(int selected) {
        this.selected = selected;
        setContentDescription("遥控器，已选" + Keys.label(selected) + "。也可以从按键列表选择。");
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        scale = Math.min(w / 144f, h / 390f);
        left = (w - scale * 144) / 2;
        top = (h - scale * 390) / 2;
    }

    private int hit(MotionEvent event) {
        if (scale <= 0) return KEYCODE_UNKNOWN;
        float x = (event.getX() - left) / scale;
        float y = (event.getY() - top) / scale;
        if (x >= 111 && y >= 63 && y <= 155) {
            return y < 109 ? KEYCODE_VOLUME_UP : KEYCODE_VOLUME_DOWN;
        }
        float dx = x - CX, dy = y - CY;
        if (y <= FIRST_ROW - ROW_STEP / 2f && Math.hypot(dx, dy) <= 60) {
            if (dx * dx + dy * dy <= 22 * 22) return KEYCODE_DPAD_CENTER;
            if (Math.abs(dx) > Math.abs(dy)) return dx < 0 ? KEYCODE_DPAD_LEFT : KEYCODE_DPAD_RIGHT;
            return dy < 0 ? KEYCODE_DPAD_UP : KEYCODE_DPAD_DOWN;
        }
        int row = Math.round((y - FIRST_ROW) / ROW_STEP);
        if (row < 0 || row >= FACE.length / 2 || x < 4 || x > 123) return KEYCODE_UNKNOWN;
        return FACE[2 * row + (x < CX ? 0 : 1)];
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                pressed = hit(event);
                if (pressed == KEYCODE_UNKNOWN) return false;
            }
            case MotionEvent.ACTION_UP -> {
                int key = pressed;
                pressed = KEYCODE_UNKNOWN;
                if (key != KEYCODE_UNKNOWN && hit(event) == key) {
                    setSelectedKey(key);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    performClick();
                }
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> pressed = KEYCODE_UNKNOWN;
        }
        invalidate();
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        choose.accept(selected);
        return true;
    }

    private boolean lit(int key) {
        if (selected==Keys.SHARED && pressed==KEYCODE_UNKNOWN && (key==Keys.YOUTUBE || key==Keys.NETFLIX)) return true;
        return key == (pressed == KEYCODE_UNKNOWN ? selected : pressed);
    }

    private static Shader gradient(int y1, int y2, int a, int b) {
        return new LinearGradient(0, y1, 0, y2, a, b, Shader.TileMode.CLAMP);
    }

    private Paint fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(color);
        return paint;
    }

    private Paint shade(Shader shader) {
        fill(WHITE).setShader(shader);
        return paint;
    }

    private Paint line(int color, float width) {
        fill(color).setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        return paint;
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.translate(left, top);
        c.scale(scale, scale);
        for (int i = 5; i > 0; i--) {
            c.drawRoundRect(6-i, 9-i, 122+i, 384+i, 58+i, 58+i, fill(0x09212a52));
        }
        c.drawRoundRect(5, 6, 121, 381, 58, 58, fill(0xffacb0c3));
        c.drawRoundRect(5, 3, 121, 378, 58, 58, shade(body));
        c.drawRoundRect(5, 3, 121, 378, 58, 58, line(0xffc9ccda, .8f));
        drawWheel(c);
        drawVolume(c);
        int bottom = FIRST_ROW + ROW_STEP * 3;
        c.drawRoundRect(17, bottom-17, 109, bottom+17, 17, 17, fill(0x10232644));
        c.drawRoundRect(CX-3.8f, bottom-1.7f, CX+3.8f, bottom+1.7f, 2, 2, fill(INK));
        for (int i = 0; i < FACE.length; i++) {
            c.save();
            c.translate(CX + (i % 2 == 0 ? -28 : 28), FIRST_ROW + i / 2 * ROW_STEP);
            drawButton(c, FACE[i], i < 6 ? 19.5f : 13);
            c.restore();
        }
        c.restore();
    }

    private void drawWheel(Canvas c) {
        c.save();
        c.translate(CX, CY);
        c.drawCircle(0, 2.2f, 52, fill(0x1d222543));
        c.drawCircle(0, .7f, 50.9f, fill(0xffa8acbf));
        c.drawCircle(0, 0, 50, shade(wheel));
        for (int key : RING) {
            if (lit(key)) {
                c.drawArc(-35, -35, 35, 35, -121, 62, false, line(PURPLE, 26));
            }
            line(lit(key) ? WHITE : 0xff828698, 2.1f);
            c.drawLine(-4.5f, -33, 0, -37, paint);
            c.drawLine(0, -37, 4.5f, -33, paint);
            c.rotate(90);
        }
        c.drawCircle(0, 0, 21.4f, fill(0xffb0b3c4));
        c.drawCircle(0, .9f, 20.3f, shade(lit(KEYCODE_DPAD_CENTER) ? accent : keycap));
        c.restore();
    }

    private void drawVolume(Canvas c) {
        // Expose the side rocker just beyond the right edge to make both halves tappable.
        c.drawRoundRect(116, 70, 141, 151, 12, 12, fill(0xffaaadc0));
        c.drawRoundRect(117, 69, 140, 148, 11, 11, fill(0xfff7f8fd));
        c.drawLine(120, 109, 137, 109, line(0xffc4c7d4, 1));
        for (int i = 0; i < 2; i++) {
            int y = i == 0 ? 89 : 129;
            boolean on = lit(i == 0 ? KEYCODE_VOLUME_UP : KEYCODE_VOLUME_DOWN);
            if (on) c.drawRoundRect(117, y-19, 140, y+19, 11, 11, fill(PURPLE));
            c.drawLine(124, y, 133, y, line(on ? WHITE : INK, 1.9f));
            if (i == 0) c.drawLine(128.5f, y-4.5f, 128.5f, y+4.5f, paint);
        }
    }

    private void drawButton(Canvas c, int key, float r) {
        boolean on = lit(key);
        int ink = on ? WHITE : INK;
        c.drawCircle(0, 1.8f, r+1.5f, fill(on ? 0x465145d9 : 0x19212244));
        c.drawCircle(0, .55f, r+.85f, fill(on ? 0xff4135c7 : 0xffb7bbcb));
        c.drawCircle(0, 0, r, shade(on ? accent : key == KEYCODE_VOICE_ASSIST ? dark : keycap));
        path.rewind();
        switch (key) {
            case KEYCODE_BACK -> {
                c.drawLine(-6, 0, 6, 0, line(ink, 2.1f));
                c.drawLine(-6, 0, -1, -5, paint);
                c.drawLine(-6, 0, -1, 5, paint);
            }
            case KEYCODE_VOICE_ASSIST -> {
                c.drawCircle(-3.6f, -3, 4.5f, fill(WHITE));
                c.drawCircle(4.3f, -1, 2.1f, paint);
                c.drawCircle(4.3f, 5, 2.6f, paint);
                c.drawCircle(8, -4.5f, 1.25f, paint);
            }
            case KEYCODE_HOME -> {
                path.moveTo(-5.7f, 6);
                path.lineTo(-5.7f, -1.3f);
                path.lineTo(0, -6.5f);
                path.lineTo(5.7f, -1.3f);
                path.lineTo(5.7f, 6);
                path.lineTo(1.5f, 6);
                path.lineTo(1.5f, 1);
                path.lineTo(-1.5f, 1);
                path.lineTo(-1.5f, 6);
                path.close();
                c.drawPath(path, fill(ink));
            }
            case KEYCODE_VOLUME_MUTE -> {
                path.moveTo(-8, -2.3f);
                path.lineTo(-5, -2.3f);
                path.lineTo(-1, -6);
                path.lineTo(-1, 6);
                path.lineTo(-5, 2.3f);
                path.lineTo(-8, 2.3f);
                path.close();
                c.drawPath(path, fill(ink));
                c.drawLine(3, -2.5f, 8, 2.5f, line(ink, 1.8f));
                c.drawLine(3, 2.5f, 8, -2.5f, paint);
            }
            case KEYCODE_POWER -> {
                c.drawArc(-5, -4.4f, 5, 5.6f, -44, 268, false, line(ink, 1.65f));
                c.drawLine(0, -6, 0, -.4f, paint);
            }
            case KEYCODE_TV_INPUT -> {
                path.moveTo(-5, -3);
                path.lineTo(-5, -5);
                path.lineTo(5.5f, -5);
                path.lineTo(5.5f, 5);
                path.lineTo(-5, 5);
                path.lineTo(-5, 3);
                c.drawPath(path, line(ink, 1.55f));
                c.drawLine(-6, 0, 2, 0, paint);
                c.drawLine(2, 0, -.6f, -2.6f, paint);
                c.drawLine(2, 0, -.6f, 2.6f, paint);
            }
            default -> {
                String name = key == Keys.YOUTUBE ? "YouTube" : "NETFLIX";
                paint.setTextSize(10);
                paint.setTextScaleX(32f / paint.measureText(name));
                c.drawText(name, 0, 3.4f, fill(ink));
                paint.setTextScaleX(1);
            }
        }
    }
}

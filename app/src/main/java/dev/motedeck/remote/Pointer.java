package dev.motedeck.remote;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import java.util.function.BiPredicate;

import static android.view.KeyEvent.*;
import static android.view.WindowManager.LayoutParams.*;

/** A single remote owns the cursor. Touch input always goes to the app underneath. */
final class Pointer {
    private final AccessibilityService service;
    private final WindowManager windows;
    private final BiPredicate<Float, Float> tap;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::hide;
    private Target target;
    private int owner;

    Pointer(AccessibilityService service, BiPredicate<Float, Float> tap) {
        this.service = service;
        this.windows = service.getSystemService(WindowManager.class);
        this.tap = tap;
    }

    boolean activeFor(int deviceId) {
        return target != null && owner == deviceId;
    }

    boolean toggle(int deviceId) {
        if (activeFor(deviceId)) {
            hide();
            return true;
        }
        hide();
        try {
            target = new Target(service);
            owner = deviceId;
            windows.addView(target, new WindowManager.LayoutParams(
                    MATCH_PARENT, MATCH_PARENT, TYPE_ACCESSIBILITY_OVERLAY,
                    FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT));
        } catch (RuntimeException unavailable) {
            hide();
            toast("无法显示鼠标，请检查无障碍服务");
            return false;
        }
        resetTimeout();
        toast("方向键移动，确认键点击，返回键退出");
        return true;
    }

    void hide() {
        handler.removeCallbacks(timeout);
        Target old = target;
        target = null;
        if (old == null) return;
        try {
            windows.removeViewImmediate(old);
        } catch (RuntimeException detached) {
            // The system can revoke the overlay token before service teardown.
        }
    }

    boolean handle(int deviceId, int normalizedKeyCode, int repeatCount) {
        if (!activeFor(deviceId)) return false;
        switch (normalizedKeyCode) {
            case KEYCODE_BACK -> {
                hide();
                return true;
            }
            case KEYCODE_DPAD_CENTER -> {
                if (repeatCount == 0) click();
            }
            case KEYCODE_DPAD_LEFT -> target.move(-1, 0, repeatCount);
            case KEYCODE_DPAD_RIGHT -> target.move(1, 0, repeatCount);
            case KEYCODE_DPAD_UP -> target.move(0, -1, repeatCount);
            case KEYCODE_DPAD_DOWN -> target.move(0, 1, repeatCount);
            default -> { return false; }
        }
        if (target != null) resetTimeout();
        return true;
    }

    private void click() {
        if (!target.isLaidOut()) return;
        // Overlay insets vary by Android version. Tap the actual painted screen position.
        int[] origin = new int[2];
        target.getLocationOnScreen(origin);
        try {
            if (!tap.test(origin[0] + target.x, origin[1] + target.y)) toast("未能点击，请重试");
        } catch (RuntimeException unavailable) {
            hide();
            toast("鼠标已退出，请检查无障碍服务");
        }
    }

    private void resetTimeout() {
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 30_000);
    }

    private void toast(String message) {
        Toast.makeText(service, message, Toast.LENGTH_SHORT).show();
    }

    private static final class Target extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        float x, y;

        Target(Context context) {
            super(context);
            dp = getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            x = w / 2f;
            y = h / 2f;
        }

        void move(int dx, int dy, int repeats) {
            float step = dp * (repeats >= 8 ? 36 : repeats >= 3 ? 24 : 16);
            float margin = 8 * dp;
            x = Math.max(margin, Math.min(getWidth() - margin, x + dx * step));
            y = Math.max(margin, Math.min(getHeight() - margin, y + dy * step));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7 * dp);
            paint.setColor(0x60171a31);
            canvas.drawCircle(x, y, 10 * dp, paint);
            paint.setStrokeWidth(5 * dp);
            paint.setColor(0xffffffff);
            canvas.drawCircle(x, y, 10 * dp, paint);
            paint.setStrokeWidth(2.5f * dp);
            paint.setColor(0xff5145d9);
            canvas.drawCircle(x, y, 10 * dp, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y, 3.5f * dp, paint);
            paint.setColor(0xffffffff);
            canvas.drawCircle(x, y, 1.5f * dp, paint);
        }
    }
}

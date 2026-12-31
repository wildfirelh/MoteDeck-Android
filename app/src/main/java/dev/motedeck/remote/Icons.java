package dev.motedeck.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import static android.view.KeyEvent.*;

final class Icons extends View {
    enum Shape { LOGO, SETTINGS, QUESTION, RIGHT, LEFT, UP, DOWN, SELECT, PLUS, MAP, TEST,
        REMOTE, BLUETOOTH, CHECK, CLOCK, CLOSE, DOT, RESET, APPS, LINK, PAUSE, PLAY }

    static Shape shape(int key) {
        return switch (Keys.canonical(key)) {
            case KEYCODE_DPAD_UP -> Shape.UP;
            case KEYCODE_DPAD_DOWN -> Shape.DOWN;
            case KEYCODE_DPAD_LEFT -> Shape.LEFT;
            case KEYCODE_DPAD_RIGHT -> Shape.RIGHT;
            case KEYCODE_DPAD_CENTER -> Shape.SELECT;
            default -> Shape.DOT;
        };
    }

    private final Shape shape;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public Icons(Context context) { this(context,Shape.LOGO,Ui.ACCENT); }

    Icons(Context context, Shape shape, int color) {
        super(context);
        this.shape = shape;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f);
    }

    private void line(Canvas c, float... coords) {
        path.rewind();
        path.moveTo(coords[0], coords[1]);
        for (int i = 2; i < coords.length; i += 2) path.lineTo(coords[i], coords[i + 1]);
        c.drawPath(path, p);
    }

    @Override protected void onDraw(Canvas c) {
        c.scale(getWidth()/24f, getHeight()/24f);
        switch (shape) {
            case RIGHT, LEFT, UP, DOWN -> {
                c.rotate(shape == Shape.LEFT ? 180 : shape == Shape.UP ? -90 : shape == Shape.DOWN ? 90 : 0,12,12);
                line(c,9,6,15,12,9,18);
            }
            case DOT -> c.drawCircle(12,12,3,p);
            case SELECT -> {
                c.drawCircle(12,12,7.5f,p);
                c.drawCircle(12,12,2,p);
            }
            case CHECK -> line(c,4,12,9,17,20,6);
            case CLOSE, PLUS -> {
                if (shape == Shape.CLOSE) c.rotate(45,12,12);
                line(c,5,12,19,12);
                line(c,12,5,12,19);
            }
            case LINK -> {
                line(c,5,12,19,12);
                line(c,13,6,19,12,13,18);
            }
            case CLOCK -> {
                c.drawCircle(12,12,9,p);
                line(c,12,7,12,12,15.5f,14);
            }
            case LOGO, REMOTE -> {
                if (shape == Shape.LOGO) c.rotate(30,12,12);
                c.drawRoundRect(6.5f,1.8f,17.5f,22.2f,5.5f,5.5f,p);
                c.drawCircle(12,8,2.5f,p);
                line(c,12,16,12,16.5f);
            }
            case BLUETOOTH -> line(c,5,6,17,17,11,22,11,2,17,7,5,18);
            case PAUSE -> {
                line(c,9,6,9,18);
                line(c,15,6,15,18);
            }
            case PLAY -> line(c,7,4,19,12,7,20,7,4);
            case TEST -> {
                c.drawCircle(12,12,9.5f,p);
                line(c,5.5f,12,8.5f,12,10.5f,7,13.5f,17,15.7f,12,18.5f,12);
            }
            case MAP -> {
                for (int i=0;i<3;i++) {
                    float y = 5 + i*7;
                    float x = i == 1 ? 15.5f : 8.5f;
                    line(c,3,y,x-2.5f,y);
                    c.drawCircle(x,y,2.35f,p);
                    line(c,x+2.5f,y,21,y);
                }
            }
            case SETTINGS -> {
                c.drawCircle(12,12,3.1f,p);
                path.rewind();
                for (int i=0;i<32;i++) {
                    double a = (i + .5) * Math.PI / 16;
                    float r = (i%4 == 0 || i%4 == 3) ? 10f : 8f;
                    float x = 12+r*(float)Math.cos(a), y = 12+r*(float)Math.sin(a);
                    if (i == 0) path.moveTo(x,y); else path.lineTo(x,y);
                }
                path.close();
                c.drawPath(path,p);
            }
            case APPS -> {
                for (int x=3;x<=14;x+=11) for (int y=3;y<=14;y+=11)
                    c.drawRoundRect(x,y,x+7,y+7,1.75f,1.75f,p);
            }
            case QUESTION -> {
                c.drawCircle(12,12,9.5f,p);
                c.drawArc(9,6.5f,15,12,195,240,false,p);
                line(c,13,12,12,13,12,13.5f);
                line(c,12,16.8f,12,17);
            }
            case RESET -> {
                c.drawArc(4,4,20,20,210,295,false,p);
                line(c,4,3,4,9,10,9);
            }
        }
    }
}

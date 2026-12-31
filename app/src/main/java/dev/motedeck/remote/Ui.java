package dev.motedeck.remote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import static dev.motedeck.remote.Icons.Shape.*;

abstract class Ui extends Activity {
    static final int INK = 0xff171a31, MUTED = 0xff686c82, ACCENT = 0xff5145d9;
    static final int SOFT = 0xffefedff, BG = 0xfff5f6fa, WHITE = Color.WHITE, LINE = 0xffe9eaf2;
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    int dp(int units) { return Math.round(getResources().getDisplayMetrics().density * units); }
    int size(int v) { return v < 0 ? v : dp(v); }
    void pad(View view, int x, int y) { view.setPadding(dp(x),dp(y),dp(x),dp(y)); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    void click(View view, Runnable handler) {
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> handler.run());
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x227069d0),null,round(WHITE,15)));
    }

    TextView text(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2),1f);
        return t;
    }
    TextView one(String value, int sp, int color, boolean bold) {
        TextView t = text(value,sp,color,bold);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    LinearLayout stack() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBaselineAligned(false);
        return v;
    }
    LinearLayout card() {
        LinearLayout card = stack();
        card.setBackground(round(WHITE,21));
        card.setClipToOutline(true);
        return card;
    }
    void add(LinearLayout parent, View child, int width, int height) {
        parent.addView(child,new LinearLayout.LayoutParams(size(width),size(height)));
    }
    void full(LinearLayout p, View v) { add(p,v,FILL,WRAP); }
    void flex(LinearLayout parent, View child) {
        parent.addView(child,new LinearLayout.LayoutParams(0,WRAP,1));
    }
    void gap(LinearLayout v, int units) { add(v,new View(this),units,units); }
    void divider(LinearLayout v, int left) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FILL,Math.max(1,dp(1)/2));
        params.leftMargin = dp(left);
        params.rightMargin = dp(16);
        v.addView(line,params);
    }
    void icon(LinearLayout parent, Icons.Shape shape, int color, int d) {
        add(parent,new Icons(this,shape,color),d,d);
    }
    FrameLayout badge(Icons.Shape shape, int bg, int color, int diameter, int icon) {
        FrameLayout v = new FrameLayout(this);
        v.setBackground(round(bg, diameter/2));
        v.addView(new Icons(this,shape,color),new FrameLayout.LayoutParams(dp(icon),dp(icon),Gravity.CENTER));
        return v;
    }
    LinearLayout button(String title, Icons.Shape shape, boolean primary, Runnable handler) {
        LinearLayout v = row();
        v.setMinimumHeight(dp(46));
        pad(v,14,10);
        v.setGravity(Gravity.CENTER);
        v.setBackground(round(primary ? ACCENT : SOFT,15));
        int color = primary ? WHITE : ACCENT;
        if (shape != null) {
            icon(v,shape,color,19);
            gap(v,7);
        }
        v.addView(one(title,15,color,true));
        click(v,handler);
        return v;
    }
    void heading(LinearLayout v, String title) {
        gap(v,22);
        full(v,text(title,17,INK,true));
        gap(v,12);
    }
    void description(LinearLayout v, String title) {
        gap(v,8);
        TextView t = text(title,13,MUTED,false);
        t.setLineSpacing(dp(3),1.08f);
        full(v,t);
    }
    LinearLayout item(Icons.Shape shape, String title, String subtitle, Runnable handler) {
        LinearLayout v = row();
        pad(v,16,14);
        v.setMinimumHeight(dp(59));
        add(v,badge(shape,SOFT,ACCENT,34,20),34,34);
        gap(v,12);
        LinearLayout labels = stack();
        full(labels,text(title,15,INK,true));
        if (subtitle != null) {
            gap(labels,4);
            full(labels,text(subtitle,13,MUTED,false));
        }
        flex(v,labels);
        if (handler != null) {
            icon(v,RIGHT,MUTED,18);
            click(v,handler);
        }
        return v;
    }

    AlertDialog.Builder dialog(String title) { return new AlertDialog.Builder(this).setTitle(title); }
    void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }
    void settings(String action) {
        try { startActivity(new Intent(action)); }
        catch (android.content.ActivityNotFoundException | SecurityException ex) {
            toast("请在手机的系统设置中打开此项");
        }
    }
}

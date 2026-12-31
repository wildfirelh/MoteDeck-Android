package dev.motedeck.remote;

import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.InputType;
import android.widget.*;
import java.util.*;
import static dev.motedeck.remote.Icons.Shape.*;
import static dev.motedeck.remote.Ui.*;

final class ButtonEditor {
    static final String[] SLOTS = {"单击","双击","长按"};
    private final Ui ui;
    private final Profiles profiles;
    private final Runnable refresh;

    ButtonEditor(Ui ui,Profiles profiles,Runnable refresh) {
        this.ui=ui;
        this.profiles=profiles;
        this.refresh=refresh;
    }

    String title(Binding b,int slot) {
        if (b.action==Action.PASS) return slot==0 ? "系统默认" : "未设置";
        if (b.action==Action.POINT) return "点击 "+b.percent(0)+"%, "+b.percent(1)+"%";
        if (b.action==Action.LAUNCH) {
            try {
                PackageManager pm=ui.getPackageManager();
                return "打开 "+pm.getApplicationLabel(pm.getApplicationInfo(b.arg,0));
            } catch (PackageManager.NameNotFoundException ex) { return "未安装 · "+b.arg; }
        }
        if (b.action==Action.WEB) return android.net.Uri.parse(b.arg).getHost();
        return b.action.title;
    }

    void edit(String app,int code,int slot) {
        String heading=Keys.label(code)+" · "+SLOTS[slot];
        Binding current=profiles.get(app,code,slot);
        LinearLayout fields=ui.stack();
        ui.pad(fields,19,4);
        ScrollView list=new ScrollView(ui);
        list.addView(fields);
        AlertDialog dialog=ui.dialog(heading).setView(list).setNegativeButton("取消",null).create();
        if (slot!=0 || profiles.get(app,code,1).action!=Action.PASS || profiles.get(app,code,2).action!=Action.PASS)
            ui.description(fields,"双击间隔小于 300 毫秒，长按至少 520 毫秒。设置双击或长按后，单击也会被接管，请指定单击动作。");
        if (!Profiles.GLOBAL.equals(app)) {
            LinearLayout inherit=ui.row();
            ui.pad(inherit,4,13);
            ui.flex(inherit,ui.text("沿用通用映射",15,ACCENT,true));
            ui.icon(inherit,RIGHT,ACCENT,16);
            ui.click(inherit,()-> { dialog.dismiss(); save(app,code,slot,null); });
            ui.full(fields,inherit);
        }
        group(fields,dialog,app,code,slot,current,"基础",Action.PASS,Action.BLOCK);
        group(fields,dialog,app,code,slot,current,"屏幕手势",Action.NEXT,Action.PREVIOUS,Action.LEFT,Action.RIGHT,
                Action.TAP,Action.DOUBLE_TAP,Action.LONG_TAP,Action.POINT,Action.POINTER);
        group(fields,dialog,app,code,slot,current,"快捷启动与语音",Action.LAUNCH,Action.WEB,Action.VOICE,
                Action.ASSISTANT,Action.SEARCH);
        group(fields,dialog,app,code,slot,current,"媒体与音量",Action.PLAY_PAUSE,Action.PREV_TRACK,
                Action.NEXT_TRACK,Action.REWIND,Action.FAST_FORWARD,Action.VOLUME_UP,Action.VOLUME_DOWN,Action.MUTE);
        group(fields,dialog,app,code,slot,current,"系统",Action.BACK,Action.HOME,Action.RECENTS,Action.NOTIFICATIONS,
                Action.QUICK_SETTINGS,Action.SCREENSHOT,Action.LOCK);
        dialog.show();
    }

    private void group(LinearLayout fields,AlertDialog dialog,String app,int code,int slot,Binding current,
                       String group,Action... actions) {
        TextView caption=ui.text(group,13,MUTED,true);
        ui.pad(caption,3,8);
        ui.full(fields,caption);
        for (Action action : actions) {
            if (Build.VERSION.SDK_INT<28 && (action==Action.LOCK || action==Action.SCREENSHOT)) continue;
            boolean checked=action==current.action && !profiles.inherits(app,code,slot);
            LinearLayout item=ui.row();
            item.setMinimumHeight(ui.dp(49));
            ui.pad(item,10,11);
            if (checked) item.setBackground(ui.round(SOFT,12));
            String name=action==Action.PASS && slot!=0 ? "不设置" : action.title;
            if (action==Action.PASS && slot==0 && (profiles.get(app,code,1).action!=Action.PASS ||
                    profiles.get(app,code,2).action!=Action.PASS)) name="清除单击动作";
            ui.flex(item,ui.text(name,16,checked?ACCENT:INK,checked));
            if (checked) ui.icon(item,CHECK,ACCENT,20);
            else if (action==Action.LAUNCH || action==Action.WEB || action==Action.POINT) ui.icon(item,RIGHT,MUTED,18);
            ui.click(item,()-> {
                dialog.dismiss();
                switch (action) {
                    case LAUNCH -> AppPicker.choose(ui,Collections.emptySet(),"选择要打开的应用",
                            (pkg,label)->save(app,code,slot,new Binding(action,pkg)));
                    case WEB -> website(app,code,slot,current);
                    case POINT -> point(app,code,slot,current);
                    case VOICE -> ui.dialog("语音转文字").setMessage("使用手机麦克风和手机上的语音识别服务。识别服务可能联网处理音频。")
                            .setNegativeButton("取消",null).setPositiveButton("设置",(d,i)->save(app,code,slot,new Binding(action))).show();
                    case POINTER -> ui.dialog("鼠标模式").setMessage("用方向键移动指针，按确认键点击，按返回键退出。切换应用或 30 秒无操作会自动退出。")
                            .setNegativeButton("取消",null).setPositiveButton("设置",(d,i)->save(app,code,slot,new Binding(action))).show();
                    default -> save(app,code,slot,new Binding(action));
                }
            });
            ui.full(fields,item);
        }
    }

    private void save(String app,int code,int slot,Binding b) {
        profiles.assign(app,code,slot,b);
        refresh.run();
        if (!profiles.enabled(app)) ui.toast("已保存，请打开「"+profiles.label(app)+"」开关");
        else if (Keys.needsLearning(code) && !profiles.learned(code) &&
                !(Keys.dedicated(code) && profiles.advanced()!=null)) ui.toast("动作已保存，请再识别实体键");
    }

    private void website(String app,int code,int slot,Binding current) {
        LinearLayout fields=ui.stack();
        ui.pad(fields,20,8);
        EditText url=new EditText(ui);
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        url.setSingleLine();
        url.setText(current.action==Action.WEB ? current.arg : "https://");
        url.setSelection(url.length());
        ui.full(fields,url);
        AlertDialog dialog=ui.dialog("用浏览器打开网页").setView(fields)
                .setPositiveButton("保存",null).setNegativeButton("取消",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                save(app,code,slot,new Binding(Action.WEB,url.getText().toString().trim()));
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) { url.setError("请输入完整的 HTTPS 网址"); }
        });
    }

    private void point(String app,int code,int slot,Binding current) {
        LinearLayout fields=ui.stack();
        ui.pad(fields,20,8);
        ui.description(fields,"以整个屏幕左上角为起点，设置点击位置。更换屏幕方向后仍按比例计算。");
        SeekBar[] axes=new SeekBar[2];
        for (int i=0;i<2;i++) {
            String axis=i==0 ? "距左侧 " : "距顶部 ";
            TextView value=ui.text("",15,INK,true);
            ui.gap(fields,14);
            ui.full(fields,value);
            SeekBar slider=axes[i]=new SeekBar(ui);
            slider.setMin(1);
            slider.setMax(99);
            slider.setProgress(current.action==Action.POINT ? current.percent(i) : 50);
            slider.setContentDescription(axis);
            value.setText(String.format(Locale.ROOT,"%s%d%%",axis,slider.getProgress()));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar v,int n,boolean user){
                    value.setText(String.format(Locale.ROOT,"%s%d%%",axis,n));
                }
                public void onStartTrackingTouch(SeekBar v){}
                public void onStopTrackingTouch(SeekBar v){}
            });
            ui.add(fields,slider,FILL,46);
        }
        ui.dialog("点击指定位置").setView(fields).setNegativeButton("取消",null)
                .setPositiveButton("保存",(d,i)->save(app,code,slot,new Binding(Action.POINT,
                        axes[0].getProgress()+","+axes[1].getProgress()))).show();
    }
}

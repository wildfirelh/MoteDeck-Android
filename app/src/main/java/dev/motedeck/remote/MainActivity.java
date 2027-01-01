package dev.motedeck.remote;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import static dev.motedeck.remote.Icons.Shape.*;

public final class MainActivity extends Ui implements RemoteService.Monitor {
    static final String ACTION_STATUS="dev.motedeck.remote.SHOW_STATUS";
    private StatusOptions status;
    private Profiles profiles;
    private int page, selected=KeyEvent.KEYCODE_DPAD_DOWN, learning;
    private boolean listMode;
    private ButtonEditor editor;
    private Transfer transfer;
    private UpdateUi updates;
    private RemoteOptions remote;
    private ScrollView scroll;
    private LinearLayout body, nav;
    private KeySignal last;
    private int directKey;
    private boolean viaBluetooth;
    private RemoteService.VoiceTest voiceTest;
    private boolean voiceTimeout;
    private final Runnable voiceDeadline=()->{
        if (page==1 && learning==KeyEvent.KEYCODE_VOICE_ASSIST && last==null && directKey==0) {
            voiceTimeout=true;
            render();
        }
    };
    private InputDevice lastDevice;
    private long lastTime = -1;
    private boolean seenByService;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        profiles = new Profiles(this);
        editor=new ButtonEditor(this,profiles,this::render);
        transfer=new Transfer(this,profiles,()->navigate(0));
        updates=new UpdateUi(this,this::render);
        remote=new RemoteOptions(this,profiles,this::render);
        status=new StatusOptions(this,this::render);
        if (saved==null) {
            if (showSettings(getIntent())) page=3;
            updates.start();
        }
        if (saved != null) {
            page=saved.getInt("page");
            selected=saved.getInt("selected");
            listMode=saved.getBoolean("list");
            learning=saved.getInt("learning");
        }
        LinearLayout root = stack();
        root.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,0);
                nav.setPadding(0,dp(3),0,bars.bottom+dp(3));
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(),0);
                nav.setPadding(0,dp(3),0,dp(3));
            }
            return insets;
        });
        scroll = new ScrollView(this);
        scroll.setDefaultFocusHighlightEnabled(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        body = stack();
        int margin = Math.max(dp(19),(getResources().getDisplayMetrics().widthPixels-dp(540))/2);
        body.setPadding(margin,dp(10),margin,dp(22));
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(FILL,0,1));
        nav = row();
        nav.setBackgroundColor(WHITE);
        nav.setElevation(dp(6));
        full(root,nav);
        setContentView(root);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("page",page);
        out.putInt("selected",selected);
        out.putBoolean("list",listMode);
        out.putInt("learning",learning);
        super.onSaveInstanceState(out);
    }

    private static boolean showSettings(Intent intent) {
        String action=intent.getAction();
        return ACTION_STATUS.equals(action) || android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES.equals(action);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (showSettings(intent)) navigate(3);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        status.permission(request,grants);
    }

    @Override protected void onResume() {
        super.onResume();
        RemoteService.monitor = this;
        StatusService.restore(this);
        if (page==1 && learning==KeyEvent.KEYCODE_VOICE_ASSIST && voiceTest!=null
                && voiceTest==RemoteService.voiceTest && voiceTest.hit!=null) {
            directDetected(voiceTest.hit,KeyEvent.KEYCODE_VOICE_ASSIST,voiceTest.bluetooth);
        } else {
            render();
            scheduleVoiceDeadline();
        }
    }

    @Override protected void onDestroy() {
        stopVoiceTest();
        remote.close();
        super.onDestroy();
    }

    @Override protected void onPause() {
        if (RemoteService.monitor == this) RemoteService.monitor = null;
        clearDetection();
        super.onPause();
    }

    @Override public void statusChanged() { render(); }

    private void tab(int index, Icons.Shape shape, String title) {
        int color = page == index ? ACCENT : MUTED;
        LinearLayout v = stack();
        v.setMinimumHeight(dp(62));
        v.setGravity(Gravity.CENTER);
        icon(v,shape,color,23);
        gap(v,4);
        add(v,text(title,12,color,page == index),WRAP,WRAP);
        click(v,() -> navigate(index));
        v.setSelected(page == index);
        flex(nav,v);
    }

    private void navigate(int index) {
        if (page != index) clearDetection();
        if (index!=1) stopVoiceTest();
        if (index!=1) learning=0;
        page = index;
        render();
        scroll.scrollTo(0,0);
    }

    private void render() {
        nav.removeAllViews();
        tab(0,MAP,"按键映射");
        tab(1,TEST,"按键检测");
        tab(2,APPS,"配置库");
        tab(3,SETTINGS,"设置");
        body.removeAllViews();
        LinearLayout header = row();
        if (page == 0) {
            FrameLayout logo = badge(LOGO,ACCENT,WHITE,34,24);
            logo.setBackground(round(ACCENT,11));
            add(header,logo,34,34);
            gap(header,10);
        }
        TextView title = text(page == 0 ? "MoteDeck" : page == 1 ? "按键检测" : page==2 ? "配置库" : "设置",23,INK,true);
        title.setLetterSpacing(page == 0 ? -.025f : 0);
        flex(header,title);
        FrameLayout help = badge(QUESTION,0,INK,46,23);
        help.setContentDescription("使用帮助");
        click(help,this::help);
        add(header,help,46,46);
        full(body,header);
        gap(body,13);
        if (page == 0) mappings();
        if (page == 1) detector();
        if (page == 2) library();
        if (page == 3) preferences();
    }


    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        transfer.result(request,result,data);
        updates.result(request);
    }

    private void serviceCard() {
        boolean connected=RemoteService.connected;
        boolean active=connected && !profiles.paused();
        LinearLayout panel=row();
        pad(panel,15,13);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff242451,0xff5143b8});
        bg.setCornerRadius(dp(19));
        panel.setBackground(bg);
        View dot=new View(this);
        dot.setBackground(round(active ? 0xff59efbd : 0xffffc985,5));
        add(panel,dot,8,8);
        gap(panel,9);
        LinearLayout state=stack();
        full(state,text(active?"映射已开启":connected?"映射已暂停":"开启按键映射",16,WHITE,true));
        gap(state,4);
        full(state,one(connected ? profiles.deviceName() : "需要无障碍服务",12,0xffdedbff,false));
        flex(panel,state);
        gap(panel,8);
        TextView action=text(connected ? active?"暂停":"恢复":"去开启",14,INK,true);
        action.setBackground(round(WHITE,12));
        pad(action,15,10);
        panel.addView(action);
        click(panel,()->{
            if (!connected) explain();
            else { profiles.pause(active); render(); }
        });
        full(body,panel);
    }

    private void profileRow() {
        String app=profiles.selected();
        LinearLayout bar=row();
        pad(bar,3,6);
        LinearLayout choice=row();
        choice.setMinimumHeight(dp(48));
        icon(choice,APPS,ACCENT,20);
        gap(choice,9);
        TextView label=one(profiles.label(app),18,INK,true);
        label.setMaxWidth(dp(146));
        choice.addView(label);
        gap(choice,5);
        icon(choice,DOWN,INK,18);
        click(choice,this::pickProfile);
        flex(bar,choice);
        FrameLayout plus=badge(PLUS,0,ACCENT,43,22);
        plus.setContentDescription("添加应用");
        click(plus,()->AppPicker.open(this,profiles,()->navigate(0)));
        add(bar,plus,43,43);
        Switch toggle=new Switch(this);
        toggle.setContentDescription("启用"+profiles.label(app));
        toggle.setChecked(profiles.enabled(app));
        toggle.setOnCheckedChangeListener((b,on)->{ profiles.enable(app,on); render(); });
        bar.addView(toggle);
        full(body,bar);
    }

    private void mappings() {
        serviceCard();
        gap(body,5);
        profileRow();
        String app=profiles.selected();
        LinearLayout card=card();
        LinearLayout top=row();
        top.setPadding(dp(15),dp(7),dp(10),dp(4));
        flex(top,one("Chromecast",16,INK,true));
        LinearLayout mode=row();
        pad(mode,8,10);
        icon(mode,listMode?REMOTE:MAP,ACCENT,17);
        gap(mode,5);
        mode.addView(text(listMode?"遥控器图":"按键列表",13,ACCENT,true));
        click(mode,()->{ listMode=!listMode; render(); });
        top.addView(mode);
        full(card,top);
        if (listMode) {
            for (int key : Keys.MAIN) mappingRow(card,app,key);
            for (int key : Keys.EXTRA) if (profiles.configured(app,key)) mappingRow(card,app,key);
        } else {
            LinearLayout panel=row();
            int width=Math.min(149,Math.max(112,(getResources().getConfiguration().screenWidthDp-38)*41/100));
            RemotePad pad=new RemotePad(this,selected,this::chooseKey);
            add(panel,pad,width,Math.round(width*390f/144));
            LinearLayout details=stack();
            details.setPadding(dp(3),dp(6),dp(14),dp(6));
            full(details,text(Keys.label(selected),21,INK,true));
            boolean learned=profiles.learned(selected);
            boolean advanced=Keys.dedicated(selected) && profiles.advanced()!=null;
            if (advanced || learned || Keys.needsLearning(selected) || Keys.special(selected)) {
                gap(details,4);
                full(details,text(selected==Keys.SHARED?"同码按键共用动作":advanced?"已开启专用键增强":learned?"已识别实体键":Keys.needsLearning(selected)?"请先识别此键":"系统可能保留此键",12,MUTED,false));
            }
            gap(details,12);
            for (int slot=0;slot<3;slot++) {
                slotRow(details,app,slot);
                gap(details,7);
            }
            LinearLayout identify=button(learned?"管理识别":advanced?"测试此键":"识别此键",TEST,false,()->learnOrForget(selected));
            full(details,identify);
            flex(panel,details);
            full(card,panel);
        }
        divider(card,14);
        LinearLayout shortcuts=row();
        shortcuts.setMinimumHeight(dp(48));
        flex(shortcuts,link("更多按键",PLUS,()->extras(app)));
        flex(shortcuts,link("套用模板",MAP,()->templates(app)));
        full(card,shortcuts);
        full(body,card);
        if (!profiles.enabled(app)) description(body,"此配置已关闭。打开应用名右侧的开关后生效。");
        else if (Profiles.GLOBAL.equals(app)) description(body,"通用映射在各应用中生效，应用专属动作优先。");
        else description(body,"点选遥控器上的键位，再设置动作。按一下外接遥控器，也可以直接选中对应键。");
    }

    private LinearLayout link(String name,Icons.Shape icon,Runnable action) {
        LinearLayout v=row();
        v.setGravity(Gravity.CENTER);
        pad(v,3,12);
        icon(v,icon,ACCENT,17);
        gap(v,6);
        v.addView(text(name,14,ACCENT,true));
        click(v,action);
        return v;
    }

    private void slotRow(LinearLayout panel,String app,int slot) {
        Binding binding=profiles.get(app,selected,slot);
        boolean mapped=binding.action!=Action.PASS;
        boolean suppressed=slot==0 && !mapped && profiles.configured(app,selected);
        LinearLayout item=row();
        item.setBackground(round(mapped?SOFT:BG,14));
        item.setMinimumHeight(dp(68));
        pad(item,11,10);
        LinearLayout content=stack();
        String label=ButtonEditor.SLOTS[slot]+(profiles.inherits(app,selected,slot)?" · 通用":"");
        full(content,text(label,12,MUTED,false));
        gap(content,4);
        TextView value=text(suppressed?"单击无动作":editor.title(binding,slot),14,mapped?ACCENT:INK,mapped);
        value.setMaxLines(2);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        full(content,value);
        flex(item,content);
        icon(item,RIGHT,mapped?ACCENT:MUTED,15);
        click(item,()->editor.edit(app,selected,slot));
        full(panel,item);
    }

    private void mappingRow(LinearLayout card,String app,int key) {
        StringBuilder summary=new StringBuilder();
        for (int i=0;i<3;i++) {
            Binding b=profiles.get(app,key,i);
            if (b.action!=Action.PASS) {
                if (summary.length()>0) summary.append("  ·  ");
                summary.append(ButtonEditor.SLOTS[i]).append(" ").append(editor.title(b,i));
            }
        }
        if (summary.length()==0) summary.append(Keys.needsLearning(key)&&!profiles.learned(key)?"请识别此键":"系统默认");
        divider(card,14);
        full(card,item(Icons.shape(key),Keys.label(key),summary.toString(),()->chooseKey(key)));
    }

    private void chooseKey(int key) {
        selected=key;
        if (page!=0 || listMode) {
            listMode=false;
            navigate(0);
        } else render();
    }

    private void extras(String app) {
        String[] names=new String[Keys.EXTRA.length];
        for (int i=0;i<names.length;i++) names[i]=Keys.label(Keys.EXTRA[i]);
        dialog("选择更多控制键").setItems(names,(d,i)->chooseKey(Keys.EXTRA[i]))
                .setPositiveButton("按键检测",(d,i)->navigate(1)).setNegativeButton("取消",null).show();
    }

    private void pickProfile() {
        List<String> apps=new ArrayList<>(profiles.apps());
        apps.sort((a,b)->profiles.label(a).compareTo(profiles.label(b)));
        apps.remove(Profiles.GLOBAL);
        apps.add(0,Profiles.GLOBAL);
        String[] names=new String[apps.size()];
        for (int i=0;i<apps.size();i++) {
            String app=apps.get(i);
            names[i]=profiles.label(app)+(profiles.enabled(app)?"":"   (已关闭)");
        }
        dialog("选择要编辑的配置").setSingleChoiceItems(names,apps.indexOf(profiles.selected()),(d,i)->{
            profiles.select(apps.get(i));
            d.dismiss();
            render();
        }).setPositiveButton("添加应用",(d,i)->AppPicker.open(this,profiles,()->navigate(0)))
                .setNegativeButton("取消",null).show();
    }

    private void clearDetection() {
        if (body!=null) body.removeCallbacks(voiceDeadline);
        last=null;
        directKey=0;
        voiceTimeout=false;
        lastDevice=null;
        lastTime=-1;
        seenByService=false;
    }

    private void learnOrForget(int code) {
        if (!profiles.learned(code)) { startLearning(code); return; }
        dialog(Keys.label(code)).setItems(new String[]{"再识别一个信号","清除此键的普通识别记录"},(d,i)->{
            if (i==0) startLearning(code);
            else dialog("清除此键的普通识别记录？").setMessage("保留按键动作和标准键位。增强语音键可在「按键检测 → 专用键增强」中清除。")
                    .setNegativeButton("取消",null).setPositiveButton("清除",(ds,which)->{profiles.forget(code);render();}).show();
        }).show();
    }
    private void startLearning(int code) {
        if (code==KeyEvent.KEYCODE_VOICE_ASSIST && RemoteService.link!=null &&
                VoiceChannel.pending(RemoteService.link.channelState())) {
            toast("黑键蓝牙通道正在连接，连接后直接按黑键即可");
            return;
        }
        stopVoiceTest();
        clearDetection();
        learning=code;
        if (code==KeyEvent.KEYCODE_VOICE_ASSIST) {
            RemoteService.voiceTest=voiceTest=new RemoteService.VoiceTest();
            voiceTest.probing=RemoteService.link!=null && RemoteService.link.probe(voiceTest.token);
        }
        navigate(1);
        scheduleVoiceDeadline();
    }
    private void stopVoiceTest() {
        if (voiceTest!=null && RemoteService.voiceTest==voiceTest) {
            RemoteService.voiceTest=null;
            if (voiceTest.probing && RemoteService.link!=null) RemoteService.link.probe(0);
        }
        voiceTest=null;
    }
    private void scheduleVoiceDeadline() {
        body.removeCallbacks(voiceDeadline);
        if (page==1 && learning==KeyEvent.KEYCODE_VOICE_ASSIST) {
            if (voiceTest==null || RemoteService.voiceTest!=voiceTest) {
                voiceDeadline.run();
                return;
            }
            body.postDelayed(voiceDeadline,Math.max(0,voiceTest.until-android.os.SystemClock.uptimeMillis()));
        }
    }
    @Override public boolean testing() { return (page==1 || page==0) && hasWindowFocus(); }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (testing() && Keys.detectable(event) && (page==1 || Keys.external(event.getDevice()))) {
            if (event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0) detected(event,false);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void detected(KeyEvent event,boolean fromService) {
        InputDevice device=event.getDevice();
        if (page==0 && !Keys.external(device)) return;
        KeySignal signal=new KeySignal(device==null?"":device.getDescriptor(),event.getKeyCode(),
                event.getScanCode(),event.getSource());
        if (!fromService && signal.samePress(event.getDeviceId(),event.getEventTime(),last,
                lastDevice==null?-1:lastDevice.getId(),lastTime)) return;
        // A raw callback may arrive either before or after Android's copy of this event.
        if (RemoteService.link!=null && RemoteService.link.directCandidate(device,event)) {
            if (page==0 || directKey!=0 && lastDevice!=null && lastDevice.getId()==device.getId()
                    && Math.abs(event.getEventTime()-lastTime)<200) return;
        }
        if (learning==KeyEvent.KEYCODE_VOICE_ASSIST && (!Keys.external(device) || candidateReceived())) return;
        body.removeCallbacks(voiceDeadline);
        voiceTimeout=false;
        directKey=0;
        lastTime=event.getEventTime();
        last=signal;
        lastDevice=device;
        seenByService=fromService;
        if (page==0) {
            int logical=profiles.logical(last);
            if (Keys.supported(logical)) chooseKey(logical);
            else { page=1; render(); }
        } else render();
    }

    @Override public void directDetected(InputDevice device,int code,boolean bluetooth) {
        clearDetection();
        lastTime=android.os.SystemClock.uptimeMillis();
        lastDevice=device;
        directKey=code;
        viaBluetooth=bluetooth;
        seenByService=true;
        if (page==0) chooseKey(code);
        else render();
    }

    private boolean candidateReceived() {
        return voiceTest!=null && RemoteService.voiceTest==voiceTest && voiceTest.probing && voiceTest.candidate!=0 &&
                voiceTest.hit==null && RemoteService.link!=null && RemoteService.link.handles(voiceTest.device);
    }

    private String voiceHint() {
        if (voiceTest==null || RemoteService.voiceTest!=voiceTest) return "检测已中断，请点「重新测试语音键」。";
        boolean probing=voiceTest!=null && RemoteService.voiceTest==voiceTest && voiceTest.probing;
        if (!voiceTimeout) return (probing?"增强检测中 · ":"")+"8 秒内只按黑色语音键，再松开";
        if (probing) {
            if (!profiles.voiceChannel(profiles.advanced())) return "普通按键通道没有收到黑键。请点下方「黑键蓝牙通道」试用。";
            return RemoteService.link!=null && RemoteService.link.channelState()==VoiceChannel.READY?
                    "已连接两个通道，仍未收到有效按键。可尝试重新连接，或改用长按确认键。":
                    "请查看下方「黑键蓝牙通道」的连接状态，点此通道可重试。";
        }
        return profiles.advanced()==null?"普通检测未收到按键。可先用 MonetSU 或 Shizuku 连接专用键增强，再重新测试。":
                "本次增强检测未连通或已中断。请检查无障碍、遥控器和授权状态后重新测试。";
    }

    private void bindVoice(RemoteService.VoiceTest test,String id) {
        InputDevice device=test.device;
        String desc=device.getDescriptor();
        String message="仅在你刚才只按了黑色语音键时确认。「"+device.getName()+"」的 "+id+" 将作为语音键。";
        if (VoiceSignal.scan(test.candidate)==VoiceSignal.SEARCH)
            message+="同一遥控器的搜索键也可能使用这个编号。";
        if (profiles.voiceSignal(desc)!=0) message+="这会替换之前的增强语音键。";
        confirm("绑定为黑色语音键？",message,()->{
            RemoteLink link=RemoteService.link;
            if (test!=RemoteService.voiceTest || !candidateReceived() || !test.probing || link==null ||
                    !link.handles(device) || !desc.equals(profiles.advanced()) || !profiles.accepts(device)) {
                toast("连接已变化，请重新测试");
                return;
            }
            profiles.voiceSignal(desc,test.candidate);
            chooseKey(KeyEvent.KEYCODE_VOICE_ASSIST);
            link.reconnect();
            toast("已绑定，请设置动作并再次试按");
        });
    }

    private void detector() {
        boolean candidate=candidateReceived();
        boolean raw=directKey!=0, received=!candidate && (raw || last!=null);
        boolean unknown=received && last!=null && last.ambiguous();
        boolean eligible=profiles.accepts(lastDevice);
        int logical=raw?directKey:profiles.logical(last);
        boolean enhancing=unknown && RemoteService.link!=null && RemoteService.link.handles(lastDevice);
        boolean voice=learning==KeyEvent.KEYCODE_VOICE_ASSIST;
        LinearLayout panel=card();
        pad(panel,17,16);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        add(panel,badge(received?Icons.shape(logical):REMOTE,SOFT,ACCENT,52,29),52,52);
        gap(panel,10);
        String prompt=voiceTimeout?"未收到语音键信号":voice?"请按黑色语音键":learning==0?"按一下遥控器":"请按「"+Keys.label(learning)+"」";
        String name=unknown && logical!=Keys.SHARED?"同码信号":Keys.label(logical);
        RemoteService.VoiceTest test=voiceTest;
        boolean bindable=candidate && VoiceSignal.valid(test.candidate);
        String id=bindable?"扫描码 "+VoiceSignal.scan(test.candidate)+(VoiceSignal.usage(test.candidate)==0?"":
                " · HID 0x"+Integer.toHexString(VoiceSignal.usage(test.candidate))):"";
        centered(panel,candidate?(bindable?"发现候选信号":"收到同码信号"):received?name:prompt,20,INK,true);
        gap(panel,6);
        String data=raw?(directKey==KeyEvent.KEYCODE_VOICE_ASSIST?"增强已识别 · 系统仍可能接管":"增强已识别 · 可单独映射"):received?"键码 "+last.code+"    ·    扫描码 "+last.scan:
                voice?voiceHint():"检测遥控器传给手机的按键信号";
        if (candidate) data=bindable?test.device.getName()+"\n"+id:"扫描码 240 没有独立编号，无法单独绑定。";
        if (raw && viaBluetooth) data="黑键蓝牙通道已识别 · 可设置动作";
        centered(panel,data,14,raw || bindable?ACCENT:MUTED,false);
        if (received) {
            gap(panel,10);
            divider(panel,10);
            gap(panel,10);
            centered(panel,lastDevice==null?"未知设备":lastDevice.getName(),15,INK,true);
            gap(panel,5);
            centered(panel,raw?"专用键增强已收到按键":seenByService?"无障碍服务已收到按键":"当前页面已收到按键",13,ACCENT,false);
            gap(panel,5);
            centered(panel,eligible?"符合设备筛选条件":"不在当前设备范围内",13,MUTED,false);
            if (unknown && lastDevice!=null) {
                gap(panel,5);
                centered(panel,"设备 "+lastDevice.getId()+" · 来源 0x"+Integer.toHexString(last.source),12,MUTED,false);
            }
        }
        full(body,panel);
        gap(body,10);
        if (bindable) {
            full(body,button("绑定为黑色语音键",CHECK,true,()->bindVoice(test,id)));
            gap(body,8);
        }
        if (unknown) {
            description(body,enhancing?"暂未匹配到独立编号。请再按一次。增强连接时共享键不会触发。":
                    "安卓将这个信号标成未知键。同一设备和来源的 0 / 240 无法分别绑定。可试用增强模式，或给共用信号设置单击、双击和长按。");
            gap(body,10);
        }
        if (received && !unknown) {
            if (raw || learning==0 && Keys.supported(logical)) {
                full(body,button("设置「"+Keys.label(logical)+"」的动作",MAP,true,()->chooseKey(logical)));
            } else if (learning!=0 && learning!=Keys.SHARED)
                full(body,button("绑定为「"+Keys.label(learning)+"」",CHECK,true,()->assignPhysical(learning)));
            if (!raw) {
                gap(body,8);
                full(body,button("指定实体键位",REMOTE,false,this::identify));
            }
            gap(body,8);
        }
        remote.panel(body,candidate?test.device:lastDevice,()->{
            stopVoiceTest();
            clearDetection();
            learning=0;
            scroll.scrollTo(0,0);
        });
        if (unknown && !enhancing) {
            gap(body,8);
            full(body,button(logical==Keys.SHARED?"设置共享键动作":"使用共享键",MAP,false,()->{
                if (logical==Keys.SHARED) chooseKey(Keys.SHARED);
                else assignPhysical(Keys.SHARED);
            }));
        }
        if (learning!=0) full(body,link("取消识别",CLOSE,()->navigate(0)));
        if (voice || learning==0) {
            gap(body,8);
            full(body,button(voice?"重新测试语音键":"测试黑色语音键",TEST,false,()->startLearning(KeyEvent.KEYCODE_VOICE_ASSIST)));
            if (voice) {
                gap(body,8);
                full(body,button("改用长按确认键",PLAY,false,()->remote.alternative(()->chooseKey(KeyEvent.KEYCODE_DPAD_CENTER))));
                description(body,"若一直没有新信号，可用其他键启动手机语音，也可在设置里试用语音转文字。");
            }
        }
        if (received && lastDevice!=null && !lastDevice.isVirtual()) {
            gap(body,8);
            if (eligible && profiles.pinned()) full(body,button("取消设备限定",REMOTE,false,()->{profiles.pin(null); render();}));
            else full(body,button("仅使用这台设备",REMOTE,false,()->pin(lastDevice)));
        } else if (!received && !voice) {
            gap(body,8);
            full(body,button("打开蓝牙设置",BLUETOOTH,false,()->settings(Settings.ACTION_BLUETOOTH_SETTINGS)));
        }
        if (!RemoteService.connected) {
            gap(body,14);
            full(body,button("开启无障碍服务",MAP,true,this::explain));
        }
        heading(body,"识别专用键");
        description(body,"先按方向键确认能收到信号，再按 YouTube 或 Netflix。两键若都是 0 / 240，可点上方「专用键增强」。增强仅在指定的蓝牙遥控器上工作，部分固件不提供独立编号。");
        description(body,"视频键能识别但黑键没反应时，试用「黑键蓝牙通道」。连接后直接按黑键。仅收到单次请求的遥控器可设置单击，不支持长按。");
    }

    private void centered(LinearLayout panel,String label,int size,int color,boolean bold) {
        TextView value=text(label,size,color,bold);
        value.setGravity(Gravity.CENTER);
        full(panel,value);
    }

    private void identify() {
        String[] names=new String[Keys.MAIN.length];
        for (int i=0;i<names.length;i++) names[i]=Keys.label(Keys.MAIN[i]);
        dialog("刚刚按的是哪个键？").setItems(names,(d,i)->assignPhysical(Keys.MAIN[i])).setNegativeButton("取消",null).show();
    }

    private void assignPhysical(int target) {
        if (!Keys.external(lastDevice)) { toast("请使用外接遥控器识别，手机按键不能绑定为专用键"); return; }
        final KeySignal signal=last;
        if (signal==null || signal.ambiguous()!=(target==Keys.SHARED)) return;
        String message=lastDevice.getName()+" 的信号（"+signal.code+" / "+signal.scan+"）以后会按「"+Keys.label(target)+"」处理。";
        if (signal.ambiguous()) message+="这台设备同一来源上报 0 / 240 的所有实体键都会触发相同动作，包括其他未知键。";
        int old=profiles.logical(signal);
        if (old!=target && Keys.supported(old)) message+="原来识别为「"+Keys.label(old)+"」，同一信号只能指定一个键位。";
        if (!seenByService) message+="目前只有检测页收到了信号，仍需确认无障碍服务可接收。";
        dialog(signal.ambiguous()?"使用共享键？":"确认绑定此信号？").setMessage(message).setNegativeButton("取消",null).setPositiveButton("绑定",(d,i)->{
            profiles.learn(signal,target);
            chooseKey(target);
        }).show();
    }

    private void confirm(String title,String message,Runnable done) {
        dialog(title).setMessage(message).setNegativeButton("取消",null)
                .setPositiveButton("确定",(d,i)->{ done.run(); render(); }).show();
    }

    private void templates(String app) {
        String[] desc={"上下切换视频，左右浏览图片，确认键轻点中央。","上下滚动页面，左键返回，右键轻点中央，确认键开启鼠标。",
                "上下调音量，左右切歌，确认键播放或暂停。","清空当前自定义动作，未设置的按键可沿用通用映射。"};
        dialog("选择按键模板").setItems(Profiles.PRESETS,(d,i)->confirm("应用到「"+profiles.label(app)+"」？",
                desc[i]+"\n\n将替换该配置的单击、双击和长按设置。",()->{ profiles.preset(app,i); navigate(0); }))
                .setNegativeButton("取消",null).show();
    }

    private void library() {
        String app=profiles.selected();
        profileRow();
        LinearLayout tools=card();
        full(tools,item(MAP,"套用模板","短视频、网页阅读、音乐播放",()->templates(app)));
        divider(tools,60);
        full(tools,item(PLUS,"保存当前配置副本","保存此应用的专属按键，可应用到其他应用",()->copyName(null)));
        divider(tools,60);
        full(tools,item(RESET,"恢复默认按键",null,()->confirm("恢复「"+profiles.label(app)+"」的默认按键？",
                "这会清除当前自定义动作。已保存的副本不受影响。",()->profiles.preset(app,-1))));
        if (!app.equals(Profiles.GLOBAL) && !app.equals(Profiles.DOUYIN)) {
            divider(tools,60);
            full(tools,item(CLOSE,"移除这项配置",null,()->confirm("移除「"+profiles.label(app)+"」？",
                    "删除此应用的专属动作。通用映射仍会生效。",()->profiles.remove(app))));
        }
        full(body,tools);
        description(body,"通用映射默认关闭。开启后，未单独配置的键会使用通用动作。关闭某个应用的开关可让它完全保留系统行为。");
        List<String> copies=profiles.copies();
        if (!copies.isEmpty()) {
            heading(body,"已保存的副本");
            LinearLayout saved=card();
            for (int i=0;i<copies.size();i++) {
                String name=copies.get(i);
                if (i>0) divider(saved,60);
                full(saved,item(APPS,name,null,()->dialog(name).setItems(new String[]{"应用到「"+profiles.label(app)+"」","重命名","删除副本"},
                        (d,which)->{
                            if (which==0) confirm("套用此副本？","将替换当前配置的全部按键。",()->{ profiles.applyCopy(name,app); navigate(0); });
                            if (which==1) copyName(name);
                            if (which==2) confirm("删除副本？","已应用的按键不受影响。",()->profiles.deleteCopy(name));
                        }).setNegativeButton("取消",null).show()));
            }
            full(body,saved);
        }
        heading(body,"在手机之间迁移");
        LinearLayout move=card();
        full(move,item(UP,"导出当前配置","保存到 JSON 文件",transfer::exportFile));
        divider(move,60);
        full(move,item(DOWN,"导入配置","先预览，再确认替换",transfer::importFile));
        full(body,move);
        description(body,"支持安卓版本之间迁移。设备绑定、识别记录和本机副本不随文件迁移。");
    }

    private void copyName(String oldName) {
        EditText name=new EditText(this);
        name.setSingleLine();
        name.setHint("输入副本名称");
        name.setText(oldName==null?profiles.label(profiles.selected())+" 副本":oldName);
        name.selectAll();
        LinearLayout fields=stack();
        pad(fields,20,8);
        full(fields,name);
        AlertDialog dialog=dialog(oldName==null?"保存配置副本":"重命名").setView(fields)
                .setPositiveButton("保存",null).setNegativeButton("取消",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if (value.isEmpty() || value.length()>30 || value.contains("/")) {
                name.setError("请填写 1 到 30 个字符，不能含斜线"); return;
            }
            if (profiles.copies().contains(value)) { name.setError("已有同名副本"); return; }
            if (oldName==null) profiles.saveCopy(profiles.selected(),value);
            else profiles.renameCopy(oldName,value);
            dialog.dismiss();
            render();
        });
    }

    private void pin(InputDevice input) {
        String message = input.getName() + " 将成为唯一可触发映射的设备。";
        if (!Keys.external(input)) message += " 系统将它识别为内置设备，请确认按下的是遥控器按键，避免误选手机侧键。";
        dialog("限定输入设备？").setMessage(message)
                .setNegativeButton("取消",null).setPositiveButton("确认",(d,i) -> {
                    profiles.pin(input);
                    render();
                }).show();
    }

    private void preferences() {
        status.panel(body);
        updates.settings(body);
        heading(body,"设备与服务");
        LinearLayout system = card();
        full(system,item(REMOTE,"输入设备",profiles.deviceName(),() -> {
            if (!profiles.pinned()) navigate(1);
            else dialog("输入设备").setMessage("当前仅使用 " + profiles.deviceName())
                    .setPositiveButton("所有外接设备",(d,i) -> { profiles.pin(null); render(); })
                    .setNeutralButton("重新检测",(d,i) -> navigate(1)).setNegativeButton("取消",null).show();
        }));
        divider(system,61);
        full(system,item(BLUETOOTH,"蓝牙设置","配对或连接 Google TV 遥控器",() -> settings(Settings.ACTION_BLUETOOTH_SETTINGS)));
        divider(system,61);
        full(system,item(MAP,"无障碍服务",RemoteService.connected ? "已连接" : "未连接",this::explain));
        full(body,system);
        heading(body,"滑动手势");
        LinearLayout gesture = card();
        LinearLayout timing = item(CLOCK,"滑动时长",null,null);
        TextView value = text(profiles.duration() + " 毫秒",14,ACCENT,true);
        timing.addView(value);
        full(gesture,timing);
        SeekBar speed = new SeekBar(this);
        speed.setContentDescription("滑动时长，每格 10 毫秒");
        speed.setMax(35);
        speed.setProgress((profiles.duration()-100)/10);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                int ms = 100 + 10*n;
                value.setText(getString(R.string.milliseconds,ms));
                if (user) profiles.duration(ms);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        add(gesture,speed,FILL,44);
        LinearLayout ends = row();
        ends.setPadding(dp(17),0,dp(17),dp(16));
        flex(ends,text("快",13,MUTED,false));
        ends.addView(text("慢",13,MUTED,false));
        full(gesture,ends);
        full(body,gesture);
        description(body,"默认 220 毫秒。若视频滑到一半又弹回，可尝试缩短时长。");
        heading(body,"语音");
        LinearLayout speech=card();
        full(speech,item(PLAY,"试用语音转文字","调用手机麦克风和系统识别服务，可能联网",()->startActivity(new Intent(this,VoiceActivity.class))));
        full(body,speech);
        heading(body,"关于");
        LinearLayout about = card();
        full(about,item(QUESTION,"使用帮助","连接、按键和权限说明",this::help));
        divider(about,61);
        full(about,item(LOGO,"MoteDeck  "+BuildConfig.VERSION_NAME,"独立开发的非官方 Android 版本",null));
        full(body,about);
        description(body,"设置保存在手机上。更新检查会访问所选来源。应用不读取屏幕内容，语音由手机上的识别服务处理。");
    }

    private void explain() {
        dialog("开启遥控助手").setMessage("在系统无障碍设置里找到「MoteDeck 遥控助手」，打开服务。部分手机把它放在“已下载的应用”或“已安装的服务”里。\n\n服务接收硬件按键和窗口的应用包名，可按你的设置执行手势、显示鼠标、控制媒体和系统、打开应用或网页。不读取页面内容。你可以随时在系统设置关闭服务。")
                .setNegativeButton("取消",null).setPositiveButton("打开系统设置",(d,i)->settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)).show();
    }

    private void help() {
        dialog("使用 Chromecast 遥控器").setMessage("1. 在蓝牙设置中连接遥控器，开启 MoteDeck 无障碍服务。\n\n2. 点遥控器图上的键位，或直接按外接遥控器的实体键。分别设置单击、双击或长按。点击应用名称可切换配置，点加号添加应用。\n\n3. 专用键先点「识别此键」，再按遥控器核对信号。系统保留或未发送信号的键无法重映射。\n\n4. 切换到目标应用后使用。抖音默认下键看下一条、上键看上一条。翻页键与上下键共用设置，确认键与回车键共用设置。\n\n5. 配置库可套用模板，也能把当前配置导出到另一台手机。")
                .setPositiveButton("知道了",null).setNeutralButton("按键检测",(d,i)->navigate(1)).show();
    }
}

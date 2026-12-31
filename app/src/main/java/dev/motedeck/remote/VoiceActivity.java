package dev.motedeck.remote;

import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;

/** Only the system recognizer handles audio. The user chooses what to do with the transcript. */
public final class VoiceActivity extends Ui {
    private static final int RECOGNIZE = 1;
    private EditText transcript;
    private TextView status;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        LinearLayout body = stack();
        body.setFocusableInTouchMode(true);
        int margin = Math.max(dp(19), (getResources().getDisplayMetrics().widthPixels - dp(540)) / 2);
        body.setPadding(margin, dp(10), margin, dp(22));
        scroll.addView(body);

        LinearLayout header = row();
        flex(header, text("语音输入", 23, INK, true));
        FrameLayout close = badge(Icons.Shape.CLOSE, 0, INK, 48, 23);
        close.setContentDescription("关闭语音输入");
        click(close, this::finish);
        add(header, close, 48, 48);
        full(body, header);
        gap(body, 12);
        status = text("", 15, ACCENT, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        full(body, status);
        gap(body, 12);

        transcript = new EditText(this);
        transcript.setId(android.R.id.edit);
        transcript.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        transcript.setHint("识别结果会显示在这里，也可以手动输入");
        transcript.setHintTextColor(MUTED);
        transcript.setTextColor(INK);
        transcript.setTextSize(18);
        transcript.setGravity(Gravity.TOP | Gravity.START);
        transcript.setMinLines(5);
        transcript.setBackground(round(WHITE, 20));
        pad(transcript, 16, 16);
        full(body, transcript);
        gap(body, 16);
        full(body, button("复制文字", null, true, this::copy));
        gap(body, 10);
        LinearLayout actions = row();
        flex(actions, button("分享", null, false, this::share));
        gap(actions, 10);
        flex(actions, button("搜索", null, false, this::search));
        full(body, actions);
        gap(body, 10);
        full(body, button("重新识别", Icons.Shape.RESET, false, this::recognize));
        description(body, "请对着手机麦克风说普通话。系统语音服务可能联网处理音频，具体取决于服务商和隐私设置。重新识别成功后会替换上面的文字。");
        setContentView(scroll);

        if (saved != null) status.setText(saved.getCharSequence("status"));
        else if ((getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) recognize();
        else status.setText("点「重新识别」开始说话");
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        // The EditText restores the text and selection through its stable view ID.
        out.putCharSequence("status", status.getText());
        super.onSaveInstanceState(out);
    }

    private void recognize() {
        Intent speech = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "请对着手机说普通话")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        status.setText("等待系统语音识别…");
        try {
            startActivityForResult(speech, RECOGNIZE);
        } catch (ActivityNotFoundException | SecurityException e) {
            status.setText("无法打开系统语音识别。请检查手机是否已安装并启用语音服务。");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != RECOGNIZE) return;
        if (result == RESULT_OK && data != null) {
            ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (words != null && !words.isEmpty() && words.get(0) != null && !words.get(0).trim().isEmpty()) {
                transcript.setText(words.get(0).trim());
                transcript.setSelection(transcript.length());
                status.setText("识别完成，可以直接编辑");
                return;
            }
        }
        status.setText(switch (result) {
            case RESULT_CANCELED -> "已取消识别，可以重新尝试";
            case RecognizerIntent.RESULT_AUDIO_ERROR -> "无法录音，请检查系统语音服务的麦克风权限";
            case RecognizerIntent.RESULT_NETWORK_ERROR -> "语音服务无法联网，请检查网络后重试";
            case RecognizerIntent.RESULT_CLIENT_ERROR, RecognizerIntent.RESULT_SERVER_ERROR ->
                    "语音服务暂时不可用，请稍后重试";
            default -> "没听清，请靠近手机再说一次";
        });
    }

    private String contents() {
        String value = transcript.getText().toString();
        if (!value.trim().isEmpty()) return value;
        toast("请先说话或输入文字");
        return "";
    }

    private void copy() {
        String value = contents();
        if (value.isEmpty()) return;
        try {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("语音输入", value));
            if (Build.VERSION.SDK_INT < 33) toast("已复制到剪贴板");
        } catch (SecurityException e) {
            toast("无法使用剪贴板，请长按文字手动复制");
        }
    }

    private void share() {
        String value = contents();
        if (value.isEmpty()) return;
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value);
        open(Intent.createChooser(send, "分享文字"), "无法打开系统分享面板");
    }

    private void search() {
        String value = contents();
        if (value.isEmpty()) return;
        open(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, value),
                "没有可用的搜索应用，请复制后到浏览器搜索");
    }

    private void open(Intent intent, String error) {
        try { startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException e) { toast(error); }
    }
}

package dev.motedeck.remote;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SAF transfers only named app profiles and explicit overrides, never device preferences. */
final class Transfer {
    private static final int EXPORT = 0x4d11, IMPORT = 0x4d12;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final String FORMAT = "MoteDeck.Android";
    private static final Pattern KEY = Pattern.compile("([1-9][0-9]{0,4})(?:/[12])?");
    private final Ui ui;
    private final Profiles profiles;
    private final SharedPreferences prefs;
    private final Runnable afterImport;
    private boolean busy;

    Transfer(Ui ui, Profiles profiles, Runnable afterImport) {
        this.ui = ui;
        this.profiles = profiles;
        this.afterImport = afterImport;
        prefs = ui.getSharedPreferences("profiles", Context.MODE_PRIVATE);
    }

    void exportFile() {
        ui.dialog("导出当前配置")
                .setMessage("JSON 文件会明文保存应用名称、按键动作、网页地址和滑动时长。"
                        + "请选择可信的保存位置。\n\n设备绑定、按键识别记录和已保存的配置副本不会导出。")
                .setNegativeButton("取消", null)
                .setPositiveButton("选择位置", (d, w) -> pick(EXPORT))
                .show();
    }

    void importFile() { pick(IMPORT); }

    private void pick(int request) {
        if (busy) {
            ui.toast("正在处理配置文件，请稍候");
            return;
        }
        Intent intent = new Intent(request == EXPORT ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");
        if (request == EXPORT) intent.putExtra(Intent.EXTRA_TITLE, "MoteDeck-Android.json");
        try {
            ui.startActivityForResult(intent, request);
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            ui.toast("无法打开系统文件选择器");
        }
    }

    void result(int requestCode, int resultCode, Intent data) {
        if ((requestCode != IMPORT && requestCode != EXPORT) || resultCode != Activity.RESULT_OK) return;
        Uri uri = data == null ? null : data.getData();
        if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null) {
            ui.toast("请选择可访问的文档");
            return;
        }
        if (busy) return;
        busy = true;
        new Thread(() -> {
            try {
                if (requestCode == EXPORT) {
                    byte[] bytes = encode();
                    // Reject an incomplete local profile before writing anything to the provider.
                    decode(bytes);
                    try (OutputStream out = ui.getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException();
                        out.write(bytes);
                    }
                    finish(() -> ui.toast("已导出当前配置"));
                } else {
                    Config config = decode(readFile(uri));
                    finish(() -> confirm(config));
                }
            } catch (TooLarge exceeded) {
                finish(() -> ui.toast("配置文件过大，最多支持 1 MB"));
            } catch (IOException | RuntimeException failure) {
                // Provider and parser exceptions can contain URLs or personal data.
                finish(() -> ui.toast(requestCode == IMPORT
                        ? "无法读取配置，请选择有效的 MoteDeck 安卓版 JSON 文件。原配置未更改"
                        : "导出失败，请检查保存位置和可用空间"));
            }
        }, "MoteDeck-Transfer").start();
    }

    private void finish(Runnable action) {
        ui.runOnUiThread(() -> {
            busy = false;
            if (!ui.isFinishing() && !ui.isDestroyed()) action.run();
        });
    }

    private static final class TooLarge extends IllegalArgumentException {}

    private byte[] readFile(Uri uri) throws IOException {
        try (InputStream in = ui.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1;) {
                if (n == 0) throw new IOException();
                if (bytes.size() + n > MAX_BYTES) throw new TooLarge();
                bytes.write(buffer, 0, n);
            }
            return bytes.toByteArray();
        }
    }

    private byte[] encode() throws IOException {
        Map<String, Map<String, String>> mappings = new TreeMap<>();
        for (String app : profiles.apps()) mappings.put(app, new TreeMap<>());
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith("key/")) continue;
            int slash = key.indexOf('/', 4);
            if (slash < 0) continue;
            Map<String, String> app = mappings.get(key.substring(4, slash));
            if (app != null) app.put(key.substring(slash + 1), (String) entry.getValue());
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream() {
            @Override public void write(byte[] data, int offset, int length) {
                if (size() + length > MAX_BYTES) throw new TooLarge();
                super.write(data, offset, length);
            }
        };
        try (JsonWriter out = new JsonWriter(new OutputStreamWriter(bytes, StandardCharsets.UTF_8))) {
            out.setIndent("  ");
            out.beginObject().name("format").value(FORMAT).name("version").value(1)
                    .name("duration").value(profiles.duration()).name("apps").beginObject();
            for (String app : mappings.keySet()) {
                out.name(app).beginObject().name("name").value(profiles.label(app))
                        .name("off").value(prefs.getBoolean("off/" + app, false))
                        .name("keys").beginObject();
                for (Map.Entry<String, String> e : mappings.get(app).entrySet()) {
                    out.name(e.getKey()).value(e.getValue());
                }
                out.endObject().endObject();
            }
            out.endObject().endObject();
        }
        return bytes.toByteArray();
    }

    private static final class Config {
        int duration;
        final Map<String, String> labels = new TreeMap<>(), bindings = new TreeMap<>();
        final Set<String> disabled = new HashSet<>();
        final Map<Action, Integer> counts = new EnumMap<>(Action.class);
    }

    private static void require(boolean condition) {
        if (!condition) throw new IllegalArgumentException();
    }

    private static String string(JsonReader in, int limit) throws IOException {
        require(in.peek() == JsonToken.STRING);
        String text = in.nextString();
        require(!text.trim().isEmpty() && text.length() <= limit);
        // SharedPreferences persists XML. Reject illegal characters and unpaired surrogates.
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            require(c >= 32 && (c < 0xd800 || c > 0xdfff) && c != 0xfffe && c != 0xffff);
            i += Character.charCount(c);
        }
        return text;
    }

    private static int integer(JsonReader in) throws IOException {
        require(in.peek() == JsonToken.NUMBER);
        return Integer.parseInt(in.nextString());
    }

    private static Config decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new TooLarge();
        Config config = new Config();
        try (JsonReader in = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(bytes), StandardCharsets.UTF_8.newDecoder()))) {
            Set<String> fields = new HashSet<>();
            in.beginObject();
            while (in.hasNext()) {
                String field = in.nextName();
                require(fields.add(field));
                switch (field) {
                    case "format" -> require(FORMAT.equals(string(in, 32)));
                    case "version" -> require(integer(in) == 1);
                    case "duration" -> {
                        config.duration = integer(in);
                        require(config.duration >= 100 && config.duration <= 450);
                    }
                    case "apps" -> {
                        in.beginObject();
                        while (in.hasNext()) readProfile(in, in.nextName(), config);
                        in.endObject();
                    }
                    default -> throw new IllegalArgumentException();
                }
            }
            in.endObject();
            require(fields.size() == 4 && in.peek() == JsonToken.END_DOCUMENT);
            require(config.labels.containsKey(Profiles.GLOBAL) && config.labels.containsKey(Profiles.DOUYIN));
        }
        return config;
    }

    private static void readProfile(JsonReader in, String app, Config config) throws IOException {
        require(app.length() < 256 && (Profiles.GLOBAL.equals(app) || "android".equals(app)
                || Binding.PACKAGE.matcher(app).matches()));
        require(!config.labels.containsKey(app));
        Set<String> fields = new HashSet<>();
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            require(fields.add(field));
            switch (field) {
                case "name" -> config.labels.put(app, string(in, 256));
                case "off" -> {
                    require(in.peek() == JsonToken.BOOLEAN);
                    if (in.nextBoolean()) config.disabled.add(app);
                }
                case "keys" -> {
                    in.beginObject();
                    while (in.hasNext()) {
                        String id = in.nextName();
                        Matcher matcher = KEY.matcher(id);
                        require(matcher.matches());
                        int code = Integer.parseInt(matcher.group(1));
                        require(Keys.supported(code) && Keys.canonical(code) == code);
                        Binding binding = Binding.parse(string(in, 2080));
                        String key = "key/" + app + "/" + id;
                        require(config.bindings.put(key, binding.encode()) == null);
                        config.counts.merge(binding.action, 1, Integer::sum);
                    }
                    in.endObject();
                }
                default -> throw new IllegalArgumentException();
            }
        }
        in.endObject();
        require(fields.size() == 3);
    }

    private void confirm(Config config) {
        StringBuilder message = new StringBuilder("将替换全局配置和 ")
                .append(config.labels.size() - 1).append(" 个应用的配置，共 ")
                .append(config.bindings.size()).append(" 项自定义动作。滑动时长为 ")
                .append(config.duration).append(" 毫秒。\n全局映射")
                .append(config.disabled.contains(Profiles.GLOBAL) ? "关闭" : "开启").append("。");
        for (Action action : new Action[]{Action.WEB, Action.LAUNCH, Action.VOICE, Action.ASSISTANT,
                Action.SCREENSHOT, Action.LOCK}) {
            Integer count = config.counts.get(action);
            if (count != null) message.append("\n").append(action.title).append(" × ").append(count);
        }
        message.append("\n\n请仅导入可信文件。设备绑定和已保存的副本会保留。导入后暂停映射，请先核对动作再恢复。");
        ui.dialog("替换当前配置？").setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("替换并暂停", (d, w) -> replace(config)).show();
    }

    private void replace(Config config) {
        // Stage in one editor, including the pause flag. apply() updates memory atomically
        // before the UI refreshes and lets Android persist the changes asynchronously.
        SharedPreferences.Editor editor = prefs.edit();
        Set<String> replaced = profiles.apps();
        replaced.addAll(config.labels.keySet());
        for (String app : replaced) editor.remove("name/" + app).remove("off/" + app);
        // Saved copies share the key/ prefix under @copyName. Only replace actual app IDs.
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith("key/") || key.startsWith("key/@")) continue;
            int end = key.indexOf('/', 4);
            if (end > 4 && replaced.contains(key.substring(4, end))) editor.remove(key);
        }
        editor.putStringSet("apps", new HashSet<>(config.labels.keySet()))
                .putString("selected", Profiles.DOUYIN).putBoolean("paused", true)
                .putInt("duration", config.duration);
        for (String app : config.labels.keySet()) {
            editor.putString("name/" + app, config.labels.get(app))
                    .putBoolean("off/" + app, config.disabled.contains(app));
        }
        config.bindings.forEach(editor::putString);
        editor.apply();
        afterImport.run();
        ui.toast("已导入并暂停映射，请核对配置");
    }
}

package dev.motedeck.remote;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class AppPicker {
    private AppPicker() {}

    private static final class Entry {
        final String app;
        final String name;
        Entry(String app, String name) { this.app = app; this.name = name; }
        public String toString() { return name; }
    }

    static void open(Ui ui, Profiles profiles, Runnable onSelected) {
        choose(ui,profiles.apps(),"添加应用",(app,name) -> {
            profiles.add(app,name);
            onSelected.run();
        });
    }

    static void choose(Ui ui, Set<String> existing, String title, java.util.function.BiConsumer<String,String> done) {
        LinearLayout body = ui.stack();
        ui.pad(body,16,6);
        EditText filter = new EditText(ui);
        filter.setSingleLine();
        filter.setHint("搜索应用名或包名");
        ui.full(body,filter);
        ListView list = new ListView(ui);
        ui.add(body,list,Ui.FILL,360);
        ArrayAdapter<Entry> adapter = new ArrayAdapter<>(ui,android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        android.widget.TextView empty = ui.text("正在查找应用…",14,Ui.MUTED,false);
        ui.pad(empty,16,24);
        ui.full(body,empty);
        list.setEmptyView(empty);
        AlertDialog dialog = ui.dialog(title).setView(body).setNegativeButton("取消",null).show();
        list.setOnItemClickListener((p,v,i,id) -> {
            Entry entry = adapter.getItem(i);
            dialog.dismiss();
            done.accept(entry.app,entry.name);
        });
        List<Entry> all = new ArrayList<>();
        Runnable update = () -> {
            String q = filter.getText().toString().trim().toLowerCase(Locale.ROOT);
            adapter.clear();
            for (Entry e : all) {
                if (e.name.toLowerCase(Locale.ROOT).contains(q)
                        || e.app.toLowerCase(Locale.ROOT).contains(q)) adapter.add(e);
            }
        };
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable s) { update.run(); }
        });
        PackageManager packages = ui.getPackageManager();
        new Thread(() -> {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Map<String,Entry> apps = new HashMap<>();
            for (ResolveInfo result : packages.queryIntentActivities(intent,0)) {
                String name = result.activityInfo.packageName;
                if (!name.equals(ui.getPackageName()) && !existing.contains(name)) {
                    apps.put(name,new Entry(name,result.loadLabel(packages).toString()));
                }
            }
            List<Entry> entries = new ArrayList<>(apps.values());
            Collator order = Collator.getInstance(Locale.CHINA);
            entries.sort((a,b) -> order.compare(a.name,b.name));
            ui.runOnUiThread(() -> {
                if (!dialog.isShowing() || ui.isDestroyed()) return;
                empty.setText(existing.isEmpty() ? "没有匹配的应用" : "没有匹配的应用，请检查是否已添加。");
                all.addAll(entries);
                update.run();
            });
        },"app-picker").start();
    }
}

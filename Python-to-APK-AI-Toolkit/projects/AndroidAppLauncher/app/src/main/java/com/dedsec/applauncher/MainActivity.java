package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class MainActivity extends Activity {
    private static final int REQUEST_EXPORT = 901;
    private static final int BLACK = 0xFF000000;
    private static final int PANEL = 0xFF181024;
    private static final int PURPLE = 0xFF8B5CF6;
    private static final int MUTED = 0xFFB9A9CB;
    private final ArrayList<AppEntry> all = new ArrayList<>();
    private final ArrayList<AppEntry> filtered = new ArrayList<>();
    private ArrayAdapter<AppEntry> adapter;
    private TextView status;
    private EditText search;
    private AppEntry pendingExport;
    private boolean pendingBundle;

    private static final class AppEntry {
        final String label, packageName;
        final Drawable icon;
        AppEntry(String l, String p, Drawable i) { label=l; packageName=p; icon=i; }
        @Override public String toString() { return label; }
    }

    @Override protected void attachBaseContext(Context original) {
        String language = original.getSharedPreferences("ui", MODE_PRIVATE).getString("language", "");
        if (!language.equals("en") && !language.equals("el")) {
            super.attachBaseContext(original);
            return;
        }
        Configuration config = new Configuration(original.getResources().getConfiguration());
        config.setLocale(new Locale(language));
        super.attachBaseContext(original.createConfigurationContext(config));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null && saved.containsKey("exportPackage")) {
            pendingExport = new AppEntry(saved.getString("exportLabel", ""),
                saved.getString("exportPackage", ""), null);
            pendingBundle = saved.getBoolean("exportBundle", false);
        }
        getWindow().setStatusBarColor(BLACK);
        getWindow().setNavigationBarColor(BLACK);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(6),dp(14),dp(6));
        root.setBackgroundColor(BLACK);
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(14), dp(6)+insets.getSystemWindowInsetTop(),
                    dp(14), dp(6)+insets.getSystemWindowInsetBottom());
            return insets;
        });

        TextView heading = text(getString(R.string.heading),24,Color.WHITE);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(heading);
        root.addView(text(getString(R.string.subtitle),13,MUTED));

        LinearLayout controls = new LinearLayout(this);
        Button lang = button(getString(R.string.language));
        lang.setOnClickListener(v -> {
            String current = getResources().getConfiguration().getLocales().get(0).getLanguage();
            getSharedPreferences("ui",MODE_PRIVATE).edit()
                    .putString("language",current.equals("el")?"en":"el").apply();
            recreate();
        });
        controls.addView(lang,new LinearLayout.LayoutParams(0,dp(48),1));
        Button refresh = button(getString(R.string.refresh));
        refresh.setOnClickListener(v -> loadApps());
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0,dp(48),1);
        second.leftMargin=dp(8);
        controls.addView(refresh,second);
        root.addView(controls);

        search=new EditText(this);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(MUTED);
        search.setSingleLine(true);
        search.setHint(R.string.search);
        root.addView(search,new LinearLayout.LayoutParams(-1,dp(54)));
        status=text(getString(R.string.loading),13,MUTED);
        root.addView(status);

        ListView list = new ListView(this);
        list.setDividerHeight(dp(8));
        adapter = new ArrayAdapter<AppEntry>(this,android.R.layout.simple_list_item_1,filtered) {
            @Override public View getView(int pos,View reuse,ViewGroup parent) {
                AppEntry app=getItem(pos);
                LinearLayout item=new LinearLayout(MainActivity.this);
                item.setPadding(dp(12),dp(10),dp(12),dp(10));
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setBackgroundColor(PANEL);
                ImageView icon=new ImageView(MainActivity.this);
                icon.setImageDrawable(app.icon);
                item.addView(icon,new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout titles=new LinearLayout(MainActivity.this);
                titles.setPadding(dp(12),0,0,0);
                titles.setOrientation(LinearLayout.VERTICAL);
                TextView title=text(app.label,16,Color.WHITE);
                title.setTypeface(Typeface.DEFAULT_BOLD);
                title.setSingleLine(true);
                titles.addView(title);
                TextView pkg=text(app.packageName,11,MUTED);
                pkg.setSingleLine(true);
                titles.addView(pkg);
                item.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
                return item;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,view,index,id)->actionsFor(filtered.get(index)));
        list.setOnItemLongClickListener((parent,view,index,id)->{
            inspect(filtered.get(index));
            return true;
        });
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(text(getString(R.string.visibility),11,MUTED));
        setContentView(root);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { filter(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        loadApps();
        String focus=getIntent().getStringExtra("searchPackage");
        if(focus!=null && !focus.isEmpty())search.setText(focus);
    }

    private int dp(int px) { return Math.round(px*getResources().getDisplayMetrics().density); }
    private TextView text(String content,int size,int color) {
        TextView t=new TextView(this);
        t.setText(content);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(dp(3),dp(5),dp(3),dp(5));
        return t;
    }
    private Button button(String label) {
        Button button=new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(ColorStateList.valueOf(PURPLE));
        return button;
    }

    private void loadApps() {
        status.setText(R.string.loading);
        new Thread(()->{
            ArrayList<AppEntry> found=new ArrayList<>();
            try {
                PackageManager pm=getPackageManager();
                Intent main=new Intent(Intent.ACTION_MAIN);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> activities=pm.queryIntentActivities(main,0);
                Set<String> visited=new HashSet<>();
                for(ResolveInfo info:activities) {
                    if(info.activityInfo==null) continue;
                    String pkg=info.activityInfo.packageName;
                    if(!visited.add(pkg)) continue;
                    CharSequence label=info.loadLabel(pm);
                    found.add(new AppEntry(label==null?pkg:label.toString(),pkg,info.loadIcon(pm)));
                }
                Collator compare=Collator.getInstance();
                found.sort((a,b)->compare.compare(a.label,b.label));
                runOnUiThread(()->{ all.clear(); all.addAll(found); filter(); });
            } catch(Exception e) {
                runOnUiThread(()->status.setText(getString(R.string.error,e.getMessage())));
            }
        },"app-discovery").start();
    }

    private void filter() {
        if(adapter==null || search==null) return;
        String needle=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        filtered.clear();
        for(AppEntry app:all) {
            if(app.label.toLowerCase(Locale.ROOT).contains(needle)
                || app.packageName.toLowerCase(Locale.ROOT).contains(needle)) filtered.add(app);
        }
        adapter.notifyDataSetChanged();
        status.setText(filtered.isEmpty()&&!all.isEmpty()
            ?getString(R.string.not_found):getString(R.string.shown,filtered.size()));
    }

    private void actionsFor(AppEntry app) {
        String[] choices={getString(R.string.open),getString(R.string.settings),
            getString(R.string.remove),getString(R.string.export),getString(R.string.permissions)};
        new AlertDialog.Builder(this).setTitle(app.label)
            .setItems(choices,(dialog,index)->{
                try {
                    if(index==0) {
                        Intent launch=getPackageManager().getLaunchIntentForPackage(app.packageName);
                        if(launch!=null) startActivity(launch); else toast(R.string.cannot_launch);
                    } else if(index==1) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:"+app.packageName)));
                    } else if(index==2) {
                        startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+app.packageName)));
                    } else if(index==3) {
                        beginExport(app);
                    } else inspect(app);
                } catch(Exception e) { toast(getString(R.string.error,e.getMessage())); }
            }).show();
    }

    private void beginExport(AppEntry app) throws PackageManager.NameNotFoundException {
        ApplicationInfo ai = getPackageManager().getApplicationInfo(app.packageName, 0);
        boolean isSplit = ai.splitSourceDirs != null && ai.splitSourceDirs.length > 0;
        if (isSplit) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.export)
                .setMessage(R.string.split_warning)
                .setPositiveButton(R.string.export_zip, (dialog, index) -> pickExport(app, true))
                .setNegativeButton(android.R.string.cancel, null).show();
        } else {
            pickExport(app, false);
        }
    }

    private void pickExport(AppEntry app, boolean bundle) {
        pendingExport = app;
        pendingBundle = bundle;
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        save.addCategory(Intent.CATEGORY_OPENABLE);
        save.setType(bundle ? "application/zip" : "application/vnd.android.package-archive");
        save.putExtra(Intent.EXTRA_TITLE, app.packageName + (bundle ? ".zip" : ".apk"));
        startActivityForResult(save, REQUEST_EXPORT);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (pendingExport != null) {
            state.putString("exportLabel", pendingExport.label);
            state.putString("exportPackage", pendingExport.packageName);
            state.putBoolean("exportBundle", pendingBundle);
        }
        super.onSaveInstanceState(state);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_EXPORT) return;
        AppEntry app = pendingExport;
        boolean bundle = pendingBundle;
        pendingExport = null;
        pendingBundle = false;
        if (result != RESULT_OK || data == null || data.getData() == null || app == null) {
            toast(R.string.cancelled);
            return;
        }
        Uri uri = data.getData();
        new Thread(() -> {
            try {
                ApplicationInfo ai = getPackageManager().getApplicationInfo(app.packageName, 0);
                File base = new File(ai.sourceDir);
                if (!base.isFile()) throw new IllegalStateException("APK is not accessible");
                try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new IllegalStateException("Output unavailable");
                    if (bundle) {
                        try (ZipOutputStream zip = new ZipOutputStream(output)) {
                            zipFile(zip, base, "base.apk");
                            int index = 1;
                            if (ai.splitSourceDirs != null) {
                                for (String split : ai.splitSourceDirs) {
                                    zipFile(zip, new File(split),
                                        String.format(Locale.ROOT, "split_%02d.apk", index++));
                                }
                            }
                        }
                    } else {
                        try (InputStream input = new FileInputStream(base)) {
                            copy(input, output);
                        }
                    }
                }
                runOnUiThread(() -> toast(R.string.save_done));
            } catch (Exception e) {
                runOnUiThread(() -> toast(getString(R.string.error,
                    e.getMessage() == null ? e.toString() : e.getMessage())));
            }
        }, "apk-export").start();
    }

    private void zipFile(ZipOutputStream archive, File apk, String name) throws Exception {
        if (!apk.isFile()) throw new IllegalStateException("Missing APK split");
        archive.putNextEntry(new ZipEntry(name));
        try (InputStream stream = new FileInputStream(apk)) {
            copy(stream, archive);
        }
        archive.closeEntry();
    }

    private void copy(InputStream input, OutputStream output) throws Exception {
        byte[] bytes = new byte[65536];
        int n;
        while ((n = input.read(bytes)) != -1) output.write(bytes, 0, n);
    }

    private void inspect(AppEntry app) {
        toast(R.string.inspect_loading);
        final boolean greek =
            getResources().getConfiguration().getLocales().get(0).getLanguage().equals("el");
        new Thread(() -> {
            try {
                final String report = AppInspector.analyze(this, app.packageName, greek);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this)
                        .setTitle(getString(R.string.report_title, app.label))
                        .setMessage(report)
                        .setPositiveButton(R.string.close, null)
                        .setNeutralButton(R.string.share_report, (dialog, which) -> shareReport(report))
                        .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast(getString(R.string.error,
                    e.getMessage() == null ? e.toString() : e.getMessage())));
            }
        }, "offline-app-inspector").start();
    }

    private void shareReport(String report) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, report);
        startActivity(Intent.createChooser(share, getString(R.string.share_report)));
    }

    private void toast(int stringId) { toast(getString(stringId)); }
    private void toast(String content) { Toast.makeText(this,content,Toast.LENGTH_LONG).show(); }
}

package com.luo139.filemanager;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;

/** 设置页：所有偏好存 SharedPreferences，返回主界面后生效 */
public class SettingsActivity extends AppCompatActivity {

    public static final String PREFS = "fm_prefs";
    // key
    public static final String K_THEME = "theme_mode";
    public static final String K_HIDDEN = "show_hidden";
    public static final String K_SORT = "default_sort";
    public static final String K_FONT = "font_scale";
    public static final String K_CONFIRM = "delete_confirm";

    private TextView tvTheme, tvSort, tvFont;
    private View swatch;
    private SwitchCompat swHidden, swConfirm;

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeHelper.apply(this);
        setContentView(R.layout.activity_settings);

        tvTheme = findViewById(R.id.set_theme_value);
        tvSort = findViewById(R.id.set_sort_value);
        tvFont = findViewById(R.id.set_font_value);
        swatch = findViewById(R.id.set_color_swatch);
        swHidden = findViewById(R.id.set_hidden_switch);
        swConfirm = findViewById(R.id.set_confirm_switch);

        refreshValues();

        findViewById(R.id.settings_back).setOnClickListener(v -> finish());

        // 深色模式
        findViewById(R.id.set_theme).setOnClickListener(v -> {
            String[] items = {"跟随系统", "浅色", "深色"};
            int cur = sp(this).getInt(K_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            int idx = cur == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM ? 0
                    : (cur == AppCompatDelegate.MODE_NIGHT_NO ? 1 : 2);
            new android.app.AlertDialog.Builder(this).setTitle("深色模式")
                    .setSingleChoiceItems(items, idx, (d, which) -> {
                        int mode = which == 0 ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                                : (which == 1 ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES);
                        sp(this).edit().putInt(K_THEME, mode).apply();
                        AppCompatDelegate.setDefaultNightMode(mode);
                        d.dismiss();
                        recreate();
                    }).setNegativeButton("取消", null).show();
        });

        // 主题色
        findViewById(R.id.set_color).setOnClickListener(v -> pickColor());

        // 字体大小
        findViewById(R.id.set_font).setOnClickListener(v -> {
            String[] items = {"小", "标准", "大", "超大"};
            int cur = sp(this).getInt(K_FONT, 1);
            new android.app.AlertDialog.Builder(this).setTitle("字体大小")
                    .setSingleChoiceItems(items, cur, (d, which) -> {
                        sp(this).edit().putInt(K_FONT, which).apply();
                        tvFont.setText(items[which]);
                        Toast.makeText(this, "重启应用后生效", Toast.LENGTH_SHORT).show();
                        d.dismiss();
                    }).setNegativeButton("取消", null).show();
        });

        // 隐藏文件
        swHidden.setChecked(sp(this).getBoolean(K_HIDDEN, false));
        swHidden.setOnCheckedChangeListener((b, checked) ->
                sp(this).edit().putBoolean(K_HIDDEN, checked).apply());

        // 默认排序
        findViewById(R.id.set_sort).setOnClickListener(v -> {
            String[] items = {"按名称", "按大小", "按日期"};
            int cur = sp(this).getInt(K_SORT, 0);
            new android.app.AlertDialog.Builder(this).setTitle("默认排序")
                    .setSingleChoiceItems(items, cur, (d, which) -> {
                        sp(this).edit().putInt(K_SORT, which).apply();
                        tvSort.setText(items[which]);
                        d.dismiss();
                    }).setNegativeButton("取消", null).show();
        });

        // 删除确认
        swConfirm.setChecked(sp(this).getBoolean(K_CONFIRM, true));
        swConfirm.setOnCheckedChangeListener((b, checked) ->
                sp(this).edit().putBoolean(K_CONFIRM, checked).apply());

        // 远程管理
        findViewById(R.id.set_remote).setOnClickListener(v ->
                startActivity(new Intent(this, RemoteServerActivity.class)));

        // 关于
        findViewById(R.id.set_about).setOnClickListener(v -> {
            // 复用主界面的关于弹窗逻辑，这里简易展示
            new android.app.AlertDialog.Builder(this)
                    .setTitle("关于")
                    .setMessage("文件管理器 v1.0\n最低 Android 5.0\n\n基于 Apache License 2.0 开源\ngithub.com/luo139-cn/FileManager")
                    .setPositiveButton("关闭", null).show();
        });
    }

    private void refreshValues() {
        SharedPreferences p = sp(this);
        int mode = p.getInt(K_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        tvTheme.setText(mode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM ? "跟随系统"
                : (mode == AppCompatDelegate.MODE_NIGHT_NO ? "浅色" : "深色"));
        String[] sorts = {"按名称", "按大小", "按日期"};
        int si = p.getInt(K_SORT, 0);
        tvSort.setText(sorts[si < 0 || si > 2 ? 0 : si]);
        String[] fonts = {"小", "标准", "大", "超大"};
        int fi = p.getInt(K_FONT, 1);
        tvFont.setText(fonts[fi < 0 || fi > 3 ? 1 : fi]);
        // 色块
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(ThemeHelper.getColor(this));
        gd.setCornerRadius(12);
        swatch.setBackground(gd);
    }

    private void pickColor() {
        String[] names = new String[ThemeHelper.COLORS.length + 1];
        for (int i = 0; i < ThemeHelper.COLORS.length; i++) names[i] = ThemeHelper.NAMES[i];
        names[ThemeHelper.COLORS.length] = "自定义色号…";
        new android.app.AlertDialog.Builder(this).setTitle("主题色")
                .setItems(names, (d, which) -> {
                    if (which < ThemeHelper.COLORS.length) {
                        ThemeHelper.setColor(this, ThemeHelper.COLORS[which]);
                        recreate();
                    } else {
                        android.widget.EditText input = new android.widget.EditText(this);
                        input.setHint("#1976D2");
                        new android.app.AlertDialog.Builder(this).setTitle("十六进制色号").setView(input)
                                .setPositiveButton("应用", (d2, w) -> {
                                    try {
                                        ThemeHelper.setColor(this, Color.parseColor(input.getText().toString().trim()));
                                        recreate();
                                    } catch (Exception e) {
                                        Toast.makeText(this, "色号无效", Toast.LENGTH_SHORT).show();
                                    }
                                }).setNegativeButton("取消", null).show();
                    }
                }).setNegativeButton("取消", null).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshValues();
    }
}

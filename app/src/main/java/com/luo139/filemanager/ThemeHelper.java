package com.luo139.filemanager;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.core.graphics.drawable.DrawableCompat;

/** 自定义主题色：运行时给关键 UI 元素染色，存 SharedPreferences */
public class ThemeHelper {
    private static final String PREFS = "fm_prefs";
    private static final String KEY_COLOR = "custom_color";
    private static final int DEFAULT = 0xFF2B2B2B;

    // 预设色
    public static final int[] COLORS = {
        0xFF2B2B2B, 0xFF1976D2, 0xFF00897B, 0xFFEF6C00,
        0xFFC2185B, 0xFF7B1FA2, 0xFF388E3C
    };
    public static final String[] NAMES = {
        "灰黑", "蓝", "青绿", "橙", "粉", "紫", "绿"
    };

    public static int getColor(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getInt(KEY_COLOR, DEFAULT);
    }

    public static void setColor(Context c, int color) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_COLOR, color).apply();
    }

    /** 把 int 色加深/变浅 */
    private static int darken(int color, float factor) {
        int a = Color.alpha(color);
        int r = Math.round(Color.red(color) * factor);
        int g = Math.round(Color.green(color) * factor);
        int b = Math.round(Color.blue(color) * factor);
        return Color.argb(a, Math.min(r,255), Math.min(g,255), Math.min(b,255));
    }
    private static int lighten(int color, float factor) {
        int a = Color.alpha(color);
        int r = Math.round(Color.red(color) + (255 - Color.red(color)) * factor);
        int g = Math.round(Color.green(color) + (255 - Color.green(color)) * factor);
        int b = Math.round(Color.blue(color) + (255 - Color.blue(color)) * factor);
        return Color.argb(a, Math.min(r,255), Math.min(g,255), Math.min(b,255));
    }

    /** 判断当前是否深色模式 */
    private static boolean isDark(Context c) {
        int ui = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return ui == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** 应用到活动的关键视图 */
    public static void apply(Activity a) {
        int userColor = getColor(a);
        boolean dark = isDark(a);
        // 顶栏在深色下用深色底、浅色强调；浅色下用用户色底
        int barColor = dark ? darken(userColor, 0.35f) : userColor;
        int onBar = dark ? lighten(userColor, 0.6f) : Color.WHITE;
        int accent = dark ? lighten(userColor, 0.4f) : userColor;

        // 顶部全局栏（activity_main.xml 里第一个 LinearLayout）
        View btnMenu = a.findViewById(R.id.btn_menu);
        View topBar = (btnMenu != null && btnMenu.getParent() instanceof View)
                ? (View) btnMenu.getParent() : null;
        if (topBar instanceof android.widget.LinearLayout) {
            ((android.widget.LinearLayout) topBar).setBackgroundColor(barColor);
            // 顶栏内所有 TextView 改文字色
            android.view.ViewGroup group = (android.view.ViewGroup) topBar;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                // Button 保持自带样式（浅底深字），原本就清晰，切勿刷成白字
                if (child instanceof android.widget.Button) continue;
                if (child instanceof TextView) ((TextView) child).setTextColor(onBar);
                else if (child instanceof ImageButton) tintImageView((ImageButton) child, onBar);
            }
        }

        // 抽屉头部（btn_storage_internal 的父父）
        View b = a.findViewById(R.id.btn_storage_internal);
        if (b != null && b.getParent() != null && b.getParent().getParent() instanceof View) {
            View drawerHeader = (View) b.getParent().getParent();
            drawerHeader.setBackgroundColor(barColor);
        }

        // 存储切换选中项背景
        Button internal = a.findViewById(R.id.btn_storage_internal);
        Button sd = a.findViewById(R.id.btn_storage_sdcard);
        if (internal != null && sd != null) {
            // 选中态由 MainActivity updateTabStyles 控制，这里只染色选中背景
            internal.setBackground(tintDrawable(internal.getBackground(), accent));
            sd.setBackground(tintDrawable(sd.getBackground(), accent));
        }
    }

    private static void tintImageView(ImageButton iv, int color) {
        Drawable d = iv.getDrawable();
        if (d != null) {
            d = DrawableCompat.wrap(d).mutate();
            DrawableCompat.setTint(d, color);
            iv.setImageDrawable(d);
        }
    }

    private static Drawable tintDrawable(Drawable d, int color) {
        if (d == null) return null;
        d = DrawableCompat.wrap(d).mutate();
        DrawableCompat.setTint(d, color);
        return d;
    }
}

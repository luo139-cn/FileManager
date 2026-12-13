package com.luo139.filemanager;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.os.StatFs;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends AppCompatActivity implements FilePane.PaneListener {

    private FrameLayout paneLeftContainer, paneRightContainer;
    private View divider;
    private Button btnToggle, btnTransfer;
    private TextView tvHint;
    private DrawerLayout drawerLayout;
    private Button btnStorageInternal, btnStorageSdcard;
    private TextView tvStoragePath, tvStorageTitle, tvStorageUsage;
    private ProgressBar storageBar;
    private File currentStorageRoot;
    private FilePane leftPane, rightPane;
    private FilePane lastTouchedPane;
    private boolean dualMode = false;
    private boolean rightVisible = false;
    private static final String PREFS = "fm_prefs";
    private static final int REQ_STORAGE = 1001;

    private final List<File> clipboard = new ArrayList<>();
    private boolean clipboardCut = false;
    private final Set<String> bookmarks = new HashSet<>();
    private SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int savedMode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(savedMode);
        setContentView(R.layout.activity_main);
        ThemeHelper.apply(this);

        paneLeftContainer = findViewById(R.id.pane_left);
        paneRightContainer = findViewById(R.id.pane_right);
        divider = findViewById(R.id.divider);
        btnToggle = findViewById(R.id.btn_toggle_panes);
        btnTransfer = findViewById(R.id.btn_transfer);
        tvHint = findViewById(R.id.tv_hint);
        drawerLayout = findViewById(R.id.drawer_layout);
        findViewById(R.id.btn_menu).setOnClickListener(v -> {
            drawerLayout.openDrawer(android.view.Gravity.START);
            refreshStorageInfo();
        });
        buildDrawer();
        setupStorageSwitch();

        leftPane = new FilePane(this, this, false);
        paneLeftContainer.addView(leftPane.getRoot());

        btnToggle.setOnClickListener(v -> togglePanes());
        btnTransfer.setOnClickListener(v -> showTransferMenu(v));
        findViewById(R.id.btn_custom_color).setOnClickListener(v -> showColorPicker());
        findViewById(R.id.btn_settings).setOnClickListener(v -> {
            drawerLayout.closeDrawer(android.view.Gravity.START);
            startActivity(new Intent(this, SettingsActivity.class));
        });
        findViewById(R.id.btn_about).setOnClickListener(v -> {
            drawerLayout.closeDrawer(android.view.Gravity.START);
            showAboutDialog();
        });
        findViewById(R.id.btn_parent).setOnClickListener(v -> {
            if (onBackPressedHelper()) return;
            Toast.makeText(this, "已在根目录", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btn_theme).setOnClickListener(v -> toggleTheme());
        findViewById(R.id.btn_search).setOnClickListener(v -> showGlobalMenu(v));

        setupDividerDrag();
        loadBookmarks();

        if (checkPermission()) {
            leftPane.loadRoot();
        } else {
            requestPermission();
        }
    }

    // ---------- 双窗切换 ----------
    private void togglePanes() {
        dualMode = !dualMode;
        if (dualMode) {
            if (rightPane == null) {
                rightPane = new FilePane(this, this, true);
                paneRightContainer.addView(rightPane.getRoot());
                rightPane.loadDir(leftPane.getCurrentDir() != null
                        ? leftPane.getCurrentDir() : Environment.getExternalStorageDirectory());
            }
            rightVisible = true;
            paneRightContainer.setVisibility(View.VISIBLE);
            divider.setVisibility(View.VISIBLE);
            leftPane.setCompact(true);
            btnToggle.setText("双窗");
            tvHint.setText("双窗模式：点「互传」在两窗间复制/移动；再点「双窗」切回单窗");
        } else {
            rightVisible = false;
            paneRightContainer.setVisibility(View.GONE);
            divider.setVisibility(View.GONE);
            leftPane.setCompact(false);
            btnToggle.setText("单窗");
            tvHint.setText("长按菜单可重命名/属性/压缩；更多→全选可批量操作");
        }
    }

    // ---------- 左侧抽屉 ----------
    private static final String[][] DRAWER_ITEMS = {
        {"存储根目录", "ic_drawer_root"},
        {"下载", "ic_drawer_download"},
        {"相机 DCIM", "ic_drawer_dcim"},
        {"图片 Pictures", "ic_drawer_picture"},
        {"音乐 Music", "ic_drawer_music"},
        {"视频 Movies", "ic_drawer_video"},
        {"压缩包", "ic_drawer_zip"},
        {"书签", "ic_drawer_bookmarks"},
        {"回收站", "ic_drawer_trash"}
    };

    // ---------- 自定义主题色 ----------
    private void showColorPicker() {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
        b.setTitle("选择主题色");
        String[] names = new String[ThemeHelper.COLORS.length + 1];
        for (int i = 0; i < ThemeHelper.COLORS.length; i++) names[i] = ThemeHelper.NAMES[i];
        names[ThemeHelper.COLORS.length] = "自定义色号…";
        b.setItems(names, (d, which) -> {
            if (which < ThemeHelper.COLORS.length) {
                ThemeHelper.setColor(this, ThemeHelper.COLORS[which]);
                recreate();
            } else showHexColorInput();
        });
        b.setNegativeButton("取消", null).show();
    }

    private void showHexColorInput() {
        EditText input = new EditText(this);
        input.setHint("#1976D2");
        input.setText("#1976D2");
        new android.app.AlertDialog.Builder(this).setTitle("输入十六进制色号")
                .setView(input)
                .setPositiveButton("应用", (d, w) -> {
                    try {
                        int color = Color.parseColor(input.getText().toString().trim());
                        ThemeHelper.setColor(this, color);
                        recreate();
                    } catch (Exception e) {
                        Toast.makeText(this, "色号无效，需形如 #RRGGBB", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    // ---------- 深色模式切换 ----------
    private void toggleTheme() {
        int current = AppCompatDelegate.getDefaultNightMode();
        boolean isDark;
        if (current == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
            int uiMode = getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            isDark = uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } else {
            isDark = current == AppCompatDelegate.MODE_NIGHT_YES;
        }
        int next = isDark ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("theme_mode", next).apply();
        AppCompatDelegate.setDefaultNightMode(next);
        recreate();
    }

    // ---------- internal / SD 卡切换 + 用量 ----------
    private void setupStorageSwitch() {
        btnStorageInternal = findViewById(R.id.btn_storage_internal);
        btnStorageSdcard = findViewById(R.id.btn_storage_sdcard);
        tvStoragePath = findViewById(R.id.tv_storage_path);
        tvStorageTitle = findViewById(R.id.tv_storage_title);
        tvStorageUsage = findViewById(R.id.tv_storage_usage);
        storageBar = findViewById(R.id.storage_bar);

        File internal = Environment.getExternalStorageDirectory();

        // 探测外置 SD 卡
        File sdCard = findSdCard();
        final File sd = sdCard;
        btnStorageSdcard.setEnabled(true); // 保持可点，点了给提示
        btnStorageSdcard.setText("SD 卡");

        currentStorageRoot = internal;
        updateTabStyles(true);

        btnStorageInternal.setOnClickListener(v -> {
            currentStorageRoot = internal;
            updateTabStyles(true);
            activePane().loadPath(internal.getAbsolutePath());
            refreshStorageInfo();
        });
        btnStorageSdcard.setOnClickListener(v -> {
            if (sd == null) {
                Toast.makeText(this, "未检测到 SD 卡", Toast.LENGTH_SHORT).show();
                return;
            }
            currentStorageRoot = sd;
            updateTabStyles(false);
            activePane().loadPath(sd.getAbsolutePath());
            refreshStorageInfo();
        });
        refreshStorageInfo();
    }

    private File findSdCard() {
        // 常见外置卡路径
        String[] candidates = {
            System.getenv("SECONDARY_STORAGE"),
            System.getenv("EXTERNAL_SDCARD_STORAGE"),
            "/storage/sdcard1", "/storage/extSdCard",
            "/mnt/extsd", "/mnt/external_sd", "/storage/sdcard0"
        };
        File internal = Environment.getExternalStorageDirectory();
        for (String path : candidates) {
            if (path == null || path.trim().isEmpty()) continue;
            File f = new File(path);
            if (f.exists() && f.isDirectory() && f.canRead()
                    && !f.getAbsolutePath().equals(internal.getAbsolutePath())) {
                return f;
            }
        }
        return null;
    }

    private void updateTabStyles(boolean internal) {
        btnStorageInternal.setBackgroundResource(internal ? R.drawable.bg_tab_selected : R.drawable.bg_tab_normal);
        btnStorageSdcard.setBackgroundResource(internal ? R.drawable.bg_tab_normal : R.drawable.bg_tab_selected);
        btnStorageInternal.setTextColor(internal ? 0xFFFFFFFF : 0xFFDDDDDD);
        btnStorageSdcard.setTextColor(internal ? 0xFFDDDDDD : 0xFFFFFFFF);
    }

    private void refreshStorageInfo() {
        if (tvStorageUsage == null) return;
        File root = currentStorageRoot != null ? currentStorageRoot : Environment.getExternalStorageDirectory();
        tvStorageTitle.setText(root.getAbsolutePath().startsWith("/storage/emulated")
                ? "内部存储" : "SD 卡");
        tvStoragePath.setText(root.getAbsolutePath());
        try {
            StatFs stat = new StatFs(root.getPath());
            long total, avail;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                total = stat.getTotalBytes();
                avail = stat.getAvailableBytes();
            } else {
                long bs = stat.getBlockSize();
                total = bs * stat.getBlockCount();
                avail = bs * stat.getAvailableBlocks();
            }
            long used = total - avail;
            int percent = total > 0 ? (int) (used * 100 / total) : 0;
            storageBar.setProgress(percent);
            tvStorageUsage.setText("已用 " + FileOps.formatSize(used) + " / 共 "
                    + FileOps.formatSize(total) + "  ·  可用 " + FileOps.formatSize(avail)
                    + " (" + percent + "%)");
        } catch (Exception e) {
            tvStorageUsage.setText("无法读取存储信息");
            storageBar.setProgress(0);
        }
    }

    private void buildDrawer() {
        LinearLayout container = findViewById(R.id.drawer_items);
        container.removeAllViews();
        for (String[] item : DRAWER_ITEMS) {
            View row = getLayoutInflater().inflate(R.layout.item_drawer, container, false);
            TextView label = row.findViewById(R.id.drawer_label);
            ImageView icon = row.findViewById(R.id.drawer_icon);
            label.setText(item[0]);
            int res = getResources().getIdentifier(item[1], "drawable", getPackageName());
            if (res != 0) icon.setImageResource(res);
            row.setOnClickListener(v -> {
                onDrawerItemSelected(item[0]);
                drawerLayout.closeDrawer(android.view.Gravity.START);
            });
            container.addView(row);
        }
    }

    private void onDrawerItemSelected(String name) {
        FilePane pane = activePane();
        switch (name) {
            case "存储根目录":
                if (currentStorageRoot != null) pane.loadPath(currentStorageRoot.getAbsolutePath());
                else pane.loadRoot();
                break;
            case "下载":
                pane.loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                break;
            case "相机 DCIM":
                pane.loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM));
                break;
            case "图片 Pictures":
                pane.loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES));
                break;
            case "音乐 Music":
                pane.loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC));
                break;
            case "视频 Movies":
                pane.loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES));
                break;
            case "压缩包":
                pane.loadRoot();
                Toast.makeText(this, "已到根目录，可搜索 .zip", Toast.LENGTH_SHORT).show();
                break;
            case "书签": showBookmarkMenu(); break;
            case "回收站": showRecycleBin(); break;
        }
    }

    /** 分隔条拖动调整宽度比例 */
    private void setupDividerDrag() {
        divider.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!dualMode) return false;
                int action = event.getAction();
                if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_DOWN) {
                    LinearLayout parent = (LinearLayout) paneLeftContainer.getParent();
                    int total = parent.getWidth();
                    int x = (int) event.getX() + divider.getLeft();
                    int leftW = Math.max(total / 5, Math.min(x, total * 4 / 5));
                    int rightW = total - leftW - divider.getWidth();
                    LinearLayout.LayoutParams lpL = (LinearLayout.LayoutParams) paneLeftContainer.getLayoutParams();
                    LinearLayout.LayoutParams lpR = (LinearLayout.LayoutParams) paneRightContainer.getLayoutParams();
                    lpL.width = leftW; lpL.weight = 0;
                    lpR.width = rightW; lpR.weight = 0;
                    paneLeftContainer.setLayoutParams(lpL);
                    paneRightContainer.setLayoutParams(lpR);
                    return true;
                }
                if (action == MotionEvent.ACTION_UP) {
                    // 恢复 weight 以便横竖屏切换自适应，但保留当前比例
                    return true;
                }
                return false;
            }
        });
    }

    // ---------- 互传 ----------
    private void showTransferMenu(View anchor) {
        if (!dualMode || !rightVisible) {
            Toast.makeText(this, "请先切到双窗模式", Toast.LENGTH_SHORT).show();
            return;
        }
        List<File> leftSel = leftPane.getSelected();
        List<File> rightSel = rightPane.getSelected();
        PopupMenu popup = new PopupMenu(this, anchor);
        if (!leftSel.isEmpty()) {
            popup.getMenu().add(0, 0, 0, "复制选中 → 右边 (" + leftSel.size() + ")");
            popup.getMenu().add(0, 1, 1, "移动选中 → 右边 (" + leftSel.size() + ")");
        }
        if (!rightSel.isEmpty()) {
            popup.getMenu().add(0, 2, 2, "复制选中 → 左边 (" + rightSel.size() + ")");
            popup.getMenu().add(0, 3, 3, "移动选中 → 左边 (" + rightSel.size() + ")");
        }
        popup.getMenu().add(0, 4, 4, "左边整目录 → 右边");
        popup.getMenu().add(0, 5, 5, "右边整目录 → 左边");
        if (popup.getMenu().size() == 0) {
            popup.getMenu().add(0, 9, 9, "先在某一窗选中文件");
        }
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: transfer(leftSel, rightPane.getCurrentDir(), false, leftPane); break;
                case 1: transfer(leftSel, rightPane.getCurrentDir(), true, leftPane); break;
                case 2: transfer(rightSel, leftPane.getCurrentDir(), false, rightPane); break;
                case 3: transfer(rightSel, leftPane.getCurrentDir(), true, rightPane); break;
                case 4:
                    transfer(Collections.singletonList(leftPane.getCurrentDir()), rightPane.getCurrentDir(), false, leftPane);
                    break;
                case 5:
                    transfer(Collections.singletonList(rightPane.getCurrentDir()), leftPane.getCurrentDir(), false, rightPane);
                    break;
                case 9: Toast.makeText(this, "先长按文件进入多选", Toast.LENGTH_SHORT).show(); break;
            }
            return true;
        });
        popup.show();
    }

    private void transfer(List<File> files, File destDir, boolean move, FilePane srcPane) {
        if (files == null || files.isEmpty()) return;
        boolean allOk = true;
        for (File src : files) {
            File dest = new File(destDir, src.getName());
            if (dest.exists()) { allOk = false; continue; }
            boolean ok = FileOps.copyFile(src, dest);
            if (ok && move) FileOps.deleteRecursive(src);
            allOk &= ok;
        }
        leftPane.refresh();
        if (rightPane != null) rightPane.refresh();
        Toast.makeText(this, (move ? "移动" : "复制") + (allOk ? "完成" : "完成（部分同名跳过）"), Toast.LENGTH_SHORT).show();
    }

    // ---------- APK 逆向信息 ----------
    private void showApkInfo(File apk) {
        new Thread(() -> {
            ApkInfo.Info info = ApkInfo.parse(apk, getPackageManager());
            String text = ApkInfo.format(info);
            ApkParser.Result deep = ApkParser.parse(apk);
            StringBuilder full = new StringBuilder(text);
            full.append("\n========== 深度解析 (Apktool 轻量实现) ==========\n\n");
            full.append("--- AndroidManifest.xml (解码) ---\n")
                    .append(deep.manifest.isEmpty() ? "(空)" : deep.manifest).append("\n");
            full.append("--- resources.arsc 字符串 (前500) ---\n");
            for (int i = 0; i < Math.min(500, deep.arscStrings.size()); i++)
                full.append("  ").append(deep.arscStrings.get(i)).append("\n");
            full.append("\n--- DEX 类名 (前300) ---\n");
            for (int i = 0; i < Math.min(300, deep.dexClasses.size()); i++)
                full.append("  ").append(deep.dexClasses.get(i)).append("\n");
            full.append("\n--- DEX 有用字符串 (前200) ---\n");
            for (int i = 0; i < Math.min(200, deep.dexStrings.size()); i++)
                full.append("  ").append(deep.dexStrings.get(i)).append("\n");
            String finalText = full.toString();
            runOnUiThread(() -> showApkInfoDialog(finalText));
        }).start();
    }

    private void showApkInfoDialog(String text) {
        android.webkit.WebView web = new android.webkit.WebView(this);
        web.loadDataWithBaseURL(null, "<pre style='white-space:pre-wrap;font-size:10px;line-height:1.35;'>"
                + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                + "</pre>", "text/html", "UTF-8", null);
        new android.app.AlertDialog.Builder(this)
                .setTitle("APK 信息 (含深度解析)")
                .setView(web)
                .setPositiveButton("关闭", null)
                .show();
    }

    // ---------- 关于 / 开源协议 ----------
    private void showAboutDialog() {
        StringBuilder sb = new StringBuilder();
        sb.append("文件管理器 v1.0\n最低 Android 5.0\n\n");
        sb.append("基于 Apache License 2.0 开源\n可自由使用、修改、分发\n\n");
        sb.append("项目仓库:\ngithub.com/luo139-cn/FileManager");
        new android.app.AlertDialog.Builder(this)
                .setTitle("关于")
                .setMessage(sb.toString())
                .setPositiveButton("查看完整协议", (d, w) -> showLicenseText())
                .setNeutralButton("打开仓库", (d, w) -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/luo139-cn/FileManager"));
                        startActivity(i);
                    } catch (Exception e) {
                        Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showLicenseText() {
        try {
            java.io.InputStream in = getResources().openRawResource(R.raw.license_apache);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            String text = new String(out.toByteArray(), "UTF-8");
            android.webkit.WebView web = new android.webkit.WebView(this);
            web.loadDataWithBaseURL(null, "<pre style='white-space:pre-wrap;font-size:12px;'>"
                    + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    + "</pre>", "text/html", "UTF-8", null);
            new android.app.AlertDialog.Builder(this).setTitle("Apache License 2.0")
                    .setView(web)
                    .setPositiveButton("关闭", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "无法读取协议", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 全局菜单（搜索/回收站/书签/跳转） ----------
    private void showGlobalMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "搜索当前窗");
        popup.getMenu().add(0, 1, 1, "跳转到路径");
        popup.getMenu().add(0, 2, 2, "书签管理");
        popup.getMenu().add(0, 3, 3, "回收站");
        popup.getMenu().add(0, 4, 4, "添加到书签");
        popup.getMenu().add(0, 6, 6, "设置");
        popup.getMenu().add(0, 5, 5, "关于 / 开源协议");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: showSearchDialog(); break;
                case 1: showGotoDialog(); break;
                case 2: showBookmarkMenu(); break;
                case 3: showRecycleBin(); break;
                case 4:
                    File d = activePane().getCurrentDir();
                    if (d != null) {
                        bookmarks.add(d.getAbsolutePath());
                        saveBookmarks();
                        Toast.makeText(this, "已添加书签", Toast.LENGTH_SHORT).show();
                    }
                    break;
                case 5: showAboutDialog(); break;
                case 6: startActivity(new Intent(this, SettingsActivity.class)); break;
            }
            return true;
        });
        popup.show();
    }

    /** 当前「活动窗」：优先有选中的，否则右边（双窗时），否则左边 */
    /** 活动窗格返回上级；双窗时优先最后触摸的那个 */
    private boolean onBackPressedHelper() {
        FilePane p = (dualMode && rightVisible && lastTouchedPane != null) ? lastTouchedPane : activePane();
        if (p != null && p.getCurrentDir() != null) {
            File cur = p.getCurrentDir();
            File parent = cur.getParentFile();
            if (parent != null && !parent.getAbsolutePath().equals(cur.getAbsolutePath())) {
                return p.goBack();
            }
        }
        return false;
    }

    private FilePane activePane() {
        if (dualMode && rightVisible && !rightPane.getSelected().isEmpty()) return rightPane;
        if (!leftPane.getSelected().isEmpty()) return leftPane;
        if (dualMode && rightVisible) return rightPane;
        return leftPane;
    }

    // ---------- PaneListener ----------
    @Override
    public void onOpenFile(FilePane pane, File file) {
        String n = file.getName().toLowerCase();
        if (n.endsWith(".apk")) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle(file.getName())
                    .setMessage("选择操作")
                    .setPositiveButton("安装", (d, w) -> openFile(file))
                    .setNeutralButton("APK 信息", (d, w) -> showApkInfo(file))
                    .setNegativeButton("取消", null)
                    .show();
        } else if (n.endsWith(".zip")) {
            showUnzipDialog(file, pane.getCurrentDir(), pane);
        } else if (isTextFile(file)) {
            TextEditor.open(this, file, pane::refresh);
        } else {
            openFile(file);
        }
    }

    @Override
    public void onLongClick(FilePane pane, File file, View anchor) {
        showItemActionsPopup(pane, file, anchor);
    }

    @Override
    public void onDirChanged(FilePane pane, File dir) { /* 标题在 pane 内部已更新 */ }

    @Override
    public void onTouched(FilePane pane) {
        lastTouchedPane = pane;
    }

    @Override
    public void onSelectionChanged(FilePane pane, boolean selecting) {
        // 双窗另一侧不受影响；这里可加高亮边框提示活动窗
        if (dualMode && rightVisible) {
            pane.getRoot().setBackgroundColor(selecting ? 0x141D1B20 : 0x00000000);
        }
    }

    private boolean isTextFile(File f) {
        String n = f.getName().toLowerCase();
        return n.endsWith(".txt") || n.endsWith(".log") || n.endsWith(".ini")
                || n.endsWith(".json") || n.endsWith(".xml") || n.endsWith(".html")
                || n.endsWith(".htm") || n.endsWith(".java") || n.endsWith(".sh")
                || n.endsWith(".md") || n.endsWith(".csv") || n.endsWith(".yml")
                || n.endsWith(".yaml") || n.endsWith(".properties");
    }

    private void openFile(File file) {
        String mime = getMimeType(file.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.fromFile(file), mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(intent); }
        catch (Exception e) { Toast.makeText(this, "没有可用应用打开此文件", Toast.LENGTH_SHORT).show(); }
    }

    private String getMimeType(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".zip")) return "application/zip";
        return "*/*";
    }

    private void showItemActionsPopup(FilePane pane, File file, View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "重命名");
        popup.getMenu().add(0, 1, 1, "属性详情");
        popup.getMenu().add(0, 2, 2, "压缩为 ZIP");
        popup.getMenu().add(0, 3, 3, "添加到书签");
        popup.getMenu().add(0, 4, 4, "分享");
        popup.getMenu().add(0, 7, 7, "Hex 查看");
        if (file.getName().toLowerCase().endsWith(".apk"))
            popup.getMenu().add(0, 5, 5, "APK 信息 / 逆向");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: showRenameDialog(file, pane); break;
                case 1: showPropertiesDialog(file); break;
                case 2: showZipDialog(Collections.singletonList(file), pane.getCurrentDir(), pane); break;
                case 3:
                    if (file.isDirectory()) {
                        bookmarks.add(file.getAbsolutePath()); saveBookmarks();
                        Toast.makeText(this, "已添加书签", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(this, "只能收藏文件夹", Toast.LENGTH_SHORT).show();
                    break;
                case 4: shareFiles(Collections.singletonList(file)); break;
                case 5: showApkInfo(file); break;
                case 7:
                    if (file.isFile()) {
                        Intent hi = new Intent(this, HexViewerActivity.class);
                        hi.putExtra("path", file.getAbsolutePath());
                        startActivity(hi);
                    } else Toast.makeText(this, "只能查看文件", Toast.LENGTH_SHORT).show();
                    break;
            }
            return true;
        });
        popup.show();
    }

    // ---------- 供 FilePane 调用的公共操作 ----------
    public void setClipboard(List<File> files, boolean cut) {
        clipboard.clear(); clipboard.addAll(files); clipboardCut = cut;
    }

    public boolean pasteTo(File destDir) {
        if (clipboard.isEmpty()) return true;
        boolean allOk = true;
        for (File src : clipboard) {
            File dest = new File(destDir, src.getName());
            if (dest.exists()) { allOk = false; continue; }
            boolean ok = FileOps.copyFile(src, dest);
            if (ok && clipboardCut) FileOps.deleteRecursive(src);
            allOk &= ok;
        }
        clipboard.clear();
        return allOk;
    }

    public void showRenameDialog(File file, FilePane pane) {
        EditText input = new EditText(this);
        input.setText(file.getName());
        input.setSelection(file.getName().length());
        new AlertDialog.Builder(this).setTitle("重命名").setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (FileOps.rename(file, name)) {
                        pane.refresh();
                        Toast.makeText(this, "重命名成功", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(this, "重命名失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null).show();
    }

    public void showPropertiesDialog(File file) {
        StringBuilder sb = new StringBuilder();
        sb.append("名称: ").append(file.getName()).append("\n\n");
        sb.append("路径: ").append(file.getAbsolutePath()).append("\n\n");
        sb.append("类型: ").append(file.isDirectory() ? "文件夹" : "文件").append("\n\n");
        if (file.isDirectory()) {
            sb.append("包含: ").append(file.list() == null ? 0 : file.list().length).append(" 项\n");
            sb.append("总大小: ").append(FileOps.formatSize(FileOps.dirSize(file))).append("\n\n");
        } else sb.append("大小: ").append(FileOps.formatSize(file.length())).append("\n\n");
        sb.append("修改时间: ").append(df.format(new Date(file.lastModified()))).append("\n\n");
        sb.append("可读: ").append(file.canRead()).append("  可写: ").append(file.canWrite());
        new AlertDialog.Builder(this).setTitle("属性详情").setMessage(sb.toString())
                .setPositiveButton("确定", null).show();
    }

    public void showZipDialog(List<File> files, File currentDir, FilePane pane) {
        EditText input = new EditText(this);
        input.setText(currentDir.getName().isEmpty() ? "archive" : currentDir.getName());
        new AlertDialog.Builder(this).setTitle("压缩 " + files.size() + " 项为 ZIP").setView(input)
                .setPositiveButton("压缩", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.endsWith(".zip")) name += ".zip";
                    File out = new File(currentDir, name);
                    boolean ok = FileOps.zip(files, out);
                    pane.refresh();
                    Toast.makeText(this, ok ? "压缩完成" : "压缩失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null).show();
    }

    public void shareFiles(List<File> files) {
        if (files.isEmpty()) return;
        if (files.size() == 1) {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(files.get(0)));
            try { startActivity(Intent.createChooser(intent, "分享")); }
            catch (Exception e) { Toast.makeText(this, "无法分享", Toast.LENGTH_SHORT).show(); }
        } else {
            ArrayList<Uri> uris = new ArrayList<>();
            for (File f : files) uris.add(Uri.fromFile(f));
            Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            intent.setType("*/*");
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            try { startActivity(Intent.createChooser(intent, "分享 " + files.size() + " 项")); }
            catch (Exception e) { Toast.makeText(this, "无法分享", Toast.LENGTH_SHORT).show(); }
        }
    }

    private void showSearchDialog() {
        FilePane pane = activePane();
        EditText input = new EditText(this);
        input.setHint("文件名，支持 * 通配符");
        new AlertDialog.Builder(this).setTitle("搜索 " + (pane.getCurrentDir() != null ? pane.getCurrentDir().getName() : ""))
                .setView(input)
                .setPositiveButton("搜索", (d, w) -> {
                    String kw = input.getText().toString().trim();
                    if (kw.isEmpty()) return;
                    File[] files = pane.getCurrentDir().listFiles();
                    List<File> result = new ArrayList<>();
                    if (files != null) {
                        String regex = kw.replace(".", "\\.").replace("*", ".*");
                        for (File f : files) {
                            if (f.getName().toLowerCase().matches("(?i).*" + regex + ".*")) result.add(f);
                        }
                    }
                    pane.getAdapter().setFiles(result);
                    Toast.makeText(this, "找到 " + result.size() + " 项", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null).show();
    }

    private void showGotoDialog() {
        EditText input = new EditText(this);
        FilePane pane = activePane();
        input.setText(pane.getCurrentDir() != null ? pane.getCurrentDir().getAbsolutePath() : "");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("跳转到路径").setView(input)
                .setPositiveButton("跳转", (d, w) -> pane.loadPath(input.getText().toString().trim()))
                .setNegativeButton("取消", null).show();
    }

    private void showBookmarkMenu() {
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "还没有书签，菜单→添加到书签", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] arr = bookmarks.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("书签")
                .setItems(arr, (d, which) -> activePane().loadPath(arr[which]))
                .setNeutralButton("清除全部", (d, w) -> {
                    bookmarks.clear(); saveBookmarks();
                    Toast.makeText(this, "已清除", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null).show();
    }

    private void loadBookmarks() {
        try {
            String s = getSharedPreferences(PREFS, MODE_PRIVATE).getString("bookmarks", "");
            if (!s.isEmpty()) bookmarks.addAll(Arrays.asList(s.split("\\|")));
        } catch (Exception ignored) {}
    }

    private void saveBookmarks() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("bookmarks", String.join("|", bookmarks)).apply();
    }

    private void showRecycleBin() {
        File bin = new File(Environment.getExternalStorageDirectory(), ".FileManager/回收站");
        File[] files = bin.listFiles();
        if (!bin.exists() || files == null || files.length == 0) {
            Toast.makeText(this, "回收站为空", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName();
            int idx = n.indexOf('_');
            names[i] = (idx > 0 ? n.substring(idx + 1) : n) + "  (" + df.format(new Date(files[i].lastModified())) + ")";
        }
        new AlertDialog.Builder(this).setTitle("回收站（点击恢复）")
                .setItems(names, (d, which) -> {
                    if (FileOps.restoreFromRecycleBin(files[which]))
                        Toast.makeText(this, "已恢复", Toast.LENGTH_SHORT).show();
                    else Toast.makeText(this, "恢复失败", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("清空回收站", (d, w) -> {
                    for (File f : files) FileOps.deleteRecursive(f);
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("返回", null).show();
    }

    private void showUnzipDialog(File zipFile, File currentDir, FilePane pane) {
        new AlertDialog.Builder(this).setTitle("解压 " + zipFile.getName())
                .setMessage("解压到当前目录？同名文件会被覆盖。")
                .setPositiveButton("解压到此", (d, w) -> {
                    boolean ok = FileOps.unzip(zipFile, currentDir);
                    pane.refresh();
                    Toast.makeText(this, ok ? "解压完成" : "解压失败", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("解压到新文件夹", (d, w) -> {
                    String name = zipFile.getName().replaceAll("\\.zip$", "");
                    boolean ok = FileOps.unzip(zipFile, new File(currentDir, name));
                    pane.refresh();
                    Toast.makeText(this, ok ? "解压完成" : "解压失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null).show();
    }

    // ---------- 权限 ----------
    private boolean checkPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            leftPane.loadRoot();
        } else Toast.makeText(this, "需要存储权限才能使用", Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeHelper.apply(this);
        if (leftPane.getCurrentDir() == null && checkPermission()) leftPane.loadRoot();
        else if (leftPane.getCurrentDir() != null) leftPane.refresh();
        leftPane.applyFontScale();
        if (rightPane != null) rightPane.applyFontScale();
    }

    @Override
    public void onBackPressed() {
        if (!onBackPressedHelper()) super.onBackPressed();
    }
}

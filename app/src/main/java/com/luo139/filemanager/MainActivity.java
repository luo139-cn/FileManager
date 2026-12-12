package com.luo139.filemanager;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private FileAdapter adapter;
    private TextView tvTitle, tvPath, tvEmpty;
    private LinearLayout bottomBar;
    private ImageButton btnBack;
    private File currentDir;
    private final List<File> navStack = new ArrayList<>();
    private final List<File> clipboard = new ArrayList<>();
    private boolean clipboardCut = false;
    private int sortMode = 0;
    private boolean showHidden = false;
    private final Set<String> bookmarks = new HashSet<>();
    private static final String PREFS = "fm_prefs";
    private static final int REQ_STORAGE = 1001;

    private SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        recyclerView = findViewById(R.id.recycler_view);
        tvTitle = findViewById(R.id.tv_title);
        tvPath = findViewById(R.id.tv_path);
        tvEmpty = findViewById(R.id.tv_empty);
        bottomBar = findViewById(R.id.bottom_bar);
        btnBack = findViewById(R.id.btn_back);

        adapter = new FileAdapter();
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        adapter.setListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(File file, int position) {
                if (adapter.isSelectionMode()) {
                    adapter.toggleSelected(file);
                    return;
                }
                if (file.isDirectory()) {
                    navStack.add(currentDir);
                    loadDir(file);
                } else {
                    String n = file.getName().toLowerCase();
                    if (n.endsWith(".zip")) {
                        showUnzipDialog(file);
                    } else if (isTextFile(file)) {
                        TextEditor.open(MainActivity.this, file, () -> loadDir(currentDir));
                    } else {
                        openFile(file);
                    }
                }
            }

            @Override
            public void onItemLongClick(File file, int position) {
                if (adapter.isSelectionMode()) {
                    adapter.toggleSelected(file);
                    return;
                }
                View v = recyclerView.getChildAt(position);
                showItemActionsPopup(file, v != null ? v : recyclerView);
            }
        });

        btnBack.setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btn_search).setOnClickListener(v -> showSearchDialog());
        findViewById(R.id.btn_sort).setOnClickListener(v -> showSortMenu(v));
        findViewById(R.id.btn_more).setOnClickListener(v -> showMoreMenu(v));

        findViewById(R.id.btn_copy).setOnClickListener(v -> setClipboard(false));
        findViewById(R.id.btn_cut).setOnClickListener(v -> setClipboard(true));
        findViewById(R.id.btn_paste).setOnClickListener(v -> pasteClipboard());
        findViewById(R.id.btn_delete_sel).setOnClickListener(v -> deleteSelected());
        findViewById(R.id.btn_sel_more).setOnClickListener(v -> showSelectionMoreMenu(v));

        loadBookmarks();
        if (checkPermission()) {
            loadDir(Environment.getExternalStorageDirectory());
        } else {
            requestPermission();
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
            loadDir(Environment.getExternalStorageDirectory());
        } else {
            Toast.makeText(this, "需要存储权限才能使用", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentDir == null && checkPermission()) {
            loadDir(Environment.getExternalStorageDirectory());
        }
    }

    private void loadDir(File dir) {
        currentDir = dir;
        tvTitle.setText(dir.getName().isEmpty() ? "/" : dir.getName());
        tvPath.setText(dir.getAbsolutePath());
        File[] files = dir.listFiles();
        List<File> list = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                if (!showHidden && f.getName().startsWith(".")) continue;
                list.add(f);
            }
            sortFiles(list);
        }
        adapter.setFiles(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.setSelectionMode(false);
        adapter.clearSelected();
        bottomBar.setVisibility(View.GONE);
    }

    private void sortFiles(List<File> list) {
        Comparator<File> cmp;
        switch (sortMode) {
            case 1: cmp = Comparator.comparingLong(File::length); break;
            case 2: cmp = Comparator.comparingLong(File::lastModified); break;
            default: cmp = Comparator.comparing(f -> f.getName().toLowerCase());
        }
        list.sort((a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return cmp.compare(a, b);
        });
    }

    @Override
    public void onBackPressed() {
        if (adapter.isSelectionMode()) {
            exitSelection();
            return;
        }
        if (!navStack.isEmpty()) {
            loadDir(navStack.remove(navStack.size() - 1));
        } else {
            super.onBackPressed();
        }
    }

    private void exitSelection() {
        adapter.setSelectionMode(false);
        adapter.clearSelected();
        bottomBar.setVisibility(View.GONE);
    }

    private void openFile(File file) {
        String mime = getMimeType(file.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.fromFile(file), mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "没有可用应用打开此文件", Toast.LENGTH_SHORT).show();
        }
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

    private void showSortMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "按名称");
        popup.getMenu().add(0, 1, 1, "按大小");
        popup.getMenu().add(0, 2, 2, "按日期");
        popup.setOnMenuItemClickListener(item -> {
            sortMode = item.getItemId();
            if (currentDir != null) loadDir(currentDir);
            return true;
        });
        popup.show();
    }

    private void showMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "新建文件夹");
        popup.getMenu().add(0, 1, 1, "新建文本文件");
        popup.getMenu().add(0, 2, 2, "全选");
        popup.getMenu().add(0, 3, 3, "跳转到路径");
        popup.getMenu().add(0, 4, 4, "书签管理");
        popup.getMenu().add(0, 5, 5, "回收站");
        popup.getMenu().add(0, 6, 6, showHidden ? "隐藏文件：开 ✓" : "隐藏文件：关");
        popup.getMenu().add(0, 7, 7, "存储根目录");
        popup.getMenu().add(0, 8, 8, "下载目录");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: showCreateFolderDialog(); break;
                case 1:
                    TextEditor.createNew(this, currentDir, () -> loadDir(currentDir));
                    break;
                case 2:
                    adapter.setSelectionMode(true);
                    bottomBar.setVisibility(View.VISIBLE);
                    adapter.selectAll();
                    break;
                case 3: showGotoDialog(); break;
                case 4: showBookmarkMenu(); break;
                case 5: showRecycleBin(); break;
                case 6:
                    showHidden = !showHidden;
                    loadDir(currentDir);
                    break;
                case 7:
                    navStack.clear();
                    loadDir(Environment.getExternalStorageDirectory());
                    break;
                case 8:
                    navStack.clear();
                    loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void showSelectionMoreMenu(View anchor) {
        List<File> sel = adapter.getSelected();
        if (sel.isEmpty()) { Toast.makeText(this, "请先选择", Toast.LENGTH_SHORT).show(); return; }
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "重命名");
        popup.getMenu().add(0, 1, 1, "属性详情");
        popup.getMenu().add(0, 2, 2, "压缩为 ZIP");
        popup.getMenu().add(0, 3, 3, "分享");
        popup.setOnMenuItemClickListener(item -> {
            File first = sel.get(0);
            switch (item.getItemId()) {
                case 0:
                    if (sel.size() == 1) showRenameDialog(first);
                    else Toast.makeText(this, "只能重命名单个文件", Toast.LENGTH_SHORT).show();
                    break;
                case 1:
                    if (sel.size() == 1) showPropertiesDialog(first);
                    else {
                        long size = 0;
                        for (File f : sel) size += f.isDirectory() ? FileOps.dirSize(f) : f.length();
                        new AlertDialog.Builder(this).setTitle("已选 " + sel.size() + " 项")
                                .setMessage("总大小: " + FileOps.formatSize(size))
                                .setPositiveButton("确定", null).show();
                    }
                    break;
                case 2: showZipDialog(sel); break;
                case 3:
                    if (sel.size() == 1) {
                        Intent intent = new Intent(Intent.ACTION_SEND);
                        intent.setType("*/*");
                        intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(first));
                        try { startActivity(Intent.createChooser(intent, "分享")); }
                        catch (Exception e) { Toast.makeText(this, "无法分享", Toast.LENGTH_SHORT).show(); }
                    } else Toast.makeText(this, "只能分享单个文件", Toast.LENGTH_SHORT).show();
                    break;
            }
            return true;
        });
        popup.show();
    }

    /** 选中项操作菜单（长按菜单里的重命名/压缩/属性/分享） */
    private void showItemActionsPopup(File file, View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 0, 0, "重命名");
        popup.getMenu().add(0, 1, 1, "属性详情");
        popup.getMenu().add(0, 2, 2, "压缩为 ZIP");
        popup.getMenu().add(0, 3, 3, "添加到书签");
        popup.getMenu().add(0, 4, 4, "分享");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: showRenameDialog(file); break;
                case 1: showPropertiesDialog(file); break;
                case 2:
                    List<File> sel = adapter.getSelected();
                    if (sel.isEmpty()) sel = Collections.singletonList(file);
                    showZipDialog(sel);
                    break;
                case 3:
                    if (file.isDirectory()) {
                        bookmarks.add(file.getAbsolutePath());
                        saveBookmarks();
                        Toast.makeText(this, "已添加书签", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(this, "只能收藏文件夹", Toast.LENGTH_SHORT).show();
                    break;
                case 4:
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file));
                    try { startActivity(Intent.createChooser(intent, "分享")); }
                    catch (Exception e) { Toast.makeText(this, "无法分享", Toast.LENGTH_SHORT).show(); }
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void showCreateFolderDialog() {
        EditText input = new EditText(this);
        input.setHint("文件夹名称");
        new AlertDialog.Builder(this)
                .setTitle("新建文件夹")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    File dir = new File(currentDir, name);
                    if (dir.exists()) { Toast.makeText(this, "已存在", Toast.LENGTH_SHORT).show(); return; }
                    if (dir.mkdirs()) { loadDir(currentDir); Toast.makeText(this, "创建成功", Toast.LENGTH_SHORT).show(); }
                    else Toast.makeText(this, "创建失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showRenameDialog(File file) {
        EditText input = new EditText(this);
        input.setText(file.getName());
        input.setSelection(file.getName().length());
        new AlertDialog.Builder(this)
                .setTitle("重命名")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (FileOps.rename(file, name)) {
                        loadDir(currentDir);
                        Toast.makeText(this, "重命名成功", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(this, "重命名失败（名称重复或无效）", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showPropertiesDialog(File file) {
        StringBuilder sb = new StringBuilder();
        sb.append("名称: ").append(file.getName()).append("\n\n");
        sb.append("路径: ").append(file.getAbsolutePath()).append("\n\n");
        sb.append("类型: ").append(file.isDirectory() ? "文件夹" : "文件").append("\n\n");
        if (file.isDirectory()) {
            sb.append("包含: ").append(file.list() == null ? 0 : file.list().length).append(" 项\n");
            sb.append("总大小: ").append(FileOps.formatSize(FileOps.dirSize(file))).append("\n\n");
        } else {
            sb.append("大小: ").append(FileOps.formatSize(file.length())).append("\n\n");
        }
        sb.append("修改时间: ").append(df.format(new Date(file.lastModified()))).append("\n\n");
        sb.append("可读: ").append(file.canRead()).append("  可写: ").append(file.canWrite());
        new AlertDialog.Builder(this).setTitle("属性详情").setMessage(sb.toString())
                .setPositiveButton("确定", null).show();
    }

    private void showSearchDialog() {
        EditText input = new EditText(this);
        input.setHint("输入文件名，支持通配符 *");
        new AlertDialog.Builder(this)
                .setTitle("搜索当前目录")
                .setView(input)
                .setPositiveButton("搜索", (d, w) -> {
                    String kw = input.getText().toString().trim();
                    if (kw.isEmpty()) return;
                    File[] files = currentDir.listFiles();
                    List<File> result = new ArrayList<>();
                    if (files != null) {
                        String regex = kw.replace(".", "\\.").replace("*", ".*");
                        for (File f : files) {
                            if (!showHidden && f.getName().startsWith(".")) continue;
                            if (f.getName().toLowerCase().matches("(?i).*" + regex + ".*")) result.add(f);
                        }
                    }
                    adapter.setFiles(result);
                    tvEmpty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                    tvPath.setText("搜索 \"" + kw + "\" 的结果（共 " + result.size() + " 项）");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showGotoDialog() {
        EditText input = new EditText(this);
        input.setText(currentDir.getAbsolutePath());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("跳转到路径")
                .setView(input)
                .setPositiveButton("跳转", (d, w) -> {
                    String path = input.getText().toString().trim();
                    File dir = new File(path);
                    if (dir.exists() && dir.isDirectory()) {
                        navStack.clear();
                        loadDir(dir);
                    } else Toast.makeText(this, "目录不存在", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showBookmarkMenu() {
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "还没有书签，长按文件夹可添加", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] arr = bookmarks.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("书签")
                .setItems(arr, (d, which) -> {
                    File dir = new File(arr[which]);
                    if (dir.exists()) { navStack.clear(); loadDir(dir); }
                    else Toast.makeText(this, "目录不存在", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("清除全部", (d, w) -> {
                    bookmarks.clear(); saveBookmarks();
                    Toast.makeText(this, "已清除", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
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

    private void setClipboard(boolean cut) {
        List<File> selected = adapter.getSelected();
        if (selected.isEmpty()) {
            Toast.makeText(this, "请先选择文件", Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.clear();
        clipboard.addAll(selected);
        clipboardCut = cut;
        exitSelection();
        Toast.makeText(this, (cut ? "已剪切 " : "已复制 ") + selected.size() + " 项", Toast.LENGTH_SHORT).show();
    }

    private void pasteClipboard() {
        if (clipboard.isEmpty()) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean allOk = true;
        for (File src : clipboard) {
            File dest = new File(currentDir, src.getName());
            if (dest.exists()) { allOk = false; continue; }
            boolean ok = FileOps.copyFile(src, dest);
            if (ok && clipboardCut) FileOps.deleteRecursive(src);
            allOk &= ok;
        }
        clipboard.clear();
        exitSelection();
        loadDir(currentDir);
        Toast.makeText(this, allOk ? "完成" : "部分失败（目标已存在同名）", Toast.LENGTH_SHORT).show();
    }

    private void deleteSelected() {
        List<File> selected = new ArrayList<>(adapter.getSelected());
        if (selected.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("删除 " + selected.size() + " 项到回收站")
                .setMessage("文件会移到 .FileManager/回收站，可从菜单恢复。")
                .setPositiveButton("删除", (d, w) -> {
                    boolean ok = true;
                    for (File f : selected) ok &= FileOps.moveToRecycleBin(f);
                    loadDir(currentDir);
                    Toast.makeText(this, ok ? "已移到回收站" : "部分失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showRecycleBin() {
        File bin = new File(Environment.getExternalStorageDirectory(), ".FileManager/回收站");
        if (!bin.exists()) {
            Toast.makeText(this, "回收站为空", Toast.LENGTH_SHORT).show();
            return;
        }
        File[] files = bin.listFiles();
        if (files == null || files.length == 0) {
            Toast.makeText(this, "回收站为空", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName();
            int idx = n.indexOf('_');
            names[i] = (idx > 0 ? n.substring(idx + 1) : n) + "  (" + df.format(new Date(files[i].lastModified())) + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("回收站（点击恢复）")
                .setItems(names, (d, which) -> {
                    if (FileOps.restoreFromRecycleBin(files[which])) {
                        Toast.makeText(this, "已恢复", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(this, "恢复失败", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("清空回收站", (d, w) -> {
                    for (File f : files) FileOps.deleteRecursive(f);
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("返回", null)
                .show();
    }

    private void showZipDialog(List<File> files) {
        EditText input = new EditText(this);
        input.setText(currentDir.getName().isEmpty() ? "archive" : currentDir.getName());
        new AlertDialog.Builder(this)
                .setTitle("压缩 " + files.size() + " 项为 ZIP")
                .setView(input)
                .setPositiveButton("压缩", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.endsWith(".zip")) name += ".zip";
                    File out = new File(currentDir, name);
                    boolean ok = FileOps.zip(files, out);
                    loadDir(currentDir);
                    Toast.makeText(this, ok ? "压缩完成" : "压缩失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showUnzipDialog(File zipFile) {
        new AlertDialog.Builder(this)
                .setTitle("解压 " + zipFile.getName())
                .setMessage("解压到当前目录？同名文件会被覆盖。")
                .setPositiveButton("解压到此", (d, w) -> {
                    boolean ok = FileOps.unzip(zipFile, currentDir);
                    loadDir(currentDir);
                    Toast.makeText(this, ok ? "解压完成" : "解压失败", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("解压到新文件夹", (d, w) -> {
                    String name = zipFile.getName().replaceAll("\\.zip$", "");
                    File dest = new File(currentDir, name);
                    boolean ok = FileOps.unzip(zipFile, dest);
                    loadDir(currentDir);
                    Toast.makeText(this, ok ? "解压完成" : "解压失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }
}

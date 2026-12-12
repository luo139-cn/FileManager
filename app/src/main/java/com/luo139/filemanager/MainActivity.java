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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private FileAdapter adapter;
    private TextView tvTitle, tvPath, tvEmpty;
    private LinearLayout bottomBar;
    private ImageButton btnBack;
    private File currentDir;
    private final List<File> navStack = new ArrayList<>();
    private File clipboardFile;
    private boolean clipboardCut = false;
    private int sortMode = 0; // 0 name, 1 size, 2 date

    private static final int REQ_STORAGE = 1001;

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
                    openFile(file);
                }
            }

            @Override
            public void onItemLongClick(File file, int position) {
                if (!adapter.isSelectionMode()) {
                    adapter.setSelectionMode(true);
                    bottomBar.setVisibility(View.VISIBLE);
                }
                adapter.toggleSelected(file);
            }
        });

        btnBack.setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btn_search).setOnClickListener(v -> showSearchDialog());
        findViewById(R.id.btn_sort).setOnClickListener(v -> showSortMenu(v));
        findViewById(R.id.btn_more).setOnClickListener(v -> showMoreMenu(v));

        findViewById(R.id.btn_copy).setOnClickListener(v -> { setClipboard(false); });
        findViewById(R.id.btn_cut).setOnClickListener(v -> { setClipboard(true); });
        findViewById(R.id.btn_paste).setOnClickListener(v -> pasteClipboard());
        findViewById(R.id.btn_delete_sel).setOnClickListener(v -> deleteSelected());

        if (checkPermission()) {
            loadDir(Environment.getExternalStorageDirectory());
        } else {
            requestPermission();
        }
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
            list.addAll(Arrays.asList(files));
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
            case 1:
                cmp = Comparator.comparingLong(File::length);
                break;
            case 2:
                cmp = Comparator.comparingLong(File::lastModified);
                break;
            default:
                cmp = Comparator.comparing(f -> f.getName().toLowerCase());
        }
        list.sort((a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return cmp.compare(a, b);
        });
    }

    @Override
    public void onBackPressed() {
        if (adapter.isSelectionMode()) {
            adapter.setSelectionMode(false);
            adapter.clearSelected();
            bottomBar.setVisibility(View.GONE);
            return;
        }
        if (!navStack.isEmpty()) {
            loadDir(navStack.remove(navStack.size() - 1));
        } else {
            super.onBackPressed();
        }
    }

    private void openFile(File file) {
        if (file.getName().endsWith(".apk")) {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.fromFile(file), "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivity(intent); } catch (Exception e) { Toast.makeText(this, "无法打开", Toast.LENGTH_SHORT).show(); }
            return;
        }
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
        if (lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".ini")) return "text/plain";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".xml")) return "text/xml";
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
        popup.getMenu().add(0, 1, 1, "全选");
        popup.getMenu().add(0, 2, 2, "存储根目录");
        popup.getMenu().add(0, 3, 3, "下载目录");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: showCreateFolderDialog(); break;
                case 1:
                    adapter.setSelectionMode(true);
                    bottomBar.setVisibility(View.VISIBLE);
                    adapter.selectAll();
                    break;
                case 2:
                    navStack.clear();
                    loadDir(Environment.getExternalStorageDirectory());
                    break;
                case 3:
                    navStack.clear();
                    loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void showCreateFolderDialog() {
        EditText input = new EditText(this);
        input.setHint("文件夹名称");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("新建文件夹")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    File dir = new File(currentDir, name);
                    if (dir.exists()) {
                        Toast.makeText(this, "已存在", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (dir.mkdirs()) {
                        loadDir(currentDir);
                        Toast.makeText(this, "创建成功", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "创建失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showSearchDialog() {
        EditText input = new EditText(this);
        input.setHint("输入文件名");
        new AlertDialog.Builder(this)
                .setTitle("搜索当前目录")
                .setView(input)
                .setPositiveButton("搜索", (d, w) -> {
                    String kw = input.getText().toString().trim().toLowerCase();
                    if (kw.isEmpty()) return;
                    File[] files = currentDir.listFiles();
                    List<File> result = new ArrayList<>();
                    if (files != null) {
                        for (File f : files) {
                            if (f.getName().toLowerCase().contains(kw)) result.add(f);
                        }
                    }
                    adapter.setFiles(result);
                    tvEmpty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                    tvPath.setText("搜索 \"" + kw + "\" 的结果（共 " + result.size() + " 项）");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void setClipboard(boolean cut) {
        List<File> selected = adapter.getSelected();
        if (selected.isEmpty()) {
            Toast.makeText(this, "请先选择文件", Toast.LENGTH_SHORT).show();
            return;
        }
        clipboardFile = selected.get(0);
        clipboardCut = cut;
        adapter.setSelectionMode(false);
        adapter.clearSelected();
        bottomBar.setVisibility(View.GONE);
        Toast.makeText(this, (cut ? "已剪切: " : "已复制: ") + clipboardFile.getName(), Toast.LENGTH_SHORT).show();
    }

    private void pasteClipboard() {
        if (clipboardFile == null) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            return;
        }
        File dest = new File(currentDir, clipboardFile.getName());
        if (dest.exists()) {
            Toast.makeText(this, "目标已存在同名文件", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean ok = clipboardFile.isDirectory()
                ? copyDir(clipboardFile, dest)
                : copyFile(clipboardFile, dest);
        if (ok && clipboardCut) deleteRecursive(clipboardFile);
        clipboardFile = null;
        adapter.setSelectionMode(false);
        adapter.clearSelected();
        bottomBar.setVisibility(View.GONE);
        loadDir(currentDir);
        Toast.makeText(this, ok ? "完成" : "操作失败", Toast.LENGTH_SHORT).show();
    }

    private boolean copyFile(File src, File dst) {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    private boolean copyDir(File src, File dst) {
        if (!dst.mkdirs()) return false;
        File[] children = src.listFiles();
        if (children == null) return true;
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (child.isDirectory()) copyDir(child, target);
            else copyFile(child, target);
        }
        return true;
    }

    private void deleteSelected() {
        List<File> selected = new ArrayList<>(adapter.getSelected());
        if (selected.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("删除 " + selected.size() + " 项")
                .setMessage("确定要删除吗？此操作不可恢复。")
                .setPositiveButton("删除", (d, w) -> {
                    for (File f : selected) deleteRecursive(f);
                    loadDir(currentDir);
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteRecursive(c);
        }
        f.delete();
    }
}

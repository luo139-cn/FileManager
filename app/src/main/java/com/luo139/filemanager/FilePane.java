package com.luo139.filemanager;

import android.app.Activity;
import android.content.Context;
import android.os.Environment;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 一个独立的文件浏览窗格（单窗/双窗复用同一组件）。
 * 每个 pane 自己维护当前目录、导航栈、适配器、选中状态。
 */
public class FilePane {

    public interface PaneListener {
        /** 单击文件/文件夹（非选中态） */
        void onOpenFile(FilePane pane, File file);
        /** 长按文件，弹单文件操作菜单 */
        void onLongClick(FilePane pane, File file, View anchor);
        /** 目录变化，刷新标题/路径 */
        void onDirChanged(FilePane pane, File dir);
        /** 底部操作栏显隐 */
        void onSelectionChanged(FilePane pane, boolean selecting);
        /** 窗格被用户点击/操作 */
        void onTouched(FilePane pane);
    }

    final Activity activity;
    final View root;
    final RecyclerView recyclerView;
    final FileAdapter adapter;
    final TextView tvTitle, tvPath, tvEmpty;
    final LinearLayout bottomBar;
    final ImageButton btnBack;
    final List<File> navStack = new ArrayList<>();
    final PaneListener listener;

    File currentDir;
    int sortMode = 0;
    boolean showHidden = false;
    boolean compactMode = false; // 双窗缩小字体

    public FilePane(Activity activity, PaneListener listener, boolean compact) {
        this.activity = activity;
        this.listener = listener;
        this.compactMode = compact;
        android.content.SharedPreferences sp = SettingsActivity.sp(activity);
        this.showHidden = sp.getBoolean(SettingsActivity.K_HIDDEN, false);
        this.sortMode = sp.getInt(SettingsActivity.K_SORT, 0);
        root = activity.getLayoutInflater().inflate(R.layout.pane, null);
        recyclerView = root.findViewById(R.id.pane_recycler);
        tvTitle = root.findViewById(R.id.pane_title);
        tvPath = root.findViewById(R.id.pane_path);
        tvEmpty = root.findViewById(R.id.pane_empty);
        bottomBar = root.findViewById(R.id.pane_bottom_bar);
        btnBack = root.findViewById(R.id.pane_btn_back);

        adapter = new FileAdapter(compact);
        recyclerView.setLayoutManager(new LinearLayoutManager(activity));
        recyclerView.setAdapter(adapter);

        adapter.setListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(File file, int position) {
                if (listener != null) listener.onTouched(FilePane.this);
                if (adapter.isSelectionMode()) {
                    adapter.toggleSelected(file);
                    return;
                }
                if (file.isDirectory()) {
                    navStack.add(currentDir);
                    loadDir(file);
                } else if (listener != null) {
                    listener.onOpenFile(FilePane.this, file);
                }
            }

            @Override
            public void onItemLongClick(File file, int position) {
                if (listener != null) listener.onTouched(FilePane.this);
                if (adapter.isSelectionMode()) {
                    adapter.toggleSelected(file);
                    return;
                }
                View v = recyclerView.getChildAt(position);
                if (listener != null) {
                    listener.onLongClick(FilePane.this, file, v != null ? v : recyclerView);
                }
            }
        });

        // 应用字体大小偏好
        applyFontScale();
        root.findViewById(R.id.pane_btn_sort).setOnClickListener(v -> {
            if (listener != null) listener.onTouched(FilePane.this);
            showSortMenu(v);
        });
        root.findViewById(R.id.pane_btn_more).setOnClickListener(v -> {
            if (listener != null) listener.onTouched(FilePane.this);
            showMoreMenu(v);
        });
        root.findViewById(R.id.pane_btn_copy).setOnClickListener(v -> setClipboard(false));
        root.findViewById(R.id.pane_btn_cut).setOnClickListener(v -> setClipboard(true));
        root.findViewById(R.id.pane_btn_paste).setOnClickListener(v -> pasteClipboard());
        root.findViewById(R.id.pane_btn_delete).setOnClickListener(v -> deleteSelected());
        root.findViewById(R.id.pane_btn_selmore).setOnClickListener(v -> showSelectionMoreMenu(v));
    }

    public View getRoot() { return root; }

    public File getCurrentDir() { return currentDir; }

    public FileAdapter getAdapter() { return adapter; }

    public void setCompact(boolean compact) {
        this.compactMode = compact;
        adapter.setCompact(compact);
    }

    /** 从设置读取字体大小并应用到适配器 */
    public void applyFontScale() {
        int fi = SettingsActivity.sp(activity).getInt(SettingsActivity.K_FONT, 1);
        float[] scales = {0.85f, 1f, 1.18f, 1.35f};
        adapter.setFontScale(scales[fi < 0 || fi > 3 ? 1 : fi]);
    }

    public void loadDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        currentDir = dir;
        String name = dir.getName().isEmpty() ? "/" : dir.getName();
        tvTitle.setText(name);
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
        exitSelection();
        if (listener != null) {
            listener.onTouched(this);
            listener.onDirChanged(this, dir);
        }
    }

    public void loadRoot() {
        navStack.clear();
        loadDir(Environment.getExternalStorageDirectory());
    }

    public void loadPath(String path) {
        File dir = new File(path);
        if (dir.exists() && dir.isDirectory()) {
            navStack.clear();
            loadDir(dir);
        } else {
            Toast.makeText(activity, "目录不存在", Toast.LENGTH_SHORT).show();
        }
    }

    public boolean goBack() {
        if (adapter.isSelectionMode()) {
            exitSelection();
            return true;
        }
        if (!navStack.isEmpty()) {
            loadDir(navStack.remove(navStack.size() - 1));
            return true;
        }
        return false;
    }

    public void refresh() {
        if (currentDir != null) loadDir(currentDir);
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

    public void selectAll() {
        adapter.setSelectionMode(true);
        bottomBar.setVisibility(View.VISIBLE);
        adapter.selectAll();
        notifySelection(true);
    }

    public List<File> getSelected() {
        return adapter.isSelectionMode() ? new ArrayList<>(adapter.getSelected()) : Collections.emptyList();
    }

    public void exitSelection() {
        adapter.setSelectionMode(false);
        adapter.clearSelected();
        bottomBar.setVisibility(View.GONE);
        notifySelection(false);
    }

    private void notifySelection(boolean selecting) {
        if (listener != null) listener.onSelectionChanged(this, selecting);
    }

    // ---- 面板内菜单 ----
    private void showSortMenu(View anchor) {
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenu().add(0, 0, 0, "按名称");
        popup.getMenu().add(0, 1, 1, "按大小");
        popup.getMenu().add(0, 2, 2, "按日期");
        popup.setOnMenuItemClickListener(item -> {
            sortMode = item.getItemId();
            SettingsActivity.sp(activity).edit()
                    .putInt(SettingsActivity.K_SORT, sortMode).apply();
            refresh();
            return true;
        });
        popup.show();
    }

    private void showMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenu().add(0, 0, 0, "新建文件夹");
        popup.getMenu().add(0, 1, 1, "新建文本文件");
        popup.getMenu().add(0, 2, 2, "全选");
        popup.getMenu().add(0, 3, 3, "存储根目录");
        popup.getMenu().add(0, 4, 4, "下载目录");
        popup.getMenu().add(0, 5, 5, showHidden ? "隐藏文件：开 ✓" : "隐藏文件：关");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: createFolder(); break;
                case 1: TextEditor.createNew(activity, currentDir, this::refresh); break;
                case 2: selectAll(); break;
                case 3: loadRoot(); break;
                case 4:
                    loadDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                    break;
                case 5:
                    showHidden = !showHidden;
                    SettingsActivity.sp(activity).edit()
                            .putBoolean(SettingsActivity.K_HIDDEN, showHidden).apply();
                    refresh();
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void createFolder() {
        android.widget.EditText input = new android.widget.EditText(activity);
        input.setHint("文件夹名称");
        new android.app.AlertDialog.Builder(activity)
                .setTitle("新建文件夹")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    File dir = new File(currentDir, name);
                    if (dir.exists()) {
                        Toast.makeText(activity, "已存在", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (dir.mkdirs()) {
                        refresh();
                        Toast.makeText(activity, "创建成功", Toast.LENGTH_SHORT).show();
                    } else Toast.makeText(activity, "创建失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void setClipboard(boolean cut) {
        List<File> sel = getSelected();
        if (sel.isEmpty()) {
            Toast.makeText(activity, "请先选择文件", Toast.LENGTH_SHORT).show();
            return;
        }
        MainActivity host = (MainActivity) activity;
        host.setClipboard(new ArrayList<>(sel), cut);
        exitSelection();
        Toast.makeText(activity, (cut ? "已剪切 " : "已复制 ") + sel.size() + " 项", Toast.LENGTH_SHORT).show();
    }

    private void pasteClipboard() {
        MainActivity host = (MainActivity) activity;
        boolean allOk = host.pasteTo(currentDir);
        exitSelection();
        refresh();
        Toast.makeText(activity, allOk ? "完成" : "部分失败", Toast.LENGTH_SHORT).show();
    }

    private void deleteSelected() {
        List<File> sel = getSelected();
        if (sel.isEmpty()) return;
        new android.app.AlertDialog.Builder(activity)
                .setTitle("删除 " + sel.size() + " 项到回收站")
                .setMessage("文件会移到 .FileManager/回收站，可恢复。")
                .setPositiveButton("删除", (d, w) -> {
                    boolean ok = true;
                    for (File f : sel) ok &= FileOps.moveToRecycleBin(f);
                    refresh();
                    Toast.makeText(activity, ok ? "已移到回收站" : "部分失败", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 面板底部「更多」：重命名/属性/压缩/分享 交给宿主处理 */
    private void showSelectionMoreMenu(View anchor) {
        List<File> sel = getSelected();
        if (sel.isEmpty()) return;
        MainActivity host = (MainActivity) activity;
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenu().add(0, 0, 0, "重命名");
        popup.getMenu().add(0, 1, 1, "属性详情");
        popup.getMenu().add(0, 2, 2, "压缩为 ZIP");
        popup.getMenu().add(0, 3, 3, "分享");
        popup.getMenu().add(0, 4, 4, "全选");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0:
                    if (sel.size() == 1) host.showRenameDialog(sel.get(0), this);
                    else Toast.makeText(activity, "只能重命名单个文件", Toast.LENGTH_SHORT).show();
                    break;
                case 1:
                    if (sel.size() == 1) host.showPropertiesDialog(sel.get(0));
                    else {
                        long size = 0;
                        for (File f : sel) size += f.isDirectory() ? FileOps.dirSize(f) : f.length();
                        new android.app.AlertDialog.Builder(activity).setTitle("已选 " + sel.size() + " 项")
                                .setMessage("总大小: " + FileOps.formatSize(size))
                                .setPositiveButton("确定", null).show();
                    }
                    break;
                case 2: host.showZipDialog(new ArrayList<>(sel), currentDir, this); break;
                case 3: host.shareFiles(sel); break;
                case 4: selectAll(); break;
            }
            return true;
        });
        popup.show();
    }
}

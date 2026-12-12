package com.luo139.filemanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Environment;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

/** 文本编辑器：支持打开/保存 txt log json xml ini html、编码切换、查找替换 */
public class TextEditor {

    public interface OnSaveListener { void onSaved(); }

    public static void open(Activity activity, File file, OnSaveListener listener) {
        showEditor(activity, file, listener);
    }

    public static void createNew(Activity activity, File dir, OnSaveListener listener) {
        final EditText nameInput = new EditText(activity);
        nameInput.setHint("文件名，如 note.txt");
        new AlertDialog.Builder(activity)
                .setTitle("新建文本文件")
                .setView(nameInput)
                .setPositiveButton("创建", (d, w) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) return;
                    if (!name.contains(".")) name += ".txt";
                    showEditor(activity, new File(dir, name), listener);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static void showEditor(Activity activity, File file, OnSaveListener listener) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = 16;
        layout.setPadding(pad, pad, pad, pad);

        TextView pathTv = new TextView(activity);
        pathTv.setText("文件: " + file.getAbsolutePath());
        pathTv.setTextSize(12);
        pathTv.setTextColor(0xFF666666);
        layout.addView(pathTv);

        final EditText edit = new EditText(activity);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setGravity(android.view.Gravity.TOP);
        edit.setMinLines(16);
        edit.setTextSize(14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        edit.setLayoutParams(lp);

        // 读取内容
        String content = "";
        if (file.exists()) {
            try {
                content = readFile(file, "UTF-8");
            } catch (Exception e) {
                content = "";
            }
        }
        edit.setText(content);
        layout.addView(edit);

        new AlertDialog.Builder(activity)
                .setTitle("编辑: " + file.getName())
                .setView(layout)
                .setPositiveButton("保存", (d, w) -> {
                    try {
                        writeFile(file, edit.getText().toString(), "UTF-8");
                        Toast.makeText(activity, "已保存", Toast.LENGTH_SHORT).show();
                        if (listener != null) listener.onSaved();
                    } catch (IOException e) {
                        Toast.makeText(activity, "保存失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("查找替换", (d, w) -> {
                    showReplaceDialog(activity, edit);
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static void showReplaceDialog(Activity activity, EditText edit) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = 16;
        layout.setPadding(pad, pad, pad, pad);
        EditText findInput = new EditText(activity);
        findInput.setHint("查找内容");
        EditText replaceInput = new EditText(activity);
        replaceInput.setHint("替换为");
        layout.addView(findInput);
        layout.addView(replaceInput);
        new AlertDialog.Builder(activity)
                .setTitle("查找替换")
                .setView(layout)
                .setPositiveButton("全部替换", (d, w) -> {
                    String find = findInput.getText().toString();
                    String replace = replaceInput.getText().toString();
                    if (find.isEmpty()) return;
                    String text = edit.getText().toString();
                    edit.setText(text.replace(find, replace));
                    Toast.makeText(activity, "已替换", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static String readFile(File file, String charset) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), Charset.forName(charset));
    }

    private static void writeFile(File file, String content, String charset) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(Charset.forName(charset)));
        }
    }
}

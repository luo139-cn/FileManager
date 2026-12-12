package com.luo139.filemanager;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Environment;
import android.widget.EditText;
import android.widget.Toast;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** 文件操作工具类：复制/删除/重命名/zip 压缩解压 */
public class FileOps {

    public static boolean copyFile(File src, File dst) {
        if (src.isDirectory()) return copyDir(src, dst);
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean copyDir(File src, File dst) {
        if (!dst.exists() && !dst.mkdirs()) return false;
        File[] children = src.listFiles();
        if (children == null) return true;
        boolean ok = true;
        for (File c : children) {
            File target = new File(dst, c.getName());
            if (c.isDirectory()) ok &= copyDir(c, target);
            else ok &= copyFile(c, target);
        }
        return ok;
    }

    /** 移动到回收站： recycleBin/<时间戳>_<原名> */
    public static boolean moveToRecycleBin(File file) {
        File bin = new File(Environment.getExternalStorageDirectory(), ".FileManager/回收站");
        if (!bin.exists() && !bin.mkdirs()) return false;
        File dest = new File(bin, System.currentTimeMillis() + "_" + file.getName());
        if (file.renameTo(dest)) return true;
        // 跨分区或失败 -> 复制后删除
        return copyFile(file, dest) && deleteRecursive(file);
    }

    public static boolean restoreFromRecycleBin(File file) {
        String name = file.getName();
        int idx = name.indexOf('_');
        String origName = idx > 0 ? name.substring(idx + 1) : name;
        File parent = file.getParentFile();
        File dest = parent != null ? new File(parent.getParentFile(), origName)
                : new File(Environment.getExternalStorageDirectory(), origName);
        return file.renameTo(dest);
    }

    public static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteRecursive(c);
        }
        return f.delete();
    }

    public static boolean rename(File src, String newName) {
        if (newName == null || newName.trim().isEmpty() || newName.contains("/")) return false;
        File dest = new File(src.getParentFile(), newName.trim());
        if (dest.exists()) return false;
        return src.renameTo(dest);
    }

    /** 压缩选中的文件或文件夹到 zipOut */
    public static boolean zip(List<File> files, File zipOut) {
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipOut)))) {
            for (File f : files) {
                String base = f.getParentFile() != null ? f.getParentFile().getAbsolutePath() : "/";
                zipEntry(f, base, zos);
            }
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    private static void zipEntry(File f, String base, ZipOutputStream zos) throws IOException {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children == null || children.length == 0) {
                String path = relative(f, base) + "/";
                zos.putNextEntry(new ZipEntry(path));
                zos.closeEntry();
            }
            for (File c : children) zipEntry(c, base, zos);
        } else {
            String path = relative(f, base);
            zos.putNextEntry(new ZipEntry(path));
            try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
            }
            zos.closeEntry();
        }
    }

    private static String relative(File f, String base) {
        String p = f.getAbsolutePath();
        if (p.startsWith(base)) p = p.substring(base.length());
        while (p.startsWith("/")) p = p.substring(1);
        return p;
    }

    /** 解压 zip 到目标目录 */
    public static boolean unzip(File zipFile, File destDir) {
        if (!destDir.exists() && !destDir.mkdirs()) return false;
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry entry;
            byte[] buf = new byte[16384];
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                // 防 zip slip
                File out = new File(destDir, name);
                if (!out.getCanonicalPath().startsWith(destDir.getCanonicalPath())) continue;
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                        int n;
                        while ((n = zis.read(buf)) > 0) os.write(buf, 0, n);
                    }
                }
                zis.closeEntry();
            }
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.getDefault(), "%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format(Locale.getDefault(), "%.1f MB", size / 1048576.0);
        return String.format(Locale.getDefault(), "%.1f GB", size / 1073741824.0);
    }

    public static long dirSize(File dir) {
        long total = 0;
        File[] children = dir.listFiles();
        if (children != null) for (File f : children) total += f.isDirectory() ? dirSize(f) : f.length();
        return total;
    }

    public static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }
}

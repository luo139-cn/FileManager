package com.luo139.filemanager;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.os.Build;

import java.io.File;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;



/** APK 轻量逆向：解析清单 + 签名 + 结构，纯 Android SDK，无第三方库 */
public class ApkInfo {

    public static class Info {
        public String packageName, versionName, appLabel;
        public int versionCode = -1, minSdk = -1, targetSdk = -1;
        public Bitmap icon;
        public List<String> permissions = new ArrayList<>();
        public List<String> activities = new ArrayList<>();
        public List<String> services = new ArrayList<>();
        public List<String> receivers = new ArrayList<>();
        public List<String> providers = new ArrayList<>();
        public List<String> signatureSha = new ArrayList<>();
        public String certDn = "";
        public List<String> zipEntries = new ArrayList<>();
        public long dexSize = 0, totalSize = 0;
        public int dexCount = 0;
    }

    public static Info parse(File apk, PackageManager pm) {
        Info info = new Info();
        info.totalSize = apk.length();
        try {
            int flags = PackageManager.GET_SIGNATURES | PackageManager.GET_PERMISSIONS
                    | PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                    | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS;
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (pi != null) {
                info.packageName = pi.packageName;
                info.versionName = pi.versionName;
                info.versionCode = pi.versionCode;
                if (pi.applicationInfo != null) {
                    pi.applicationInfo.sourceDir = apk.getAbsolutePath();
                    pi.applicationInfo.publicSourceDir = apk.getAbsolutePath();
                    info.appLabel = pi.applicationInfo.loadLabel(pm).toString();
                    info.icon = pi.applicationInfo.loadIcon(pm) instanceof android.graphics.drawable.BitmapDrawable
                            ? ((android.graphics.drawable.BitmapDrawable) pi.applicationInfo.loadIcon(pm)).getBitmap()
                            : null;
                    info.minSdk = pi.applicationInfo.minSdkVersion;
                    info.targetSdk = pi.applicationInfo.targetSdkVersion;
                }
                if (pi.requestedPermissions != null) {
                    info.permissions.addAll(Arrays.asList(pi.requestedPermissions));
                }
                // 签名
                Signature[] sigs = pi.signatures;
                if (sigs != null) for (Signature s : sigs) info.signatureSha.add(hash(s.toByteArray(), info));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        // 解析 zip 结构
        try (ZipFile zip = new ZipFile(apk)) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            int cnt = 0;
            while (entries.hasMoreElements() && cnt < 500) {
                ZipEntry e = entries.nextElement();
                String n = e.getName();
                info.zipEntries.add(n + "  (" + FileOps.formatSize(e.getSize()) + ")");
                if (n.startsWith("classes") && n.endsWith(".dex")) {
                    info.dexSize += e.getSize();
                    info.dexCount++;
                }
                cnt++;
            }
        } catch (Exception e) {
            info.zipEntries.add("(无法读取 ZIP 结构)");
        }

        // 从原始二进制 AXML 提取组件较复杂，这里从 Manifest 反射拿（若系统能解析）
        try {
            PackageInfo pi2 = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                    PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                            | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS);
            if (pi2 != null) {
                if (pi2.activities != null) for (android.content.pm.ActivityInfo a : pi2.activities)
                    info.activities.add(a.name);
                if (pi2.services != null) for (android.content.pm.ServiceInfo s : pi2.services)
                    info.services.add(s.name);
                if (pi2.receivers != null) for (android.content.pm.ActivityInfo r : pi2.receivers)
                    info.receivers.add(r.name);
                if (pi2.providers != null) for (android.content.pm.ProviderInfo p : pi2.providers)
                    info.providers.add(p.name);
            }
        } catch (Exception ignored) {}

        return info;
    }

    private static String hash(byte[] certBytes, Info info) {
        try {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            Certificate cert = cf.generateCertificate(new java.io.ByteArrayInputStream(certBytes));
            if (cert instanceof X509Certificate) {
                X509Certificate x = (X509Certificate) cert;
                if (info.certDn.isEmpty()) info.certDn = x.getSubjectX500Principal().getName();
            }
            StringBuilder sb = new StringBuilder();
            for (String alg : new String[]{"MD5", "SHA-1", "SHA-256"}) {
                MessageDigest md = MessageDigest.getInstance(alg);
                byte[] d = md.digest(certBytes);
                sb.append(alg).append(": ");
                for (byte b : d) sb.append(String.format("%02X", b));
                sb.append("\n");
            }
            return sb.toString();
        } catch (Exception e) {
            return "签名解析失败\n";
        }
    }

    public static String format(Info info) {
        StringBuilder sb = new StringBuilder();
        sb.append("应用: ").append(info.appLabel == null ? "?" : info.appLabel).append("\n");
        sb.append("包名: ").append(info.packageName).append("\n");
        sb.append("版本: ").append(info.versionName).append(" (").append(info.versionCode).append(")\n");
        sb.append("SDK: min ").append(info.minSdk).append(" / target ").append(info.targetSdk).append("\n");
        sb.append("大小: ").append(FileOps.formatSize(info.totalSize)).append("\n");
        sb.append("DEX: ").append(info.dexCount).append(" 个, ").append(FileOps.formatSize(info.dexSize)).append("\n\n");

        sb.append("=== 签名 ===\n");
        if (!info.certDn.isEmpty()) sb.append("主体: ").append(info.certDn).append("\n");
        for (String s : info.signatureSha) sb.append(s);
        sb.append("\n");

        sb.append("=== 权限 (").append(info.permissions.size()).append(") ===\n");
        for (String p : info.permissions) {
            boolean danger = p.contains("READ_") || p.contains("WRITE_") || p.contains("CAMERA")
                    || p.contains("LOCATION") || p.contains("CONTACTS") || p.contains("SMS") || p.contains("CALL_");
            sb.append(danger ? "⚠ " : "  ").append(p.replace("android.permission.", "")).append("\n");
        }
        sb.append("\n");

        appendList(sb, "Activity", info.activities);
        appendList(sb, "Service", info.services);
        appendList(sb, "Receiver", info.receivers);
        appendList(sb, "Provider", info.providers);
        sb.append("\n=== ZIP 内容 (前500项) ===\n");
        for (String e : info.zipEntries) sb.append("  ").append(e).append("\n");
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, String title, List<String> list) {
        sb.append("=== ").append(title).append(" (").append(list.size()).append(") ===\n");
        for (String s : list) sb.append("  ").append(s).append("\n");
        sb.append("\n");
    }
}

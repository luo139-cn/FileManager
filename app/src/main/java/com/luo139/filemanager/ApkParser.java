package com.luo139.filemanager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * APK 结构解析（Apktool 核心功能的轻量实现）：
 * 1. AXML 二进制 XML 解码（AndroidManifest.xml → 可读文本）
 * 2. resources.arsc 字符串池提取
 * 3. classes.dex 字符串池 + 类列表
 * 纯 Java，无第三方库，适合低端机。
 */
public class ApkParser {

    public static class Result {
        public String manifest = "";
        public List<String> arscStrings = new ArrayList<>();
        public List<String> dexClasses = new ArrayList<>();
        public List<String> dexStrings = new ArrayList<>();
        public String error = "";
    }

    public static Result parse(java.io.File apk) {
        Result r = new Result();
        try (ZipFile zip = new ZipFile(apk)) {
            // 1. AndroidManifest.xml (AXML)
            ZipEntry me = zip.getEntry("AndroidManifest.xml");
            if (me != null) {
                try { r.manifest = decodeAXML(readAll(zip.getInputStream(me))); }
                catch (Exception e) { r.manifest = "(AXML 解码失败: " + e.getMessage() + ")"; }
            }
            // 2. resources.arsc
            ZipEntry re = zip.getEntry("resources.arsc");
            if (re != null) {
                try { r.arscStrings.addAll(parseArscStrings(readAll(zip.getInputStream(re)))); }
                catch (Exception e) { r.arscStrings.add("(arsc 解析失败: " + e.getMessage() + ")"); }
            }
            // 3. classes.dex（含 classes2.dex 等）
            for (ZipEntry e : java.util.Collections.list(zip.entries())) {
                String n = e.getName();
                if (!n.startsWith("classes") || !n.endsWith(".dex")) continue;
                try {
                    parseDex(readAll(zip.getInputStream(e)), r);
                } catch (Exception ex) {
                    r.dexClasses.add("(" + n + " 解析失败: " + ex.getMessage() + ")");
                }
            }
        } catch (Exception e) {
            r.error = e.getMessage();
        }
        return r;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        in.close();
        return out.toByteArray();
    }

    // ==================== AXML 解码 ====================
    private static final int RES_XML_TYPE = 0x0003;
    private static final int RES_STRING_POOL_TYPE = 0x0001;
    private static final int RES_XML_START_ELEMENT_TYPE = 0x0102;
    private static final int RES_XML_END_ELEMENT_TYPE = 0x0103;
    private static final int RES_XML_CDATA_TYPE = 0x0104;
    private static final int RES_XML_START_NAMESPACE_TYPE = 0x0100;
    private static final int RES_XML_END_NAMESPACE_TYPE = 0x0101;
    private static final int TYPE_STRING = 0x03;
    private static final int TYPE_INT_DEC = 0x10;
    private static final int TYPE_INT_HEX = 0x11;
    private static final int TYPE_INT_BOOLEAN = 0x12;
    private static final int TYPE_REFERENCE = 0x01;

    private static class StringPool {
        String[] strings = new String[0];

        static StringPool parse(byte[] data, int off) {
            StringPool sp = new StringPool();
            int headerSize = u16(data, off + 2);
            int count = u32(data, off + 8);
            if (count <= 0 || count > 200000) return sp;
            sp.strings = new String[count];
            boolean utf8 = (u32(data, off + 16) & 0x100) != 0;
            int stringOff = off + headerSize;
            int[] offsets = new int[count];
            for (int i = 0; i < count; i++) offsets[i] = u32(data, off + 20 + i * 4);
            for (int i = 0; i < count; i++) {
                try {
                    int p = off + stringOff + offsets[i];
                    if (utf8) {
                        int len = u8(data, p);
                        p += (len & 0x80) != 0 ? 2 : 1;
                        int slen = u8(data, p);
                        p += (slen & 0x80) != 0 ? 2 : 1;
                        sp.strings[i] = new String(data, p, slen, "UTF-8");
                    } else {
                        int len = u16(data, p);
                        p += 2;
                        if ((len & 0x8000) != 0) { len = ((len & 0x7FFF) << 16) | u16(data, p); p += 2; }
                        sp.strings[i] = new String(data, p, len * 2, StandardCharsets.UTF_16LE);
                    }
                } catch (Exception e) {
                    sp.strings[i] = "?";
                }
            }
            return sp;
        }
    }

    private static String decodeAXML(byte[] data) throws Exception {
        if (data.length < 8 || u16(data, 0) != RES_XML_TYPE) return "(非 AXML 格式)";
        StringBuilder sb = new StringBuilder();
        StringPool sp = null;
        int pos = 0;
        int depth = 0;
        // 先找字符串池
        while (pos + 8 <= data.length) {
            int type = u16(data, pos);
            int size = u16(data, pos + 2);
            if (size < 8 || pos + size > data.length) break;
            if (type == RES_STRING_POOL_TYPE) { sp = StringPool.parse(data, pos); break; }
            pos += size;
        }
        if (sp == null) return "(未找到字符串池)";
        final StringPool pool = sp;
        // 遍历节点
        pos = 0;
        while (pos + 8 <= data.length) {
            int type = u16(data, pos);
            int size = u16(data, pos + 2);
            if (size < 8 || pos + size > data.length) break;
            if (type == RES_STRING_POOL_TYPE) { pos += size; continue; }
            try {
                if (type == RES_XML_START_ELEMENT_TYPE) {
                    int nameIdx = u32(data, pos + 20);
                    String name = pool.strings[nameIdx];
                    sb.append(spaces(depth)).append("<").append(name);
                    int attrStart = u16(data, pos + 28);
                    int attrCount = u16(data, pos + 30);
                    int base = pos + 36 + (attrStart - 20);
                    for (int i = 0; i < attrCount && i < 200; i++) {
                        int a = base + i * 20;
                        if (a + 20 > pos + size) break;
                        int ns = u32(data, a), na = u32(data, a + 4), raw = u32(data, a + 8);
                        int vt = u8(data, a + 15), vd = u32(data, a + 16);
                        String aname = pool.strings[na >= 0 && na < pool.strings.length ? na : raw];
                        sb.append(" ").append(aname).append("=\"").append(formatValue(vt, vd, pool)).append("\"");
                    }
                    sb.append(">\n");
                    depth++;
                } else if (type == RES_XML_END_ELEMENT_TYPE) {
                    depth--;
                    int nameIdx = u32(data, pos + 20);
                    sb.append(spaces(depth)).append("</").append(pool.strings[nameIdx]).append(">\n");
                } else if (type == RES_XML_CDATA_TYPE) {
                    int idx = u32(data, pos + 20);
                    sb.append(spaces(depth)).append(pool.strings[idx]).append("\n");
                }
            } catch (Exception e) { sb.append("(解析异常 @").append(pos).append(")\n"); }
            pos += size;
        }
        return sb.toString();
    }

    private static String formatValue(int type, int data, StringPool pool) {
        switch (type & 0xFF) {
            case TYPE_STRING:
                return data >= 0 && data < pool.strings.length ? pool.strings[data] : "?";
            case TYPE_INT_BOOLEAN: return data != 0 ? "true" : "false";
            case TYPE_INT_HEX: return "0x" + Integer.toHexString(data);
            case TYPE_REFERENCE: return "@0x" + Integer.toHexString(data);
            default: return String.valueOf(data);
        }
    }

    private static String spaces(int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n && i < 20; i++) s.append("  ");
        return s.toString();
    }

    // ==================== arsc 字符串池 ====================
    private static List<String> parseArscStrings(byte[] data) {
        List<String> result = new ArrayList<>();
        if (u16(data, 0) != 0x0002) return result; // RES_TABLE_TYPE
        int pos = 0;
        while (pos + 8 <= data.length) {
            int type = u16(data, pos), size = u16(data, pos + 2);
            if (size < 8 || pos + size > data.length) break;
            if (type == RES_STRING_POOL_TYPE) {
                StringPool sp = StringPool.parse(data, pos);
                for (String s : sp.strings) if (s != null && !s.isEmpty() && !result.contains(s)) result.add(s);
                if (result.size() > 3000) break;
            }
            pos += size;
        }
        return result;
    }

    // ==================== DEX 解析 ====================
    private static final int DEX_STRING_IDS_OFF = 0x38;
    private static final int DEX_TYPE_IDS_OFF = 0x40;
    private static final int DEX_CLASS_DEFS_OFF = 0x60;

    private static void parseDex(byte[] dex, Result r) {
        if (dex.length < 0x70 || !(new String(dex, 0, 4, StandardCharsets.US_ASCII)).startsWith("dex")) return;
        int stringIdsOff = u32(dex, DEX_STRING_IDS_OFF);
        int stringIdsSize = u32(dex, DEX_STRING_IDS_OFF + 4);
        int typeIdsOff = u32(dex, DEX_TYPE_IDS_OFF);
        int typeIdsSize = u32(dex, DEX_TYPE_IDS_OFF + 4);
        int classDefsOff = u32(dex, DEX_CLASS_DEFS_OFF);
        int classDefsSize = u32(dex, DEX_CLASS_DEFS_OFF + 4);

        String[] strings = new String[stringIdsSize];
        for (int i = 0; i < stringIdsSize && i < 100000; i++) {
            int off = stringIdsOff + i * 4;
            if (off + 4 > dex.length) break;
            int so = u32(dex, off);
            strings[i] = readMutf8(dex, so);
        }
        // 字符串（挑有用的：URL、类名片段、中文）
        for (String s : strings) {
            if (s == null || s.isEmpty()) continue;
            if (r.dexStrings.size() >= 500) break;
            if (s.contains("http://") || s.contains("https://") || s.length() <= 40
                    || s.matches(".*[\\u4e00-\\u9fff].*")) {
                if (!r.dexStrings.contains(s)) r.dexStrings.add(s);
            }
        }
        // 类名
        for (int i = 0; i < classDefsSize && i < 10000; i++) {
            int off = classDefsOff + i * 32;
            if (off + 32 > dex.length) break;
            int classIdx = u32(dex, off);
            if (classIdx < 0 || classIdx >= typeIdsSize) continue;
            int strIdx = u32(dex, typeIdsOff + classIdx * 4);
            if (strIdx >= 0 && strIdx < strings.length) {
                String n = strings[strIdx];
                if (n != null && (n.startsWith("L") || r.dexClasses.size() < 20)) r.dexClasses.add(n);
            }
        }
    }

    private static String readMutf8(byte[] dex, int off) {
        try {
            if (off < 0 || off + 2 > dex.length) return null;
            int len = u16(dex, off);
            int p = off + 2;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < len; i++) {
                int b = dex[p++] & 0xFF;
                if (b < 0x80) {
                    if (b == 0) sb.append('\0'); else sb.append((char) b);
                } else if ((b & 0xE0) == 0xC0) {
                    int b2 = dex[p++] & 0x3F;
                    sb.append((char) (((b & 0x1F) << 6) | b2));
                } else if ((b & 0xF0) == 0xE0) {
                    int b2 = dex[p++] & 0x3F, b3 = dex[p++] & 0x3F;
                    sb.append((char) (((b & 0x0F) << 12) | (b2 << 6) | b3));
                }
            }
            return sb.toString();
        } catch (Exception e) { return null; }
    }

    private static int u8(byte[] b, int i) { return b[i] & 0xFF; }
    private static int u16(byte[] b, int i) { return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8); }
    private static int u32(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8) | ((b[i + 2] & 0xFF) << 16) | ((b[i + 3] & 0xFF) << 24);
    }
}

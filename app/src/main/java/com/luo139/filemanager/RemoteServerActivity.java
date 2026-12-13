package com.luo139.filemanager;

import android.app.Activity;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 局域网远程管理：纯 ServerSocket 实现 HTTP，密码保护。
 * 支持：浏览目录、下载、上传、删除（回收站）。
 */
public class RemoteServerActivity extends Activity {

    private static final int PORT = 8765;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running = false;
    private TextView tvStatus, tvUrl, tvLog;
    private EditText edPassword;
    private Button btnToggle, btnFtpToggle;
    private TextView tvFtpStatus, tvFtpUrl;
    private FtpServer ftpServer;
    private Handler ui = new Handler(Looper.getMainLooper());
    private SimpleDateFormat df = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    private java.util.concurrent.ExecutorService pool =
            java.util.concurrent.Executors.newCachedThreadPool();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeHelper.apply(this);
        setContentView(R.layout.activity_remote);

        tvStatus = findViewById(R.id.remote_status);
        tvUrl = findViewById(R.id.remote_url);
        tvLog = findViewById(R.id.remote_log);
        edPassword = findViewById(R.id.remote_password);
        btnToggle = findViewById(R.id.remote_toggle);
        tvLog.setMovementMethod(new ScrollingMovementMethod());

        edPassword.setText(SettingsActivity.sp(this).getString("remote_pwd", "1234"));
        tvUrl.setText("http://" + getIp() + ":" + PORT);
        tvFtpUrl = findViewById(R.id.ftp_url);
        tvFtpStatus = findViewById(R.id.ftp_status);
        btnFtpToggle = findViewById(R.id.ftp_toggle);
        tvFtpUrl.setText("ftp://" + getIp() + ":2121");

        btnToggle.setOnClickListener(v -> {
            if (running) stopServer(); else startServer();
        });
        btnFtpToggle.setOnClickListener(v -> {
            if (ftpServer != null && ftpServer.isRunning()) {
                ftpServer.stop();
                ftpServer = null;
                btnFtpToggle.setText("启动 FTP");
                tvFtpStatus.setText("○ 已停止");
                tvFtpStatus.setTextColor(0xFF9E9E9E);
            } else {
                ftpServer = new FtpServer(this, new FtpServer.Callback() {
                    @Override public void log(String msg) { RemoteServerActivity.this.log(msg); }
                    @Override public String password() { return getPwd(); }
                });
                try {
                    ftpServer.start();
                    btnFtpToggle.setText("停止 FTP");
                    tvFtpStatus.setText("● 运行中");
                    tvFtpStatus.setTextColor(0xFF388E3C);
                } catch (Exception e) {
                    log("FTP 启动失败: " + e.getMessage());
                    Toast.makeText(this, "FTP 启动失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    ftpServer = null;
                }
            }
        });
        findViewById(R.id.remote_save_pwd).setOnClickListener(v -> {
            String pwd = edPassword.getText().toString().trim();
            if (pwd.isEmpty()) { Toast.makeText(this, "密码不能为空", Toast.LENGTH_SHORT).show(); return; }
            SettingsActivity.sp(this).edit().putString("remote_pwd", pwd).apply();
            Toast.makeText(this, "密码已保存", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.remote_back).setOnClickListener(v -> finish());
    }

    private String getIp() {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm != null && wm.getConnectionInfo() != null) {
            int ip = wm.getConnectionInfo().getIpAddress();
            if (ip != 0) return String.format(Locale.getDefault(), "%d.%d.%d.%d",
                    ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >> 24) & 0xff);
        }
        return "192.168.1.x";
    }

    private void startServer() {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(PORT));
            running = true;
            btnToggle.setText("停止服务");
            tvStatus.setText("● 运行中");
            tvStatus.setTextColor(0xFF388E3C);
            log("服务已启动 " + tvUrl.getText());
            acceptThread = new Thread(() -> {
                while (running) {
                    try {
                        Socket s = serverSocket.accept();
                        pool.execute(() -> handleClient(s));
                    } catch (IOException e) {
                        if (running) log("accept 错误: " + e.getMessage());
                    }
                }
            });
            acceptThread.start();
        } catch (Exception e) {
            log("启动失败: " + e.getMessage());
            Toast.makeText(this, "启动失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            running = false;
        }
    }

    private void stopServer() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        btnToggle.setText("启动服务");
        tvStatus.setText("○ 已停止");
        tvStatus.setTextColor(0xFF9E9E9E);
        log("服务已停止");
    }

    private String getPwd() {
        return SettingsActivity.sp(this).getString("remote_pwd", "1234");
    }

    private void log(String s) {
        ui.post(() -> tvLog.append("[" + df.format(new Date()) + "] " + s + "\n"));
    }

    private void handleClient(Socket s) {
        try {
            s.setSoTimeout(15000);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "ISO-8859-1"));
            String line = reader.readLine();
            if (line == null) { s.close(); return; }
            String[] parts = line.split(" ");
            if (parts.length < 2) { s.close(); return; }
            String method = parts[0];
            String uri = parts[1];
            log(method + " " + uri);

            // 读 header
            int contentLength = 0;
            String header;
            while ((header = reader.readLine()) != null && !header.isEmpty()) {
                if (header.toLowerCase().startsWith("content-length:"))
                    contentLength = Integer.parseInt(header.substring(15).trim());
            }

            // 解析 query
            String path = uri, query = "";
            int q = uri.indexOf('?');
            if (q >= 0) { path = uri.substring(0, q); query = uri.substring(q + 1); }
            String pwd = param(query, "pwd");
            String rawP = param(query, "p");
            String p = rawP.isEmpty() ? "/sdcard" : URLDecoder.decode(rawP, "UTF-8");
            File target = new File(p);

            if (!pwd.equals(getPwd())) {
                sendText(out, 403, "密码错误");
            } else if ("/upload".equals(path) && method.equals("POST")) {
                handleUpload(in, out, contentLength, target);
            } else if ("/delete".equals(path)) {
                boolean ok = FileOps.moveToRecycleBin(target);
                sendText(out, 200, ok ? "已删除到回收站" : "删除失败");
            } else if ("/download".equals(path)) {
                handleDownload(out, target);
            } else {
                handleBrowse(out, target, pwd);
            }
            out.flush();
            s.close();
        } catch (Exception e) {
            log("错误: " + e.getMessage());
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private String param(String query, String key) {
        if (query.isEmpty()) return "";
        for (String kv : query.split("&")) {
            if (kv.startsWith(key + "=")) return kv.substring(key.length() + 1);
        }
        return "";
    }

    private void handleBrowse(OutputStream out, File dir, String pwd) throws IOException {
        if (!dir.exists() || !dir.isDirectory()) { sendText(out, 404, "目录不存在"); return; }
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html><head><meta charset='utf-8'><title>文件管理</title>")
                .append("<meta name='viewport' content='width=device-width,initial-scale=1'><style>")
                .append("body{font-family:sans-serif;margin:16px;background:#fafafa;color:#222}")
                .append("a{color:#1976D2;text-decoration:none}h2{font-size:18px}")
                .append(".row{padding:10px;background:#fff;margin:4px 0;border-radius:8px;display:flex;justify-content:space-between}")
                .append(".del{color:#c62828}input{padding:8px;border:1px solid #ccc;border-radius:6px}")
                .append("button{padding:8px 12px;background:#1976D2;color:#fff;border:0;border-radius:6px}</style></head><body>")
                .append("<h2>📁 ").append(dir.getAbsolutePath()).append("</h2>");
        File parent = dir.getParentFile();
        if (parent != null) h.append("<div class='row'><a href='/?pwd=").append(pwd).append("&p=")
                .append(URLEncoder.encode(parent.getAbsolutePath(), "UTF-8")).append("'>⬆ 上级目录</a></div>");
        File[] files = dir.listFiles();
        if (files != null) {
            java.util.Arrays.sort(files, (a, b) -> {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            });
            for (File f : files) {
                String enc = URLEncoder.encode(f.getAbsolutePath(), "UTF-8");
                h.append("<div class='row'><a href='/?pwd=").append(pwd).append("&p=").append(enc).append("'>")
                        .append(f.isDirectory() ? "📁 " : "📄 ").append(f.getName()).append("</a><span>");
                if (!f.isDirectory()) h.append("<a href='/download?pwd=").append(pwd).append("&p=").append(enc).append("'>下载</a> ");
                h.append("<a class='del' href='/delete?pwd=").append(pwd).append("&p=").append(enc)
                        .append("' onclick='return confirm(\"删除?\")'>删除</a></span></div>");
            }
        }
        h.append("<h2>上传文件</h2><form action='/upload?pwd=").append(pwd).append("&p=")
                .append(URLEncoder.encode(dir.getAbsolutePath(), "UTF-8"))
                .append("' method='POST' enctype='multipart/form-data'><input type='file' name='file'><button type='submit'>上传</button></form>")
                .append("</body></html>");
        sendHtml(out, 200, h.toString());
    }

    private void handleDownload(OutputStream out, File file) throws IOException {
        if (!file.exists() || !file.isFile()) { sendText(out, 404, "文件不存在"); return; }
        byte[] body = new byte[(int) file.length()];
        try (InputStream in = new FileInputStream(file)) {
            int off = 0, n;
            while (off < body.length && (n = in.read(body, off, body.length - off)) > 0) off += n;
        }
        String header = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n"
                + "Content-Disposition: attachment; filename=\"" + URLEncoder.encode(file.getName(), "UTF-8") + "\"\r\n"
                + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        out.write(header.getBytes("UTF-8"));
        out.write(body);
    }

    private void handleUpload(InputStream in, OutputStream out, int len, File dir) throws IOException {
        byte[] body = new byte[len];
        int off = 0, n;
        while (off < len && (n = in.read(body, off, len - off)) > 0) off += n;
        String str = new String(body, "ISO-8859-1");
        int fnIdx = str.indexOf("filename=\"");
        if (fnIdx < 0) { sendText(out, 400, "未找到文件"); return; }
        int fnEnd = str.indexOf("\"", fnIdx + 10);
        String name = new String(str.substring(fnIdx + 10, fnEnd).getBytes("ISO-8859-1"), "UTF-8");
        name = new File(name).getName();
        int dataStart = str.indexOf("\r\n\r\n", fnEnd) + 4;
        int dataEnd = str.lastIndexOf("\r\n--");
        if (dataEnd <= dataStart) dataEnd = body.length;
        File dest = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(dest)) {
            fos.write(body, dataStart, dataEnd - dataStart);
        }
        log("上传: " + dest.getAbsolutePath());
        sendText(out, 200, "上传成功: " + name);
    }

    private void sendText(OutputStream out, int code, String msg) throws IOException {
        sendHtml(out, code, "<html><body>" + msg + "</body></html>");
    }

    private void sendHtml(OutputStream out, int code, String html) throws IOException {
        byte[] b = html.getBytes("UTF-8");
        String reason = code == 200 ? "OK" : (code == 403 ? "Forbidden" : (code == 404 ? "Not Found" : "Error"));
        String header = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\nConnection: close\r\n\r\n";
        out.write(header.getBytes("ISO-8859-1"));
        out.write(b);
    }

    @Override
    protected void onDestroy() {
        stopServer();
        if (ftpServer != null) ftpServer.stop();
        pool.shutdownNow();
        super.onDestroy();
    }
}

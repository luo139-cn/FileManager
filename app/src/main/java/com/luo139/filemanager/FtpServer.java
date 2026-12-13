package com.luo139.filemanager;

import android.net.wifi.WifiManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 极简 FTP 服务端（被动模式），端口 2121。
 * 支持命令：USER PASS PWD CWD CDUP LIST NLST RETR STOR DELE MKD RMD TYPE PASV QUIT
 * 认证：任意用户名 + 远程管理密码（与 HTTP 共用）。
 */
public class FtpServer {

    private static final int PORT = 2121;
    private static final int PASV_MIN = 30000, PASV_MAX = 30100;
    private final android.content.Context ctx;
    private final Callback cb;
    private ServerSocket server;
    private Thread acceptThread;
    private volatile boolean running = false;
    private final java.util.concurrent.ExecutorService pool =
            java.util.concurrent.Executors.newCachedThreadPool();
    private final SimpleDateFormat df = new SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault());

    public interface Callback {
        void log(String s);
        String password();
    }

    public FtpServer(android.content.Context ctx, Callback cb) {
        this.ctx = ctx;
        this.cb = cb;
    }

    public boolean isRunning() { return running; }

    public void start() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new java.net.InetSocketAddress(PORT));
        running = true;
        acceptThread = new Thread(() -> {
            while (running) {
                try {
                    Socket s = server.accept();
                    pool.execute(() -> new Session(s).run());
                } catch (IOException e) {
                    if (running) cb.log("FTP accept: " + e.getMessage());
                }
            }
        }, "ftp-accept");
        acceptThread.start();
        cb.log("FTP 服务已启动 :" + PORT);
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        pool.shutdownNow();
        cb.log("FTP 服务已停止");
    }

    private String ip() {
        WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(android.content.Context.WIFI_SERVICE);
        if (wm != null && wm.getConnectionInfo() != null) {
            int i = wm.getConnectionInfo().getIpAddress();
            if (i != 0) return String.format(Locale.getDefault(), "%d.%d.%d.%d",
                    i & 0xff, (i >> 8) & 0xff, (i >> 16) & 0xff, (i >> 24) & 0xff);
        }
        return "127.0.0.1";
    }

    private class Session {
        private final Socket control;
        private BufferedReader reader;
        private OutputStream out;
        private File cwd = new File("/sdcard");
        private boolean loggedIn = false;
        private ServerSocket pasvServer;
        private String renameFrom = null;

        Session(Socket s) { this.control = s; }

        void run() {
            try {
                control.setSoTimeout(120000);
                reader = new BufferedReader(new InputStreamReader(control.getInputStream(), "UTF-8"));
                out = control.getOutputStream();
                reply(220, "FileManager FTP Ready");
                String line;
                while (running && (line = reader.readLine()) != null) {
                    int sp = line.indexOf(' ');
                    String cmd = (sp < 0 ? line : line.substring(0, sp)).toUpperCase(Locale.getDefault());
                    String arg = sp < 0 ? "" : line.substring(sp + 1).trim();
                    cb.log("FTP " + cmd + (arg.isEmpty() ? "" : " " + arg));
                    try {
                        handle(cmd, arg);
                    } catch (Exception e) {
                        cb.log("FTP 错误 " + cmd + ": " + e.getMessage());
                        reply(550, "Error: " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                // 客户端断开属正常
            } finally {
                closeQuietly();
            }
        }

        private void handle(String cmd, String arg) throws IOException {
            switch (cmd) {
                case "USER":
                    reply(331, "Password required");
                    break;
                case "PASS":
                    if (cb.password() != null && arg.equals(cb.password())) {
                        loggedIn = true;
                        reply(230, "Login successful");
                    } else {
                        reply(530, "Login incorrect");
                    }
                    break;
                case "PWD":
                    if (!check()) return;
                    reply(257, "\"" + cwd.getAbsolutePath() + "\" is current directory");
                    break;
                case "CWD":
                case "XCWD":
                    if (!check()) return;
                    File d = resolve(arg);
                    if (d != null && d.isDirectory()) { cwd = d; reply(250, "Directory changed"); }
                    else reply(550, "No such directory");
                    break;
                case "CDUP":
                case "XCUP":
                    if (!check()) return;
                    if (cwd.getParentFile() != null) cwd = cwd.getParentFile();
                    reply(250, "Directory changed");
                    break;
                case "TYPE":
                    reply(200, "Type set to " + arg);
                    break;
                case "SYST":
                    reply(215, "UNIX Type: L8");
                    break;
                case "FEAT":
                    reply(211, "PASV supported");
                    break;
                case "NOOP":
                    reply(200, "OK");
                    break;
                case "PASV":
                    if (!check()) return;
                    openPasv();
                    break;
                case "LIST":
                case "NLST":
                    if (!check()) return;
                    doList(cmd.equals("NLST"));
                    break;
                case "RETR":
                    if (!check()) return;
                    doRetrieve(resolve(arg));
                    break;
                case "STOR":
                    if (!check()) return;
                    doStore(resolve(arg));
                    break;
                case "DELE":
                    if (!check()) return;
                    File del = resolve(arg);
                    if (del != null && del.isFile() && FileOps.moveToRecycleBin(del)) reply(250, "Deleted to recycle bin");
                    else reply(550, "Delete failed");
                    break;
                case "MKD":
                case "XMKD":
                    if (!check()) return;
                    File mk = resolve(arg);
                    if (mk != null && mk.mkdirs()) reply(257, "Directory created");
                    else reply(550, "Create failed");
                    break;
                case "RMD":
                case "XRMD":
                    if (!check()) return;
                    File rm = resolve(arg);
                    if (rm != null && rm.isDirectory() && rm.delete()) reply(250, "Directory removed");
                    else reply(550, "Remove failed");
                    break;
                case "RNFR":
                    renameFrom = arg;
                    reply(350, "Ready for RNTO");
                    break;
                case "RNTO":
                    File src = resolve(renameFrom == null ? "" : renameFrom);
                    File dst = resolve(arg);
                    if (src != null && dst != null && src.renameTo(dst)) reply(250, "Renamed");
                    else reply(550, "Rename failed");
                    renameFrom = null;
                    break;
                case "QUIT":
                    reply(221, "Goodbye");
                    running = false;
                    break;
                default:
                    reply(502, "Command not implemented");
            }
        }

        private boolean check() throws IOException {
            if (!loggedIn) { reply(530, "Not logged in"); return false; }
            return true;
        }

        private File resolve(String arg) {
            if (arg == null || arg.isEmpty() || arg.equals("/")) return cwd;
            if (arg.startsWith("/")) return new File(arg);
            return new File(cwd, arg);
        }

        private void openPasv() throws IOException {
            for (int p = PASV_MIN; p <= PASV_MAX; p++) {
                try {
                    pasvServer = new ServerSocket();
                    pasvServer.setReuseAddress(true);
                    pasvServer.bind(new java.net.InetSocketAddress(p));
                    String ip = ip().replace('.', ',');
                    reply(227, "Entering Passive Mode (" + ip + "," + (p / 256) + "," + (p % 256) + ")");
                    return;
                } catch (IOException ignored) { }
            }
            reply(425, "Can't open passive connection");
        }

        private Socket acceptPasv() throws IOException {
            if (pasvServer == null) throw new IOException("No PASV");
            Socket s = pasvServer.accept();
            pasvServer.close();
            pasvServer = null;
            return s;
        }

        private void doList(boolean namesOnly) throws IOException {
            reply(150, "Opening data connection");
            File[] files = cwd.listFiles();
            if (files == null) files = new File[0];
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder sb = new StringBuilder();
            for (File f : files) {
                if (namesOnly) {
                    sb.append(f.getName()).append("\r\n");
                } else {
                    String perm = f.isDirectory() ? "drwxr-xr-x" : "-rw-r--r--";
                    sb.append(perm).append(" 1 owner group ")
                            .append(String.format("%12d", f.length())).append(" ")
                            .append(df.format(new Date(f.lastModified()))).append(" ")
                            .append(f.getName()).append("\r\n");
                }
            }
            try (Socket ds = acceptPasv(); OutputStream dos = ds.getOutputStream()) {
                dos.write(sb.toString().getBytes("UTF-8"));
            }
            reply(226, "Transfer complete");
        }

        private void doRetrieve(File file) throws IOException {
            if (file == null || !file.isFile()) { reply(550, "File not found"); return; }
            reply(150, "Opening data connection");
            try (Socket ds = acceptPasv(); OutputStream dos = ds.getOutputStream();
                 FileInputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) dos.write(buf, 0, n);
            }
            reply(226, "Transfer complete");
        }

        private void doStore(File file) throws IOException {
            if (file == null) { reply(550, "Invalid path"); return; }
            reply(150, "Opening data connection");
            try (Socket ds = acceptPasv(); java.io.InputStream in = ds.getInputStream();
                 FileOutputStream fos = new FileOutputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            cb.log("FTP 上传: " + file.getAbsolutePath());
            reply(226, "Transfer complete");
        }

        private void reply(int code, String msg) throws IOException {
            String line = code + " " + msg + "\r\n";
            out.write(line.getBytes("UTF-8"));
            out.flush();
        }

        private void closeQuietly() {
            try { if (pasvServer != null) pasvServer.close(); } catch (Exception ignored) {}
            try { control.close(); } catch (Exception ignored) {}
        }
    }
}

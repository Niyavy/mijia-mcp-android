package com.mijia.mcp;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;


/**
 * 管理原生 mijia-headless 进程。
 *
 * 可执行文件以 lib/arm64-v8a/libmijiaexec.so 打进 APK，安装后位于
 * nativeLibraryDir —— 该目录下的文件允许被 App 直接 exec（不受 Android 10+
 * 对 App 数据目录的 W^X 限制），因此无需 root 即可运行。
 * 若设备已 root，直接 exec 失败时会自动回退到 su 方式启动。
 */
public final class Deployer {
    private static final String TAG = "MijiaDeployer";
    public static final String MODE_APP = "app";
    public static final String MODE_ROOT = "root";
    public static final String MODE_FAILED = "failed";

    private static final Object LOCK = new Object();
    private static Process proc;
    private static String mode = "";

    private Deployer() {
    }

    static File dataDir(Context c) {
        return new File(c.getFilesDir(), "mijia-headless");
    }

    static File logFile(Context c) {
        return new File(dataDir(c), "run.log");
    }

    public static String mode() {
        return mode;
    }

    static String binPath(Context c) {
        return c.getApplicationInfo().nativeLibraryDir + "/libmijiaexec.so";
    }

    static boolean listening(int port) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", port), 1200);
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * 服务是否可用。手机系统（HyperOS/MIUI）可能会冻结后台进程：被冻结时端口仍然
     * 在监听、TCP 也能建连，只是没有响应。因此优先相信子进程句柄，其次才探测端口，
     * 绝不能因为一次探测超时就把还在跑的服务杀掉。
     */
    public static boolean alive(Context c) {
        if (proc != null) {
            try {
                if (proc.isAlive()) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
            proc = null;
        }
        return listening(Prefs.controlPort(c));
    }

    public static void start(Context c) {
        synchronized (LOCK) {
            if (alive(c)) {
                if (mode.isEmpty()) {
                    mode = MODE_APP;
                }
                return;
            }
            // 端口还占着但句柄丢了：给它一点时间，避免误杀刚起来的实例。
            if (waitPort(c, 2500)) {
                if (mode.isEmpty()) {
                    mode = MODE_APP;
                }
                return;
            }
            stopLocked(c);

            File dir = dataDir(c);
            if (!dir.exists() && !dir.mkdirs()) {
                mode = MODE_FAILED;
                return;
            }
            rotateLog(c);
            Map<String, String> env = buildEnv(c);
            String bin = binPath(c);
            File exe = new File(bin);
            if (!exe.exists()) {
                logLine(c, "[deployer] 缺少可执行文件: " + bin);
                mode = MODE_FAILED;
                return;
            }

            try {
                proc = launchAsApp(c, bin, env);
                if (waitPort(c, 6000)) {
                    mode = MODE_APP;
                    logLine(c, "[deployer] started as app uid");
                    return;
                }
                logLine(c, "[deployer] app-uid start timed out");
                destroyQuietly();
            } catch (IOException e) {
                logLine(c, "[deployer] app-uid exec failed: " + e);
            }

            try {
                proc = launchAsRoot(c, bin, env);
                if (waitPort(c, 8000)) {
                    mode = MODE_ROOT;
                    logLine(c, "[deployer] started via su (root)");
                    return;
                }
                logLine(c, "[deployer] root start timed out");
                destroyQuietly();
            } catch (IOException e) {
                logLine(c, "[deployer] su exec failed: " + e);
            }
            mode = MODE_FAILED;
        }
    }

    public static void stop(Context c) {
        synchronized (LOCK) {
            stopLocked(c);
        }
    }

    private static void stopLocked(Context c) {
        destroyQuietly();
        killStrays();
        mode = "";
    }

    private static void destroyQuietly() {
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Throwable ignored) {
            }
            proc = null;
        }
    }

    /** 杀掉残留的同名进程（仅本 App UID 可读，root 启动的需 root 才能结束）。 */
    private static void killStrays() {
        File[] entries = new File("/proc").listFiles();
        if (entries == null) {
            return;
        }
        int self = android.os.Process.myPid();
        for (File entry : entries) {
            String name = entry.getName();
            if (name.isEmpty() || !Character.isDigit(name.charAt(0))) {
                continue;
            }
            int pid;
            try {
                pid = Integer.parseInt(name);
            } catch (NumberFormatException e) {
                continue;
            }
            if (pid == self) {
                continue;
            }
            String cmdline = readCmdline(pid);
            if (cmdline != null && cmdline.contains("libmijiaexec.so")) {
                try {
                    android.os.Process.sendSignal(pid, 9);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String readCmdline(int pid) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile("/proc/" + pid + "/cmdline", "r");
            byte[] buf = new byte[512];
            int n = raf.read(buf);
            if (n <= 0) {
                return null;
            }
            return new String(buf, 0, n).replace('\0', ' ');
        } catch (Throwable e) {
            return null;
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static Process launchAsApp(Context c, String bin, Map<String, String> env) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(bin);
        pb.directory(dataDir(c));
        pb.environment().clear();
        pb.environment().putAll(env);
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile(c)));
        return pb.start();
    }

    private static Process launchAsRoot(Context c, String bin, Map<String, String> env) throws IOException {
        StringBuilder script = new StringBuilder();
        script.append("cd ").append(quote(dataDir(c).getAbsolutePath())).append(" && ");
        for (Map.Entry<String, String> e : env.entrySet()) {
            script.append("export ").append(e.getKey()).append('=').append(quote(e.getValue())).append("; ");
        }
        script.append("exec ").append(quote(bin))
                .append(" >> ").append(quote(logFile(c).getAbsolutePath())).append(" 2>&1");
        return new ProcessBuilder("su", "-c", script.toString()).start();
    }

    private static Map<String, String> buildEnv(Context c) {
        File dir = dataDir(c);
        Map<String, String> env = new HashMap<String, String>();
        String port = String.valueOf(Prefs.port(c));
        String control = String.valueOf(Prefs.controlPort(c));
        env.put("MIJIA_DATA_DIR", dir.getAbsolutePath());
        env.put("HOME", dir.getAbsolutePath());
        env.put("TMPDIR", dir.getAbsolutePath());
        env.put("XDG_DATA_HOME", new File(dir, "xdg").getAbsolutePath());
        env.put("XDG_CACHE_HOME", new File(dir, "cache").getAbsolutePath());
        env.put("MIJIA_MCP_PORT", port);
        env.put("MIJIA_BIND_ADDR", Prefs.mcpBindHost(c) + ":" + port);
        env.put("MIJIA_ALLOW_LAN", Prefs.allowLan(c) ? "1" : "0");
        env.put("MIJIA_CONTROL_PORT", control);
        env.put("MIJIA_CONTROL_BIND", "127.0.0.1:" + control);
        env.put("MIJIA_BEARER_KEY", Prefs.bearer(c));
        env.put("MIJIA_NO_AUTH", Prefs.noAuth(c) ? "1" : "0");
        env.put("MIJIA_DISABLED_TOOLS", Prefs.disabledToolsCsv(c));
        env.put("RUST_BACKTRACE", "1");
        return env;
    }

    private static boolean waitPort(Context c, int timeoutMs) {
        int waited = 0;
        int port = Prefs.controlPort(c);
        while (waited < timeoutMs) {
            if (listening(port)) {
                return true;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            waited += 200;
        }
        return listening(port);
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** 日志超过 1MB 时滚动一次，避免无限增长。 */
    private static void rotateLog(Context c) {
        File log = logFile(c);
        if (log.exists() && log.length() > 1024 * 1024) {
            File old = new File(log.getParentFile(), "run.log.1");
            if (old.exists()) {
                old.delete();
            }
            log.renameTo(old);
        }
    }

    /** 读取全部运行日志（含轮转的历史文件），按时间正序返回。 */
    public static String readAllLogs(Context c) {
        StringBuilder sb = new StringBuilder();
        File old = new File(dataDir(c), "run.log.1");
        File cur = logFile(c);
        appendFile(sb, old);
        appendFile(sb, cur);
        return sb.toString();
    }

    private static void appendFile(StringBuilder sb, File file) {
        if (!file.exists()) return;
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(new java.io.FileInputStream(file), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 清空日志：就地截断 run.log（保留原生进程持有的文件描述符），并删除轮转备份。
     * 不能直接删除 run.log，否则原生进程仍向已删除的 inode 写入，新日志会丢失。
     */
    public static void clearLogs(Context c) {
        synchronized (LOCK) {
            try {
                File cur = logFile(c);
                if (cur.exists()) {
                    try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(cur, "rw")) {
                        raf.setLength(0);
                    }
                }
                File old = new File(dataDir(c), "run.log.1");
                if (old.exists()) old.delete();
            } catch (Throwable t) {
                Log.w(TAG, "clearLogs", t);
            }
        }
    }

    static void logLine(Context c, String line) {
        try {
            File log = logFile(c);
            File parent = log.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            FileOutputStream fos = new FileOutputStream(log, true);
            fos.write((line + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Throwable t) {
            Log.w(TAG, "logLine", t);
        }
    }
}

package com.mijia.mcp;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 管理打进 APK 的原生 mijia-headless 进程。
 *
 * <p>所有启动、停止和重启都经过同一把锁。运行模式和 PID 写入应用私有目录，
 * 这样应用进程重建后仍能用正确的权限停止上一次启动的原生进程。</p>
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

    private static File credentialsDir(Context c) {
        return new File(dataDir(c), "credentials");
    }

    private static File logFile(Context c) {
        return new File(dataDir(c), "run.log");
    }

    private static File bearerFile(Context c) {
        return new File(credentialsDir(c), "bearer");
    }

    private static File controlTokenFile(Context c) {
        return new File(credentialsDir(c), "control-token");
    }

    private static File pidFile(Context c) {
        return new File(dataDir(c), "runtime.pid");
    }

    private static File modeFile(Context c) {
        return new File(dataDir(c), "runtime.mode");
    }

    public static String mode(Context c) {
        if (!mode.isEmpty()) {
            return mode;
        }
        String stored = readText(modeFile(c));
        return stored == null ? "" : stored.trim();
    }

    static String binPath(Context c) {
        return c.getApplicationInfo().nativeLibraryDir + "/libmijiaexec.so";
    }

    static boolean listening(int port) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 1200);
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * 是否有本应用启动的原生进程正在运行。
     *
     * <p>只看控制端口有没有人应答，会把占用同一端口的其他应用误判成“已在运行”；
     * 因此改为核对启动时记录的 PID，并要求该进程确实在跑 libmijiaexec.so。</p>
     */
    public static boolean alive(Context c) {
        int pid = readPid(c);
        if (pid <= 0) {
            return false;
        }
        if (!new File("/proc/" + pid).exists()) {
            return false;
        }
        String cmdline = readText(new File("/proc/" + pid + "/cmdline"));
        return cmdline == null || cmdline.contains("libmijiaexec.so");
    }

    public static void start(Context c) {
        synchronized (LOCK) {
            startLocked(c);
        }
    }

    public static void restart(Context c) {
        synchronized (LOCK) {
            stopLocked(c);
            if (alive(c) || listening(Prefs.controlPort(c))) {
                mode = MODE_FAILED;
                setRuntime(c, MODE_FAILED, -1);
                logLine(c, "[deployer] restart failed: control port is still in use");
                return;
            }
            startLocked(c);
        }
    }

    private static void startLocked(Context c) {
        if (alive(c)) {
            return;
        }
        if (listening(Prefs.controlPort(c))) {
            mode = MODE_FAILED;
            clearRuntime(c);
            logLine(c, "[deployer] control port " + Prefs.controlPort(c) + " is used by another process");
            return;
        }
        stopLocked(c);

        File dir = dataDir(c);
        if (!dir.exists() && !dir.mkdirs()) {
            mode = MODE_FAILED;
            logLine(c, "[deployer] 无法创建数据目录: " + dir);
            return;
        }
        try {
            writePrivateFile(bearerFile(c), Prefs.bearer(c));
            writePrivateFile(controlTokenFile(c), Prefs.controlToken(c));
        } catch (IOException e) {
            mode = MODE_FAILED;
            logLine(c, "[deployer] 无法写入私有凭据: " + e);
            return;
        }

        rotateLog(c);
        Map<String, String> env = buildEnv(c);
        String bin = binPath(c);
        if (!new File(bin).exists()) {
            mode = MODE_FAILED;
            logLine(c, "[deployer] 缺少可执行文件: " + bin);
            return;
        }

        try {
            proc = launchAsApp(c, bin, env);
            if (waitPort(c, 6000)) {
                setRuntime(c, MODE_APP, readPid(c));
                logLine(c, "[deployer] started as app uid");
                return;
            }
            logLine(c, "[deployer] app-uid start timed out");
            destroyQuietly();
        } catch (IOException e) {
            logLine(c, "[deployer] app-uid exec failed: " + e);
        }

        if (Prefs.rootEnabled(c)) {
            try {
                proc = launchAsRoot(c, bin, env);
                if (waitPort(c, 8000)) {
                    setRuntime(c, MODE_ROOT, readPid(c));
                    logLine(c, "[deployer] started via su (root)");
                    return;
                }
                logLine(c, "[deployer] root start timed out");
                destroyQuietly();
            } catch (IOException e) {
                logLine(c, "[deployer] su exec failed: " + e);
            }
        } else {
            logLine(c, "[deployer] app-uid launch failed; root fallback is disabled");
        }
        mode = MODE_FAILED;
        clearRuntime(c);
    }

    public static void stop(Context c) {
        synchronized (LOCK) {
            stopLocked(c);
        }
    }

    private static void stopLocked(Context c) {
        String previousMode = mode(c);
        int pid = readPid(c);

        destroyQuietly();
        if (pid > 0) {
            if (MODE_ROOT.equals(previousMode) && Prefs.rootEnabled(c)) {
                signalAsRoot(c, pid);
            } else {
                try {
                    android.os.Process.sendSignal(pid, 9);
                } catch (Throwable ignored) {
                }
            }
        }
        waitPortClosed(c, 2000);
        mode = "";
        clearRuntime(c);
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

    private static void signalAsRoot(Context c, int pid) {
        try {
            Process process = new ProcessBuilder("su", "-c", "kill -9 " + pid)
                    .redirectErrorStream(true)
                    .start();
            process.waitFor();
        } catch (Throwable e) {
            logLine(c, "[deployer] root stop failed: " + e);
        }
    }

    private static Process launchAsApp(Context c, String bin, Map<String, String> env) throws IOException {
        String script = "echo $$ > " + quote(pidFile(c).getAbsolutePath())
                + "; exec " + quote(bin);
        ProcessBuilder builder = new ProcessBuilder("/system/bin/sh", "-c", script);
        builder.directory(dataDir(c));
        builder.environment().clear();
        builder.environment().putAll(env);
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile(c)));
        return builder.start();
    }

    private static Process launchAsRoot(Context c, String bin, Map<String, String> env) throws IOException {
        StringBuilder script = new StringBuilder();
        script.append("cd ").append(quote(dataDir(c).getAbsolutePath())).append(" && ");
        for (Map.Entry<String, String> entry : env.entrySet()) {
            script.append("export ").append(entry.getKey()).append('=')
                    .append(quote(entry.getValue())).append("; ");
        }
        script.append("echo $$ > ").append(quote(pidFile(c).getAbsolutePath())).append("; ");
        script.append("exec ").append(quote(bin))
                .append(" >> ").append(quote(logFile(c).getAbsolutePath())).append(" 2>&1");
        return new ProcessBuilder("su", "-c", script.toString()).start();
    }

    private static Map<String, String> buildEnv(Context c) {
        File dir = dataDir(c);
        Map<String, String> env = new HashMap<>();
        env.put("MIJIA_DATA_DIR", dir.getAbsolutePath());
        env.put("HOME", dir.getAbsolutePath());
        env.put("TMPDIR", dir.getAbsolutePath());
        env.put("XDG_DATA_HOME", new File(dir, "xdg").getAbsolutePath());
        env.put("XDG_CACHE_HOME", new File(dir, "cache").getAbsolutePath());
        env.put("MIJIA_MCP_PORT", String.valueOf(Prefs.port(c)));
        env.put("MIJIA_BIND_ADDR", Prefs.mcpBindHost(c) + ":" + Prefs.port(c));
        env.put("MIJIA_ALLOW_LAN", Prefs.allowLan(c) ? "1" : "0");
        env.put("MIJIA_CONTROL_PORT", String.valueOf(Prefs.controlPort(c)));
        env.put("MIJIA_CONTROL_BIND", "127.0.0.1:" + Prefs.controlPort(c));
        env.put("MIJIA_BEARER_FILE", bearerFile(c).getAbsolutePath());
        env.put("MIJIA_CONTROL_TOKEN_FILE", controlTokenFile(c).getAbsolutePath());
        env.put("MIJIA_NO_AUTH", Prefs.noAuth(c) ? "1" : "0");
        env.put("MIJIA_DISABLED_TOOLS", Prefs.disabledToolsCsv(c));
        return env;
    }

    private static void writePrivateFile(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("无法创建凭据目录");
        }
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        file.setReadable(false, false);
        file.setWritable(false, false);
        file.setExecutable(false, false);
        file.setReadable(true, true);
        file.setWritable(true, true);
    }

    private static boolean waitPort(Context c, int timeoutMs) {
        int port = Prefs.controlPort(c);
        int waited = 0;
        while (waited < timeoutMs) {
            if (listening(port)) {
                return true;
            }
            if (!sleep(200)) {
                return false;
            }
            waited += 200;
        }
        return listening(port);
    }

    private static void waitPortClosed(Context c, int timeoutMs) {
        int port = Prefs.controlPort(c);
        int waited = 0;
        while (waited < timeoutMs && listening(port)) {
            if (!sleep(100)) {
                return;
            }
            waited += 100;
        }
    }

    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void setRuntime(Context c, String value, int pid) {
        mode = value;
        try {
            writePlainFile(modeFile(c), value);
            writePlainFile(pidFile(c), String.valueOf(pid));
        } catch (IOException e) {
            Log.w(TAG, "persist runtime", e);
        }
    }

    private static void clearRuntime(Context c) {
        modeFile(c).delete();
        pidFile(c).delete();
    }

    private static int readPid(Context c) {
        String value = readText(pidFile(c));
        if (value == null) {
            return -1;
        }
        try {
            int pid = Integer.parseInt(value.trim());
            return pid > 0 ? pid : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void writePlainFile(File file, String value) throws IOException {
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            output.write(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String readText(File file) {
        if (!file.exists()) {
            return null;
        }
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), 4096)];
            int count = input.read(data);
            return count <= 0 ? "" : new String(data, 0, count, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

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

    public static String readAllLogs(Context c) {
        StringBuilder builder = new StringBuilder();
        appendFile(builder, new File(dataDir(c), "run.log.1"));
        appendFile(builder, logFile(c));
        return builder.toString();
    }

    private static void appendFile(StringBuilder builder, File file) {
        if (!file.exists()) {
            return;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * 就地截断 run.log，保留原生进程已经打开的文件描述符。
     */
    public static void clearLogs(Context c) {
        synchronized (LOCK) {
            try {
                File current = logFile(c);
                if (current.exists()) {
                    try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(current, "rw")) {
                        raf.setLength(0);
                    }
                }
                File old = new File(dataDir(c), "run.log.1");
                if (old.exists()) {
                    old.delete();
                }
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
            try (FileOutputStream output = new FileOutputStream(log, true)) {
                output.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            Log.w(TAG, "logLine", t);
        }
    }
}

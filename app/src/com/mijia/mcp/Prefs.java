package com.mijia.mcp;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/** 运行配置（端口、Bearer、局域网、自启和运行偏好）。 */
public final class Prefs {
    private static final String FILE = "mijia_cfg";
    public static final int DEFAULT_PORT = 8765;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65534;

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static int port(Context c) {
        int value = sp(c).getInt("port", DEFAULT_PORT);
        return value >= MIN_PORT && value <= MAX_PORT ? value : DEFAULT_PORT;
    }

    public static int controlPort(Context c) {
        return port(c) + 1;
    }

    public static String bindHost(Context c) {
        String value = sp(c).getString("bind", "127.0.0.1");
        return value == null || value.trim().isEmpty() ? "127.0.0.1" : value.trim();
    }

    public static String mcpBindHost(Context c) {
        return allowLan(c) && !noAuth(c) ? bindHost(c) : "127.0.0.1";
    }

    public static boolean allowLan(Context c) {
        return sp(c).getBoolean("allow_lan", false);
    }

    /**
     * Bearer 首次访问时生成并持久化。
     * 即使开启免鉴权模式也保留内部密钥，便于随时切回鉴权模式。
     */
    public static String bearer(Context c) {
        String v = sp(c).getString("bearer", null);
        if (v == null || v.trim().isEmpty()) {
            v = newBearer();
            sp(c).edit().putString("bearer", v).apply();
        }
        return v;
    }

    public static String newBearer() {
        return (UUID.randomUUID().toString() + UUID.randomUUID().toString()).replace("-", "");
    }

    /** 本机控制 API 的进程级令牌，不通过命令行或环境变量传给原生进程。 */
    public static String controlToken(Context c) {
        String value = sp(c).getString("control_token", null);
        if (value == null || value.trim().isEmpty()) {
            value = newBearer();
            sp(c).edit().putString("control_token", value).apply();
        }
        return value;
    }

    /** 免鉴权模式：MCP 端点不再校验 Authorization 头。 */
    public static boolean noAuth(Context c) {
        return sp(c).getBoolean("no_auth", false);
    }

    public static void setNoAuth(Context c, boolean v) {
        sp(c).edit().putBoolean("no_auth", v).apply();
    }

    public static void save(Context c, int port, String host, String bearer, boolean allowLan,
                            boolean noAuth) {
        boolean effectiveLan = allowLan && !noAuth;
        sp(c).edit()
                .putInt("port", port)
                .putString("bind", effectiveLan ? host : "127.0.0.1")
                .putString("bearer", bearer)
                .putBoolean("allow_lan", effectiveLan)
                .putBoolean("no_auth", noAuth)
                .apply();
    }

    public static boolean autoCheckUpdates(Context c) {
        return sp(c).getBoolean("auto_check_updates", true);
    }

    public static void setAutoCheckUpdates(Context c, boolean v) {
        sp(c).edit().putBoolean("auto_check_updates", v).apply();
    }

    public static boolean autoStart(Context c) {
        return sp(c).getBoolean("autostart", true);
    }

    public static void setAutoStart(Context c, boolean v) {
        sp(c).edit().putBoolean("autostart", v).apply();
    }

    public static boolean rootEnabled(Context c) {
        return sp(c).getBoolean("root_enabled", false);
    }

    public static void setRootEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean("root_enabled", value).apply();
    }

    /**
     * 用户是否希望服务保持运行：点「停止」后置 false，
     * 避免进程重启、自启或保活看护把已手动停止的服务又拉起来。
     */
    public static boolean serviceWanted(Context c) {
        return sp(c).getBoolean("service_wanted", true);
    }

    public static void setServiceWanted(Context c, boolean v) {
        sp(c).edit().putBoolean("service_wanted", v).apply();
    }

    /** 是否从最近任务（后台卡片）中隐藏本应用，避免误划掉后台导致服务中断。 */
    public static boolean hideRecents(Context c) {
        return sp(c).getBoolean("hide_recents", false);
    }

    public static void setHideRecents(Context c, boolean v) {
        sp(c).edit().putBoolean("hide_recents", v).apply();
    }

    /** MCP 工具开关：保存被停用的工具名，空集合表示九个工具全部启用。 */
    public static java.util.Set<String> disabledTools(Context c) {
        java.util.Set<String> v = sp(c).getStringSet("disabled_tools", null);
        return v == null ? new java.util.HashSet<String>() : new java.util.HashSet<String>(v);
    }

    public static boolean toolEnabled(Context c, String name) {
        return !disabledTools(c).contains(name);
    }

    public static void setToolEnabled(Context c, String name, boolean enabled) {
        java.util.Set<String> v = disabledTools(c);
        if (enabled) {
            v.remove(name);
        } else {
            v.add(name);
        }
        sp(c).edit().putStringSet("disabled_tools", v).apply();
    }

    /** 逗号分隔的停用工具列表，经 MIJIA_DISABLED_TOOLS 下发给原生进程。 */
    public static String disabledToolsCsv(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String name : disabledTools(c)) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(name);
        }
        return sb.toString();
    }
}

package com.mijia.mcp;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/** 运行配置（端口 / Bearer / 局域网 / 自启动）。 */
public final class Prefs {
    private static final String FILE = "mijia_cfg";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static int port(Context c) {
        return sp(c).getInt("port", 8765);
    }

    public static int controlPort(Context c) {
        return port(c) + 1;
    }

    public static String bindHost(Context c) {
        String v = sp(c).getString("bind", "0.0.0.0");
        return v == null || v.trim().isEmpty() ? "0.0.0.0" : v.trim();
    }

    public static String mcpBindHost(Context c) {
        return allowLan(c) ? bindHost(c) : "127.0.0.1";
    }

    public static boolean allowLan(Context c) {
        return sp(c).getBoolean("allow_lan", true);
    }

    /**
     * Bearer 首次访问时生成并持久化，长度 24。
     * 即使开启免鉴权模式也保留内部密钥，便于随时切回鉴权模式。
     */
    public static String bearer(Context c) {
        String v = sp(c).getString("bearer", null);
        if (v == null || v.trim().isEmpty()) {
            v = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
            sp(c).edit().putString("bearer", v).apply();
        }
        return v;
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
        sp(c).edit()
                .putInt("port", port)
                .putString("bind", host)
                .putString("bearer", bearer)
                .putBoolean("allow_lan", allowLan)
                .putBoolean("no_auth", noAuth)
                .apply();
    }

    public static boolean autoStart(Context c) {
        return sp(c).getBoolean("autostart", true);
    }

    public static void setAutoStart(Context c, boolean v) {
        sp(c).edit().putBoolean("autostart", v).apply();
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

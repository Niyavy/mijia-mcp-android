package com.mijia.mcp;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 米家 MCP · Android 客户端。
 *
 * 页面结构（自上而下）：
 *   状态 → 登录 / 账号（二选一） → MCP 接入 → 高级设置（折叠）
 */
public class MainActivity extends android.app.Activity {
    private static final int C_BG = 0xFFF3F5F8;
    private static final int C_CARD = 0xFFFFFFFF;
    private static final int C_LINE = 0xFFE6EAF0;
    private static final int C_TEXT = 0xFF161E27;
    private static final int C_SUB = 0xFF77828F;
    private static final int C_ACCENT = 0xFF0AD2C7;
    private static final int C_ACCENT_DARK = 0xFF0C8B84;
    private static final int C_OK = 0xFF12B76A;
    private static final int C_SECONDARY = 0xFFF0F3F7;
    private static final int REQ_STORAGE = 43;

    /** MCP 工具：{工具名, 展示名, 用途说明}，数组顺序即界面顺序。 */
    private static final String[][] MCP_TOOLS = {
            {"miot_ask_assistant", "miot_ask_assistant · 云端助手",
                    "普通控制、读数、场景与自动化的主入口，设备匹配与执行交米家云端。"},
            {"get_assistant_task", "get_assistant_task · 任务查询",
                    "按 requestId 轮询未完成任务，或读取被截断的原任务分页。"},
            {"cancel_assistant_task", "cancel_assistant_task · 取消任务",
                    "停止本地等待并尽力取消复杂会话，不回滚已下发的设备动作。"},
            {"miot_list_devices", "miot_list_devices · 设备清单",
                    "只读：家庭与设备名称、型号、房间、在线概览，5 分钟缓存，可翻页。"},
            {"list_rooms", "list_rooms · 房间目录",
                    "只读：已选家庭的房间清单，可用 home_id 限定。"},
            {"get_room_devices", "get_room_devices · 房间设备",
                    "只读：指定房间内的设备目录字段，id 取自房间目录。"},
            {"get_status", "get_status · 连接状态",
                    "登录、助手授权、家庭选择与路由状态，排查时使用。"},
            {"tools_search", "tools_search · 工具检索",
                    "按关键词返回本机工具的真实参数 Schema。"},
            {"skills_manage", "skills_manage · 技能说明",
                    "只读设备协作技能与已选家庭上下文。"}
    };

    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView tvServiceState;
    private TextView tvServiceDetail;
    private TextView tvAccount;
    private TextView tvAssistant;

    private LinearLayout cardLogin;
    private LinearLayout cardAccount;
    private TextView tvAccountDetail;
    private TextView tvAssistantDetail;

    private TextView tvQrInfo;
    private ImageView ivQr;
    private Button btnGetQr;

    private TextView tvMcpUrl;
    private TextView tvBearer;

    private LinearLayout advancedBody;
    private Button advancedToggle;

    private EditText edPort;
    private EditText edBind;
    private EditText edBearer;
    private CheckBox cbNoAuth;
    private CheckBox cbLan;
    private CheckBox cbAuto;
    private TextView tvToolCount;
    private final java.util.List<CheckBox> toolChecks = new java.util.ArrayList<CheckBox>();

    private Bitmap qrBitmap;
    private TextView tvAccessibility;
    private String loginAttemptId;
    private long loginExpiresAt;
    private boolean pollInFlight;
    private boolean resumed;
    private boolean loggedIn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applySystemBars();
        buildUi();
        if (savedInstanceState != null) {
            loginAttemptId = savedInstanceState.getString("attempt");
            loginExpiresAt = savedInstanceState.getLong("expires");
        }
        MijiaService.start(this);
    }

    /**
     * 状态栏/导航栏与页面同色（沉浸式），并把图标改成深色，
     * 否则浅色背景上的白色图标会看不清。
     */
    private void applySystemBars() {
        android.view.Window window = getWindow();
        window.setStatusBarColor(C_BG);
        window.setNavigationBarColor(C_BG);

        android.view.View decor = window.getDecorView();
        int flags = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) {
            flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);

        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        refreshStatus();
        ui.removeCallbacks(refreshTimer);
        ui.postDelayed(refreshTimer, 5000);
        if (!TextUtils.isEmpty(loginAttemptId)) {
            ui.postDelayed(pollRunnable, 1200);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(tickRunnable);
        ui.removeCallbacks(pollRunnable);
        ui.removeCallbacks(refreshTimer);
        super.onPause();
    }

    /** 前台时每 3 秒刷新一次服务/账号状态，避免显示滞后。 */
    private final Runnable refreshTimer = new Runnable() {
        public void run() {
            if (!resumed) {
                return;
            }
            refreshStatus();
            ui.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("attempt", loginAttemptId);
        out.putLong("expires", loginExpiresAt);
    }

    // ------------------------------------------------------------------ 布局

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(C_BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, dp(20), pad, dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("米家 MCP");
        title.setTextSize(24f);
        title.setTextColor(C_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("扫码登录 · 云端设备控制 · MCP 服务");
        sub.setTextSize(12f);
        sub.setTextColor(C_SUB);
        sub.setPadding(0, dp(3), 0, dp(16));
        root.addView(sub);

        buildStatusCard(root);
        buildLoginCard(root);
        buildAccountCard(root);
        buildMcpCard(root);
        buildAdvancedCard(root);
        buildProjectLink(root);

        setContentView(scroll);
    }

    /** 底部参考项目链接（可点击，跳浏览器）。 */
    private void buildProjectLink(LinearLayout root) {
        final String url = "https://github.com/ALittlePandaMan/mijia-desktop";
        String text = "参考项目：" + url.replace("https://", "");
        android.text.SpannableString span = new android.text.SpannableString(text);
        int start = text.indexOf("github.com");
        span.setSpan(new android.text.style.URLSpan(url), start, text.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        TextView link = new TextView(this);
        link.setText(span);
        link.setTextSize(11.5f);
        link.setTextColor(C_SUB);
        link.setGravity(android.view.Gravity.CENTER);
        link.setPadding(dp(4), dp(12), dp(4), 0);
        link.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        link.setHighlightColor(0x330AD2C7);
        root.addView(link);
    }

    private void buildStatusCard(LinearLayout root) {
        LinearLayout card = card(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.addView(head);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(left, lp);

        tvServiceState = new TextView(this);
        tvServiceState.setTextSize(16f);
        tvServiceState.setTypeface(Typeface.DEFAULT_BOLD);
        tvServiceState.setTextColor(C_TEXT);
        tvServiceState.setText("检查中…");
        left.addView(tvServiceState);

        tvServiceDetail = new TextView(this);
        tvServiceDetail.setTextSize(12f);
        tvServiceDetail.setTextColor(C_SUB);
        tvServiceDetail.setPadding(0, dp(2), 0, 0);
        tvServiceDetail.setText("—");
        left.addView(tvServiceDetail);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(actions);
        actions.addView(button("启动", C_ACCENT, Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                MijiaService.start(MainActivity.this);
                ui.postDelayed(new Runnable() {
                    public void run() {
                        refreshStatus();
                    }
                }, 1500);
            }
        }, dp(64)));
        actions.addView(button("停止", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                MijiaService.stop(MainActivity.this);
                ui.postDelayed(new Runnable() {
                    public void run() {
                        refreshStatus();
                    }
                }, 900);
            }
        }, dp(64)));

        divider(card);

        tvAccount = text(card, "账号 · 未登录", 13f, C_TEXT);
        tvAssistant = text(card, "助手 · —", 12f, C_SUB);
    }

    private void buildLoginCard(LinearLayout root) {
        cardLogin = card(root);
        sectionTitle(cardLogin, "扫码登录");

        TextView hint = text(cardLogin,
                "用米家/扫一扫的相册识别本机二维码，或在另一台设备上对着本机屏幕扫码。",
                12f, C_SUB);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, dp(4));
        cardLogin.addView(row);

        btnGetQr = button("获取二维码", C_ACCENT, Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                requestQr();
            }
        }, 0);
        row.addView(btnGetQr, rowParams());
        row.addView(button("保存到相册", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                saveQrToGallery();
            }
        }, 0), rowParams());

        tvQrInfo = text(cardLogin, "尚未获取二维码", 12f, C_SUB);
        tvQrInfo.setPadding(0, dp(6), 0, 0);

        ivQr = new ImageView(this);
        ivQr.setAdjustViewBounds(true);
        ivQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ivQr.setPadding(0, dp(6), 0, dp(6));
        ivQr.setVisibility(View.GONE);
        cardLogin.addView(ivQr, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(280)));

        cardLogin.addView(button("我已扫码，确认登录", C_ACCENT_DARK, Color.WHITE,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        pollLogin();
                    }
                }, 0));
    }

    private void buildAccountCard(LinearLayout root) {
        cardAccount = card(root);
        cardAccount.setVisibility(View.GONE);
        sectionTitle(cardAccount, "账号");

        tvAccountDetail = text(cardAccount, "已登录", 14f, C_TEXT);
        tvAssistantDetail = text(cardAccount, "助手 · —", 12f, C_SUB);
        tvAssistantDetail.setPadding(0, dp(2), 0, 0);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, 0);
        cardAccount.addView(row);
        row.addView(button("退出登录", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                confirmLogout();
            }
        }, 0), rowParams());
        row.addView(button("切换账号", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                confirmSwitchAccount();
            }
        }, 0), rowParams());
    }

    private void buildMcpCard(LinearLayout root) {
        LinearLayout card = card(root);
        sectionTitle(card, "MCP 接入");

        tvMcpUrl = valueRow(card, "地址", "—");
        tvMcpUrl.setTextIsSelectable(true);
        tvBearer = valueRow(card, "Bearer", "—");
        tvBearer.setTextIsSelectable(true);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        card.addView(row);
        row.addView(button("复制地址", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                copy("MCP 地址", mcpUrl());
            }
        }, 0), rowParams());
        row.addView(button("复制 Bearer", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                if (Prefs.noAuth(MainActivity.this)) {
                    toast("当前为免鉴权模式，客户端无需 Bearer");
                    return;
                }
                copy("Bearer", Prefs.bearer(MainActivity.this));
            }
        }, 0), rowParams());

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, dp(8), 0, 0);
        card.addView(row2);
        row2.addView(button("复制配置", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                copy("mcpServers 配置", clientConfigJson());
            }
        }, 0), rowParams());
        row2.addView(button("自检", C_ACCENT_DARK, Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                selfTest();
            }
        }, 0), rowParams());
        row2.addView(button("设备清单", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                listDevices();
            }
        }, 0), rowParams());
    }

    private void buildAdvancedCard(LinearLayout root) {
        LinearLayout card = card(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.addView(head);

        TextView t = new TextView(this);
        t.setText("高级设置");
        t.setTextSize(13f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(C_ACCENT_DARK);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        advancedToggle = button("展开", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = advancedBody.getVisibility() != View.VISIBLE;
                advancedBody.setVisibility(show ? View.VISIBLE : View.GONE);
                advancedToggle.setText(show ? "收起" : "展开");
            }
        }, dp(64));
        head.addView(advancedToggle);

        advancedBody = new LinearLayout(this);
        advancedBody.setOrientation(LinearLayout.VERTICAL);
        advancedBody.setVisibility(View.GONE);
        card.addView(advancedBody);

        edPort = edit(advancedBody, "MCP 端口", String.valueOf(Prefs.port(this)), true);
        edBind = edit(advancedBody, "监听地址（0.0.0.0 = 允许局域网）", Prefs.bindHost(this), false);
        edBearer = edit(advancedBody, "Bearer 密钥", Prefs.bearer(this), false);

        cbNoAuth = new CheckBox(this);
        cbNoAuth.setText("免鉴权模式（客户端无需 Bearer）");
        cbNoAuth.setTextSize(13f);
        cbNoAuth.setTextColor(C_TEXT);
        cbNoAuth.setChecked(Prefs.noAuth(this));
        advancedBody.addView(cbNoAuth);
        edBearer.setEnabled(!cbNoAuth.isChecked());
        cbNoAuth.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                edBearer.setEnabled(!cbNoAuth.isChecked());
            }
        });

        cbLan = new CheckBox(this);
        cbLan.setText("允许局域网访问");
        cbLan.setTextSize(13f);
        cbLan.setTextColor(C_TEXT);
        cbLan.setChecked(Prefs.allowLan(this));
        advancedBody.addView(cbLan);

        cbAuto = new CheckBox(this);
        cbAuto.setText("开机自动启动服务");
        cbAuto.setTextSize(13f);
        cbAuto.setTextColor(C_TEXT);
        cbAuto.setChecked(Prefs.autoStart(this));
        advancedBody.addView(cbAuto);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        advancedBody.addView(row);
        row.addView(button("保存并重启", C_ACCENT, Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                saveSettings();
            }
        }, 0), rowParams());
        row.addView(button("随机密钥", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                edBearer.setText(java.util.UUID.randomUUID().toString()
                        .replace("-", "").substring(0, 24));
            }
        }, 0), rowParams());

        divider(advancedBody);

        buildToolSection(advancedBody);

        divider(advancedBody);

        text(advancedBody, "保活", 12f, C_ACCENT_DARK).setPadding(0, dp(8), 0, dp(6));
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        advancedBody.addView(row2);
        row2.addView(button("忽略电池优化", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                askBattery();
            }
        }, 0), rowParams());
        row2.addView(button("自启动设置", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                openAutostart();
            }
        }, 0), rowParams());
        row2.addView(button("root 免冻结", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                applyRootKeepAlive();
            }
        }, 0), rowParams());

        LinearLayout rowKeep = new LinearLayout(this);
        rowKeep.setOrientation(LinearLayout.HORIZONTAL);
        rowKeep.setPadding(0, dp(8), 0, 0);
        advancedBody.addView(rowKeep);
        rowKeep.addView(button("无障碍保活", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                openAccessibility();
            }
        }, 0), rowParams());
        tvAccessibility = text(advancedBody, "", 12f, C_SUB);
        tvAccessibility.setPadding(0, dp(6), 0, 0);

        divider(advancedBody);

        text(advancedBody, "诊断", 12f, C_ACCENT_DARK).setPadding(0, dp(8), 0, dp(6));
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        advancedBody.addView(row3);
        row3.addView(button("运行日志", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                showLog();
            }
        }, 0), rowParams());
        row3.addView(button("数据目录", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                toast(Deployer.dataDir(MainActivity.this).getAbsolutePath());
            }
        }, 0), rowParams());
    }

    /** MCP 工具服务说明与逐项开关；改动写入 Prefs，重启服务后经 MIJIA_DISABLED_TOOLS 下发生效。 */
    private void buildToolSection(LinearLayout parent) {
        text(parent, "MCP 工具服务", 12f, C_ACCENT_DARK).setPadding(0, dp(8), 0, dp(4));
        text(parent, "本机把米家云端能力拆成九个工具供大模型按需调用：设备清单、房间目录、连接状态、工具检索与技能说明只读；"
                + "控制、场景与自动化经米家云端助手执行。关闭某个工具后，它不再出现在 tools/list 与 tools_search 结果中，"
                + "直接调用返回 toolDisabled。改动重启服务后生效。", 12f, C_SUB).setPadding(0, 0, 0, dp(6));

        tvToolCount = text(parent, "", 12f, C_ACCENT_DARK);
        tvToolCount.setPadding(0, 0, 0, dp(4));

        toolChecks.clear();
        for (final String[] meta : MCP_TOOLS) {
            CheckBox cb = new CheckBox(this);
            cb.setText(meta[1]);
            cb.setTextSize(13f);
            cb.setTextColor(C_TEXT);
            cb.setChecked(Prefs.toolEnabled(this, meta[0]));
            cb.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    boolean on = ((CheckBox) v).isChecked();
                    Prefs.setToolEnabled(MainActivity.this, meta[0], on);
                    updateToolCount();
                    toast((on ? "已启用 " : "已停用 ") + meta[0] + "，重启服务后生效");
                }
            });
            parent.addView(cb);
            toolChecks.add(cb);

            TextView desc = text(parent, meta[2], 12f, C_SUB);
            desc.setPadding(dp(32), 0, 0, dp(6));
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, 0);
        parent.addView(row);
        row.addView(button("全部启用", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                applyToolPreset(true);
            }
        }, 0), rowParams());
        row.addView(button("仅只读工具", C_SECONDARY, C_TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                applyToolPreset(false);
            }
        }, 0), rowParams());
        row.addView(button("应用并重启", C_ACCENT, Color.WHITE, new View.OnClickListener() {
            public void onClick(View v) {
                MijiaService.start(MainActivity.this);
                toast("正在按新工具开关重启服务");
                ui.postDelayed(new Runnable() {
                    public void run() {
                        refreshStatus();
                    }
                }, 1800);
            }
        }, 0), rowParams());

        updateToolCount();
    }

    /** 全部启用，或只保留清单/目录/状态/检索/技能这类只读工具。 */
    private void applyToolPreset(boolean allEnabled) {
        for (String[] meta : MCP_TOOLS) {
            boolean readOnly = "miot_list_devices".equals(meta[0])
                    || "list_rooms".equals(meta[0])
                    || "get_room_devices".equals(meta[0])
                    || "get_status".equals(meta[0])
                    || "tools_search".equals(meta[0])
                    || "skills_manage".equals(meta[0]);
            Prefs.setToolEnabled(this, meta[0], allEnabled || readOnly);
        }
        syncToolChecks();
        toast((allEnabled ? "已全部启用" : "已仅保留只读工具") + "，点\"应用并重启\"后生效");
    }

    private void syncToolChecks() {
        for (int i = 0; i < toolChecks.size() && i < MCP_TOOLS.length; i++) {
            toolChecks.get(i).setChecked(Prefs.toolEnabled(this, MCP_TOOLS[i][0]));
        }
        updateToolCount();
    }

    private void updateToolCount() {
        if (tvToolCount == null) {
            return;
        }
        int on = 0;
        for (String[] meta : MCP_TOOLS) {
            if (Prefs.toolEnabled(this, meta[0])) {
                on++;
            }
        }
        tvToolCount.setText("已启用 " + on + " / " + MCP_TOOLS.length + " 个工具");
    }

    // ------------------------------------------------------------------ 状态

    private void refreshStatus() {
        new Thread(new Runnable() {
            public void run() {
                String raw = null;
                try {
                    raw = Net.request("GET", controlUrl("/status"), null, null, 6000, null);
                } catch (IOException ignored) {
                }
                final String body = raw;
                ui.post(new Runnable() {
                    public void run() {
                        refreshAccessibility();
                        if (body == null) {
                            renderOffline();
                        } else {
                            applyStatus(body);
                        }
                    }
                });
            }
        }).start();
    }

    private void refreshAccessibility() {
        if (tvAccessibility == null) {
            return;
        }
        setText(tvAccessibility, MijiaKeepAliveService.isEnabled(this)
                ? "无障碍保活 · 已开启"
                : "无障碍保活 · 未开启（点击上方按钮开启）");
    }

    private void renderOffline() {
        setText(tvServiceState, "未运行");
        tvServiceState.setTextColor(C_SUB);
        setText(tvServiceDetail, "点右侧「启动」拉起服务");
        setText(tvAccount, "账号 · —");
        setText(tvAssistant, "助手 · —");
        setText(tvMcpUrl, mcpUrl());
        setText(tvBearer, Prefs.noAuth(this) ? "免鉴权（无需 Bearer）" : Prefs.bearer(this));
    }

    private void applyStatus(String raw) {
        try {
            JSONObject o = new JSONObject(raw);
            JSONObject manager = o.optJSONObject("manager");
            JSONObject session = o.optJSONObject("session");
            JSONObject assistant = o.optJSONObject("assistant");

            String bind = manager == null ? "?" : manager.optString("bind", "?");
            String mode = Deployer.mode();
            setText(tvServiceState, "运行中");
            tvServiceState.setTextColor(C_OK);
            setText(tvServiceDetail, bind + (TextUtils.isEmpty(mode) ? ""
                    : " · " + ("root".equals(mode) ? "root" : "App") + " 身份"));

            loggedIn = session != null && session.optBoolean("loggedIn", false);
            String userId = session == null ? "" : session.optString("userId", "");
            String region = session == null ? "cn" : session.optString("region", "cn");

            String assistantState = "—";
            if (assistant != null) {
                assistantState = assistantLabel(assistant.optString("state", "?"));
            }

            setText(tvAccount, loggedIn
                    ? "账号 · 已登录" + (TextUtils.isEmpty(userId) ? "" : " · " + userId)
                    : "账号 · 未登录");
            setText(tvAssistant, "助手 · " + assistantState);

            cardLogin.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
            cardAccount.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
            if (loggedIn) {
                setText(tvAccountDetail, "已登录 · 小米账号 "
                        + (TextUtils.isEmpty(userId) ? "—" : userId) + " · " + region);
                setText(tvAssistantDetail, "助手 · " + assistantState
                        + (assistant != null && assistant.optBoolean("simpleAvailable", false)
                        ? " · 可控制" : ""));
                if (!TextUtils.isEmpty(loginAttemptId) || qrBitmap != null) {
                    stopLoginUi();
                }
            } else {
                setText(tvAccountDetail, "未登录");
                setText(tvAssistantDetail, "助手 · —");
            }

            setText(tvMcpUrl, mcpUrl());
            setText(tvBearer, Prefs.noAuth(this) ? "免鉴权（无需 Bearer）" : Prefs.bearer(this));
        } catch (Exception e) {
            setText(tvServiceState, "运行中");
            tvServiceState.setTextColor(C_OK);
        }
    }

    /** 只在内容真的变化时写 TextView，避免每轮刷新触发窗口内容变化。 */
    private void setText(TextView tv, CharSequence s) {
        if (tv == null || s == null) {
            return;
        }
        CharSequence cur = tv.getText();
        if (cur == null || !cur.toString().contentEquals(s)) {
            tv.setText(s);
        }
    }

    private void stopLoginUi() {
        loginAttemptId = null;
        qrBitmap = null;
        ivQr.setImageDrawable(null);
        ivQr.setVisibility(View.GONE);
        tvQrInfo.setText("尚未获取二维码");
        ui.removeCallbacks(tickRunnable);
        ui.removeCallbacks(pollRunnable);
    }

    // ------------------------------------------------------------------ 登录

    private void requestQr() {
        tvQrInfo.setText("正在获取二维码…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    String raw = Net.request("POST", controlUrl("/login"), "{}", null, 25000, null);
                    final JSONObject o = new JSONObject(Net.payload(raw));
                    final String err = o.optString("error", "");
                    if (!err.isEmpty()) {
                        ui.post(new Runnable() {
                            public void run() {
                                tvQrInfo.setText("获取失败：" + err + " " + o.optString("message"));
                            }
                        });
                        return;
                    }
                    final String attempt = o.optString("attemptId");
                    final long expires = o.optLong("expiresAt", 0);
                    final Bitmap bm = decodeQr(o.optString("qrDataUrl"));
                    ui.post(new Runnable() {
                        public void run() {
                            loginAttemptId = attempt;
                            loginExpiresAt = expires;
                            qrBitmap = bm;
                            ivQr.setImageBitmap(bm);
                            ivQr.setVisibility(bm == null ? View.GONE : View.VISIBLE);
                            tvQrInfo.setText("等待扫码…");
                            ui.removeCallbacks(tickRunnable);
                            ui.post(tickRunnable);
                            ui.removeCallbacks(pollRunnable);
                            ui.postDelayed(pollRunnable, 1500);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            tvQrInfo.setText("获取失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private Bitmap decodeQr(String dataUrl) {
        try {
            String base64 = dataUrl;
            int comma = dataUrl.indexOf(',');
            if (comma >= 0) {
                base64 = dataUrl.substring(comma + 1);
            }
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    private final Runnable tickRunnable = new Runnable() {
        public void run() {
            if (loginExpiresAt <= 0 || TextUtils.isEmpty(loginAttemptId)) {
                return;
            }
            long left = loginExpiresAt - System.currentTimeMillis() / 1000L;
            if (left <= 0) {
                tvQrInfo.setText("二维码已过期，请重新获取");
                return;
            }
            tvQrInfo.setText("等待扫码…剩余 " + left + " 秒");
            ui.postDelayed(this, 3000);
        }
    };

    private final Runnable pollRunnable = new Runnable() {
        public void run() {
            pollLogin();
        }
    };

    private void pollLogin() {
        final String attempt = loginAttemptId;
        if (TextUtils.isEmpty(attempt)) {
            toast("请先获取二维码");
            return;
        }
        if (pollInFlight) {
            return;
        }
        pollInFlight = true;
        new Thread(new Runnable() {
            public void run() {
                String raw = null;
                try {
                    raw = Net.request("POST", controlUrl("/login/poll"),
                            "{\"attemptId\":\"" + attempt + "\"}", null, 25000, null);
                } catch (IOException ignored) {
                }
                final String body = raw;
                ui.post(new Runnable() {
                    public void run() {
                        pollInFlight = false;
                        onPollResult(body);
                    }
                });
            }
        }).start();
    }

    private void onPollResult(String raw) {
        if (raw == null) {
            if (resumed && !TextUtils.isEmpty(loginAttemptId)) {
                ui.postDelayed(pollRunnable, 3000);
            }
            return;
        }
        try {
            JSONObject o = new JSONObject(Net.payload(raw));
            String status = o.optString("status", "");
            if ("success".equals(status)) {
                stopLoginUi();
                Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show();
                refreshStatus();
                return;
            }
            if ("expired".equals(status)) {
                loginAttemptId = null;
                ivQr.setImageDrawable(null);
                ui.removeCallbacks(tickRunnable);
                tvQrInfo.setText("二维码已过期，请重新获取");
                return;
            }
            String err = o.optString("error", "");
            if (!err.isEmpty()) {
                tvQrInfo.setText("确认失败：" + err + " " + o.optString("message"));
                return;
            }
            tvQrInfo.setText("已提交，等待米家确认…");
            if (resumed && !TextUtils.isEmpty(loginAttemptId)) {
                ui.postDelayed(pollRunnable, 2500);
            }
        } catch (Exception e) {
            tvQrInfo.setText("确认失败：" + e.getMessage());
        }
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("将清除本机保存的米家账号凭据与助手授权，服务会停止对外提供控制能力。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        doLogout(false);
                    }
                })
                .show();
    }

    private void confirmSwitchAccount() {
        new AlertDialog.Builder(this)
                .setTitle("切换账号")
                .setMessage("先退出当前账号，再扫码登录新的小米账号。")
                .setNegativeButton("取消", null)
                .setPositiveButton("继续", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        doLogout(true);
                    }
                })
                .show();
    }

    private void doLogout(final boolean thenLogin) {
        toast("正在退出…");
        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                try {
                    String raw = Net.request("POST", controlUrl("/logout"), "{}", null, 20000, null);
                    JSONObject o = new JSONObject(Net.payload(raw));
                    if (!o.optString("error").isEmpty()) {
                        sb.append("退出失败：").append(o.optString("error"))
                                .append(' ').append(o.optString("message"));
                    } else {
                        sb.append("已退出登录");
                    }
                } catch (Exception e) {
                    sb.append("退出失败：").append(e.getMessage());
                }
                final String msg = sb.toString();
                ui.post(new Runnable() {
                    public void run() {
                        toast(msg);
                        refreshStatus();
                        if (thenLogin && msg.startsWith("已退出")) {
                            ui.postDelayed(new Runnable() {
                                public void run() {
                                    requestQr();
                                }
                            }, 600);
                        }
                    }
                });
            }
        }).start();
    }

    private void saveQrToGallery() {
        if (qrBitmap == null) {
            toast("请先获取二维码");
            return;
        }
        String name = "mijia-qr-" + System.currentTimeMillis() + ".png";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/MijiaMCP");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) {
                    throw new IOException("无法写入相册");
                }
                OutputStream os = getContentResolver().openOutputStream(uri);
                qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.close();
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_PICTURES), "MijiaMCP");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IOException("无法创建目录");
                }
                File f = new File(dir, name);
                FileOutputStream fos = new FileOutputStream(f);
                qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
                fos.close();
                sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)));
            }
            toast("已保存到相册 Pictures/MijiaMCP");
        } catch (Exception e) {
            if (Build.VERSION.SDK_INT < 29
                    && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        REQ_STORAGE);
            } else {
                toast("保存失败：" + e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ MCP

    private String mcpUrl() {
        String host = Prefs.mcpBindHost(this);
        if ("0.0.0.0".equals(host) || "::".equals(host)) {
            String ip = localIp();
            host = ip == null ? "127.0.0.1" : ip;
        }
        return "http://" + host + ":" + Prefs.port(this) + "/mcp";
    }

    private String clientConfigJson() {
        if (Prefs.noAuth(this)) {
            return "{\n"
                    + "  \"mcpServers\": {\n"
                    + "    \"mijia\": {\n"
                    + "      \"type\": \"streamable-http\",\n"
                    + "      \"url\": \"" + mcpUrl() + "\"\n"
                    + "    }\n"
                    + "  }\n"
                    + "}";
        }
        return "{\n"
                + "  \"mcpServers\": {\n"
                + "    \"mijia\": {\n"
                + "      \"type\": \"streamable-http\",\n"
                + "      \"url\": \"" + mcpUrl() + "\",\n"
                + "      \"headers\": { \"Authorization\": \"Bearer "
                + Prefs.bearer(this) + "\" }\n"
                + "    }\n"
                + "  }\n"
                + "}";
    }

    private String mcpSession() throws Exception {
        Map<String, String> h = new HashMap<String, String>();
        if (!Prefs.noAuth(this)) {
            h.put("Authorization", "Bearer " + Prefs.bearer(this));
        }
        h.put("Accept", "application/json, text/event-stream");
        h.put("Content-Type", "application/json");
        String[] sid = new String[1];
        String init = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
                + "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                + "\"clientInfo\":{\"name\":\"android-app\",\"version\":\"1.0\"}}}";
        String raw = Net.request("POST", mcpUrl(), init, h, 15000, sid);
        if (Net.payload(raw).isEmpty()) {
            throw new IOException("握手无响应");
        }
        return sid[0];
    }

    private JSONObject mcpToolsCall(String sessionId, String tool, String argumentsJson) throws Exception {
        Map<String, String> h = new HashMap<String, String>();
        if (!Prefs.noAuth(this)) {
            h.put("Authorization", "Bearer " + Prefs.bearer(this));
        }
        h.put("Accept", "application/json, text/event-stream");
        h.put("Content-Type", "application/json");
        if (sessionId != null) {
            h.put("mcp-session-id", sessionId);
        }
        String body = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + tool + "\",\"arguments\":" + argumentsJson + "}}";
        String raw = Net.request("POST", mcpUrl(), body, h, 60000, null);
        String payload = Net.payload(raw);
        return payload.isEmpty() ? new JSONObject() : new JSONObject(payload);
    }

    private void selfTest() {
        toast("正在自检…");
        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                try {
                    Map<String, String> h = new HashMap<String, String>();
                    if (!Prefs.noAuth(MainActivity.this)) {
                        h.put("Authorization", "Bearer " + Prefs.bearer(MainActivity.this));
                    }
                    h.put("Accept", "application/json, text/event-stream");
                    h.put("Content-Type", "application/json");
                    String[] sid = new String[1];
                    String init = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
                            + "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                            + "\"clientInfo\":{\"name\":\"android-app\",\"version\":\"1.0\"}}}";
                    String r1 = Net.request("POST", mcpUrl(), init, h, 15000, sid);
                    JSONObject j1 = new JSONObject(Net.payload(r1)).optJSONObject("result");
                    JSONObject info = j1 == null ? null : j1.optJSONObject("serverInfo");
                    sb.append("握手：成功");
                    if (info != null) {
                        sb.append("（").append(info.optString("name")).append(" ")
                                .append(info.optString("version")).append("）");
                    }
                    sb.append('\n');

                    Map<String, String> h2 = new HashMap<String, String>(h);
                    if (sid[0] != null) {
                        h2.put("mcp-session-id", sid[0]);
                    }
                    String r2 = Net.request("POST", mcpUrl(),
                            "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}",
                            h2, 15000, null);
                    JSONArray tools = new JSONObject(Net.payload(r2)).optJSONObject("result")
                            .optJSONArray("tools");
                    sb.append("工具：").append(tools == null ? 0 : tools.length()).append(" 个\n");
                    if (tools != null) {
                        for (int i = 0; i < tools.length(); i++) {
                            sb.append("· ").append(tools.getJSONObject(i).optString("name")).append('\n');
                        }
                    }
                } catch (Exception e) {
                    sb.append("自检失败：").append(e.getMessage());
                }
                final String msg = sb.toString();
                ui.post(new Runnable() {
                    public void run() {
                        alert("MCP 自检", msg);
                    }
                });
            }
        }).start();
    }

    private void listDevices() {
        toast("正在拉取设备清单…");
        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                try {
                    String sid = mcpSession();
                    JSONObject resp = mcpToolsCall(sid, "miot_list_devices", "{}");
                    JSONObject err = resp.optJSONObject("error");
                    if (err != null) {
                        sb.append("调用失败：").append(err.optString("message"));
                    } else {
                        JSONObject result = resp.optJSONObject("result");
                        JSONArray content = result == null ? null : result.optJSONArray("content");
                        if (content == null || content.length() == 0) {
                            sb.append("无内容返回：").append(resp.toString());
                        } else {
                            String text = content.getJSONObject(0).optString("text");
                            sb.append(text.length() > 5000 ? text.substring(0, 5000) + "\n…" : text);
                        }
                    }
                } catch (Exception e) {
                    sb.append("失败：").append(e.getMessage())
                            .append("\n（若提示未登录，请先完成扫码登录）");
                }
                final String msg = sb.toString();
                ui.post(new Runnable() {
                    public void run() {
                        alert("设备清单", msg);
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ 设置

    private void saveSettings() {
        int port;
        try {
            port = Integer.parseInt(edPort.getText().toString().trim());
            if (port < 1024 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            toast("端口需在 1024-65535 之间");
            return;
        }
        String bind = edBind.getText().toString().trim();
        if (TextUtils.isEmpty(bind)) {
            bind = "0.0.0.0";
        }
        String bearer = edBearer.getText().toString().trim();
        if (TextUtils.isEmpty(bearer)) {
            if (cbNoAuth.isChecked()) {
                // 免鉴权模式仍保留内部密钥，便于随时切回鉴权模式。
                bearer = Prefs.bearer(this);
            } else {
                toast("Bearer 不能为空");
                return;
            }
        }
        Prefs.save(this, port, bind, bearer, cbLan.isChecked(), cbNoAuth.isChecked());
        Prefs.setAutoStart(this, cbAuto.isChecked());
        toast("已保存，正在重启服务");
        MijiaService.start(this);
        ui.postDelayed(new Runnable() {
            public void run() {
                refreshStatus();
            }
        }, 1800);
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                toast("请在系统设置中把本应用加入省电白名单");
            }
        }
    }

    private void openAutostart() {
        String[][] candidates = new String[][]{
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"}
        };
        for (String[] candidate : candidates) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(candidate[0], candidate[1]));
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        toast("当前系统无自启动管理页，请在系统设置中允许自启动");
    }

    /** 打开系统无障碍设置，引导用户启用「米家 MCP 保活」服务。 */
    private void openAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            toast("请在列表中找到「米家 MCP 保活」并开启");
        } catch (Exception e) {
            toast("无法打开无障碍设置，请手动进入 系统设置 → 无障碍");
        }
    }

    private void applyRootKeepAlive() {
        toast("正在请求 root…");
        new Thread(new Runnable() {
            public void run() {
                final String pkg = getPackageName();
                final StringBuilder sb = new StringBuilder();
                try {
                    String script = "cmd deviceidle whitelist +" + pkg
                            + "; cmd appops set " + pkg + " RUN_IN_BACKGROUND allow"
                            + "; cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow"
                            + "; echo DONE";
                    Process p = new ProcessBuilder("su", "-c", script)
                            .redirectErrorStream(true).start();
                    java.io.BufferedReader br = new java.io.BufferedReader(
                            new java.io.InputStreamReader(p.getInputStream()));
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                    br.close();
                    int code = p.waitFor();
                    sb.append("exit=").append(code).append('\n');
                    if (!sb.toString().contains("DONE")) {
                        sb.append("没有拿到 root：请在 KernelSU/超级用户里给本应用授权后重试。");
                    }
                } catch (Exception e) {
                    sb.append("失败：").append(e.getMessage());
                }
                final String msg = sb.toString();
                ui.post(new Runnable() {
                    public void run() {
                        alert("保活设置结果", msg);
                        refreshStatus();
                    }
                });
            }
        }).start();
    }

    private void showLog() {
        File log = Deployer.logFile(this);
        String text = log.exists() ? tail(log, 300) : "暂无日志（服务尚未启动过）";
        alert("运行日志", text);
    }

    private static String tail(File f, int lines) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(f, "r");
            long len = raf.length();
            long start = Math.max(0, len - 60 * 1024);
            raf.seek(start);
            byte[] buf = new byte[(int) (len - start)];
            raf.readFully(buf);
            String[] all = new String(buf, "UTF-8").split("\n");
            StringBuilder sb = new StringBuilder();
            int from = Math.max(0, all.length - lines);
            for (int i = from; i < all.length; i++) {
                sb.append(all[i]).append('\n');
            }
            return sb.toString();
        } catch (Exception e) {
            return "读取日志失败：" + e;
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    // ------------------------------------------------------------------ 组件

    private String controlUrl(String path) {
        return "http://127.0.0.1:" + Prefs.controlPort(this) + path;
    }

    private String localIp() {
        try {
            List<NetworkInterface> nis = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface ni : nis) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String ip = addr.getHostAddress();
                        if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10."))) {
                            return ip;
                        }
                    }
                }
            }
            for (NetworkInterface ni : nis) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private LinearLayout card(LinearLayout root) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_CARD);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), C_LINE);
        box.setBackground(bg);
        int p = dp(14);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        box.setLayoutParams(lp);
        root.addView(box);
        return box;
    }

    private void sectionTitle(LinearLayout card, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13f);
        t.setTextColor(C_ACCENT_DARK);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(8));
        card.addView(t);
    }

    private void divider(LinearLayout card) {
        View v = new View(this);
        v.setBackgroundColor(C_LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(10);
        card.addView(v, lp);
    }

    private TextView text(LinearLayout parent, CharSequence content, float size, int color) {
        TextView tv = new TextView(this);
        tv.setText(content);
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setLineSpacing(dp(3), 1f);
        parent.addView(tv);
        return tv;
    }

    /** 标签 + 值 的一行，返回值 TextView 便于更新。 */
    private TextView valueRow(LinearLayout card, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        card.addView(row);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(11f);
        l.setTextColor(C_SUB);
        row.addView(l);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(13f);
        v.setTextColor(C_TEXT);
        v.setTypeface(Typeface.MONOSPACE);
        v.setPadding(0, dp(2), 0, 0);
        row.addView(v);
        return v;
    }

    private EditText edit(LinearLayout parent, String hint, String value, boolean numeric) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextSize(14f);
        et.setSingleLine(true);
        et.setTextColor(C_TEXT);
        if (numeric) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        parent.addView(et, lp);
        return et;
    }

    private Button button(String label, int bgColor, int fgColor, View.OnClickListener l, int minWidth) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setTextColor(fgColor);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(19));
        b.setBackground(bg);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setMinHeight(dp(38));
        b.setMinimumHeight(dp(38));
        b.setMinWidth(minWidth == 0 ? 0 : minWidth);
        b.setMinimumWidth(minWidth == 0 ? 0 : minWidth);
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        return b;
    }

    private static String assistantLabel(String state) {
        if ("authorized".equals(state)) {
            return "已授权";
        }
        if ("loginRequired".equals(state)) {
            return "未登录";
        }
        if ("connecting".equals(state) || "authorizing".equals(state)) {
            return "连接中";
        }
        if ("reverifyRequired".equals(state)) {
            return "需重新授权";
        }
        if ("unavailable".equals(state)) {
            return "不可用";
        }
        return state;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        return lp;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void alert(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void copy(String label, String value) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(label, value));
        toast("已复制：" + label);
    }
}

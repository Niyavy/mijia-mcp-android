package com.mijia.mcp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 极简 HTTP 客户端。本机控制接口自动附带进程级令牌。 */
final class Net {
    private static volatile String controlToken = "";

    private Net() {
    }

    static void setControlToken(String token) {
        controlToken = token == null ? "" : token;
    }

    static String request(String method, String url, String body, Map<String, String> headers,
                          int readTimeoutMs, String[] sessionOut) throws IOException {
        URL target = new URL(url);
        HttpURLConnection conn = (HttpURLConnection) target.openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setUseCaches(false);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if ("127.0.0.1".equals(target.getHost()) && !"/mcp".equals(target.getPath())) {
                conn.setRequestProperty("X-Mijia-Control-Token", controlToken);
            }
            if (body != null) {
                conn.setDoOutput(true);
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(bytes.length);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            if (sessionOut != null) {
                sessionOut[0] = conn.getHeaderField("mcp-session-id");
            }
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = is == null ? "" : readAll(is);
            if (code >= 400) {
                String detail = text.length() > 512 ? text.substring(0, 512) : text;
                throw new IOException("HTTP " + code + (detail.isEmpty() ? "" : " " + detail));
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 4 * 1024 * 1024) {
                    throw new IOException("HTTP 响应超过 4 MiB 上限");
                }
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            try {
                is.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** SSE/JSON 双兼容：拼接事件 data 行，最后返回最后一个 JSON 对象。 */
    static String payload(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("{")) {
            return trimmed;
        }
        String best = "";
        StringBuilder data = new StringBuilder();
        for (String line : raw.split("\n")) {
            String value = line.trim();
            if (value.startsWith("data:")) {
                if (data.length() > 0) {
                    data.append('\n');
                }
                data.append(value.substring(5).trim());
                continue;
            }
            if ((value.isEmpty() || value.startsWith("event:") || value.startsWith("id:"))
                    && data.length() > 0) {
                String candidate = data.toString().trim();
                if (candidate.startsWith("{")) {
                    best = candidate;
                }
                data.setLength(0);
            }
        }
        String candidate = data.toString().trim();
        if (candidate.startsWith("{")) {
            best = candidate;
        }
        return best;
    }
}

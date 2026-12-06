package com.mijia.mcp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/** 极简 HTTP 客户端：控制 API 走本机回环，MCP 自检走 /mcp。 */
final class Net {
    private Net() {
    }

    static String request(String method, String url, String body, Map<String, String> headers,
                          int readTimeoutMs, String[] sessionOut) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(readTimeoutMs);
        conn.setUseCaches(false);
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                conn.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        if (body != null) {
            conn.setDoOutput(true);
            byte[] bytes = body.getBytes("UTF-8");
            conn.setFixedLengthStreamingMode(bytes.length);
            conn.setRequestProperty("Content-Type", "application/json");
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.close();
        }
        int code = conn.getResponseCode();
        if (sessionOut != null) {
            sessionOut[0] = conn.getHeaderField("mcp-session-id");
        }
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = is == null ? "" : readAll(is);
        if (code >= 400) {
            throw new IOException("HTTP " + code + (text.isEmpty() ? "" : " " + text));
        }
        return text;
    }

    private static String readAll(InputStream is) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 4 * 1024 * 1024) {
                    break;
                }
            }
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try {
                is.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** SSE/JSON 双兼容：取出最后一条 data: 的 JSON 体。 */
    static String payload(String raw) {
        if (raw == null) {
            return "";
        }
        String best = "";
        for (String line : raw.split("\n")) {
            String l = line.trim();
            if (l.startsWith("data:")) {
                String d = l.substring(5).trim();
                if (d.startsWith("{")) {
                    best = d;
                }
            } else if (l.startsWith("{")) {
                best = l;
            }
        }
        return best;
    }
}

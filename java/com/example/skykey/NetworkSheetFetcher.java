package com.example.skykey;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 仅负责拉取用户提供的纯文本谱面链接；不内置任何第三方曲库。 */
public final class NetworkSheetFetcher {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_REDIRECTS = 5;

    private static final Pattern GITHUB_BLOB = Pattern.compile(
            "^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$", Pattern.CASE_INSENSITIVE);

    private NetworkSheetFetcher() {}

    public static String normalizeUrl(String url) {
        if (url == null) return "";
        String s = url.trim();
        Matcher m = GITHUB_BLOB.matcher(s);
        if (m.matches()) {
            return "https://raw.githubusercontent.com/" + m.group(1) + "/" + m.group(2) + "/" + m.group(3);
        }
        return s;
    }

    public static String fetchText(String url) throws IOException {
        String normalized = normalizeUrl(url);
        if (normalized.isEmpty()) throw new IOException("URL 为空");
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            throw new IOException("仅支持 http/https 链接");
        }
        byte[] data = fetchBytes(normalized);
        return ArrangementIO.decodeTextBytes(data);
    }

    private static byte[] fetchBytes(String urlStr) throws IOException {
        String cur = urlStr;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            URL u = new URL(cur);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setRequestProperty("User-Agent", "SkyKey/2.0");
            c.setRequestProperty("Accept-Encoding", "identity");
            try {
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("重定向缺少 Location");
                    cur = new URL(u, loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code);
                }
                InputStream is = c.getInputStream();
                try {
                    return readLimited(is, MAX_BYTES);
                } finally {
                    try { is.close(); } catch (Exception ignored) {}
                }
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("重定向次数过多");
    }

    private static byte[] readLimited(InputStream is, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("内容过大（超过 2MB）");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}

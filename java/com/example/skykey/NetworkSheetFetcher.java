package com.example.skykey;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** 仅负责拉取用户提供的纯文本谱面链接；不内置任何第三方曲库。 */
public final class NetworkSheetFetcher {
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final Pattern GITHUB_BLOB = Pattern.compile(
            "^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$", Pattern.CASE_INSENSITIVE);

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build();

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

        Request request = new Request.Builder()
                .url(normalized)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) SkyKey/2.0")
                .header("Accept", "*/*")
                .build();

        try (Response resp = CLIENT.newCall(request).execute()) {
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code());
            }
            ResponseBody body = resp.body();
            if (body == null) throw new IOException("响应为空");
            byte[] data = body.bytes();
            if (data.length > MAX_BYTES) {
                throw new IOException("内容过大（超过 2MB）");
            }
            return ArrangementIO.decodeTextBytes(data);
        }
    }
}

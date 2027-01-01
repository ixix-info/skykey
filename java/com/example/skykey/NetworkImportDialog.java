package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** 通用网络导入：用户自备谱面直链，或自备索引 JSON；不预置任何第三方共享曲库。 */
public final class NetworkImportDialog {
    public interface Callback {
        void onSheetFetched(String content, String sourceUrl);
    }

    public static AlertDialog show(final Activity activity, final Callback callback) {
        final Handler main = new Handler(Looper.getMainLooper());

        final LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = DarkUiHelper.dp(activity, 12);
        root.setPadding(padH, DarkUiHelper.dp(activity, 4), padH, DarkUiHelper.dp(activity, 4));

        TextView tip = new TextView(activity);
        tip.setText("请确保你拥有该曲谱的使用/分发授权；SkyKey 不内置任何第三方共享曲库。");
        tip.setTextColor(Color.parseColor("#B8C0CC"));
        tip.setTextSize(11);
        tip.setLineSpacing(0, 1.1f);
        root.addView(tip, lp(activity, 0, 6));

        final EditText etUrl = new EditText(activity);
        styleEdit(activity, etUrl);
        etUrl.setHint("谱面直链（.txt/.json/.xml）");
        root.addView(etUrl, lp(activity, 4, 0));

        final Button btnFetch = DarkUiHelper.makeMenuButton(activity, "下载并导入谱面");
        root.addView(btnFetch, lp(activity, 4, 0));

        final TextView indexTitle = new TextView(activity);
        indexTitle.setText("自定义索引源（可选）");
        indexTitle.setTextColor(Color.WHITE);
        indexTitle.setTypeface(Typeface.DEFAULT_BOLD);
        indexTitle.setTextSize(12);
        root.addView(indexTitle, lp(activity, 10, 2));

        TextView indexHint = new TextView(activity);
        indexHint.setText("{\"sheets\":[{\"name\":\"曲名\",\"author\":\"作者\",\"url\":\"直链\"}]}");
        indexHint.setTextColor(Color.parseColor("#8A94A6"));
        indexHint.setTextSize(10);
        root.addView(indexHint, lp(activity, 0, 4));

        final EditText etIndex = new EditText(activity);
        styleEdit(activity, etIndex);
        etIndex.setHint("索引 JSON 地址");
        root.addView(etIndex, lp(activity, 0, 0));

        final Button btnIndex = DarkUiHelper.makeMenuButton(activity, "加载索引");
        root.addView(btnIndex, lp(activity, 4, 0));

        final TextView status = new TextView(activity);
        status.setTextColor(Color.parseColor("#8A94A6"));
        status.setTextSize(11);
        status.setText("未连接");
        root.addView(status, lp(activity, 6, 0));

        final LinearLayout listBox = new LinearLayout(activity);
        listBox.setOrientation(LinearLayout.VERTICAL);

        final ScrollView outer = new ScrollView(activity);
        outer.setFillViewport(true);
        outer.addView(root);

        final AlertDialog dialog = DarkUiHelper.makeDarkDialog(activity, "从网络导入", outer,
                null, null, "关闭");

        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        outer.setFocusableInTouchMode(true);
        outer.post(() -> {
            outer.requestFocus();
            outer.scrollTo(0, 0);
        });

        btnFetch.setOnClickListener(v -> {
            final String url = etUrl.getText().toString().trim();
            if (url.isEmpty()) {
                status.setText("请填写谱面链接");
                return;
            }
            status.setText("下载中…");
            btnFetch.setEnabled(false);
            new Thread(() -> {
                try {
                    final String content = NetworkSheetFetcher.fetchText(url);
                    main.post(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnFetch.setEnabled(true);
                        if (content == null || content.trim().isEmpty()) {
                            status.setText("内容为空");
                            return;
                        }
                        dialog.dismiss();
                        if (callback != null) callback.onSheetFetched(content, url);
                    });
                } catch (final Exception e) {
                    main.post(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnFetch.setEnabled(true);
                        status.setText("下载失败：" + errMsg(e));
                    });
                }
            }, "SkyKeyNetFetch").start();
        });

        btnIndex.setOnClickListener(v -> {
            final String url = etIndex.getText().toString().trim();
            if (url.isEmpty()) {
                status.setText("请填写索引地址");
                return;
            }
            status.setText("加载索引…");
            btnIndex.setEnabled(false);
            listBox.removeAllViews();
            removeFromParent(listBox);
            new Thread(() -> {
                try {
                    final String raw = NetworkSheetFetcher.fetchText(url);
                    final JSONArray sheets = parseIndex(raw);
                    main.post(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnIndex.setEnabled(true);
                        if (sheets == null || sheets.length() == 0) {
                            status.setText("索引为空或格式不正确");
                            return;
                        }
                        int count = buildList(activity, listBox, sheets, status, dialog, callback, main);
                        if (count > 0) {
                            if (listBox.getParent() == null) {
                                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT);
                                lp.setMargins(0, DarkUiHelper.dp(activity, 6), 0, 0);
                                int idx = root.indexOfChild(status);
                                if (idx >= 0) root.addView(listBox, idx, lp);
                                else root.addView(listBox, lp);
                            }
                            status.setText("共 " + count + " 首，点击条目下载导入");
                        } else {
                            removeFromParent(listBox);
                            status.setText("索引中没有可用条目（缺少 url）");
                        }
                    });
                } catch (final Exception e) {
                    main.post(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnIndex.setEnabled(true);
                        status.setText("索引加载失败：" + errMsg(e));
                    });
                }
            }, "SkyKeyNetIndex").start();
        });

        return dialog;
    }

    private static void removeFromParent(View v) {
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    private static int buildList(final Activity activity, final LinearLayout listBox,
                                 final JSONArray sheets, final TextView status,
                                 final AlertDialog parent, final Callback callback,
                                 final Handler main) {
        listBox.removeAllViews();
        int added = 0;
        for (int i = 0; i < sheets.length(); i++) {
            final JSONObject o = sheets.optJSONObject(i);
            if (o == null) continue;
            final String name = firstNonEmpty(o, "name", "title", "song");
            final String author = firstNonEmpty(o, "author", "artist", "creator");
            final String url = firstNonEmpty(o, "url", "link", "raw", "download");
            if (url.isEmpty()) continue;
            final Button b = DarkUiHelper.makeMenuButton(activity,
                    (name.isEmpty() ? ("条目 " + (i + 1)) : name)
                            + (author.isEmpty() ? "" : " — " + author));
            b.setOnClickListener(v -> {
                status.setText("下载中：" + (name.isEmpty() ? url : name));
                b.setEnabled(false);
                new Thread(() -> {
                    try {
                        final String content = NetworkSheetFetcher.fetchText(url);
                        main.post(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            b.setEnabled(true);
                            if (content == null || content.trim().isEmpty()) {
                                status.setText("内容为空");
                                return;
                            }
                            parent.dismiss();
                            if (callback != null) callback.onSheetFetched(content, url);
                        });
                    } catch (final Exception e) {
                        main.post(() -> {
                            if (activity.isFinishing() || activity.isDestroyed()) return;
                            b.setEnabled(true);
                            status.setText("下载失败：" + errMsg(e));
                        });
                    }
                }, "SkyKeyNetFetch").start();
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(0, DarkUiHelper.dp(activity, 3), 0, 0);
            listBox.addView(b, blp);
            added++;
        }
        return added;
    }

    private static String errMsg(Exception e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    private static JSONArray parseIndex(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.isEmpty()) return null;
        try {
            if (t.startsWith("[")) return new JSONArray(t);
            JSONObject obj = new JSONObject(t);
            JSONArray arr = obj.optJSONArray("sheets");
            if (arr != null) return arr;
            arr = obj.optJSONArray("songs");
            if (arr != null) return arr;
            arr = obj.optJSONArray("items");
            if (arr != null) return arr;
            arr = obj.optJSONArray("data");
            if (arr != null) return arr;
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String firstNonEmpty(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, "");
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static void styleEdit(Activity a, EditText et) {
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#8A94A6"));
        et.setBackgroundColor(Color.parseColor("#1E2228"));
        et.setPadding(DarkUiHelper.dp(a, 8), DarkUiHelper.dp(a, 7),
                DarkUiHelper.dp(a, 8), DarkUiHelper.dp(a, 7));
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setTextSize(12);
    }

    private static LinearLayout.LayoutParams lp(Activity a, int topDp, int bottomDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, DarkUiHelper.dp(a, topDp), 0, DarkUiHelper.dp(a, bottomDp));
        return p;
    }
}

package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class BackgroundColorDialog {
    public static final int REQ_PICK_IMAGE = 2001;
    public static final int REQ_PICK_VIDEO = 2002;

    private static final String[] TARGET_KEYS = {"bgColor", "keyBgColor", "noteListBgColor", "sidebarItemBgColor"};

    public static void show(final Activity activity, final Runnable onChanged) {
        show(activity, onChanged, null);
    }

    public static void show(final Activity activity, final Runnable onChanged, final Runnable onRebuildMedia) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_color_picker, null);
        builder.setView(view);
        final AlertDialog dialog = builder.create();

        final TextView tabBg = view.findViewById(R.id.tab_target_bg);
        final TextView tabKey = view.findViewById(R.id.tab_target_key);
        final TextView tabList = view.findViewById(R.id.tab_target_list);
        final TextView tabMenu = view.findViewById(R.id.tab_target_menu);
        final SeekBar seekA = view.findViewById(R.id.seek_a);
        final SeekBar seekR = view.findViewById(R.id.seek_r);
        final SeekBar seekG = view.findViewById(R.id.seek_g);
        final SeekBar seekB = view.findViewById(R.id.seek_b);
        final TextView tvA = view.findViewById(R.id.tv_a);
        final TextView tvR = view.findViewById(R.id.tv_r);
        final TextView tvG = view.findViewById(R.id.tv_g);
        final TextView tvB = view.findViewById(R.id.tv_b);
        final View preview = view.findViewById(R.id.view_color_preview);
        final TextView status = view.findViewById(R.id.tv_bg_media_status);
        final Button btnPickImage = view.findViewById(R.id.btn_pick_bg_image);
        final Button btnPickVideo = view.findViewById(R.id.btn_pick_bg_video);
        final Button btnClear = view.findViewById(R.id.btn_clear_bg_media);
        final Button btnSwitch = view.findViewById(R.id.btn_switch_bg_media);

        final int[] target = {0};
        final boolean[] syncing = {false};

        final Runnable refreshTabs = () -> {
            TextView[] tabs = {tabBg, tabKey, tabList, tabMenu};
            for (int i = 0; i < tabs.length; i++) {
                TextView t = tabs[i];
                if (t == null) continue;
                boolean selected = i == target[0];
                t.setTextColor(Color.parseColor(selected ? "#FFFFFF" : "#B0B0B0"));
                t.setTypeface(selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            }
        };

        final Runnable syncFromConfig = () -> {
            int c;
            if (target[0] == 0) c = SkyKeyConfig.getBgColor(activity);
            else if (target[0] == 1) c = SkyKeyConfig.getKeyBgColor(activity);
            else if (target[0] == 2) c = SkyKeyConfig.getNoteListBgColor(activity);
            else c = SkyKeyConfig.getSidebarItemBgColor(activity);
            syncing[0] = true;
            seekA.setProgress(Color.alpha(c));
            seekR.setProgress(Color.red(c));
            seekG.setProgress(Color.green(c));
            seekB.setProgress(Color.blue(c));
            syncing[0] = false;
            tvA.setText(String.valueOf(Color.alpha(c)));
            tvR.setText(String.valueOf(Color.red(c)));
            tvG.setText(String.valueOf(Color.green(c)));
            tvB.setText(String.valueOf(Color.blue(c)));
            if (preview != null) preview.setBackgroundColor(c);
        };

        final Runnable refreshMediaStatus = () -> {
            if (status == null) return;
            File img = new File(activity.getFilesDir(), "bg_image.jpg");
            File vid = new File(activity.getFilesDir(), "bg_video.mp4");
            int type = SkyKeyConfig.getBgMediaType(activity);
            boolean hasImg = img.exists();
            boolean hasVid = vid.exists();
            if (type == 2 && !hasVid) type = hasImg ? 1 : 0;
            if (type == 1 && !hasImg) type = hasVid ? 2 : 0;
            if (type == 0 && (hasImg || hasVid)) type = hasVid ? 2 : 1;
            String s;
            if (type == 2) s = "当前：视频";
            else if (type == 1) s = "当前：图片";
            else s = "当前：无（纯色）";
            if (hasImg && hasVid) s += "（可切换）";
            status.setText(s);
            if (btnSwitch != null) btnSwitch.setVisibility(hasImg && hasVid ? View.VISIBLE : View.GONE);
        };

        View.OnClickListener tabClick = v -> {
            if (v.getId() == R.id.tab_target_bg) target[0] = 0;
            else if (v.getId() == R.id.tab_target_key) target[0] = 1;
            else if (v.getId() == R.id.tab_target_list) target[0] = 2;
            else target[0] = 3;
            refreshTabs.run();
            syncFromConfig.run();
        };
        if (tabBg != null) tabBg.setOnClickListener(tabClick);
        if (tabKey != null) tabKey.setOnClickListener(tabClick);
        if (tabList != null) tabList.setOnClickListener(tabClick);
        if (tabMenu != null) tabMenu.setOnClickListener(tabClick);

        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int a = seekA.getProgress();
                int r = seekR.getProgress();
                int g = seekG.getProgress();
                int b = seekB.getProgress();
                tvA.setText(String.valueOf(a));
                tvR.setText(String.valueOf(r));
                tvG.setText(String.valueOf(g));
                tvB.setText(String.valueOf(b));
                int color = Color.argb(a, r, g, b);
                if (preview != null) preview.setBackgroundColor(color);
                if (syncing[0] || !fromUser) return;

                if (target[0] == 0) SkyKeyConfig.setBgColor(activity, color);
                else if (target[0] == 1) SkyKeyConfig.setKeyBgColor(activity, color);
                else if (target[0] == 2) SkyKeyConfig.setNoteListBgColor(activity, color);
                else SkyKeyConfig.setSidebarItemBgColor(activity, color);
                if (onChanged != null) onChanged.run();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        seekA.setOnSeekBarChangeListener(listener);
        seekR.setOnSeekBarChangeListener(listener);
        seekG.setOnSeekBarChangeListener(listener);
        seekB.setOnSeekBarChangeListener(listener);

        if (btnPickImage != null) {
            btnPickImage.setOnClickListener(v -> {
                Intent it = new Intent(Intent.ACTION_GET_CONTENT);
                it.setType("image/*");
                activity.startActivityForResult(Intent.createChooser(it, "选择背景图片"), REQ_PICK_IMAGE);
            });
        }
        if (btnPickVideo != null) {
            btnPickVideo.setOnClickListener(v -> {
                Intent it = new Intent(Intent.ACTION_GET_CONTENT);
                it.setType("video/*");
                activity.startActivityForResult(Intent.createChooser(it, "选择背景视频"), REQ_PICK_VIDEO);
            });
        }
        if (btnClear != null) {
            btnClear.setOnClickListener(v -> {
                int type = SkyKeyConfig.getBgMediaType(activity);
                File img = new File(activity.getFilesDir(), "bg_image.jpg");
                File vid = new File(activity.getFilesDir(), "bg_video.mp4");
                if (type == 2) {
                    if (vid.exists()) vid.delete();
                    SkyKeyConfig.setBgMediaType(activity, img.exists() ? 1 : 0);
                } else if (type == 1) {
                    if (img.exists()) img.delete();
                    SkyKeyConfig.setBgMediaType(activity, vid.exists() ? 2 : 0);
                } else {
                    if (img.exists()) img.delete();
                    if (vid.exists()) vid.delete();
                    SkyKeyConfig.setBgMediaType(activity, 0);
                }
                refreshMediaStatus.run();
                if (onChanged != null) onChanged.run();
            });
        }
        if (btnSwitch != null) {
            btnSwitch.setOnClickListener(v -> {
                int type = SkyKeyConfig.getBgMediaType(activity);
                File img = new File(activity.getFilesDir(), "bg_image.jpg");
                File vid = new File(activity.getFilesDir(), "bg_video.mp4");
                if (type == 2 && img.exists()) SkyKeyConfig.setBgMediaType(activity, 1);
                else if (type == 1 && vid.exists()) SkyKeyConfig.setBgMediaType(activity, 2);
                refreshMediaStatus.run();
                if (onRebuildMedia != null) {
                    onRebuildMedia.run();
                } else if (onChanged != null) {
                    onChanged.run();
                }
            });
        }

        refreshTabs.run();
        syncFromConfig.run();
        refreshMediaStatus.run();

        dialog.show();
        DarkUiHelper.fitWidth(dialog, activity, 0.60f, 420);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
    }

    public static boolean handleResult(Activity activity, int requestCode, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return requestCode == REQ_PICK_IMAGE || requestCode == REQ_PICK_VIDEO;
        }
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_PICK_IMAGE) {
                saveImage(activity, uri);
                SkyKeyConfig.setBgMediaType(activity, 1);
                return true;
            } else if (requestCode == REQ_PICK_VIDEO) {
                saveVideo(activity, uri);
                SkyKeyConfig.setBgMediaType(activity, 2);
                return true;
            }
        } catch (Exception e) {
            android.widget.Toast.makeText(activity, "保存背景失败: " + e.getMessage(),
                    android.widget.Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }

    private static void saveImage(Activity activity, Uri uri) throws Exception {
        InputStream is = activity.getContentResolver().openInputStream(uri);
        Bitmap src = BitmapFactory.decodeStream(is);
        if (is != null) is.close();
        if (src == null) return;

        int maxW = activity.getResources().getDisplayMetrics().widthPixels;
        int maxH = activity.getResources().getDisplayMetrics().heightPixels;
        float scale = Math.min(1f, Math.min((float) maxW / src.getWidth(), (float) maxH / src.getHeight()));
        int w = Math.max(1, Math.round(src.getWidth() * scale));
        int h = Math.max(1, Math.round(src.getHeight() * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
        if (scaled != src) src.recycle();

        FileOutputStream fos = new FileOutputStream(new File(activity.getFilesDir(), "bg_image.jpg"));
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos);
        fos.close();
        scaled.recycle();
    }

    private static void saveVideo(Activity activity, Uri uri) throws Exception {
        InputStream is = activity.getContentResolver().openInputStream(uri);
        if (is == null) return;
        FileOutputStream fos = new FileOutputStream(new File(activity.getFilesDir(), "bg_video.mp4"));
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
        fos.close();
        is.close();
    }
}

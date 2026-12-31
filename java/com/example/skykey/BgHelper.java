package com.example.skykey;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.ImageView;

import java.io.File;

public class BgHelper {
    private final Activity activity;
    private final TextureView tex;
    private final ImageView imageLayer;
    private final View colorLayer;

    private MediaPlayer player;
    private String videoPath;
    private int videoW;
    private int videoH;

    public BgHelper(Activity activity, TextureView tex, ImageView imageLayer, View colorLayer) {
        this.activity = activity;
        this.tex = tex;
        this.imageLayer = imageLayer;
        this.colorLayer = colorLayer;
    }

    private File bgVideoFile() {
        return new File(activity.getFilesDir(), "bg_video.mp4");
    }

    private File bgImageFile() {
        return new File(activity.getFilesDir(), "bg_image.jpg");
    }

    public void apply() {
        if (colorLayer == null) return;
        int bgColor = SkyKeyConfig.getBgColor(activity);
        colorLayer.setBackgroundColor(bgColor);

        File vf = bgVideoFile();
        File imf = bgImageFile();
        boolean hasVideo = vf.exists();
        boolean hasImage = imf.exists();
        int mediaType = SkyKeyConfig.getBgMediaType(activity);
        if (mediaType == 2 && !hasVideo) mediaType = hasImage ? 1 : 0;
        else if (mediaType == 1 && !hasImage) mediaType = hasVideo ? 2 : 0;
        else if (mediaType == 0 && (hasVideo || hasImage)) mediaType = hasVideo ? 2 : 1;

        if (mediaType == 2 && hasVideo && tex != null) {
            if (imageLayer != null) imageLayer.setVisibility(View.GONE);
            tex.setVisibility(View.VISIBLE);
            startVideo(vf);
            return;
        }

        stopVideo();
        if (tex != null) tex.setVisibility(View.GONE);

        if (mediaType == 1 && hasImage && imageLayer != null) {
            Bitmap bm = decodeScaled(imf);
            if (bm != null) {
                imageLayer.setImageBitmap(bm);
                imageLayer.setVisibility(View.VISIBLE);
                return;
            }
        }
        if (imageLayer != null) {
            imageLayer.setImageBitmap(null);
            imageLayer.setVisibility(View.GONE);
        }
    }

    public void rebuild() {
        stopVideo();
        if (tex != null) {
            tex.setSurfaceTextureListener(null);
            tex.setVisibility(View.GONE);
        }
        if (imageLayer != null) {
            imageLayer.setImageBitmap(null);
            imageLayer.setVisibility(View.GONE);
        }
        apply();
    }

    public void onResume() {
        apply();
    }

    public void onPause() {
        if (player != null) {
            try { if (player.isPlaying()) player.pause(); } catch (Exception ignored) {}
        }
    }

    public void onDestroy() {
        stopVideo();
    }

    private Bitmap decodeScaled(File f) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        int reqW = activity.getResources().getDisplayMetrics().widthPixels;
        int reqH = activity.getResources().getDisplayMetrics().heightPixels;
        int sample = 1;
        while (opts.outWidth / sample > reqW * 2 && opts.outHeight / sample > reqH * 2) {
            sample *= 2;
        }
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = sample;
        Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        if (bm == null) return null;
        float scale = Math.min(1f, Math.min((float) reqW / bm.getWidth(), (float) reqH / bm.getHeight()));
        if (scale < 0.99f) {
            Bitmap scaled = Bitmap.createScaledBitmap(
                    bm,
                    Math.max(1, Math.round(bm.getWidth() * scale)),
                    Math.max(1, Math.round(bm.getHeight() * scale)),
                    true);
            if (scaled != bm) bm.recycle();
            return scaled;
        }
        return bm;
    }

    private void startVideo(final File vf) {
        if (tex == null) return;
        if (player != null && vf.getAbsolutePath().equals(videoPath) && tex.isAvailable()) {
            try {
                if (!player.isPlaying()) player.start();
            } catch (Exception ignored) {}
            updateTransform();
            return;
        }
        stopVideo();
        videoPath = vf.getAbsolutePath();
        if (tex.isAvailable()) {
            prepare(vf);
            updateTransform();
        } else {
            tex.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                    prepare(vf);
                    updateTransform();
                }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
                    updateTransform();
                }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
            });
        }
    }

    private void prepare(final File vf) {
        if (player != null) {
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
        player = new MediaPlayer();
        try {
            player.setDataSource(vf.getAbsolutePath());
            SurfaceTexture st = tex.getSurfaceTexture();
            if (st != null) player.setSurface(new Surface(st));
            player.setLooping(true);
            player.setVolume(0f, 0f);
            player.setOnPreparedListener(mp -> {
                videoW = mp.getVideoWidth();
                videoH = mp.getVideoHeight();
                mp.start();
                updateTransform();
            });
            player.setOnVideoSizeChangedListener((mp, w, h) -> {
                videoW = w;
                videoH = h;
                updateTransform();
            });
            player.prepareAsync();
        } catch (Exception e) {
            stopVideo();
        }
    }

    private void stopVideo() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
        videoPath = null;
        videoW = 0;
        videoH = 0;
    }

    private void updateTransform() {
        if (tex == null || videoW <= 0 || videoH <= 0) return;
        int vw = tex.getWidth();
        int vh = tex.getHeight();
        if (vw <= 0 || vh <= 0) return;
        float scale = Math.max((float) vw / videoW, (float) vh / videoH);
        float dx = (vw - videoW * scale) / 2f;
        float dy = (vh - videoH * scale) / 2f;
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        tex.setTransform(m);
    }
}

package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.io.File;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.net.Uri;
import android.content.Intent;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.animation.ObjectAnimator;
import android.view.MotionEvent;
import android.view.Gravity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.view.Surface;
import android.graphics.SurfaceTexture;
import android.view.TextureView;
import android.media.SoundPool;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private final int SAMPLE_RATE = 44100;

    private String[] noteNames = {
            "c4", "d4", "e4", "f4", "g4",
            "a4", "b4", "c5", "d5", "e5",
            "f5", "g5", "a5", "b5", "c6"
    };

    private static final int REQ_PICK_BG_IMAGE = 1001;
    private static final int REQ_PICK_BG_VIDEO = 1002;
    private int currentBgColor = Color.parseColor("#2C313A");
    private Bitmap cachedBgBitmap;
    private String cachedBgPath;
    private TextView bgMediaStatusView;
    private Button btnSwitchBgMedia;
    private int bgMediaType = 0; // 0=none,1=image,2=video
    private MediaPlayer bgVideoPlayer;
    private String bgVideoPath;
    private int videoW = 0;
    private int videoH = 0;
    private TextView bgVideoStatusView;
    private int currentKeyBgColor = Color.parseColor("#525F6E");
    private int currentNoteListBgColor = Color.parseColor("#1E2228");
    private int currentThemeColor = Color.parseColor("#FF7F24");
    private int currentInstrumentMode = 0; // 0 = WAV, 1 = Synth
    private int currentTranspose = 0;      // 半音移调 0..11
    private int currentOctaveShift = 0;    // 八度偏移 -2..2

    private SoundPool soundPool;
    private int[] soundIds = new int[15];

    private AudioTrack synthTrack;
    private boolean isSynthRunning = false;
    private List<SynthNote> activeNotes = new ArrayList<>();

    // 合成器参数
    private int synthWaveform = 0;
    private double synthAttackTime = 0.05;
    private double synthDecayTime = 1.0;
    private double synthDetune = 0.0;
    private double synthVibrato = 0.0;

    // 节拍器参数
    private volatile boolean metronomeRunning = false;
    private volatile int metronomeBpm = 100;
    private volatile int metronomeBeatsPerBar = 4;
    private volatile int metronomeSubdivision = 1; // 1=四分 2=八分 3=三连音 4=十六分
    private AlertDialog metronomeDialog = null;
    private TextView metronomeBeatView = null;
    private Button metronomeToggleBtn = null;

    // 缩放记录
    private float savedKeyboardScale = 1.0f;
    private float savedSidebarScale = 1.0f;

    private List<View> keyViews = new ArrayList<>();
    private SharedPreferences prefs;
    private SidebarMenu sidebarMenu;

    // 侧边栏原始尺寸记录
    private int sidebarBaseWidth = 0;
    private int subSidebarBaseWidth = 0;
    private View subSidebarKey;
    private LinearLayout layoutKeyList;
    private TextView tvOctShift;
    private final Map<View, int[]> sidebarSizes = new HashMap<>();
    private Map<TextView, Float> sidebarTexts = new HashMap<>();
    private Map<ImageView, int[]> sidebarIcons = new HashMap<>();
    private Map<View, int[]> sidebarPaddings = new HashMap<>();
    private Map<View, int[]> sidebarMargins = new HashMap<>();

    private static class SynthNote {
        double phase1, phase2, freq, time;

        SynthNote(double freq) {
            this.freq = freq;
            this.phase1 = 0;
            this.phase2 = 0;
            this.time = 0;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        loadPreferences();

        initSoundPool();
        initSynthEngine();
        initKeyboard();
        initSidebar();
        applySavedPreferences();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void loadPreferences() {
        currentBgColor = prefs.getInt("bgColor", currentBgColor);
        currentKeyBgColor = prefs.getInt("keyBgColor", currentKeyBgColor);
        currentNoteListBgColor = prefs.getInt("noteListBgColor", currentNoteListBgColor);
        currentThemeColor = prefs.getInt("themeColor", currentThemeColor);
        currentInstrumentMode = prefs.getInt("instrumentMode", currentInstrumentMode);
        currentTranspose = prefs.getInt("transpose", 0);
        currentOctaveShift = prefs.getInt("octaveShift", 0);

        synthWaveform = prefs.getInt("synthWaveform", synthWaveform);
        synthAttackTime = prefs.getFloat("synthAttackTime", (float) synthAttackTime);
        synthDecayTime = prefs.getFloat("synthDecayTime", (float) synthDecayTime);
        synthDetune = prefs.getFloat("synthDetune", (float) synthDetune);
        synthVibrato = prefs.getFloat("synthVibrato", (float) synthVibrato);

        savedKeyboardScale = prefs.getFloat("keyboardScale", 1.0f);
        savedSidebarScale = prefs.getFloat("sidebarScale", 1.0f);

        metronomeBpm = prefs.getInt("metroBpm", metronomeBpm);
        metronomeBeatsPerBar = prefs.getInt("metroBeats", metronomeBeatsPerBar);
        metronomeSubdivision = prefs.getInt("metroSub", metronomeSubdivision);

        bgMediaType = prefs.getInt("bgMediaType", 0);
        if (bgMediaType == 0) {
            if (getBgVideoFile().exists()) bgMediaType = 2;
            else if (getBgImageFile().exists()) bgMediaType = 1;
        }
    }

    private void applySavedPreferences() {
        applyMainRootBackground();
        applyKeyboardColor(currentThemeColor);
        applyKeyboardBgColor(currentKeyBgColor);
        updateInstrumentSidebarLabel();

        View keyboardContainer = findViewById(R.id.keyboard_container);
        keyboardContainer.setScaleX(savedKeyboardScale);
        keyboardContainer.setScaleY(savedKeyboardScale);

        if (sidebarMenu != null) sidebarMenu.applyScale(SkyKeyConfig.getSidebarScale(this));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (sidebarMenu != null) sidebarMenu.handleOutsideTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        currentBgColor = p.getInt("bgColor", currentBgColor);
        currentThemeColor = p.getInt("themeColor", currentThemeColor);
        currentInstrumentMode = p.getInt("instrumentMode", currentInstrumentMode);
        currentKeyBgColor = p.getInt("keyBgColor", currentKeyBgColor);
        currentNoteListBgColor = p.getInt("noteListBgColor", currentNoteListBgColor);
        currentTranspose = p.getInt("transpose", currentTranspose);
        currentOctaveShift = p.getInt("octaveShift", currentOctaveShift);
        savedKeyboardScale = p.getFloat("keyboardScale", savedKeyboardScale);
        savedSidebarScale = p.getFloat("sidebarScale", savedSidebarScale);
        bgMediaType = p.getInt("bgMediaType", bgMediaType);

        applyMainRootBackground();
        applyKeyboardColor(currentThemeColor);
        applyKeyboardBgColor(currentKeyBgColor);
        updateInstrumentSidebarLabel();
        View keyboardContainer = findViewById(R.id.keyboard_container);
        if (keyboardContainer != null) {
            keyboardContainer.setScaleX(savedKeyboardScale);
            keyboardContainer.setScaleY(savedKeyboardScale);
        }
        if (sidebarMenu != null) {
            sidebarMenu.applyScale(SkyKeyConfig.getSidebarScale(this));
            sidebarMenu.refreshLabels();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (BackgroundColorDialog.handleResult(this, requestCode, resultCode, data)) {
            cachedBgBitmap = null;
            cachedBgPath = null;
            onSidebarConfigChanged();
            return;
        }
        if (requestCode == REQ_PICK_BG_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            saveBgImageFromUri(data.getData());
            bgMediaType = 1;
            prefs.edit().putInt("bgMediaType", bgMediaType).apply();
            applyMainRootBackground();
            Toast.makeText(this, "已设置背景图片", Toast.LENGTH_SHORT).show();
        } else if (requestCode == REQ_PICK_BG_VIDEO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            saveBgVideoFromUri(data.getData());
            bgMediaType = 2;
            prefs.edit().putInt("bgMediaType", bgMediaType).apply();
            applyMainRootBackground();
            Toast.makeText(this, "已设置背景视频", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (metronomeRunning) {
            metronomeRunning = false;
            if (metronomeToggleBtn != null) metronomeToggleBtn.setText("开始");
            if (metronomeBeatView != null) metronomeBeatView.setText("已停止");
            updateMetronomeSidebarLabel();
        }
        if (bgVideoPlayer != null) {
            try { if (bgVideoPlayer.isPlaying()) bgVideoPlayer.pause(); } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        metronomeRunning = false;
        isSynthRunning = false;
        if (synthTrack != null) {
            synthTrack.release();
            synthTrack = null;
        }
        if (soundPool != null) {
            soundPool.release();
        }
        stopBgVideo();
    }

    // ================= 实体键盘真实键位 =================
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() > 0) return true;

        int unicode = event.getUnicodeChar(event.getMetaState());
        if (unicode == 0) return super.onKeyDown(keyCode, event);

        char c = (char) unicode;
        int index = -1;

        switch (c) {
            // 第一行: Y U I O P
            case 'y': case 'Y': index = 0; break;
            case 'u': case 'U': index = 1; break;
            case 'i': case 'I': index = 2; break;
            case 'o': case 'O': index = 3; break;
            case 'p': case 'P': index = 4; break;

            // 第二行: H J K L ;
            case 'h': case 'H': index = 5; break;
            case 'j': case 'J': index = 6; break;
            case 'k': case 'K': index = 7; break;
            case 'l': case 'L': index = 8; break;
            case ';': case ':': index = 9; break;

            // 第三行: N M , . /
            case 'n': case 'N': index = 10; break;
            case 'm': case 'M': index = 11; break;
            case ',': case '<': index = 12; break;
            case '.': case '>': index = 13; break;
            case '/': case '?': index = 14; break;
        }

        if (index != -1 && index < keyViews.size()) {
            keyViews.get(index).performClick();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ================= 音频引擎 =================
    private void initSoundPool() {
        soundPool = new SoundPool.Builder()
                .setMaxStreams(20)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .build();

        for (int i = 0; i < noteNames.length; i++) {
            String resName = "note_" + noteNames[i];
            int resId = getResources().getIdentifier(resName, "raw", getPackageName());
            if (resId != 0) soundIds[i] = soundPool.load(this, resId, 1);
        }
    }

    private void initSynthEngine() {
        int minBufferSize = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);

        synthTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(minBufferSize * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        isSynthRunning = true;
        synthTrack.play();

        new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            int chunkSize = 256;
            short[] mixBuffer = new short[chunkSize];

            // 节拍器音频线程私有状态
            boolean metroWasRunning = false;
            double metroSampleCounter = 0;
            int metroSubIndex = 0;

            // 当前节拍器 click 脉冲状态
            int clickSamplesLeft = 0;
            double clickPhase = 0;
            double clickFreq = 1600.0;
            double clickAmp = 0.85;
            final int CLICK_TOTAL_SAMPLES = 1500; // ~34ms

            while (isSynthRunning) {
                for (int i = 0; i < chunkSize; i++) mixBuffer[i] = 0;

                // 1. 合成器音符
                synchronized (activeNotes) {
                    for (SynthNote note : activeNotes) {
                        for (int i = 0; i < chunkSize; i++) {
                            double currentTime = note.time / (double) SAMPLE_RATE;
                            double envelope = 0;
                            if (currentTime < synthAttackTime) {
                                envelope = currentTime / synthAttackTime;
                            } else if (currentTime < synthAttackTime + synthDecayTime) {
                                double decayProgress = (currentTime - synthAttackTime) / synthDecayTime;
                                envelope = Math.exp(-5.0 * decayProgress);
                            }

                            double vibratoOffset = Math.sin(currentTime * 2.0 * Math.PI * 5.0) * (synthVibrato * 20.0);
                            double currentFreq = note.freq + vibratoOffset;

                            double wave1 = getWaveSample(note.phase1);
                            double wave2 = getWaveSample(note.phase2);
                            double sample = (wave1 + wave2 * synthDetune) / (1.0 + synthDetune);

                            note.phase1 += 2.0 * Math.PI * currentFreq / SAMPLE_RATE;
                            if (note.phase1 > 2.0 * Math.PI) note.phase1 -= 2.0 * Math.PI;
                            note.phase2 += 2.0 * Math.PI * (currentFreq * 1.005) / SAMPLE_RATE;
                            if (note.phase2 > 2.0 * Math.PI) note.phase2 -= 2.0 * Math.PI;

                            mixBuffer[i] += (short) (sample * envelope * Short.MAX_VALUE * 0.15);
                            note.time++;
                        }
                    }
                    activeNotes.removeIf(n -> (n.time / (double) SAMPLE_RATE) > (synthAttackTime + synthDecayTime));
                }

                // 2. 节拍器按采样点调度
                if (metronomeRunning) {
                    int bpm = metronomeBpm;
                    int beats = metronomeBeatsPerBar;
                    int sub = metronomeSubdivision;
                    double samplesPerBeat = SAMPLE_RATE * 60.0 / bpm;
                    double samplesPerSub = samplesPerBeat / sub;

                    boolean triggered = false;
                    int triggerSubIndex = 0;

                    if (!metroWasRunning) {
                        metroWasRunning = true;
                        metroSampleCounter = 0;
                        metroSubIndex = 0;
                        triggered = true;
                        triggerSubIndex = 0;
                    } else {
                        metroSampleCounter += chunkSize;
                        while (metroSampleCounter >= samplesPerSub) {
                            metroSampleCounter -= samplesPerSub;
                            metroSubIndex = (metroSubIndex + 1) % (beats * sub);
                            triggered = true;
                            triggerSubIndex = metroSubIndex;
                        }
                    }

                    if (triggered) {
                        int subPos = triggerSubIndex % sub;
                        boolean isAccent = (triggerSubIndex == 0);
                        if (isAccent) {
                            clickFreq = 1600.0;
                            clickAmp = 0.85;
                        } else if (subPos == 0) {
                            clickFreq = 1000.0;
                            clickAmp = 0.55;
                        } else {
                            clickFreq = 720.0;
                            clickAmp = 0.35;
                        }
                        clickSamplesLeft = CLICK_TOTAL_SAMPLES;
                        clickPhase = 0;

                        final int uiBeat = (triggerSubIndex / sub) + 1;
                        final int uiTotalBeats = beats;
                        final int uiSubPos = subPos;
                        final int uiSub = sub;
                        final boolean uiAccent = isAccent;
                        runOnUiThread(() -> updateMetronomeIndicator(uiBeat, uiTotalBeats, uiSubPos, uiSub, uiAccent));
                    }
                } else {
                    metroWasRunning = false;
                }

                // 3. 把节拍器 click 混入当前 buffer
                if (clickSamplesLeft > 0) {
                    for (int i = 0; i < chunkSize && clickSamplesLeft > 0; i++) {
                        double ct = (CLICK_TOTAL_SAMPLES - clickSamplesLeft) / (double) SAMPLE_RATE;
                        double env = Math.exp(-90.0 * ct);
                        double cs = Math.sin(clickPhase) * env * clickAmp;
                        clickPhase += 2.0 * Math.PI * clickFreq / SAMPLE_RATE;
                        mixBuffer[i] += (short) (cs * Short.MAX_VALUE);
                        clickSamplesLeft--;
                    }
                }

                // 4. 防削波并写入
                for (int i = 0; i < chunkSize; i++) {
                    if (mixBuffer[i] > Short.MAX_VALUE) mixBuffer[i] = Short.MAX_VALUE;
                    else if (mixBuffer[i] < Short.MIN_VALUE) mixBuffer[i] = Short.MIN_VALUE;
                }

                if (synthTrack != null) {
                    synthTrack.write(mixBuffer, 0, chunkSize);
                }
            }
        }).start();
    }

    private double getWaveSample(double phase) {
        switch (synthWaveform) {
            case 0: return Math.sin(phase);
            case 1: return Math.sin(phase) >= 0 ? 1.0 : -1.0;
            case 2: return (phase / Math.PI) - 1.0;
            case 3:
                double p = phase / (2.0 * Math.PI);
                return 4.0 * Math.abs(p - Math.floor(p + 0.5)) - 1.0;
            default: return Math.sin(phase);
        }
    }

    private void initKeyboard() {
        LinearLayout keyboardContainer = findViewById(R.id.keyboard_container);
        int index = 0;
        for (int i = 0; i < keyboardContainer.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) keyboardContainer.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                View keyView = row.getChildAt(j);
                keyViews.add(keyView);
                final int currentIndex = index;
                keyView.setOnClickListener(v -> {
                    playNote(currentIndex);
                    keyView.setAlpha(0.5f);
                    keyView.postDelayed(() -> keyView.setAlpha(1.0f), 100);
                });
                index++;
            }
        }
    }

    private void playNote(int index) {
        if (index >= noteNames.length) return;

        int totalSemitoneShift = currentTranspose + (currentOctaveShift * 12);

        if (currentInstrumentMode == 0) {
            if (soundIds[index] != 0) {
                float rate = (float) Math.pow(2.0, totalSemitoneShift / 12.0);
                soundPool.play(soundIds[index], 1.0f, 1.0f, 1, 0, rate);
            }
        } else {
            double baseFreq = 261.63;
            int semitoneOffset = (index % 12) + (index >= 12 ? 12 : 0);
            double freq = baseFreq * Math.pow(2.0, (semitoneOffset + totalSemitoneShift) / 12.0);

            synchronized (activeNotes) {
                if (activeNotes.size() >= 15) activeNotes.remove(0);
                activeNotes.add(new SynthNote(freq));
            }
        }
    }

    private void initSidebar() {
        sidebarMenu = new SidebarMenu(this, R.id.sidebar, R.id.sub_sidebar_key,
                new SidebarMenu.Callback() {
                    @Override public void onConfigChanged() { onSidebarConfigChanged(); }
                    @Override public void onResize(float keyScale, float sidebarScale) {
                        savedKeyboardScale = keyScale;
                        View kc = findViewById(R.id.keyboard_container);
                        if (kc != null) { kc.setScaleX(keyScale); kc.setScaleY(keyScale); }
                    }
                    @Override public float getKeyboardScale() { return savedKeyboardScale; }
                    @Override public void onRebuildMedia() { rebuildBgMedia(); }
                });
        sidebarMenu.addItem("节拍器", android.R.drawable.ic_menu_recent_history, this::showMetronomeDialog);
        sidebarMenu.addItem("编曲", android.R.drawable.ic_menu_edit,
                () -> startActivity(new android.content.Intent(this, ArrangerActivity.class)));
        sidebarMenu.addItem("练习", android.R.drawable.ic_media_play, () -> startActivity(new android.content.Intent(this, PracticeActivity.class)));

        findViewById(R.id.btn_menu).setOnClickListener(v -> sidebarMenu.toggle());
    }

    private void onSidebarConfigChanged() {
        currentInstrumentMode = SkyKeyConfig.getInstrumentMode(this);
        currentTranspose = SkyKeyConfig.getTranspose(this);
        currentOctaveShift = SkyKeyConfig.getOctaveShift(this);
        currentThemeColor = SkyKeyConfig.getThemeColor(this);
        currentKeyBgColor = SkyKeyConfig.getKeyBgColor(this);
        currentBgColor = SkyKeyConfig.getBgColor(this);
        bgMediaType = SkyKeyConfig.getBgMediaType(this);
        synthWaveform = SkyKeyConfig.getSynthWaveform(this);
        synthAttackTime = SkyKeyConfig.getSynthAttack(this);
        synthDecayTime = SkyKeyConfig.getSynthDecay(this);
        synthDetune = SkyKeyConfig.getSynthDetune(this);
        synthVibrato = SkyKeyConfig.getSynthVibrato(this);
        applyMainRootBackground();
        applyKeyboardColor(currentThemeColor);
        applyKeyboardBgColor(currentKeyBgColor);
        if (sidebarMenu != null) sidebarMenu.refreshLabels();
    
        if (sidebarMenu != null) sidebarMenu.refreshColors();
}

    private void applyDarkSpinner(final Spinner spinner, String[] items) {
        if (spinner == null) return;
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(12);
                tv.setPadding(dp(8), dp(4), dp(8), dp(4));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(12);
                tv.setBackgroundColor(Color.parseColor("#2C313A"));
                tv.setPadding(dp(8), dp(8), dp(8), dp(8));
                return tv;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E2228"));
        bg.setCornerRadius(dp(3));
        bg.setStroke(dp(1), Color.parseColor("#4A5C70"));
        spinner.setBackground(bg);
        spinner.setPopupBackgroundDrawable(new ColorDrawable(Color.parseColor("#2C313A")));
    }

    private void styleDarkButton(Button b) {
        if (b == null) return;
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(8), 0, dp(8), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#4A5C70"));
        bg.setCornerRadius(dp(3));
        b.setBackground(bg);
    }

    private void fitDialogWidth(AlertDialog dialog, float ratio, int maxDp) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window win = dialog.getWindow();
        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams();
        wlp.copyFrom(win.getAttributes());
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int targetW = Math.min((int) (screenW * ratio), dp(maxDp));
        targetW = Math.max(dp(280), Math.min(screenW - dp(24), targetW));
        wlp.width = targetW;
        wlp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        win.setAttributes(wlp);
    }

    // ================= 节拍器 UI =================
    private void updateMetronomeIndicator(int beat, int totalBeats, int subPos, int sub, boolean isAccent) {
        TextView tv = metronomeBeatView;
        if (tv == null) return;

        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= totalBeats; i++) {
            if (i == beat) {
                sb.append((subPos == 0 && isAccent) ? "◉" : "●");
            } else {
                sb.append("○");
            }
            if (i < totalBeats) sb.append(" ");
        }
        if (sub > 1) {
            sb.append("  [").append(subPos + 1).append("/").append(sub).append("]");
        }
        tv.setText(sb.toString());
    }

    private void updateMetronomeSidebarLabel() {
        View btn = findViewById(R.id.btn_metronome);
        if (btn instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) btn;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c instanceof TextView) {
                    ((TextView) c).setText(metronomeRunning ? "节拍器 ●" : "节拍器");
                }
            }
        }
    }

    private void showMetronomeDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_metronome, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        metronomeDialog = dialog;

        TextView tvIndicator = view.findViewById(R.id.tv_metro_indicator);
        TextView tvBpm = view.findViewById(R.id.tv_metro_bpm);
        SeekBar seekBpm = view.findViewById(R.id.seek_metro_bpm);
        Spinner spinnerBeats = view.findViewById(R.id.spinner_metro_beats);
        Spinner spinnerSubdiv = view.findViewById(R.id.spinner_metro_subdiv);
        Button btnToggle = view.findViewById(R.id.btn_metro_toggle);
        Button btnClose = view.findViewById(R.id.btn_metro_close);

        styleDarkButton(btnToggle);
        styleDarkButton(btnClose);

        metronomeBeatView = tvIndicator;
        metronomeToggleBtn = btnToggle;

        seekBpm.setMax(200);
        seekBpm.setProgress(Math.max(0, Math.min(200, metronomeBpm - 40)));
        tvBpm.setText("速度: " + metronomeBpm + " BPM");
        btnToggle.setText(metronomeRunning ? "停止" : "开始");
        if (!metronomeRunning) {
            tvIndicator.setText("● ○ ○ ○");
        }

        seekBpm.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                metronomeBpm = 40 + progress;
                tvBpm.setText("速度: " + metronomeBpm + " BPM");
                prefs.edit().putInt("metroBpm", metronomeBpm).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        final String[] beatLabels = {"2/4 (2 拍)", "3/4 (3 拍)", "4/4 (4 拍)", "6/8 (6 拍)"};
        final int[] beatValues = {2, 3, 4, 6};
        applyDarkSpinner(spinnerBeats, beatLabels);

        int beatSel = 2;
        for (int i = 0; i < beatValues.length; i++) {
            if (beatValues[i] == metronomeBeatsPerBar) {
                beatSel = i;
                break;
            }
        }
        spinnerBeats.setSelection(beatSel);
        spinnerBeats.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                metronomeBeatsPerBar = beatValues[position];
                prefs.edit().putInt("metroBeats", metronomeBeatsPerBar).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        final String[] subLabels = {"四分音符 (♩)", "八分音符 (♪)", "三连音 (♪³)", "十六分音符 (♬)"};
        final int[] subValues = {1, 2, 3, 4};
        applyDarkSpinner(spinnerSubdiv, subLabels);

        int subSel = 0;
        for (int i = 0; i < subValues.length; i++) {
            if (subValues[i] == metronomeSubdivision) {
                subSel = i;
                break;
            }
        }
        spinnerSubdiv.setSelection(subSel);
        spinnerSubdiv.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                metronomeSubdivision = subValues[position];
                prefs.edit().putInt("metroSub", metronomeSubdivision).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        btnToggle.setOnClickListener(v -> {
            metronomeRunning = !metronomeRunning;
            btnToggle.setText(metronomeRunning ? "停止" : "开始");
            if (!metronomeRunning) {
                tvIndicator.setText("已停止");
            }
            updateMetronomeSidebarLabel();
        });

        btnClose.setOnClickListener(v -> dialog.dismiss());

        dialog.setOnDismissListener(d -> {
            metronomeDialog = null;
            metronomeBeatView = null;
            metronomeToggleBtn = null;
            updateMetronomeSidebarLabel();
        });

        dialog.show();
        fitDialogWidth(dialog, 0.56f, 400);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        updateMetronomeSidebarLabel();
    }

    // ================= 侧边栏缩放 =================
    private void recordSidebarUi(View view) {
        if (view.getId() == R.id.sidebar) sidebarBaseWidth = view.getLayoutParams().width;
        if (view.getId() == R.id.sub_sidebar_key) subSidebarBaseWidth = view.getLayoutParams().width;
        if (view.getLayoutParams() != null
                && view.getLayoutParams().width > 0
                && view.getLayoutParams().height > 0) {
            sidebarSizes.put(view, new int[]{view.getLayoutParams().width, view.getLayoutParams().height});
        }
        if (view instanceof TextView) sidebarTexts.put((TextView) view, ((TextView) view).getTextSize());
        else if (view instanceof ImageView) sidebarIcons.put((ImageView) view, new int[]{view.getLayoutParams().width, view.getLayoutParams().height});

        sidebarPaddings.put(view, new int[]{view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), view.getPaddingBottom()});

        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            sidebarMargins.put(view, new int[]{lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin});
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) recordSidebarUi(group.getChildAt(i));
        }
    }

    private void showResizeDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(12), dp(12), dp(12), dp(10));
        layout.setBackgroundColor(Color.parseColor("#2C313A"));

        TextView title = new TextView(this);
        title.setText("调整大小");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(6));
        layout.addView(title);

        final TextView tvKeyVal = new TextView(this);
        tvKeyVal.setText("键盘大小: " + Math.round(savedKeyboardScale * 100) + "%");
        tvKeyVal.setTextColor(Color.parseColor("#D0D6E0"));
        tvKeyVal.setTextSize(12);
        layout.addView(tvKeyVal);

        SeekBar seekBarScale = new SeekBar(this);
        seekBarScale.setMax(200);
        seekBarScale.setProgress((int) (savedKeyboardScale * 100));
        seekBarScale.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track, getTheme()));
        seekBarScale.setThumb(getResources().getDrawable(R.drawable.sb_thumb, getTheme()));
        layout.addView(seekBarScale);

        final TextView tvSideVal = new TextView(this);
        tvSideVal.setText("侧边栏大小: " + Math.round(savedSidebarScale * 100) + "%");
        tvSideVal.setTextColor(Color.parseColor("#D0D6E0"));
        tvSideVal.setTextSize(12);
        tvSideVal.setPadding(0, dp(8), 0, 0);
        layout.addView(tvSideVal);

        SeekBar seekBarFont = new SeekBar(this);
        seekBarFont.setMax(200);
        seekBarFont.setProgress((int) (savedSidebarScale * 100));
        seekBarFont.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track, getTheme()));
        seekBarFont.setThumb(getResources().getDrawable(R.drawable.sb_thumb, getTheme()));
        layout.addView(seekBarFont);

        View keyboardContainer = findViewById(R.id.keyboard_container);

        seekBarScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < 40) { seekBar.setProgress(40); return; }
                savedKeyboardScale = progress / 100f;
                tvKeyVal.setText("键盘大小: " + progress + "%");
                keyboardContainer.setScaleX(savedKeyboardScale);
                keyboardContainer.setScaleY(savedKeyboardScale);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("keyboardScale", savedKeyboardScale).apply();
            }
        });

        seekBarFont.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < 50) { seekBar.setProgress(50); return; }
                savedSidebarScale = progress / 100f;
                tvSideVal.setText("侧边栏大小: " + progress + "%");
                applySidebarScale(savedSidebarScale);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("sidebarScale", savedSidebarScale).apply();
            }
        });

        Button btnClose = new Button(this);
        btnClose.setText("完成");
        styleDarkButton(btnClose);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        btnLp.setMargins(0, dp(8), 0, 0);
        btnClose.setLayoutParams(btnLp);
        layout.addView(btnClose);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setView(layout);
        AlertDialog dialog = builder.create();
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        fitDialogWidth(dialog, 0.56f, 400);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
    }

    private void applySidebarScale(float scale) {
        View sidebar = findViewById(R.id.sidebar);
        if (sidebarBaseWidth > 0) {
            ViewGroup.LayoutParams lp = sidebar.getLayoutParams();
            lp.width = (int) (sidebarBaseWidth * scale);
            sidebar.setLayoutParams(lp);
        }
        scaleSidebarRecursive(sidebar, scale);

        if (subSidebarKey != null && subSidebarBaseWidth > 0) {
            ViewGroup.LayoutParams slp = subSidebarKey.getLayoutParams();
            slp.width = (int) (subSidebarBaseWidth * scale);
            subSidebarKey.setLayoutParams(slp);
            scaleSidebarRecursive(subSidebarKey, scale);
        }
    }

    private void scaleSidebarRecursive(View view, float scale) {
        int[] fixedSize = sidebarSizes.get(view);
        if (fixedSize != null && view.getLayoutParams() != null) {
            ViewGroup.LayoutParams vlp = view.getLayoutParams();
            vlp.width = (int) (fixedSize[0] * scale);
            vlp.height = (int) (fixedSize[1] * scale);
            view.setLayoutParams(vlp);
        }
        if (sidebarTexts.containsKey(view)) ((TextView) view).setTextSize(TypedValue.COMPLEX_UNIT_PX, sidebarTexts.get(view) * scale);
        if (sidebarIcons.containsKey(view)) {
            ViewGroup.LayoutParams ilp = view.getLayoutParams();
            int[] size = sidebarIcons.get(view);
            ilp.width = (int) (size[0] * scale);
            ilp.height = (int) (size[1] * scale);
            view.setLayoutParams(ilp);
        }
        if (sidebarPaddings.containsKey(view)) {
            int[] p = sidebarPaddings.get(view);
            view.setPadding((int) (p[0] * scale), (int) (p[1] * scale), (int) (p[2] * scale), (int) (p[3] * scale));
        }
        if (sidebarMargins.containsKey(view) && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            int[] m = sidebarMargins.get(view);
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            mlp.leftMargin = (int) (m[0] * scale);
            mlp.topMargin = (int) (m[1] * scale);
            mlp.rightMargin = (int) (m[2] * scale);
            mlp.bottomMargin = (int) (m[3] * scale);
            view.setLayoutParams(mlp);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) scaleSidebarRecursive(group.getChildAt(i), scale);
        }
    }

    // ================= 合成器设置 =================
    private void showSynthSettings() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_synth, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        Spinner spinner = view.findViewById(R.id.spinner_waveform);
        String[] waves = {"正弦波 (柔和)", "方波 (8-bit)", "锯齿波 (电子)", "三角波 (空灵)"};
        applyDarkSpinner(spinner, waves);
        spinner.setSelection(synthWaveform);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                synthWaveform = position;
                prefs.edit().putInt("synthWaveform", synthWaveform).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        SeekBar seekAttack = view.findViewById(R.id.seek_attack);
        TextView tvAttack = view.findViewById(R.id.tv_attack_val);
        seekAttack.setMax(100);
        seekAttack.setProgress((int) (synthAttackTime * 100));
        tvAttack.setText(String.format("%.2fs", synthAttackTime));
        seekAttack.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                synthAttackTime = progress / 100.0;
                if (synthAttackTime < 0.01) synthAttackTime = 0.01;
                tvAttack.setText(String.format("%.2fs", synthAttackTime));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("synthAttackTime", (float) synthAttackTime).apply();
            }
        });

        SeekBar seekDecay = view.findViewById(R.id.seek_decay);
        TextView tvDecay = view.findViewById(R.id.tv_decay_val);
        seekDecay.setMax(50);
        seekDecay.setProgress(Math.max(0, (int) (synthDecayTime * 10) - 1));
        tvDecay.setText(String.format("%.1fs", synthDecayTime));
        seekDecay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                synthDecayTime = (progress + 1) / 10.0;
                tvDecay.setText(String.format("%.1fs", synthDecayTime));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("synthDecayTime", (float) synthDecayTime).apply();
            }
        });

        SeekBar seekDetune = view.findViewById(R.id.seek_detune);
        TextView tvDetune = view.findViewById(R.id.tv_detune_val);
        seekDetune.setMax(100);
        seekDetune.setProgress((int) (synthDetune * 10));
        tvDetune.setText(String.format("%.1f", synthDetune));
        seekDetune.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                synthDetune = progress / 10.0;
                tvDetune.setText(String.format("%.1f", synthDetune));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("synthDetune", (float) synthDetune).apply();
            }
        });

        SeekBar seekVibrato = view.findViewById(R.id.seek_vibrato);
        TextView tvVibrato = view.findViewById(R.id.tv_vibrato_val);
        seekVibrato.setMax(100);
        seekVibrato.setProgress((int) (synthVibrato * 100));
        tvVibrato.setText(String.format("%.0f%%", synthVibrato * 100));
        seekVibrato.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                synthVibrato = progress / 100.0;
                tvVibrato.setText(String.format("%.0f%%", synthVibrato * 100));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("synthVibrato", (float) synthVibrato).apply();
            }
        });

        Button btnOk = view.findViewById(R.id.btn_synth_ok);
        styleDarkButton(btnOk);
        btnOk.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
        fitDialogWidth(dialog, 0.56f, 400);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
    }

    // ================= 颜色与调性 =================
    private File getBgImageFile() {
        return new File(getFilesDir(), "bg_image.jpg");
    }

    private File getBgVideoFile() {
        return new File(getFilesDir(), "bg_video.mp4");
    }

    private void updateBgImageStatus(TextView tv) {
        if (tv == null) return;
        tv.setText(getBgImageFile().exists() ? "当前：已设置背景图片" : "当前：无背景图片");
    }

    private void updateBgVideoStatus(TextView tv) {
        if (tv == null) return;
        tv.setText(getBgVideoFile().exists() ? "当前：已设置背景视频" : "当前：无背景视频");
    }

    private Bitmap decodeScaledBitmapForBg(File f) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        int reqW = getResources().getDisplayMetrics().widthPixels;
        int reqH = getResources().getDisplayMetrics().heightPixels;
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

    private void rebuildBgMedia() {
        stopBgVideo();
        bgMediaType = SkyKeyConfig.getBgMediaType(this);
        TextureView tex = findViewById(R.id.bg_video_texture);
        if (tex != null) {
            tex.setSurfaceTextureListener(null);
            tex.setVisibility(View.GONE);
        }
        ImageView imageLayer = findViewById(R.id.bg_image_layer);
        if (imageLayer != null) {
            imageLayer.setImageBitmap(null);
            imageLayer.setVisibility(View.GONE);
        }
        cachedBgBitmap = null;
        cachedBgPath = null;
        applyMainRootBackground();
    }

    private void applyMainRootBackground() {
        View root = findViewById(R.id.main_root);
        if (root == null) return;

        ImageView imageLayer = findViewById(R.id.bg_image_layer);
        View colorLayer = findViewById(R.id.bg_color_layer);
        TextureView tex = findViewById(R.id.bg_video_texture);

        if (colorLayer != null) colorLayer.setBackgroundColor(currentBgColor);

        File vf = getBgVideoFile();
        File imf = getBgImageFile();
        boolean hasVideo = vf.exists();
        boolean hasImage = imf.exists();

        if (bgMediaType == 2 && !hasVideo) bgMediaType = hasImage ? 1 : 0;
        else if (bgMediaType == 1 && !hasImage) bgMediaType = hasVideo ? 2 : 0;
        else if (bgMediaType == 0 && (hasVideo || hasImage)) {
            bgMediaType = hasVideo ? 2 : 1;
        }

        if (bgMediaType == 2 && hasVideo && tex != null) {
            if (imageLayer != null) imageLayer.setVisibility(View.GONE);
            tex.setVisibility(View.VISIBLE);
            startBgVideo(vf, tex);
            updateBgMediaUi();
            return;
        }

        stopBgVideo();
        if (tex != null) tex.setVisibility(View.GONE);

        if (bgMediaType == 1 && hasImage && imageLayer != null) {
            Bitmap bm;
            if (cachedBgBitmap != null && imf.getAbsolutePath().equals(cachedBgPath)) {
                bm = cachedBgBitmap;
            } else {
                bm = decodeScaledBitmapForBg(imf);
                cachedBgBitmap = bm;
                cachedBgPath = imf.getAbsolutePath();
            }
            if (bm != null) {
                imageLayer.setImageBitmap(bm);
                imageLayer.setVisibility(View.VISIBLE);
                updateBgMediaUi();
                return;
            }
        }
        if (imageLayer != null) imageLayer.setVisibility(View.GONE);
        updateBgMediaUi();
    }

    private void updateBgMediaUi() {
        boolean hasVideo = getBgVideoFile().exists();
        boolean hasImage = getBgImageFile().exists();
        if (bgMediaStatusView != null) {
            String s;
            if (bgMediaType == 2 && hasVideo) s = "当前：视频";
            else if (bgMediaType == 1 && hasImage) s = "当前：图片";
            else s = "当前：无（纯色）";
            if (hasVideo && hasImage) s += "（可切换）";
            bgMediaStatusView.setText(s);
        }
        if (btnSwitchBgMedia != null) {
            btnSwitchBgMedia.setVisibility(hasVideo && hasImage ? View.VISIBLE : View.GONE);
        }
    }

    private void saveBgImageFromUri(Uri uri) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            Bitmap src = BitmapFactory.decodeStream(is);
            if (is != null) is.close();
            if (src == null) return;

            int maxW = getResources().getDisplayMetrics().widthPixels;
            int maxH = getResources().getDisplayMetrics().heightPixels;
            float scale = Math.min(1f, Math.min((float) maxW / src.getWidth(), (float) maxH / src.getHeight()));
            int w = Math.max(1, Math.round(src.getWidth() * scale));
            int h = Math.max(1, Math.round(src.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
            if (scaled != src) src.recycle();

            FileOutputStream fos = new FileOutputStream(getBgImageFile());
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos);
            fos.close();
            scaled.recycle();

            cachedBgBitmap = null;
            cachedBgPath = null;
        } catch (Exception e) {
            Toast.makeText(this, "设置背景图片失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveBgVideoFromUri(Uri uri) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            File out = getBgVideoFile();
            FileOutputStream fos = new FileOutputStream(out);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
            fos.close();
            if (is != null) is.close();
            stopBgVideo();
            cachedBgBitmap = null;
            cachedBgPath = null;
        } catch (Exception e) {
            Toast.makeText(this, "设置背景视频失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void startBgVideo(final File vf, final TextureView tex) {
        if (bgVideoPlayer != null && vf.getAbsolutePath().equals(bgVideoPath)) {
            try {
                if (!bgVideoPlayer.isPlaying()) bgVideoPlayer.start();
            } catch (Exception ignored) {}
            updateVideoTransform(tex);
            return;
        }
        stopBgVideo();
        bgVideoPath = vf.getAbsolutePath();

        Runnable prepareAndPlay = new Runnable() {
            @Override public void run() {
                bgVideoPlayer = new MediaPlayer();
                try {
                    bgVideoPlayer.setDataSource(vf.getAbsolutePath());
                    SurfaceTexture st = tex.getSurfaceTexture();
                    if (st != null) {
                        bgVideoPlayer.setSurface(new Surface(st));
                    }
                    bgVideoPlayer.setLooping(true);
                    bgVideoPlayer.setVolume(0f, 0f);
                    bgVideoPlayer.setOnPreparedListener(mp -> {
                        videoW = mp.getVideoWidth();
                        videoH = mp.getVideoHeight();
                        mp.start();
                        updateVideoTransform(tex);
                    });
                    bgVideoPlayer.setOnVideoSizeChangedListener((mp, w, h) -> {
                        videoW = w;
                        videoH = h;
                        updateVideoTransform(tex);
                    });
                    bgVideoPlayer.prepareAsync();
                } catch (Exception e) {
                    stopBgVideo();
                    Toast.makeText(MainActivity.this, "视频加载失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        };

        if (tex.isAvailable()) {
            prepareAndPlay.run();
            updateVideoTransform(tex);
        } else {
            tex.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int w, int h) {
                    prepareAndPlay.run();
                    updateVideoTransform(tex);
                }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int w, int h) {
                    updateVideoTransform(tex);
                }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
            });
        }
    }

    private void stopBgVideo() {
        if (bgVideoPlayer != null) {
            try { bgVideoPlayer.stop(); } catch (Exception ignored) {}
            try { bgVideoPlayer.release(); } catch (Exception ignored) {}
            bgVideoPlayer = null;
        }
        bgVideoPath = null;
        videoW = 0;
        videoH = 0;
    }

    private void updateVideoTransform(TextureView tex) {
        if (tex == null || videoW <= 0 || videoH <= 0) return;
        int viewW = tex.getWidth();
        int viewH = tex.getHeight();
        if (viewW <= 0 || viewH <= 0) return;

        float scale = Math.max((float) viewW / videoW, (float) viewH / videoH);
        float translateX = (viewW - videoW * scale) / 2f;
        float translateY = (viewH - videoH * scale) / 2f;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(scale, scale);
        m.postTranslate(translateX, translateY);
        tex.setTransform(m);
    }

    private void applyKeyboardBgColor(int color) {
        currentKeyBgColor = color;
        LinearLayout keyboardContainer = findViewById(R.id.keyboard_container);
        if (keyboardContainer == null) return;
        for (int i = 0; i < keyboardContainer.getChildCount(); i++) {
            View row = keyboardContainer.getChildAt(i);
            if (!(row instanceof ViewGroup)) continue;
            ViewGroup rg = (ViewGroup) row;
            for (int j = 0; j < rg.getChildCount(); j++) {
                View keyView = rg.getChildAt(j);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(color);
                bg.setCornerRadius(dp(8));
                keyView.setBackground(bg);
            }
        }
    }

    private void updateInstrumentSidebarLabel() {
        View btn = findViewById(R.id.btn_instrument);
        if (btn instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) btn;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c instanceof TextView) {
                    ((TextView) c).setText("乐器: " + (currentInstrumentMode == 0 ? "Piano" : "Synth"));
                }
            }
        }
    }

    private void applyKeyboardColor(int color) {
        currentThemeColor = color;
        prefs.edit().putInt("themeColor", color).apply();

        LinearLayout keyboardContainer = findViewById(R.id.keyboard_container);
        for (int i = 0; i < keyboardContainer.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) keyboardContainer.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                View keyView = row.getChildAt(j);
                if (keyView instanceof ViewGroup) {
                    ViewGroup keyGroup = (ViewGroup) keyView;
                    for (int k = 0; k < keyGroup.getChildCount(); k++) {
                        View child = keyGroup.getChildAt(k);
                        if (child instanceof TextView) ((TextView) child).setTextColor(color);
                        else if (child.getBackground() != null) child.getBackground().setTint(color);
                    }
                }
            }
        }
    }

    private void showKeyDialog() {
        if (subSidebarKey == null) return;
        if (subSidebarKey.getVisibility() == View.VISIBLE) {
            subSidebarKey.setVisibility(View.GONE);
        } else {
            refreshSubKeyState();
            subSidebarKey.setVisibility(View.VISIBLE);
        }
    }

    private void setupSubKeySidebar() {
        final String[] keys = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};
        final String[] colors = {"#FF7F24", "#4DD0E1", "#FFD54F", "#AED581", "#81C784", "#4DB6AC", "#64B5F6", "#7986CB", "#9575CD", "#BA68C8", "#E57373", "#FF8A65"};

        if (layoutKeyList != null) {
            layoutKeyList.removeAllViews();
            for (int i = 0; i < keys.length; i++) {
                final int position = i;
                final int color = Color.parseColor(colors[i]);

                TextView tv = new TextView(this);
                tv.setText(keys[i]);
                tv.setTextColor(color);
                tv.setTextSize(12);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setGravity(Gravity.CENTER);

                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#1E2228"));
                bg.setCornerRadius(dp(4));
                bg.setStroke(dp(1), color);
                tv.setBackground(bg);

                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(54), dp(38));
                blp.setMargins(0, 0, 0, dp(4));
                tv.setLayoutParams(blp);
                tv.setClickable(true);
                tv.setOnClickListener(v -> {
                    applyKeyboardColor(color);
                    currentTranspose = position;
                    prefs.edit().putInt("transpose", position).putInt("themeColor", color).apply();
                    Toast.makeText(MainActivity.this, "已切换调性: " + keys[position], Toast.LENGTH_SHORT).show();
                    if (subSidebarKey != null) subSidebarKey.setVisibility(View.GONE);
                });

                layoutKeyList.addView(tv);
            }
        }

        View btnDown = findViewById(R.id.btn_oct_down);
        View btnUp = findViewById(R.id.btn_oct_up);
        if (btnDown != null) {
            btnDown.setOnClickListener(v -> {
                currentOctaveShift = Math.max(-2, currentOctaveShift - 1);
                prefs.edit().putInt("octaveShift", currentOctaveShift).apply();
                refreshSubKeyState();
            });
        }
        if (btnUp != null) {
            btnUp.setOnClickListener(v -> {
                currentOctaveShift = Math.min(2, currentOctaveShift + 1);
                prefs.edit().putInt("octaveShift", currentOctaveShift).apply();
                refreshSubKeyState();
            });
        }

        refreshSubKeyState();
    }

    private void refreshSubKeyState() {
        if (tvOctShift != null) {
            tvOctShift.setText("八度: " + (currentOctaveShift > 0 ? "+" : "") + currentOctaveShift);
        }
    }

    private void showInstrumentDialog() {
        final AlertDialog[] holder = new AlertDialog[1];

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));
        content.setBackgroundColor(Color.parseColor("#2C313A"));

        TextView title = new TextView(this);
        title.setText("选择乐器");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setPadding(0, 0, 0, dp(4));
        content.addView(title);

        final String[] instruments = {"Piano (无损 WAV)", "Synth (实时合成)"};
        TextView subtitle = new TextView(this);
        subtitle.setText("当前: " + instruments[currentInstrumentMode]);
        subtitle.setTextColor(Color.parseColor("#B0B0B0"));
        subtitle.setTextSize(12);
        subtitle.setPadding(0, 0, 0, dp(8));
        content.addView(subtitle);

        for (int i = 0; i < instruments.length; i++) {
            final int mode = i;
            TextView row = new TextView(this);
            row.setText((i == currentInstrumentMode ? "● " : "   ") + instruments[i]);
            row.setTextColor(Color.WHITE);
            row.setTextSize(15);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            row.setBackgroundColor(Color.parseColor("#1E2228"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(6), 0, 0);
            row.setLayoutParams(lp);
            row.setOnClickListener(v -> {
                currentInstrumentMode = mode;
                prefs.edit().putInt("instrumentMode", currentInstrumentMode).apply();
                updateInstrumentSidebarLabel();
                Toast.makeText(MainActivity.this, "已切换音源: " + instruments[mode], Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
            });
            content.addView(row);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setView(content);
        AlertDialog dialog = builder.create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        dialog.show();
    }

    private void showBackgroundColorPicker() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_color_picker, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);

        final View tabContainer = view.findViewById(R.id.layout_color_tabs);
        final View indicator = view.findViewById(R.id.view_tab_indicator);
        final View controls = view.findViewById(R.id.layout_color_controls);

        final TextView tabBg = view.findViewById(R.id.tab_target_bg);
        final TextView tabKey = view.findViewById(R.id.tab_target_key);
        final TextView tabList = view.findViewById(R.id.tab_target_list);

        SeekBar seekA = view.findViewById(R.id.seek_a);
        SeekBar seekR = view.findViewById(R.id.seek_r);
        SeekBar seekG = view.findViewById(R.id.seek_g);
        SeekBar seekB = view.findViewById(R.id.seek_b);
        TextView tvA = view.findViewById(R.id.tv_a);
        TextView tvR = view.findViewById(R.id.tv_r);
        TextView tvG = view.findViewById(R.id.tv_g);
        TextView tvB = view.findViewById(R.id.tv_b);
        View preview = view.findViewById(R.id.view_color_preview);

        Button btnPickBg = view.findViewById(R.id.btn_pick_bg_image);
        Button btnPickVideo = view.findViewById(R.id.btn_pick_bg_video);
        Button btnClearMedia = view.findViewById(R.id.btn_clear_bg_media);
        bgMediaStatusView = view.findViewById(R.id.tv_bg_media_status);
        btnSwitchBgMedia = view.findViewById(R.id.btn_switch_bg_media);

        if (btnPickBg != null) {
            btnPickBg.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("image/*");
                startActivityForResult(Intent.createChooser(intent, "选择背景图片"), REQ_PICK_BG_IMAGE);
            });
        }
        if (btnPickVideo != null) {
            btnPickVideo.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("video/*");
                startActivityForResult(Intent.createChooser(intent, "选择背景视频"), REQ_PICK_BG_VIDEO);
            });
        }
        if (btnClearMedia != null) {
            btnClearMedia.setOnClickListener(v -> {
                if (bgMediaType == 2) {
                    File f = getBgVideoFile();
                    if (f.exists()) f.delete();
                    stopBgVideo();
                    bgMediaType = getBgImageFile().exists() ? 1 : 0;
                } else if (bgMediaType == 1) {
                    File f = getBgImageFile();
                    if (f.exists()) f.delete();
                    cachedBgBitmap = null;
                    cachedBgPath = null;
                    bgMediaType = getBgVideoFile().exists() ? 2 : 0;
                } else {
                    getBgVideoFile().delete();
                    getBgImageFile().delete();
                    stopBgVideo();
                    cachedBgBitmap = null;
                    cachedBgPath = null;
                    bgMediaType = 0;
                }
                prefs.edit().putInt("bgMediaType", bgMediaType).apply();
                applyMainRootBackground();
                Toast.makeText(this, "已清除当前背景媒体", Toast.LENGTH_SHORT).show();
            });
        }
        if (btnSwitchBgMedia != null) {
            btnSwitchBgMedia.setOnClickListener(v -> {
                if (bgMediaType == 2 && getBgImageFile().exists()) bgMediaType = 1;
                else if (bgMediaType == 1 && getBgVideoFile().exists()) bgMediaType = 2;
                prefs.edit().putInt("bgMediaType", bgMediaType).apply();
                applyMainRootBackground();
            });
        }
        updateBgMediaUi();

        final int[] target = {0};
        final boolean[] isSyncing = {false};

        final Runnable refreshTabs = new Runnable() {
            @Override
            public void run() {
                TextView[] tabs = {tabBg, tabKey, tabList};
                for (int i = 0; i < tabs.length; i++) {
                    TextView t = tabs[i];
                    if (t == null) continue;
                    boolean selected = (i == target[0]);
                    t.setTextColor(Color.parseColor(selected ? "#FFFFFF" : "#B0B0B0"));
                    t.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
        };

        final Runnable syncSeekFromTarget = new Runnable() {
            @Override
            public void run() {
                int c;
                if (target[0] == 0) c = currentBgColor;
                else if (target[0] == 1) c = currentKeyBgColor;
                else c = currentNoteListBgColor;

                isSyncing[0] = true;
                seekA.setProgress(Color.alpha(c));
                seekR.setProgress(Color.red(c));
                seekG.setProgress(Color.green(c));
                seekB.setProgress(Color.blue(c));
                isSyncing[0] = false;

                tvA.setText(String.valueOf(Color.alpha(c)));
                tvR.setText(String.valueOf(Color.red(c)));
                tvG.setText(String.valueOf(Color.green(c)));
                tvB.setText(String.valueOf(Color.blue(c)));
                if (preview != null) preview.setBackgroundColor(c);
            }
        };

        final Runnable moveIndicator = new Runnable() {
            @Override
            public void run() {
                if (tabContainer == null || indicator == null) return;
                int w = tabContainer.getWidth();
                if (w <= 0) return;
                float tabW = w / 3f;
                float targetX = target[0] * tabW;
                ObjectAnimator anim = ObjectAnimator.ofFloat(
                        indicator, "translationX", indicator.getTranslationX(), targetX);
                anim.setDuration(200);
                anim.setInterpolator(new AccelerateDecelerateInterpolator());
                anim.start();
            }
        };

        final Runnable animateControls = new Runnable() {
            @Override
            public void run() {
                if (controls == null) return;
                controls.setAlpha(0.65f);
                controls.setTranslationY(dp(4));
                controls.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(180)
                        .setInterpolator(new AccelerateDecelerateInterpolator())
                        .start();
            }
        };

        View.OnClickListener tabClick = v -> {
            if (v.getId() == R.id.tab_target_bg) target[0] = 0;
            else if (v.getId() == R.id.tab_target_key) target[0] = 1;
            else if (v.getId() == R.id.tab_target_list) target[0] = 2;

            refreshTabs.run();
            moveIndicator.run();
            syncSeekFromTarget.run();
            animateControls.run();
        };

        if (tabBg != null) tabBg.setOnClickListener(tabClick);
        if (tabKey != null) tabKey.setOnClickListener(tabClick);
        if (tabList != null) tabList.setOnClickListener(tabClick);

        refreshTabs.run();
        syncSeekFromTarget.run();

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

                if (isSyncing[0] || !fromUser) return;

                if (target[0] == 0) {
                    currentBgColor = color;
                    applyMainRootBackground();
                    prefs.edit().putInt("bgColor", currentBgColor).apply();
                } else if (target[0] == 1) {
                    currentKeyBgColor = color;
                    applyKeyboardBgColor(currentKeyBgColor);
                    prefs.edit().putInt("keyBgColor", currentKeyBgColor).apply();
                } else {
                    currentNoteListBgColor = color;
                    prefs.edit().putInt("noteListBgColor", currentNoteListBgColor).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        seekA.setOnSeekBarChangeListener(listener);
        seekR.setOnSeekBarChangeListener(listener);
        seekG.setOnSeekBarChangeListener(listener);
        seekB.setOnSeekBarChangeListener(listener);

        dialog.show();

        if (dialog.getWindow() != null) {
            Window win = dialog.getWindow();
            WindowManager.LayoutParams wlp = new WindowManager.LayoutParams();
            wlp.copyFrom(win.getAttributes());
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min((int) (screenW * 0.60f), dp(420));
            targetW = Math.max(dp(280), Math.min(screenW - dp(24), targetW));
            wlp.width = targetW;
            wlp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            win.setAttributes(wlp);
        }

        dialog.setOnShowListener(d -> view.post(() -> {
            if (tabContainer != null && indicator != null) {
                int w = tabContainer.getWidth();
                if (w > 0) {
                    ViewGroup.LayoutParams lp = indicator.getLayoutParams();
                    lp.width = w / 3;
                    indicator.setLayoutParams(lp);
                    indicator.setTranslationX(target[0] * (w / 3f));
                }
            }
        }));
    }
}

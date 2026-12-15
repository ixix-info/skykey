package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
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

    private int currentBgColor = Color.parseColor("#2C313A");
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

    // 侧边栏原始尺寸记录
    private int sidebarBaseWidth = 0;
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

        recordSidebarUi(findViewById(R.id.sidebar));
        applySavedPreferences();
    }

    private void loadPreferences() {
        currentBgColor = prefs.getInt("bgColor", currentBgColor);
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
    }

    private void applySavedPreferences() {
        findViewById(R.id.main_root).setBackgroundColor(currentBgColor);
        applyKeyboardColor(currentThemeColor);

        View keyboardContainer = findViewById(R.id.keyboard_container);
        keyboardContainer.setScaleX(savedKeyboardScale);
        keyboardContainer.setScaleY(savedKeyboardScale);

        applySidebarScale(savedSidebarScale);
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
        View sidebar = findViewById(R.id.sidebar);
        findViewById(R.id.btn_menu).setOnClickListener(v -> {
            sidebar.setVisibility(sidebar.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
        });

        findViewById(R.id.btn_instrument).setOnClickListener(v -> showInstrumentDialog());
        findViewById(R.id.btn_key).setOnClickListener(v -> showKeyDialog());
        findViewById(R.id.btn_resize).setOnClickListener(v -> showResizeDialog());
        findViewById(R.id.btn_bg_color).setOnClickListener(v -> showBackgroundColorPicker());
        findViewById(R.id.btn_synth).setOnClickListener(v -> showSynthSettings());
        findViewById(R.id.btn_metronome).setOnClickListener(v -> showMetronomeDialog());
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

        String[] beatLabels = {"2/4 (2 拍)", "3/4 (3 拍)", "4/4 (4 拍)", "6/8 (6 拍)"};
        final int[] beatValues = {2, 3, 4, 6};
        ArrayAdapter<String> beatAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, beatLabels);
        spinnerBeats.setAdapter(beatAdapter);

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

        String[] subLabels = {"四分音符 (♩)", "八分音符 (♪)", "三连音 (♪³)", "十六分音符 (♬)"};
        final int[] subValues = {1, 2, 3, 4};
        ArrayAdapter<String> subAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, subLabels);
        spinnerSubdiv.setAdapter(subAdapter);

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

        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        dialog.show();
        updateMetronomeSidebarLabel();
    }

    // ================= 侧边栏缩放 =================
    private void recordSidebarUi(View view) {
        if (view.getId() == R.id.sidebar) sidebarBaseWidth = view.getLayoutParams().width;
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
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 40, 60, 40);
        layout.setBackgroundColor(Color.parseColor("#2C313A"));

        TextView title1 = new TextView(this);
        title1.setText("键盘大小 (整体缩放)");
        title1.setTextSize(18);
        title1.setTextColor(Color.WHITE);
        layout.addView(title1);

        SeekBar seekBarScale = new SeekBar(this);
        seekBarScale.setMax(200);
        seekBarScale.setProgress((int) (savedKeyboardScale * 100));
        layout.addView(seekBarScale);

        TextView title2 = new TextView(this);
        title2.setText("侧边栏大小 (含间距与文字)");
        title2.setTextSize(18);
        title2.setTextColor(Color.WHITE);
        title2.setPadding(0, 40, 0, 0);
        layout.addView(title2);

        SeekBar seekBarFont = new SeekBar(this);
        seekBarFont.setMax(200);
        seekBarFont.setProgress((int) (savedSidebarScale * 100));
        layout.addView(seekBarFont);

        View keyboardContainer = findViewById(R.id.keyboard_container);

        seekBarScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < 40) { seekBar.setProgress(40); return; }
                savedKeyboardScale = progress / 100f;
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
                applySidebarScale(savedSidebarScale);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putFloat("sidebarScale", savedSidebarScale).apply();
            }
        });

        builder.setView(layout);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        dialog.show();
    }

    private void applySidebarScale(float scale) {
        View sidebar = findViewById(R.id.sidebar);
        ViewGroup.LayoutParams lp = sidebar.getLayoutParams();
        lp.width = (int) (sidebarBaseWidth * scale);
        sidebar.setLayoutParams(lp);
        scaleSidebarRecursive(sidebar, scale);
    }

    private void scaleSidebarRecursive(View view, float scale) {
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
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, waves);
        spinner.setAdapter(adapter);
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
        seekDecay.setProgress((int) (synthDecayTime * 10) - 1);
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

        view.findViewById(R.id.btn_synth_ok).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // ================= 颜色与调性 =================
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
        final AlertDialog[] dialogHolder = new AlertDialog[1];

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 40, 40, 20);
        layout.setBackgroundColor(Color.parseColor("#2C313A"));

        TextView tvOctave = new TextView(this);
        tvOctave.setText("八度偏移 (当前: " + (currentOctaveShift > 0 ? "+" : "") + currentOctaveShift + ")");
        tvOctave.setTextSize(18);
        tvOctave.setTextColor(Color.WHITE);
        tvOctave.setGravity(android.view.Gravity.CENTER);
        layout.addView(tvOctave);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(android.view.Gravity.CENTER);
        btnRow.setPadding(0, 20, 0, 20);

        Button btnMinus = new Button(this);
        btnMinus.setText("-1 (低八度)");
        btnMinus.setOnClickListener(v -> {
            currentOctaveShift = Math.max(-2, currentOctaveShift - 1);
            tvOctave.setText("八度偏移 (当前: " + (currentOctaveShift > 0 ? "+" : "") + currentOctaveShift + ")");
            prefs.edit().putInt("octaveShift", currentOctaveShift).apply();
        });

        Button btnPlus = new Button(this);
        btnPlus.setText("+1 (高八度)");
        btnPlus.setOnClickListener(v -> {
            currentOctaveShift = Math.min(2, currentOctaveShift + 1);
            tvOctave.setText("八度偏移 (当前: " + (currentOctaveShift > 0 ? "+" : "") + currentOctaveShift + ")");
            prefs.edit().putInt("octaveShift", currentOctaveShift).apply();
        });

        btnRow.addView(btnMinus);
        btnRow.addView(btnPlus);
        layout.addView(btnRow);

        ListView lv = new ListView(this);
        int listHeight = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 260, getResources().getDisplayMetrics());
        lv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listHeight));
        lv.setDividerHeight(1);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(Color.parseColor("#555555")));

        String[] keys = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};
        String[] colors = {"#FF7F24", "#4DD0E1", "#FFD54F", "#AED581", "#81C784", "#4DB6AC", "#64B5F6", "#7986CB", "#9575CD", "#BA68C8", "#E57373", "#FF8A65"};

        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return keys.length; }
            @Override public Object getItem(int position) { return keys[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                if (convertView == null) {
                    convertView = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_key, parent, false);
                }
                TextView tv = convertView.findViewById(R.id.tv_key_name);
                View diamond = convertView.findViewById(R.id.v_diamond);
                tv.setText(keys[position]);
                int color = Color.parseColor(colors[position]);
                tv.setTextColor(color);
                if (diamond != null && diamond.getBackground() != null) {
                    diamond.getBackground().setTint(color);
                }
                return convertView;
            }
        };
        lv.setAdapter(adapter);

        lv.setOnItemClickListener((parent, view1, position, id) -> {
            applyKeyboardColor(Color.parseColor(colors[position]));
            currentTranspose = position;
            prefs.edit().putInt("transpose", currentTranspose).apply();
            Toast.makeText(MainActivity.this, "已切换调性: " + keys[position], Toast.LENGTH_SHORT).show();
        });

        layout.addView(lv);

        Button btnClose = new Button(this);
        btnClose.setText("完成并关闭");
        btnClose.setBackgroundColor(Color.parseColor("#FF7F24"));
        btnClose.setTextColor(Color.WHITE);
        btnClose.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
        });

        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeParams.setMargins(0, 20, 0, 0);
        layout.addView(btnClose, closeParams);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setView(layout);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;

        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        dialog.show();
    }

    private void showInstrumentDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_instruments, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();

        ListView lv = view.findViewById(R.id.lv_instruments);
        String[] instruments = {"Piano (无损 WAV)", "Synth (实时合成)"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, instruments);
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((parent, view1, position, id) -> {
            currentInstrumentMode = position;
            prefs.edit().putInt("instrumentMode", currentInstrumentMode).apply();
            Toast.makeText(MainActivity.this, "已切换音源: " + instruments[position], Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        dialog.show();
    }

    private void showBackgroundColorPicker() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_color_picker, null);
        builder.setView(view);
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0f);

        SeekBar seekR = view.findViewById(R.id.seek_r);
        SeekBar seekG = view.findViewById(R.id.seek_g);
        SeekBar seekB = view.findViewById(R.id.seek_b);
        TextView tvR = view.findViewById(R.id.tv_r);
        TextView tvG = view.findViewById(R.id.tv_g);
        TextView tvB = view.findViewById(R.id.tv_b);
        View preview = view.findViewById(R.id.view_color_preview);

        seekR.setProgress(Color.red(currentBgColor));
        seekG.setProgress(Color.green(currentBgColor));
        seekB.setProgress(Color.blue(currentBgColor));
        if (preview != null) preview.setBackgroundColor(currentBgColor);

        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvR.setText(String.valueOf(seekR.getProgress()));
                tvG.setText(String.valueOf(seekG.getProgress()));
                tvB.setText(String.valueOf(seekB.getProgress()));
                currentBgColor = Color.rgb(seekR.getProgress(), seekG.getProgress(), seekB.getProgress());
                findViewById(R.id.main_root).setBackgroundColor(currentBgColor);
                if (preview != null) preview.setBackgroundColor(currentBgColor);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.edit().putInt("bgColor", currentBgColor).apply();
            }
        };
        seekR.setOnSeekBarChangeListener(listener);
        seekG.setOnSeekBarChangeListener(listener);
        seekB.setOnSeekBarChangeListener(listener);
        dialog.show();
    }
}

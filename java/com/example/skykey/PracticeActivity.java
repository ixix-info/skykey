package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

public class PracticeActivity extends Activity {

    private static final int MODE_STEP = 0;
    private static final int MODE_DEMO = 1;
    private static final int MODE_FOLLOW = 2;
    private static final int REQ_IMPORT_FILE = 4001;

    private Arrangement current = new Arrangement();
    private ArrangerAudioEngine engine;
    private BgHelper bgHelper;
    private SidebarMenu sidebarMenu;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final TextView[] keyViews = new TextView[15];
    private final Set<Integer> requiredNotes = new HashSet<>();
    private final Set<Integer> pressedNotes = new HashSet<>();
    private final TreeMap<Integer, List<ArrNote>> stepMap = new TreeMap<>();
    private final List<Integer> uniqueSteps = new ArrayList<>();

    private int mode = MODE_STEP;
    private boolean running = false;
    private boolean stepAdvancing = false;
    private int stepCursor = 0;
    private int currentStep = -1;
    private int maxStep = 1;
    private float speed = 1.0f;

    private int hitNotes = 0;
    private int wrongPresses = 0;
    private int missedNotes = 0;

    private long followStartUptime = 0;
    private long demoStartUptime = 0;

    private int keyBgColor = Color.parseColor("#525F6E");
    private int themeColor = Color.parseColor("#FF7F24");
    private float keyScale = 1.0f;

    private TextView tvStep, tvTarget, tvAccuracy;
    private Button btnModeStep, btnModeDemo, btnModeFollow, btnSpeed;
    private Button btnPrev, btnNext, btnReplay, btnStart, btnStop, btnReset;
    private AlertDialog importDialog;

    private final Runnable followTicker = new Runnable() {
        @Override
        public void run() {
            if (!running || mode != MODE_FOLLOW) return;
            long now = SystemClock.uptimeMillis();
            double stepMs = current.getStepMs() / speed;
            if (stepMs <= 0) stepMs = 1;
            int step = (int) ((now - followStartUptime) / stepMs);
            if (step > maxStep) {
                finishFollowStep(currentStep);
                stopAll();
                updateAccuracyText();
                tvTarget.setText("跟练完成");
                return;
            }
            if (step != currentStep) {
                if (currentStep >= 0) finishFollowStep(currentStep);
                currentStep = step;
                startFollowStep(step);
            }
            updateStepInfo();
            handler.postDelayed(this, 30);
        }
    };

    private final Runnable demoTicker = new Runnable() {
        @Override
        public void run() {
            if (!running || mode != MODE_DEMO) return;
            long now = SystemClock.uptimeMillis();
            double stepMs = current.getStepMs() / speed;
            if (stepMs <= 0) stepMs = 1;
            int step = (int) ((now - demoStartUptime) / stepMs);
            if (step > maxStep) {
                stopAll();
                tvTarget.setText("演示完成");
                return;
            }
            if (step != currentStep) {
                currentStep = step;
                loadDemoStepAndPlay(step);
            }
            updateStepInfo();
            handler.postDelayed(this, 30);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_practice);

        engine = new ArrangerAudioEngine(this);
        engine.reloadSettings();

        bgHelper = new BgHelper(this,
                findViewById(R.id.practice_bg_video_texture),
                findViewById(R.id.practice_bg_image_layer),
                findViewById(R.id.practice_bg_color_layer));

        refreshColorsFromConfig();
        loadInitialArrangement();
        buildKeyboard();
        bindViews();
        setupSidebar();
        applyKeyScale();
        bgHelper.apply();
        setMode(MODE_STEP);
    }

    private int dp(float v) { return DarkUiHelper.dp(this, v); }

    private void refreshColorsFromConfig() {
        keyBgColor = SkyKeyConfig.getKeyBgColor(this);
        themeColor = SkyKeyConfig.getThemeColor(this);
        keyScale = SkyKeyConfig.getKeyboardScale(this);
        if (bgHelper != null) bgHelper.apply();
        if (keyViews[0] != null) refreshAllKeys();
    }

    private void loadInitialArrangement() {
        Arrangement arr = null;
        if (getIntent() != null && getIntent().hasExtra("arrangement_json")) {
            String j = getIntent().getStringExtra("arrangement_json");
            if (j != null && !j.trim().isEmpty()) {
                try { arr = Arrangement.fromJson(j); } catch (Exception ignored) {}
            }
        }
        if (arr == null) arr = ArrangementIO.loadDefault(this);
        if (arr == null) arr = new Arrangement();
        current = arr;
        current.sortNotes();
        rebuildStepData();
    }

    private void rebuildStepData() {
        stepMap.clear();
        uniqueSteps.clear();
        for (ArrNote n : current.notes) {
            stepMap.computeIfAbsent(n.startStep, k -> new ArrayList<>()).add(n);
        }
        uniqueSteps.addAll(stepMap.keySet());
        maxStep = Math.max(1, current.getMaxStep());
    }

    private void buildKeyboard() {
        LinearLayout container = findViewById(R.id.practice_keys_container);
        container.removeAllViews();
        int idx = 0;
        for (int row = 0; row < 3; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setGravity(Gravity.CENTER);
            for (int col = 0; col < 5; col++) {
                final int noteIdx = idx++;
                TextView key = new TextView(this);
                key.setText(Arrangement.KEY_LABELS[noteIdx] + "\n" + Arrangement.NOTE_LABELS[noteIdx]);
                key.setGravity(Gravity.CENTER);
                key.setTextSize(12);
                key.setTextColor(themeColor);
                key.setPadding(dp(2), dp(2), dp(2), dp(2));
                int size = dp(58);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                key.setLayoutParams(lp);
                key.setClickable(true);
                key.setOnTouchListener((v, event) -> {
                    if (event.getAction() == MotionEvent.ACTION_DOWN) {
                        onUserKeyPressed(noteIdx);
                        return true;
                    }
                    return false;
                });
                keyViews[noteIdx] = key;
                rowLayout.addView(key);
            }
            container.addView(rowLayout);
        }
        refreshAllKeys();
    }

    private void bindViews() {
        findViewById(R.id.btn_practice_back).setOnClickListener(v -> finish());

        btnModeStep = findViewById(R.id.btn_mode_step);
        btnModeDemo = findViewById(R.id.btn_mode_demo);
        btnModeFollow = findViewById(R.id.btn_mode_follow);
        btnSpeed = findViewById(R.id.btn_speed);
        tvStep = findViewById(R.id.tv_practice_step);
        tvTarget = findViewById(R.id.tv_practice_target);
        tvAccuracy = findViewById(R.id.tv_practice_accuracy);
        btnPrev = findViewById(R.id.btn_practice_prev);
        btnNext = findViewById(R.id.btn_practice_next);
        btnReplay = findViewById(R.id.btn_practice_replay);
        btnStart = findViewById(R.id.btn_practice_start);
        btnStop = findViewById(R.id.btn_practice_stop);
        btnReset = findViewById(R.id.btn_practice_reset);

        Button[] all = {btnModeStep, btnModeDemo, btnModeFollow, btnSpeed,
                btnPrev, btnNext, btnReplay, btnStart, btnStop, btnReset};
        for (Button b : all) DarkUiHelper.styleButton(this, b);

        btnModeStep.setOnClickListener(v -> setMode(MODE_STEP));
        btnModeDemo.setOnClickListener(v -> setMode(MODE_DEMO));
        btnModeFollow.setOnClickListener(v -> setMode(MODE_FOLLOW));
        btnSpeed.setOnClickListener(v -> cycleSpeed());

        btnPrev.setOnClickListener(v -> {
            if (mode != MODE_STEP || uniqueSteps.isEmpty()) return;
            if (stepCursor > 0) {
                stepCursor--;
                loadStep(uniqueSteps.get(stepCursor));
            }
        });
        btnNext.setOnClickListener(v -> {
            if (mode != MODE_STEP || uniqueSteps.isEmpty()) return;
            if (stepCursor < uniqueSteps.size() - 1) {
                stepCursor++;
                loadStep(uniqueSteps.get(stepCursor));
            }
        });
        btnReplay.setOnClickListener(v -> replayCurrentStep());
        btnStart.setOnClickListener(v -> {
            if (mode == MODE_DEMO) {
                if (running) stopAll(); else startDemo();
            } else if (mode == MODE_FOLLOW) {
                if (running) stopAll(); else startFollow();
            }
        });
        btnStop.setOnClickListener(v -> stopAll());
        btnReset.setOnClickListener(v -> resetPractice());
    }

    private void setupSidebar() {
        sidebarMenu = new SidebarMenu(this, R.id.sidebar_practice, R.id.sub_sidebar_key,
                new SidebarMenu.Callback() {
                    @Override public void onConfigChanged() { onSidebarConfigChanged(); }
                    @Override public void onResize(float keyboardScale, float sidebarScale) {
                        keyScale = keyboardScale;
                        applyKeyScale();
                    }
                    @Override public float getKeyboardScale() { return keyScale; }
                    @Override public void onRebuildMedia() {
                        if (bgHelper != null) bgHelper.rebuild();
                    }
                });

        sidebarMenu.addItem("加载编曲", android.R.drawable.ic_menu_view, this::showLoadArrangementDialog);
        sidebarMenu.addItem("导入谱", android.R.drawable.ic_menu_edit, this::showImportDialog);

        findViewById(R.id.btn_practice_menu).setOnClickListener(v -> sidebarMenu.toggle());
    }

    private void onSidebarConfigChanged() {
        refreshColorsFromConfig();
        keyScale = SkyKeyConfig.getKeyboardScale(this);
        applyKeyScale();
        if (engine != null) engine.reloadSettings();
        sidebarMenu.refreshLabels();
    
        if (sidebarMenu != null) sidebarMenu.refreshColors();
}

    private void applyKeyScale() {
        View container = findViewById(R.id.practice_keys_container);
        if (container != null) {
            container.setScaleX(keyScale);
            container.setScaleY(keyScale);
        }
    }

    private void setMode(int m) {
        stopAll();
        mode = m;
        stepAdvancing = false;
        resetStats();
        stepCursor = 0;
        currentStep = -1;
        requiredNotes.clear();
        pressedNotes.clear();

        DarkUiHelper.styleModeButton(this, btnModeStep, m == MODE_STEP);
        DarkUiHelper.styleModeButton(this, btnModeDemo, m == MODE_DEMO);
        DarkUiHelper.styleModeButton(this, btnModeFollow, m == MODE_FOLLOW);

        boolean stepMode = (m == MODE_STEP);
        btnPrev.setVisibility(stepMode ? View.VISIBLE : View.GONE);
        btnNext.setVisibility(stepMode ? View.VISIBLE : View.GONE);
        btnReplay.setVisibility(View.VISIBLE);
        btnStart.setVisibility(stepMode ? View.GONE : View.VISIBLE);
        btnStart.setText("开始");
        btnSpeed.setVisibility(stepMode ? View.GONE : View.VISIBLE);

        if (m == MODE_STEP) {
            if (!uniqueSteps.isEmpty()) {
                loadStep(uniqueSteps.get(0));
            } else {
                updateStepInfo();
                refreshAllKeys();
                tvTarget.setText("无音符");
            }
        } else {
            updateStepInfo();
            refreshAllKeys();
            updateAccuracyText();
        }
    }

    private void cycleSpeed() {
        if (running) stopAll();
        if (speed == 1.0f) speed = 0.75f;
        else if (speed == 0.75f) speed = 0.5f;
        else if (speed == 0.5f) speed = 0.25f;
        else speed = 1.0f;
        btnSpeed.setText(speedLabel(speed));
    }

    private String speedLabel(float s) {
        if (s == 1.0f) return "1.0x";
        if (s == 0.75f) return "0.75x";
        if (s == 0.5f) return "0.5x";
        if (s == 0.25f) return "0.25x";
        return String.format(Locale.US, "%.2fx", s);
    }

    private void resetStats() {
        hitNotes = 0;
        wrongPresses = 0;
        missedNotes = 0;
        updateAccuracyText();
    }

    private void resetPractice() {
        stopAll();
        resetStats();
        stepAdvancing = false;
        stepCursor = 0;
        currentStep = -1;
        requiredNotes.clear();
        pressedNotes.clear();
        if (mode == MODE_STEP) {
            if (!uniqueSteps.isEmpty()) loadStep(uniqueSteps.get(0));
            else { updateStepInfo(); refreshAllKeys(); }
        } else {
            updateStepInfo();
            refreshAllKeys();
        }
    }

    private void startDemo() {
        stopAll();
        resetStats();
        running = true;
        mode = MODE_DEMO;
        currentStep = -1;
        requiredNotes.clear();
        pressedNotes.clear();
        demoStartUptime = SystemClock.uptimeMillis();
        btnStart.setText("演示中...");
        handler.post(demoTicker);
    }

    private void startFollow() {
        stopAll();
        resetStats();
        running = true;
        mode = MODE_FOLLOW;
        currentStep = -1;
        requiredNotes.clear();
        pressedNotes.clear();
        followStartUptime = SystemClock.uptimeMillis();
        btnStart.setText("跟练中...");
        int metroBpm = Math.max(40, Math.min(240, Math.round(current.bpm * speed)));
        engine.setMetronome(true, metroBpm);
        handler.post(followTicker);
    }

    private void stopAll() {
        running = false;
        handler.removeCallbacks(followTicker);
        handler.removeCallbacks(demoTicker);
        handler.removeCallbacksAndMessages(null);
        stepAdvancing = false;
        if (engine != null) engine.setMetronome(false, current.bpm);
        if (btnStart != null) btnStart.setText("开始");
    }

    private void loadStep(int step) {
        currentStep = step;
        requiredNotes.clear();
        pressedNotes.clear();
        List<ArrNote> list = stepMap.get(step);
        if (list != null) {
            for (ArrNote n : list) requiredNotes.add(n.note);
        }
        refreshAllKeys();
        updateStepInfo();
    }

    private void startFollowStep(int step) {
        requiredNotes.clear();
        pressedNotes.clear();
        List<ArrNote> list = stepMap.get(step);
        if (list != null) {
            for (ArrNote n : list) requiredNotes.add(n.note);
        }
        refreshAllKeys();
    }

    private void finishFollowStep(int step) {
        if (step < 0) return;
        if (!requiredNotes.isEmpty()) {
            int missed = requiredNotes.size() - pressedNotes.size();
            if (missed > 0) missedNotes += missed;
        }
        updateAccuracyText();
    }

    private void loadDemoStepAndPlay(int step) {
        requiredNotes.clear();
        pressedNotes.clear();
        List<ArrNote> list = stepMap.get(step);
        if (list != null) {
            for (ArrNote n : list) {
                requiredNotes.add(n.note);
                if (engine != null) engine.playNote(n.note);
                flashKeyPlay(n.note);
            }
        }
        refreshAllKeys();
        updateStepInfo();
    }

    private void replayCurrentStep() {
        if (requiredNotes.isEmpty()) return;
        for (int idx : requiredNotes) {
            if (engine != null) engine.playNote(idx);
            flashKeyPlay(idx);
        }
    }

    private void onUserKeyPressed(int idx) {
        if (idx < 0 || idx >= 15) return;
        if (engine != null) engine.playNote(idx);

        if (mode == MODE_DEMO) {
            flashKeyPlay(idx);
            return;
        }

        if (requiredNotes.contains(idx)) {
            if (!pressedNotes.contains(idx)) {
                pressedNotes.add(idx);
                hitNotes++;
                refreshKeyVisual(idx);
                updateAccuracyText();
                if (!requiredNotes.isEmpty() && pressedNotes.containsAll(requiredNotes)) {
                    onCurrentStepCompleted();
                }
            }
        } else {
            wrongPresses++;
            flashKeyError(idx);
            updateAccuracyText();
        }
    }

    private void onCurrentStepCompleted() {
        if (mode == MODE_STEP) {
            if (stepAdvancing) return;
            stepAdvancing = true;
            handler.postDelayed(() -> {
                stepAdvancing = false;
                if (mode != MODE_STEP) return;
                if (stepCursor < uniqueSteps.size() - 1) {
                    stepCursor++;
                    loadStep(uniqueSteps.get(stepCursor));
                } else {
                    tvTarget.setText("全部完成！");
                    Toast.makeText(this, "全部步数完成", Toast.LENGTH_SHORT).show();
                }
            }, 180);
        } else if (mode == MODE_FOLLOW) {
            updateAccuracyText();
        }
    }

    private void updateStepInfo() {
        if (tvStep == null) return;
        if (mode == MODE_STEP) {
            int total = uniqueSteps.size();
            int pos = total == 0 ? 0 : stepCursor + 1;
            tvStep.setText("步: " + pos + "/" + total + " (step " + currentStep + ")");
        } else {
            tvStep.setText("步: " + Math.max(0, currentStep) + "/" + maxStep);
        }
        StringBuilder sb = new StringBuilder("目标: ");
        if (requiredNotes.isEmpty()) {
            sb.append("休止");
        } else {
            boolean first = true;
            for (int idx : requiredNotes) {
                if (!first) sb.append(" + ");
                sb.append(Arrangement.KEY_LABELS[idx]).append("(").append(Arrangement.NOTE_LABELS[idx]).append(")");
                first = false;
            }
        }
        tvTarget.setText(sb.toString());
    }

    private void updateAccuracyText() {
        if (tvAccuracy == null) return;
        if (mode == MODE_DEMO) {
            tvAccuracy.setText("演示模式");
            return;
        }
        int attempts = hitNotes + wrongPresses + missedNotes;
        float acc = attempts == 0 ? 100f : (hitNotes * 100f / attempts);
        tvAccuracy.setText(String.format(Locale.US, "准确率: %.0f%% (命中%d 错%d 漏%d)", acc, hitNotes, wrongPresses, missedNotes));
    }

    private void refreshAllKeys() {
        for (int i = 0; i < 15; i++) refreshKeyVisual(i);
    }

    private GradientDrawable defaultKeyBg() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(keyBgColor);
        bg.setCornerRadius(dp(8));
        return bg;
    }

    private GradientDrawable targetKeyBg() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#2C313A"));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(2), themeColor);
        return bg;
    }

    private GradientDrawable activeKeyBg() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#4A5C70"));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(3), themeColor);
        return bg;
    }

    private void refreshKeyVisual(int idx) {
        if (idx < 0 || idx >= 15) return;
        TextView v = keyViews[idx];
        if (v == null) return;

        boolean required = requiredNotes.contains(idx);
        boolean pressed = pressedNotes.contains(idx);

        if (mode == MODE_DEMO) {
            if (required) {
                v.setBackground(activeKeyBg());
                v.setTextColor(Color.WHITE);
                v.setTypeface(Typeface.DEFAULT_BOLD);
            } else {
                v.setBackground(defaultKeyBg());
                v.setTextColor(themeColor);
                v.setTypeface(Typeface.DEFAULT);
            }
            return;
        }

        if (pressed) {
            v.setBackground(activeKeyBg());
            v.setTextColor(Color.WHITE);
            v.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (required) {
            v.setBackground(targetKeyBg());
            v.setTextColor(Color.WHITE);
            v.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            v.setBackground(defaultKeyBg());
            v.setTextColor(themeColor);
            v.setTypeface(Typeface.DEFAULT);
        }
    }

    private void flashKeyPlay(int idx) {
        if (idx < 0 || idx >= 15) return;
        TextView v = keyViews[idx];
        if (v == null) return;
        v.setBackground(activeKeyBg());
        v.setTextColor(Color.WHITE);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.postDelayed(() -> refreshKeyVisual(idx), 150);
    }

    private void flashKeyError(int idx) {
        if (idx < 0 || idx >= 15) return;
        TextView v = keyViews[idx];
        if (v == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#B74A4A"));
        bg.setCornerRadius(dp(8));
        v.setBackground(bg);
        v.setTextColor(Color.WHITE);
        v.postDelayed(() -> refreshKeyVisual(idx), 160);
    }

    private void applyArrangement(Arrangement arr, boolean saveAutosave) {
        if (arr == null) return;
        stopAll();
        resetStats();
        current = arr;
        current.sortNotes();
        rebuildStepData();

        if (saveAutosave) ArrangementIO.writeAutosave(this, current);

        if (engine != null) engine.reloadSettings();
        refreshColorsFromConfig();

        stepCursor = 0;
        currentStep = -1;
        requiredNotes.clear();
        pressedNotes.clear();
        stepAdvancing = false;
        setMode(mode);
        updateAccuracyText();
        updateStepInfo();
        refreshAllKeys();
        if (sidebarMenu != null) sidebarMenu.refreshLabels();
    }

    private void showLoadArrangementDialog() {
        sidebarMenu.hideSidebar();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];

        Button btnAuto = DarkUiHelper.makeMenuButton(this, "自动保存编曲");
        btnAuto.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            Arrangement arr = ArrangementIO.readAutosave(this);
            if (arr != null) {
                applyArrangement(arr, false);
                Toast.makeText(this, "已加载自动保存", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "没有自动保存", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(btnAuto);

        File dir = new File(getFilesDir(), "arrangements");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".sky"));

        if (files == null || files.length == 0) {
            TextView tv = new TextView(this);
            tv.setText("没有保存的编曲文件");
            tv.setTextColor(Color.parseColor("#B0B0B0"));
            tv.setTextSize(12);
            tv.setPadding(0, dp(8), 0, 0);
            content.addView(tv);
        } else {
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
            sv.setLayoutParams(svLp);

            for (final File f : files) {
                Button b = DarkUiHelper.makeMenuButton(this, f.getName());
                b.setOnClickListener(v -> {
                    Arrangement arr = ArrangementIO.readArrangementFile(f);
                    if (arr != null) {
                        if (holder[0] != null) holder[0].dismiss();
                        applyArrangement(arr, false);
                        Toast.makeText(this, "已加载: " + f.getName(), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "读取失败: " + f.getName(), Toast.LENGTH_SHORT).show();
                    }
                });
                list.addView(b);
            }
            content.addView(sv);
        }

        holder[0] = DarkUiHelper.makeDarkDialog(this, "加载编曲", content);
    }

    private void showImportDialog() {
        sidebarMenu.hideSidebar();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        Button btnPick = DarkUiHelper.makeMenuButton(this, "从文件导入 (.txt / .json / .xml)");
        btnPick.setOnClickListener(v -> pickImportFile());
        content.addView(btnPick);

        Button btnNet = DarkUiHelper.makeMenuButton(this, "从网络导入 (URL / 自定义索引)");
        btnNet.setOnClickListener(v -> {
            if (importDialog != null) { importDialog.dismiss(); importDialog = null; }
            NetworkImportDialog.show(this, (contentText, sourceUrl) -> importText(contentText));
        });
        content.addView(btnNet);

        final EditText et = new EditText(this);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#8A94A6"));
        et.setBackgroundColor(Color.parseColor("#1E2228"));
        et.setPadding(dp(8), dp(8), dp(8), dp(8));
        et.setMinLines(4);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setTypeface(Typeface.MONOSPACE);
        et.setHint("粘贴 ABC1/5、Sky Studio JSON、MusicXML 或文本谱");
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, dp(6), 0, 0);
        et.setLayoutParams(etLp);
        content.addView(et);

        importDialog = DarkUiHelper.makeDarkDialog(this, "导入谱", content,
                "解析并覆盖", () -> importText(et.getText().toString()), "取消");
    }

    private void pickImportFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "text/*", "application/json", "application/xml", "application/octet-stream"
            });
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(intent, "选择谱文件"), REQ_IMPORT_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void importText(String raw) {
        Arrangement parsed = ArrangementIO.parse(this, raw);
        if (parsed == null || parsed.notes.isEmpty()) {
            Toast.makeText(this, "解析失败或没有音符", Toast.LENGTH_SHORT).show();
            return;
        }
        applyArrangement(parsed, true);
        Toast.makeText(this, "已导入 " + current.notes.size() + " 音符", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (BackgroundColorDialog.handleResult(this, requestCode, resultCode, data)) {
            onSidebarConfigChanged();
            return;
        }
        if (requestCode == REQ_IMPORT_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri uri = data.getData();
                InputStream is = getContentResolver().openInputStream(uri);
                if (is == null) {
                    Toast.makeText(this, "无法读取文件", Toast.LENGTH_SHORT).show();
                    return;
                }
                byte[] bytes = ArrangementIO.readAllBytes(is);
                is.close();
                String content = ArrangementIO.decodeTextBytes(bytes);
                if (importDialog != null) {
                    importDialog.dismiss();
                    importDialog = null;
                }
                importText(content);
            } catch (Exception e) {
                Toast.makeText(this, "读取失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() > 0) return true;
        int unicode = event.getUnicodeChar(event.getMetaState());
        if (unicode == 0) return super.onKeyDown(keyCode, event);
        int idx = Arrangement.charToNoteIndex((char) unicode);
        if (idx >= 0) {
            onUserKeyPressed(idx);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (sidebarMenu != null && sidebarMenu.isSidebarVisible()) {
            sidebarMenu.hideSidebar();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (sidebarMenu != null) sidebarMenu.handleOutsideTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopAll();
        if (bgHelper != null) bgHelper.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (engine != null) engine.reloadSettings();
        refreshColorsFromConfig();
        applyKeyScale();
        if (sidebarMenu != null) sidebarMenu.refreshLabels();
        for (int i = 0; i < 15; i++) refreshKeyVisual(i);
        if (bgHelper != null) bgHelper.onResume();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAll();
        if (bgHelper != null) bgHelper.onDestroy();
        if (engine != null) engine.release();
    }
}

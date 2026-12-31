package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.media.MediaPlayer;
import android.view.Surface;
import android.graphics.SurfaceTexture;
import android.view.TextureView;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ArrangerActivity extends Activity {

    private Arrangement current = new Arrangement();
    private static final String AUTOSAVE_PREFS = "SkyKeyAutosave";
    private static final String AUTOSAVE_KEY_JSON = "json";
    private static final String AUTOSAVE_KEY_STEP = "selectedStep";
    private static final String AUTOSAVE_KEY_BPM = "bpm";
    private static final String AUTOSAVE_KEY_SPB = "stepsPerBeat";
    private static final String AUTOSAVE_KEY_NAME = "name";
    private ArrangerAudioEngine engine;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SidebarMenu sidebarMenu;
    private final Runnable autosaveRunnable = new Runnable() {
        @Override
        public void run() {
            writeAutosaveNow();
        }
    };

    private LinearLayout layoutKeys;
    private LinearLayout layoutNotes;
    private TextView tvStatus;
    private TextView tvBpm;
    private CheckBox chkMetro;
    private CheckBox chkLoop;
    private Button btnRecord;
    private Button btnPlay;
    private Button btnStop;

    private View sidebarView;
    private View subSidebarKey;
    private LinearLayout layoutKeyList;
    private TextView tvOctShift;
    private TextView tvSideTempo;

    private float keyScale = 1.0f;
    private float sidebarScale = 1.0f;

    private int sidebarBaseWidth = 0;
    private int subSidebarBaseWidth = 0;
    private final Map<View, int[]> sidebarSizes = new HashMap<>();
    private final Map<TextView, Float> sidebarTexts = new HashMap<>();
    private final Map<ImageView, int[]> sidebarIcons = new HashMap<>();
    private final Map<View, int[]> sidebarPaddings = new HashMap<>();
    private final Map<View, int[]> sidebarMargins = new HashMap<>();

    private final TextView[] keyViews = new TextView[15];
    private final int[] downStartStep = new int[15];
    private final ArrNote[] downNoteRef = new ArrNote[15];

    private boolean isRecording = false;
    private boolean isPlaying = false;
    private long recordStartUptime = 0;
    private int recordResumeStep = 0;
    private int playbackResumeStep = 0;
    private long playbackStartUptime = 0;
    private int playbackStartStep = 0;
    private int lastPlayheadStep = 0;
    private final List<Integer> playheadRowIndices = new ArrayList<>();
    private int playheadHighlightStep = -1;
    private int selectedNoteIndex = -1;
    private int selectedStep = -1;
    private ArrNote selectedNoteRef;
    private List<Button> opButtons = new ArrayList<>();
    private final List<TextView> noteRowViews = new ArrayList<>();
    private final List<String> noteRowBaseTexts = new ArrayList<>();
    private final List<Integer> noteRowSteps = new ArrayList<>();
    private int noteRowBgColor = Color.parseColor("#1E2228");
    private int noteRowTextColor = Color.WHITE;
    private final List<ArrNote> noteRowNotes = new ArrayList<>();
    private int lastScrollTargetY = -1;
    private long lastScrollTime = 0;
    private long lastUserScrollTime = 0;

    private final Runnable playheadTicker = new Runnable() {
        @Override
        public void run() {
            if (!isPlaying && !isRecording) return;
            int step = getCurrentPlayheadStep();
            if (step < 0) step = 0;
            if (isPlaying) {
                int maxStep = Math.max(1, current.getMaxStep());
                if (step > maxStep) step = maxStep;
            }
            lastPlayheadStep = step;
            updatePlayheadPosition(step, true);
            updateStatus();
            handler.postDelayed(this, 50);
        }
    };

    private int themeColor = Color.parseColor("#FF7F24");
    private int keyBgColor = Color.parseColor("#525F6E");
    private int noteListBgColor = Color.parseColor("#1E2228");

    private MediaPlayer bgVideoPlayer;
    private String bgVideoPath;
    private int videoW = 0;
    private int videoH = 0;

    private interface ModalAction {
        void onAction(Dialog dialog);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_arranger);

        engine = new ArrangerAudioEngine(this);
        for (int i = 0; i < 15; i++) downStartStep[i] = -1;

        layoutKeys = findViewById(R.id.layout_arr_keys);
        layoutNotes = findViewById(R.id.layout_arr_notes);
        tvStatus = findViewById(R.id.tv_arr_status);
        tvBpm = findViewById(R.id.tv_arr_bpm);
        chkMetro = findViewById(R.id.chk_arr_metro);
        chkLoop = findViewById(R.id.chk_arr_loop);
        btnRecord = findViewById(R.id.btn_arr_record);
        btnPlay = findViewById(R.id.btn_arr_play);
        btnStop = findViewById(R.id.btn_arr_stop);

        sidebarView = findViewById(R.id.sidebar_arr);
        subSidebarKey = findViewById(R.id.sub_sidebar_key);
        layoutKeyList = findViewById(R.id.layout_key_list);
        tvOctShift = findViewById(R.id.tv_oct_shift);
        tvSideTempo = findViewById(R.id.tv_side_tempo);

        View scrollNotesView = findViewById(R.id.scroll_arr_notes);
        if (scrollNotesView != null) {
            scrollNotesView.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    lastUserScrollTime = SystemClock.uptimeMillis();
                }
                return false;
            });
        }

        SharedPreferences prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        applyArrRootBackground();

        themeColor = prefs.getInt("themeColor", Color.parseColor("#FF7F24"));
        keyBgColor = prefs.getInt("keyBgColor", keyBgColor);
        noteListBgColor = prefs.getInt("noteListBgColor", noteListBgColor);
        keyScale = prefs.getFloat("keyboardScale", 1.0f);
        if (keyScale < 0.4f) keyScale = 0.4f;
        if (keyScale > 2.0f) keyScale = 2.0f;

        sidebarScale = prefs.getFloat("sidebarScale", 1.0f);
        if (sidebarScale < 0.5f) sidebarScale = 0.5f;
        if (sidebarScale > 2.0f) sidebarScale = 2.0f;

        findViewById(R.id.btn_arr_back).setOnClickListener(v -> finish());

        buildKeyboard();
        setupTopControls();
        setupSidebar();
        setupButtons();
        setupNoteOps();

        if (!loadAutosave()) {
            loadDefaultArrangement();
        }
        refreshAllUi();
        updateSidebarLabels();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(Color.parseColor("#3A4250"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(0, dp(8), 0, dp(2));
        v.setLayoutParams(lp);
        return v;
    }

    // ================= 主界面同款 AlertDialog 深色模态框 =================
    private Dialog createDarkModal(String title, View content,
                                   String posText, ModalAction posAction,
                                   String negText) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#2C313A"));
        root.setPadding(dp(20), dp(16), dp(20), dp(16));

        if (title != null && !title.isEmpty()) {
            TextView tvTitle = new TextView(this);
            tvTitle.setText(title);
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(18);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            tvTitle.setPadding(0, 0, 0, dp(10));
            root.addView(tvTitle);
        }

        if (content != null) {
            root.addView(content);
        }

        final AlertDialog[] holder = new AlertDialog[1];

        if (posText != null || negText != null) {
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.END);
            btnRow.setPadding(0, dp(12), 0, 0);

            if (negText != null) {
                Button btnCancel = makeDarkButton(negText, false);
                btnCancel.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                });
                btnRow.addView(btnCancel);
            }

            if (posText != null) {
                Button btnOk = makeDarkButton(posText, true);
                btnOk.setOnClickListener(v -> {
                    if (posAction != null) posAction.onAction(holder[0]);
                    if (holder[0] != null) holder[0].dismiss();
                });
                btnRow.addView(btnOk);
            }

            root.addView(btnRow);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setView(root);
        AlertDialog dialog = builder.create();
        holder[0] = dialog;

        if (dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(0.3f);
        }
        dialog.show();
        return dialog;
    }

    private Button makeDarkButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinWidth(dp(84));
        b.setMinHeight(dp(36));
        b.setBackgroundColor(Color.parseColor(primary ? "#4A5C70" : "#3A4250"));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.setMargins(dp(6), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private EditText makeDarkEditText(boolean multiLine) {
        EditText et = new EditText(this);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#8A94A6"));
        et.setTextSize(13);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E2228"));
        bg.setCornerRadius(dp(2));
        et.setBackground(bg);
        et.setBackgroundTintList(null);
        et.setPadding(dp(8), dp(8), dp(8), dp(8));

        if (multiLine) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            et.setGravity(Gravity.TOP | Gravity.START);
            et.setHorizontallyScrolling(false);
            et.setTypeface(Typeface.MONOSPACE);
            et.setMinLines(4);
        } else {
            et.setSingleLine(true);
        }
        return et;
    }

    private Spinner makeDarkSpinner(String[] items) {
        final Spinner spinner = new Spinner(this);

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(13);
                tv.setPadding(dp(8), dp(6), dp(8), dp(6));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(13);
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
        spinner.setBackground(bg);
        spinner.setBackgroundTintList(null);
        spinner.setPopupBackgroundDrawable(new ColorDrawable(Color.parseColor("#2C313A")));
        return spinner;
    }

    private LinearLayout.LayoutParams matchWrapWithTop(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(topDp), 0, 0);
        return lp;
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#B0B0B0"));
        tv.setTextSize(11);
        return tv;
    }

    // ================= 侧边栏与缩放 =================
    private void setupSidebar() {
        sidebarMenu = new SidebarMenu(this, R.id.sidebar_arr, R.id.sub_sidebar_key,
                new SidebarMenu.Callback() {
                    @Override public void onConfigChanged() { onSidebarConfigChanged(); }
                    @Override public void onResize(float keyScaleValue, float sidebarScaleValue) {
                        keyScale = keyScaleValue;
                        applyKeyScale(false);
                    }
                    @Override public float getKeyboardScale() { return keyScale; }
                    @Override public void onRebuildMedia() { rebuildBgMedia(); }
                });
        sidebarMenu.addItem("节拍", android.R.drawable.ic_menu_recent_history, this::showTempoDialog);
        sidebarMenu.addItem("网格", android.R.drawable.ic_menu_sort_by_size, this::showGridDialog);
        sidebarMenu.addItem("保存", android.R.drawable.ic_menu_save, this::showSaveDialog);
        sidebarMenu.addItem("加载", android.R.drawable.ic_menu_view, this::showLoadDialog);
        sidebarMenu.addItem("导入谱", android.R.drawable.ic_menu_edit, this::showImportDialog);
        sidebarMenu.addItem("导出谱", android.R.drawable.ic_menu_share, this::showExportDialog);
        sidebarMenu.addItem("练习", android.R.drawable.ic_media_play, () -> {
            Intent it = new Intent(this, PracticeActivity.class);
            it.putExtra("arrangement_json", current.toJson());
            startActivity(it);
        });

        View btnMenu = findViewById(R.id.btn_arr_menu);
        if (btnMenu != null) btnMenu.setOnClickListener(v -> sidebarMenu.toggle());
    }

    private void onSidebarConfigChanged() {
        SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        themeColor = p.getInt("themeColor", Color.parseColor("#FF7F24"));
        keyBgColor = p.getInt("keyBgColor", keyBgColor);
        noteListBgColor = p.getInt("noteListBgColor", noteListBgColor);
        keyScale = p.getFloat("keyboardScale", keyScale);
        sidebarScale = p.getFloat("sidebarScale", sidebarScale);
        for (TextView v : keyViews) {
            if (v != null) {
                v.setBackground(makeKeyBgDrawable());
                v.setTextColor(themeColor);
            }
        }
        if (engine != null) engine.reloadSettings();
        applyArrRootBackground();
        refreshNoteList();
        updateInstrumentSidebarLabel();
        if (sidebarMenu != null) sidebarMenu.refreshLabels();
    
        if (sidebarMenu != null) sidebarMenu.refreshColors();
}

    private void showTempoDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        final TextView tvVal = makeLabel("速度: " + current.bpm + " BPM");
        content.addView(tvVal);

        final SeekBar seek = new SeekBar(this);
        seek.setMax(200);
        seek.setProgress(Math.max(0, Math.min(200, current.bpm - 40)));
        seek.setEnabled(!isRecording);
        seek.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track, getTheme()));
        seek.setThumb(getResources().getDrawable(R.drawable.sb_thumb, getTheme()));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (isRecording) return;
                current.bpm = 40 + progress;
                tvVal.setText("速度: " + current.bpm + " BPM");
                if (tvBpm != null) tvBpm.setText("BPM: " + current.bpm);
                if (isPlaying && chkMetro.isChecked()) {
                    engine.setMetronome(true, current.bpm);
                }
                scheduleAutosave();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        content.addView(seek, matchWrapWithTop(6));

        ColorStateList cbTint = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                },
                new int[]{
                        Color.parseColor("#6B8EB8"),
                        Color.parseColor("#8A94A6")
                });

        final CheckBox cbMetro = new CheckBox(this);
        cbMetro.setText("节拍器");
        cbMetro.setTextColor(Color.WHITE);
        cbMetro.setTextSize(14);
        cbMetro.setChecked(chkMetro.isChecked());
        cbMetro.setButtonTintList(cbTint);
        cbMetro.setOnCheckedChangeListener((buttonView, isChecked) -> {
            chkMetro.setChecked(isChecked);
            if (isPlaying || isRecording) {
                engine.setMetronome(isChecked, current.bpm);
            }
            updateSidebarLabels();
        });
        content.addView(cbMetro, matchWrapWithTop(8));

        final CheckBox cbLoop = new CheckBox(this);
        cbLoop.setText("循环");
        cbLoop.setTextColor(Color.WHITE);
        cbLoop.setTextSize(14);
        cbLoop.setChecked(chkLoop.isChecked());
        cbLoop.setButtonTintList(cbTint);
        cbLoop.setOnCheckedChangeListener((buttonView, isChecked) -> {
            chkLoop.setChecked(isChecked);
            updateSidebarLabels();
        });
        content.addView(cbLoop, matchWrapWithTop(2));

        createDarkModal("节拍设置", content, "完成", null, null);
    }

    private void showKeyDialog() {
        final SharedPreferences prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        final int[] octShift = { prefs.getInt("octaveShift", 0) };

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(makeLabel("选择调性（点击立即生效，与主界面同步）"));

        final TextView tvOctave = new TextView(this);
        tvOctave.setTextColor(Color.WHITE);
        tvOctave.setTextSize(13);
        tvOctave.setText("八度偏移 (当前: " + (octShift[0] > 0 ? "+" : "") + octShift[0] + ")");
        content.addView(tvOctave, matchWrapWithTop(6));

        LinearLayout octRow = new LinearLayout(this);
        octRow.setOrientation(LinearLayout.HORIZONTAL);
        octRow.setPadding(0, dp(6), 0, dp(6));

        Button btnMinus = makeDarkButton("-1 (低八度)", false);
        LinearLayout.LayoutParams lpMinus = new LinearLayout.LayoutParams(0, dp(34), 1f);
        lpMinus.setMargins(0, 0, dp(4), 0);
        btnMinus.setLayoutParams(lpMinus);
        btnMinus.setOnClickListener(v -> {
            octShift[0] = Math.max(-2, octShift[0] - 1);
            prefs.edit().putInt("octaveShift", octShift[0]).apply();
            tvOctave.setText("八度偏移 (当前: " + (octShift[0] > 0 ? "+" : "") + octShift[0] + ")");
            if (engine != null) engine.reloadSettings();
        });

        Button btnPlus = makeDarkButton("+1 (高八度)", false);
        LinearLayout.LayoutParams lpPlus = new LinearLayout.LayoutParams(0, dp(34), 1f);
        lpPlus.setMargins(dp(4), 0, 0, 0);
        btnPlus.setLayoutParams(lpPlus);
        btnPlus.setOnClickListener(v -> {
            octShift[0] = Math.min(2, octShift[0] + 1);
            prefs.edit().putInt("octaveShift", octShift[0]).apply();
            tvOctave.setText("八度偏移 (当前: " + (octShift[0] > 0 ? "+" : "") + octShift[0] + ")");
            if (engine != null) engine.reloadSettings();
        });

        octRow.addView(btnMinus);
        octRow.addView(btnPlus);
        content.addView(octRow);

        final String[] keys = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};
        final String[] colors = {"#FF7F24", "#4DD0E1", "#FFD54F", "#AED581", "#81C784", "#4DB6AC", "#64B5F6", "#7986CB", "#9575CD", "#BA68C8", "#E57373", "#FF8A65"};

        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Color.parseColor("#3A4250")));
        lv.setDividerHeight(dp(1));
        lv.setBackgroundColor(Color.parseColor("#1E2228"));
        lv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));

        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return keys.length; }
            @Override public Object getItem(int position) { return keys[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = new TextView(ArrangerActivity.this);
                tv.setText(keys[position]);
                tv.setTextColor(Color.parseColor(colors[position]));
                tv.setTextSize(15);
                tv.setPadding(dp(12), dp(8), dp(12), dp(8));
                tv.setBackgroundColor(Color.parseColor("#1E2228"));
                tv.setGravity(Gravity.CENTER_VERTICAL);
                return tv;
            }
        };
        lv.setAdapter(adapter);

        lv.setOnItemClickListener((parent, view, position, id) -> {
            int color = Color.parseColor(colors[position]);
            themeColor = color;
            prefs.edit().putInt("themeColor", color).putInt("transpose", position).apply();
            for (TextView v : keyViews) {
                if (v != null) v.setTextColor(themeColor);
            }
            if (engine != null) engine.reloadSettings();
            Toast.makeText(this, "已切换调性: " + keys[position], Toast.LENGTH_SHORT).show();
        });
        content.addView(lv);

        createDarkModal("调性", content, "完成", null, null);
    }

    private void showInstrumentDialog() {
        SharedPreferences prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        int curMode = prefs.getInt("instrumentMode", 0);
        final String[] instruments = {"Piano (无损 WAV)", "Synth (实时合成)"};

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(makeLabel("当前: " + instruments[curMode]));

        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < instruments.length; i++) {
            final int mode = i;
            TextView row = new TextView(this);
            row.setText((i == curMode ? "● " : "   ") + instruments[i]);
            row.setTextColor(Color.WHITE);
            row.setTextSize(15);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#1E2228"));
            bg.setCornerRadius(dp(3));
            bg.setStroke(dp(1), Color.parseColor("#3A4250"));
            row.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(6), 0, 0);
            row.setLayoutParams(lp);
            row.setOnClickListener(v -> {
                SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
                p.edit().putInt("instrumentMode", mode).apply();
                if (engine != null) engine.reloadSettings();
                updateInstrumentSidebarLabel();
                Toast.makeText(this, "已切换音源: " + instruments[mode], Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
            });
            content.addView(row);
        }

        holder[0] = createDarkModal("选择乐器", content, "关闭", null, null);
    }

    private void showGridDialog() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] gridLabels = {"1/4", "1/8", "1/16", "1/32"};
        final int[] gridValues = {1, 2, 4, 8};

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(makeLabel("每拍步数"));

        final Spinner spinner = makeDarkSpinner(gridLabels);
        int sel = 2;
        for (int i = 0; i < gridValues.length; i++) {
            if (gridValues[i] == current.stepsPerBeat) {
                sel = i;
                break;
            }
        }
        spinner.setSelection(sel);
        content.addView(spinner, matchWrapWithTop(6));

        createDarkModal("网格设置", content, "确定", dialog -> {
            int pos = spinner.getSelectedItemPosition();
            if (pos >= 0 && pos < gridValues.length) {
                current.stepsPerBeat = gridValues[pos];
                Toast.makeText(this, "网格: " + gridLabels[pos], Toast.LENGTH_SHORT).show();
                updateStatus();
                scheduleAutosave();
            }
        }, "取消");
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
                    SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
                    themeColor = color;
                    p.edit().putInt("themeColor", color).putInt("transpose", position).apply();
                    for (TextView kv : keyViews) {
                        if (kv != null) kv.setTextColor(themeColor);
                    }
                    if (engine != null) engine.reloadSettings();
                    Toast.makeText(this, "已切换调性: " + keys[position], Toast.LENGTH_SHORT).show();
                    if (subSidebarKey != null) subSidebarKey.setVisibility(View.GONE);
                });

                layoutKeyList.addView(tv);
            }
        }

        View btnDown = findViewById(R.id.btn_oct_down);
        View btnUp = findViewById(R.id.btn_oct_up);
        if (btnDown != null) {
            btnDown.setOnClickListener(v -> {
                SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
                int cur = p.getInt("octaveShift", 0);
                cur = Math.max(-2, cur - 1);
                p.edit().putInt("octaveShift", cur).apply();
                refreshSubKeyState();
                if (engine != null) engine.reloadSettings();
            });
        }
        if (btnUp != null) {
            btnUp.setOnClickListener(v -> {
                SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
                int cur = p.getInt("octaveShift", 0);
                cur = Math.min(2, cur + 1);
                p.edit().putInt("octaveShift", cur).apply();
                refreshSubKeyState();
                if (engine != null) engine.reloadSettings();
            });
        }

        refreshSubKeyState();
        recordSidebarUi(subSidebarKey);
        if (sidebarMenu != null) { sidebarMenu.applyScale(sidebarScale); sidebarMenu.refreshLabels(); }
    }

    private void refreshSubKeyState() {
        if (tvOctShift != null) {
            SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            int oct = p.getInt("octaveShift", 0);
            tvOctShift.setText("八度: " + (oct > 0 ? "+" : "") + oct);
        }
    }

    private void toggleSubKeySidebar() {
        if (subSidebarKey == null) return;
        if (subSidebarKey.getVisibility() == View.VISIBLE) {
            subSidebarKey.setVisibility(View.GONE);
        } else {
            refreshSubKeyState();
            subSidebarKey.setVisibility(View.VISIBLE);
        }
    }

    private void toggleSidebar() {
        if (sidebarView == null) return;
        sidebarView.setVisibility(sidebarView.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private void updateSidebarLabels() {
        if (tvSideTempo != null) {
            boolean metro = chkMetro != null && chkMetro.isChecked();
            boolean loop = chkLoop != null && chkLoop.isChecked();
            if (metro && loop) tvSideTempo.setText("节拍 ●●");
            else if (metro || loop) tvSideTempo.setText("节拍 ●");
            else tvSideTempo.setText("节拍");
        }
    }

    private void recordSidebarUi(View view) {
        if (view == null) return;
        if (view.getId() == R.id.sidebar_arr) {
            sidebarBaseWidth = view.getLayoutParams().width;
        }
        if (view.getId() == R.id.sub_sidebar_key) {
            subSidebarBaseWidth = view.getLayoutParams().width;
        }
        if (view.getLayoutParams() != null
                && view.getLayoutParams().width > 0
                && view.getLayoutParams().height > 0) {
            sidebarSizes.put(view, new int[]{view.getLayoutParams().width, view.getLayoutParams().height});
        }
        if (view instanceof TextView) {
            sidebarTexts.put((TextView) view, ((TextView) view).getTextSize());
        } else if (view instanceof ImageView) {
            sidebarIcons.put((ImageView) view, new int[]{
                    view.getLayoutParams().width, view.getLayoutParams().height
            });
        }
        sidebarPaddings.put(view, new int[]{
                view.getPaddingLeft(), view.getPaddingTop(),
                view.getPaddingRight(), view.getPaddingBottom()
        });
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            sidebarMargins.put(view, new int[]{lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin});
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                recordSidebarUi(group.getChildAt(i));
            }
        }
    }

    private void applySidebarScale(float scale) {
        if (sidebarView != null) {
            if (sidebarBaseWidth > 0) {
                ViewGroup.LayoutParams lp = sidebarView.getLayoutParams();
                lp.width = (int) (sidebarBaseWidth * scale);
                sidebarView.setLayoutParams(lp);
            }
            scaleSidebarRecursive(sidebarView, scale);
        }
        if (subSidebarKey != null) {
            if (subSidebarBaseWidth > 0) {
                ViewGroup.LayoutParams slp = subSidebarKey.getLayoutParams();
                slp.width = (int) (subSidebarBaseWidth * scale);
                subSidebarKey.setLayoutParams(slp);
            }
            scaleSidebarRecursive(subSidebarKey, scale);
        }
    }

    private void scaleSidebarRecursive(View view, float scale) {
        if (view == null) return;
        int[] fixedSize = sidebarSizes.get(view);
        if (fixedSize != null && view.getLayoutParams() != null) {
            ViewGroup.LayoutParams vlp = view.getLayoutParams();
            vlp.width = (int) (fixedSize[0] * scale);
            vlp.height = (int) (fixedSize[1] * scale);
            view.setLayoutParams(vlp);
        }
        if (view instanceof TextView) {
            Float base = sidebarTexts.get(view);
            if (base != null) {
                ((TextView) view).setTextSize(TypedValue.COMPLEX_UNIT_PX, base * scale);
            }
        }
        if (view instanceof ImageView) {
            int[] size = sidebarIcons.get(view);
            if (size != null) {
                ViewGroup.LayoutParams ilp = view.getLayoutParams();
                ilp.width = (int) (size[0] * scale);
                ilp.height = (int) (size[1] * scale);
                view.setLayoutParams(ilp);
            }
        }
        int[] p = sidebarPaddings.get(view);
        if (p != null) {
            view.setPadding((int) (p[0] * scale), (int) (p[1] * scale),
                    (int) (p[2] * scale), (int) (p[3] * scale));
        }
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            int[] m = sidebarMargins.get(view);
            if (m != null) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
                mlp.leftMargin = (int) (m[0] * scale);
                mlp.topMargin = (int) (m[1] * scale);
                mlp.rightMargin = (int) (m[2] * scale);
                mlp.bottomMargin = (int) (m[3] * scale);
                view.setLayoutParams(mlp);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                scaleSidebarRecursive(group.getChildAt(i), scale);
            }
        }
    }

    private void showResizeDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        final TextView tvKeyVal = makeLabel("键盘大小: " + Math.round(keyScale * 100) + "%");
        content.addView(tvKeyVal);

        SeekBar seekKey = new SeekBar(this);
        seekKey.setMax(160);
        seekKey.setProgress(Math.max(0, Math.min(160, Math.round(keyScale * 100f) - 40)));
        seekKey.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track, getTheme()));
        seekKey.setThumb(getResources().getDrawable(R.drawable.sb_thumb, getTheme()));
        seekKey.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                keyScale = (progress + 40) / 100f;
                if (keyScale < 0.4f) keyScale = 0.4f;
                if (keyScale > 2.0f) keyScale = 2.0f;
                tvKeyVal.setText("键盘大小: " + Math.round(keyScale * 100) + "%");
                applyKeyScale(false);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                getSharedPreferences("SkyKeyConfig", MODE_PRIVATE)
                        .edit().putFloat("keyboardScale", keyScale).apply();
            }
        });
        content.addView(seekKey, matchWrapWithTop(4));

        final TextView tvSideVal = makeLabel("侧边栏大小: " + Math.round(sidebarScale * 100) + "%");
        content.addView(tvSideVal, matchWrapWithTop(10));

        SeekBar seekSide = new SeekBar(this);
        seekSide.setMax(150);
        seekSide.setProgress(Math.max(0, Math.min(150, Math.round(sidebarScale * 100f) - 50)));
        seekSide.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track, getTheme()));
        seekSide.setThumb(getResources().getDrawable(R.drawable.sb_thumb, getTheme()));
        seekSide.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                sidebarScale = (progress + 50) / 100f;
                if (sidebarScale < 0.5f) sidebarScale = 0.5f;
                if (sidebarScale > 2.0f) sidebarScale = 2.0f;
                tvSideVal.setText("侧边栏大小: " + Math.round(sidebarScale * 100) + "%");
                applySidebarScale(sidebarScale);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                getSharedPreferences("SkyKeyConfig", MODE_PRIVATE)
                        .edit().putFloat("sidebarScale", sidebarScale).apply();
            }
        });
        content.addView(seekSide, matchWrapWithTop(4));

        createDarkModal("调整大小", content, "完成", null, null);
    }

    private void scheduleAutosave() {
        handler.removeCallbacks(autosaveRunnable);
        handler.postDelayed(autosaveRunnable, 400);
    }

    private void writeAutosaveNow() {
        if (current == null) return;
        try {
            SharedPreferences sp = getSharedPreferences(AUTOSAVE_PREFS, MODE_PRIVATE);
            sp.edit()
                    .putString(AUTOSAVE_KEY_JSON, current.toJson())
                    .putInt(AUTOSAVE_KEY_STEP, selectedStep)
                    .putInt(AUTOSAVE_KEY_BPM, current.bpm)
                    .putInt(AUTOSAVE_KEY_SPB, current.stepsPerBeat)
                    .putString(AUTOSAVE_KEY_NAME, current.name)
                    .apply();
        } catch (Exception ignored) {}
    }

    private boolean loadAutosave() {
        try {
            SharedPreferences sp = getSharedPreferences(AUTOSAVE_PREFS, MODE_PRIVATE);
            String json = sp.getString(AUTOSAVE_KEY_JSON, null);
            if (json == null || json.trim().isEmpty()) return false;
            Arrangement arr = Arrangement.fromJson(json);
            if (arr == null) return false;
            arr.bpm = sp.getInt(AUTOSAVE_KEY_BPM, arr.bpm);
            arr.stepsPerBeat = sp.getInt(AUTOSAVE_KEY_SPB, arr.stepsPerBeat);
            arr.name = sp.getString(AUTOSAVE_KEY_NAME, arr.name);
            current = arr;
            selectedStep = sp.getInt(AUTOSAVE_KEY_STEP, -1);
            if (selectedStep < 0) selectedStep = -1;
            playbackResumeStep = selectedStep >= 0 ? selectedStep : 0;
            recordResumeStep = playbackResumeStep;
            lastPlayheadStep = playbackResumeStep;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private File getBgImageFile() {
        return new File(getFilesDir(), "bg_image.jpg");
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
        TextureView tex = findViewById(R.id.arr_bg_video_texture);
        if (tex != null) {
            tex.setSurfaceTextureListener(null);
            tex.setVisibility(View.GONE);
        }
        ImageView imageLayer = findViewById(R.id.arr_bg_image_layer);
        if (imageLayer != null) {
            imageLayer.setImageBitmap(null);
            imageLayer.setVisibility(View.GONE);
        }
        applyArrRootBackground();
    }

    private void applyArrRootBackground() {
        View colorLayer = findViewById(R.id.arr_bg_color_layer);
        ImageView imageLayer = findViewById(R.id.arr_bg_image_layer);
        TextureView tex = findViewById(R.id.arr_bg_video_texture);
        if (colorLayer == null) return;

        SharedPreferences prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        int bgColor = prefs.getInt("bgColor", Color.parseColor("#2C313A"));
        colorLayer.setBackgroundColor(bgColor);

        File vf = getBgVideoFile();
        File imf = getBgImageFile();
        boolean hasVideo = vf.exists();
        boolean hasImage = imf.exists();
        int bgMediaType = prefs.getInt("bgMediaType", 0);
        if (bgMediaType == 2 && !hasVideo) bgMediaType = hasImage ? 1 : 0;
        else if (bgMediaType == 1 && !hasImage) bgMediaType = hasVideo ? 2 : 0;
        else if (bgMediaType == 0 && (hasVideo || hasImage)) {
            bgMediaType = hasVideo ? 2 : 1;
        }

        if (bgMediaType == 2 && hasVideo && tex != null) {
            if (imageLayer != null) imageLayer.setVisibility(View.GONE);
            tex.setVisibility(View.VISIBLE);
            startBgVideo(vf, tex);
            return;
        }

        stopBgVideo();
        if (tex != null) tex.setVisibility(View.GONE);

        if (bgMediaType == 1 && hasImage && imageLayer != null) {
            Bitmap bm = decodeScaledBitmapForBg(imf);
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

    private File getBgVideoFile() {
        return new File(getFilesDir(), "bg_video.mp4");
    }

    private void startBgVideo(final File vf, final TextureView tex) {
        if (tex == null) return;
        if (bgVideoPlayer != null && vf.getAbsolutePath().equals(bgVideoPath) && tex.isAvailable()) {
            try {
                if (!bgVideoPlayer.isPlaying()) bgVideoPlayer.start();
            } catch (Exception ignored) {}
            updateVideoTransform(tex);
            return;
        }
        stopBgVideo();
        bgVideoPath = vf.getAbsolutePath();
        if (tex.isAvailable()) {
            prepareBgVideo(vf, tex);
            updateVideoTransform(tex);
        } else {
            tex.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                    prepareBgVideo(vf, tex);
                    updateVideoTransform(tex);
                }
                @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
                    updateVideoTransform(tex);
                }
                @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { return true; }
                @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
            });
        }
    }

    private void prepareBgVideo(final File vf, final TextureView tex) {
        if (bgVideoPlayer != null) {
            try { bgVideoPlayer.release(); } catch (Exception ignored) {}
            bgVideoPlayer = null;
        }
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

    private GradientDrawable makeKeyBgDrawable() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(keyBgColor);
        bg.setCornerRadius(dp(8));
        return bg;
    }

    private boolean isDarkColor(int color) {
        double lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
        return lum < 0.55;
    }

    private int adjustColorForRow(int color) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color), a = Color.alpha(color);
        if (isDarkColor(color)) {
            r = Math.min(255, r + 24);
            g = Math.min(255, g + 24);
            b = Math.min(255, b + 24);
        } else {
            r = Math.max(0, r - 20);
            g = Math.max(0, g - 20);
            b = Math.max(0, b - 20);
        }
        return Color.argb(a, r, g, b);
    }

    private void updateInstrumentSidebarLabel() {
        TextView tv = findViewById(R.id.tv_side_instrument);
        if (tv != null) {
            SharedPreferences p = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            int mode = p.getInt("instrumentMode", 0);
            tv.setText("乐器: " + (mode == 0 ? "Piano" : "Synth"));
        }
    }

    // ================= 键盘 =================
    private void buildKeyboard() {
        layoutKeys.removeAllViews();
        int idx = 0;
        for (int row = 0; row < 3; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setGravity(Gravity.CENTER);
            rowLayout.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            for (int col = 0; col < 5; col++) {
                final int noteIndex = idx++;
                TextView key = new TextView(this);
                key.setText(Arrangement.KEY_LABELS[noteIndex] + "\n" + Arrangement.NOTE_LABELS[noteIndex]);
                key.setGravity(Gravity.CENTER);
                key.setTextColor(themeColor);
                key.setBackground(makeKeyBgDrawable());
                key.setClickable(true);
                key.setFocusable(false);

                key.setOnTouchListener((v, event) -> {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        onNoteDown(noteIndex);
                        v.setAlpha(0.45f);
                        return true;
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        onNoteUp(noteIndex);
                        v.setAlpha(1.0f);
                        return true;
                    }
                    return false;
                });

                keyViews[noteIndex] = key;
                rowLayout.addView(key);
            }
            layoutKeys.addView(rowLayout);
        }
        applyKeyScale(false);
    }

    private void applyKeyScale(boolean ignored) {
        float density = getResources().getDisplayMetrics().density;
        int baseW = Math.round(48f * density);
        int baseH = Math.round(42f * density);
        int margin = Math.round(4f * density);

        int w = Math.max(1, Math.round(baseW * keyScale));
        int h = Math.max(1, Math.round(baseH * keyScale));
        int m = Math.max(1, Math.round(margin * keyScale));
        float textSizeSp = Math.max(8f, Math.min(22f, 11f * keyScale));

        for (int i = 0; i < keyViews.length; i++) {
            TextView v = keyViews[i];
            if (v == null) continue;
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp == null) {
                lp = new LinearLayout.LayoutParams(w, h);
            } else {
                lp.width = w;
                lp.height = h;
            }
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).setMargins(m, m, m, m);
            }
            v.setLayoutParams(lp);
            v.setTextSize(textSizeSp);
        }
    }

    private void setupTopControls() {
        if (tvBpm != null) tvBpm.setText("BPM: " + current.bpm);
    }

    private void setupButtons() {
        btnRecord.setOnClickListener(v -> {
            if (isRecording) pauseRecording();
            else startRecording();
        });

        btnPlay.setOnClickListener(v -> {
            if (isPlaying) pausePlayback();
            else startPlayback();
        });

        btnStop.setOnClickListener(v -> jumpToStartOrEnd());

        findViewById(R.id.btn_arr_add).setOnClickListener(v -> showEditNoteDialog(-1));
        findViewById(R.id.btn_arr_clear).setOnClickListener(v -> {
            if (isRecording || isPlaying) {
                Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
                return;
            }
            current.notes.clear();
            refreshAllUi();
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getRepeatCount() > 0) return true;
        int unicode = event.getUnicodeChar(event.getMetaState());
        if (unicode == 0) return super.onKeyDown(keyCode, event);

        int idx = Arrangement.charToNoteIndex((char) unicode);
        if (idx >= 0) {
            onNoteDown(idx);
            if (keyViews[idx] != null) keyViews[idx].setAlpha(0.45f);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        int unicode = event.getUnicodeChar(event.getMetaState());
        if (unicode != 0) {
            int idx = Arrangement.charToNoteIndex((char) unicode);
            if (idx >= 0) {
                onNoteUp(idx);
                if (keyViews[idx] != null) keyViews[idx].setAlpha(1.0f);
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    private void onNoteDown(int idx) {
        if (idx < 0 || idx >= 15) return;

        if (isToggleEditMode()) {
            toggleNoteAtSelectedStep(idx);
            engine.playNote(idx);
            flashKey(idx);
            return;
        }

        engine.playNote(idx);
        flashKey(idx);

        if (isRecording) {
            double stepMs = current.getStepMs();
            int step = (int) Math.round((SystemClock.uptimeMillis() - recordStartUptime) / stepMs);
            if (step < 0) step = 0;

            ArrNote existing = null;
            for (ArrNote n : current.notes) {
                if (n.note == idx && n.startStep == step) {
                    existing = n;
                    break;
                }
            }
            if (existing == null) {
                existing = new ArrNote(idx, step, 1);
                current.notes.add(existing);
                if (layoutNotes.getChildCount() != noteRowViews.size()) {
                    refreshNoteList();
                } else if (noteRowSteps.isEmpty() || step >= noteRowSteps.get(noteRowSteps.size() - 1)) {
                    appendNoteRow(existing);
                } else {
                    refreshNoteList();
                }
            } else {
                updateNoteRowText(existing);
            }
            downStartStep[idx] = step;
            downNoteRef[idx] = existing;
            updateStatus();
        }
    }

    private void onNoteUp(int idx) {
        if (idx < 0 || idx >= 15) return;
        if (isRecording && downStartStep[idx] >= 0) {
            double stepMs = current.getStepMs();
            int endStep = (int) Math.round((SystemClock.uptimeMillis() - recordStartUptime) / stepMs);
            ArrNote ref = downNoteRef[idx];
            if (ref != null) {
                ref.lengthSteps = Math.max(1, endStep - downStartStep[idx]);
                updateNoteRowText(ref);
            }
            downStartStep[idx] = -1;
            downNoteRef[idx] = null;
            updateStatus();
        }
    }

    private void startRecording() {
        if (isPlaying) pausePlayback();
        if (isRecording) return;

        isRecording = true;
        double stepMs = current.getStepMs();
        if (stepMs <= 0) stepMs = 1;
        recordStartUptime = SystemClock.uptimeMillis() - Math.round(recordResumeStep * stepMs);

        for (int i = 0; i < 15; i++) {
            downStartStep[i] = -1;
            downNoteRef[i] = null;
        }
        btnRecord.setText("暂停");
        engine.setMetronome(chkMetro.isChecked(), current.bpm);
        selectedStep = recordResumeStep;
        lastPlayheadStep = recordResumeStep;
        playheadHighlightStep = recordResumeStep;
        updatePlayheadPosition(recordResumeStep, true);
        updateStatus();
        updateNoteOpsUi();
        handler.removeCallbacks(playheadTicker);
        handler.post(playheadTicker);
    }

    private void finishActiveRecordNotes(int nowStep) {
        for (int i = 0; i < 15; i++) {
            if (downStartStep[i] >= 0) {
                ArrNote ref = downNoteRef[i];
                if (ref != null) {
                    ref.lengthSteps = Math.max(1, nowStep - downStartStep[i]);
                }
                downStartStep[i] = -1;
                downNoteRef[i] = null;
            }
        }
    }

    private void pauseRecording() {
        if (!isRecording) return;
        double stepMs = current.getStepMs();
        if (stepMs <= 0) stepMs = 1;
        int cur = (int) Math.max(0, Math.round((SystemClock.uptimeMillis() - recordStartUptime) / stepMs));
        finishActiveRecordNotes(cur);
        isRecording = false;
        recordResumeStep = cur + 1;

        engine.setMetronome(false, current.bpm);
        btnRecord.setText("● 继续");
        handler.removeCallbacksAndMessages(null);
        current.sortNotes();
        selectedStep = cur;
        playheadHighlightStep = cur;
        lastPlayheadStep = cur;
        refreshNoteList();
        updateStatus();
        updateNoteOpsUi();
    }

    private void stopRecording() {
        if (!isRecording) return;
        double stepMs = current.getStepMs();
        if (stepMs <= 0) stepMs = 1;
        int cur = (int) Math.max(0, Math.round((SystemClock.uptimeMillis() - recordStartUptime) / stepMs));
        finishActiveRecordNotes(cur);
        isRecording = false;
        recordResumeStep = 0;

        engine.setMetronome(false, current.bpm);
        btnRecord.setText("● 录制");
        handler.removeCallbacksAndMessages(null);
        current.sortNotes();
        lastPlayheadStep = 0;
        selectedStep = cur;
        playheadHighlightStep = cur;
        refreshAllUi();
        updateNoteOpsUi();
    }

    private void startPlayback() {
        if (current.notes.isEmpty()) {
            Toast.makeText(this, "还没有音符", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isRecording) pauseRecording();
        if (isPlaying) return;

        isPlaying = true;
        engine.reloadSettings();
        engine.setMetronome(chkMetro.isChecked(), current.bpm);
        btnPlay.setText("暂停");
        selectedStep = playbackResumeStep;
        lastPlayheadStep = playbackResumeStep;
        playheadHighlightStep = playbackResumeStep;
        updatePlayheadPosition(selectedStep, true);
        updateStatus();
        updateNoteOpsUi();
        schedulePlaybackLoop(playbackResumeStep);
    }

    private void schedulePlaybackLoop(final int startStep) {
        handler.removeCallbacksAndMessages(null);
        if (!isPlaying) return;

        final int maxStep = Math.max(1, current.getMaxStep());
        final double stepMs = current.getStepMs();
        final int safeStart = Math.max(0, Math.min(startStep, maxStep));

        playbackStartStep = safeStart;
        playbackStartUptime = SystemClock.uptimeMillis();
        playbackResumeStep = safeStart;
        lastPlayheadStep = safeStart;
        selectedStep = safeStart;
        playheadHighlightStep = safeStart;
        updatePlayheadPosition(safeStart, true);

        for (final ArrNote n : current.notes) {
            if (n.startStep < safeStart) continue;
            long delay = Math.round((n.startStep - safeStart) * stepMs);
            handler.postDelayed(() -> {
                if (!isPlaying) return;
                engine.playNote(n.note);
                flashKey(n.note);
                tvStatus.setText("播放中 步 " + n.startStep + " | 音符 " + current.notes.size());
            }, delay);
        }

        long totalMs = Math.round(Math.max(0, maxStep - safeStart) * stepMs) + 200;
        handler.postDelayed(() -> {
            if (!isPlaying) return;
            if (chkLoop.isChecked()) {
                playbackResumeStep = 0;
                schedulePlaybackLoop(0);
            } else {
                stopPlayback();
            }
        }, totalMs);

        handler.post(playheadTicker);
    }

    private void pausePlayback() {
        if (!isPlaying) return;
        double stepMs = current.getStepMs();
        if (stepMs <= 0) stepMs = 1;
        int cur = getCurrentPlayheadStep();
        int maxStep = Math.max(1, current.getMaxStep());
        if (cur > maxStep) cur = maxStep;
        if (cur < 0) cur = 0;
        playbackResumeStep = Math.min(cur + 1, maxStep);

        isPlaying = false;
        handler.removeCallbacksAndMessages(null);
        engine.setMetronome(false, current.bpm);
        btnPlay.setText("▶ 继续");
        lastPlayheadStep = cur;
        selectedStep = cur;
        playheadHighlightStep = cur;
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void stopPlayback() {
        isPlaying = false;
        handler.removeCallbacksAndMessages(null);
        engine.setMetronome(false, current.bpm);
        btnPlay.setText("▶ 播放");
        playbackResumeStep = 0;
        lastPlayheadStep = 0;
        selectedStep = 0;
        playheadHighlightStep = 0;
        refreshNoteList();
        updateStatus();
        updateNoteOpsUi();
    }

    private int getCurrentPlayheadStep() {
        double stepMs = current.getStepMs();
        if (stepMs <= 0) stepMs = 1;
        if (isPlaying) {
            long elapsed = SystemClock.uptimeMillis() - playbackStartUptime;
            int s = playbackStartStep + (int) (elapsed / stepMs);
            return Math.max(0, s);
        } else if (isRecording) {
            long elapsed = SystemClock.uptimeMillis() - recordStartUptime;
            int s = (int) (elapsed / stepMs);
            return Math.max(0, s);
        }
        return lastPlayheadStep;
    }

    private void refreshAllUi() {
        if (tvBpm != null) tvBpm.setText("BPM: " + current.bpm);
        refreshNoteList();
        updateStatus();
        updateSidebarLabels();
        updateNoteOpsUi();
    }

    private String buildNoteRowText(int index, ArrNote n) {
        return "#" + (index + 1)
                + " 步" + n.startStep
                + " " + Arrangement.KEY_LABELS[n.note]
                + "(" + Arrangement.NOTE_LABELS[n.note] + ")"
                + " 长" + n.lengthSteps;
    }

    private TextView createNoteRowView(ArrNote n, String baseText) {
        TextView tv = new TextView(this);
        tv.setText(baseText);
        tv.setTextColor(noteRowTextColor);
        tv.setTextSize(10);
        tv.setPadding(3, 3, 3, 3);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setBackgroundColor(noteRowBgColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 2);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            int rowIdx = layoutNotes.indexOfChild(v);
            if (rowIdx >= 0) selectNoteRow(rowIdx);
        });
        tv.setOnLongClickListener(v -> {
            int rowIdx = layoutNotes.indexOfChild(v);
            if (rowIdx >= 0 && rowIdx < noteRowNotes.size()) {
                ArrNote nn = noteRowNotes.get(rowIdx);
                if (nn != null) {
                    int idx = current.notes.indexOf(nn);
                    if (idx >= 0) {
                        showEditNoteDialog(idx);
                        return true;
                    }
                }
            }
            return false;
        });
        return tv;
    }

    private void addPlaceholderRow(int step) {
        String base = "步:" + step + ",无音符";
        TextView tv = new TextView(this);
        tv.setText(base);
        tv.setTextColor(noteRowTextColor);
        tv.setTextSize(10);
        tv.setPadding(3, 3, 3, 3);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setBackgroundColor(noteRowBgColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 2);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            int rowIdx = layoutNotes.indexOfChild(v);
            if (rowIdx >= 0) selectNoteRow(rowIdx);
        });
        layoutNotes.addView(tv);
        noteRowViews.add(tv);
        noteRowBaseTexts.add(base);
        noteRowSteps.add(step);
        noteRowNotes.add(null);
    }

    private void refreshRowStyle(int idx) {
        if (idx < 0 || idx >= noteRowViews.size()) return;
        TextView tv = noteRowViews.get(idx);
        String base = noteRowBaseTexts.get(idx);
        boolean highlighted = playheadRowIndices.contains(idx);
        if (highlighted) {
            boolean activePlay = isPlaying || isRecording;
            tv.setText((activePlay ? "▶ " : "● ") + base);
            tv.setBackgroundColor(Color.parseColor("#4A5C70"));
            tv.setTextColor(Color.WHITE);
        } else {
            tv.setText(base);
            tv.setBackgroundColor(noteRowBgColor);
            tv.setTextColor(noteRowTextColor);
        }
    }

    private void refreshNoteList() {
        View scrollNotes = findViewById(R.id.scroll_arr_notes);
        if (scrollNotes != null) {
            scrollNotes.setBackgroundColor(noteListBgColor);
        }
        layoutNotes.removeAllViews();
        noteRowViews.clear();
        noteRowBaseTexts.clear();
        noteRowSteps.clear();
        noteRowNotes.clear();
        playheadRowIndices.clear();

        noteRowBgColor = adjustColorForRow(noteListBgColor);
        noteRowTextColor = isDarkColor(noteRowBgColor) ? Color.WHITE : Color.BLACK;

        current.sortNotes();

        if (isPlaying || isRecording) {
            int cur = getCurrentPlayheadStep();
            if (cur < 0) cur = 0;
            selectedStep = cur;
            lastPlayheadStep = cur;
        }

        selectedNoteIndex = -1;
        selectedNoteRef = null;
        if (selectedStep >= 0) {
            for (int i = 0; i < current.notes.size(); i++) {
                if (current.notes.get(i).startStep == selectedStep) {
                    selectedNoteIndex = i;
                    selectedNoteRef = current.notes.get(i);
                    break;
                }
            }
        }

        boolean editing = !isPlaying && !isRecording;
        boolean placeholderNeeded = editing && selectedStep >= 0 && countNotesAtStep(selectedStep) == 0;
        boolean placeholderAdded = false;

        for (int i = 0; i < current.notes.size(); i++) {
            ArrNote n = current.notes.get(i);
            if (placeholderNeeded && !placeholderAdded && n.startStep > selectedStep) {
                addPlaceholderRow(selectedStep);
                placeholderAdded = true;
            }
            String baseText = buildNoteRowText(i, n);
            TextView tv = createNoteRowView(n, baseText);
            layoutNotes.addView(tv);
            noteRowViews.add(tv);
            noteRowBaseTexts.add(baseText);
            noteRowSteps.add(n.startStep);
            noteRowNotes.add(n);
        }
        if (placeholderNeeded && !placeholderAdded) {
            addPlaceholderRow(selectedStep);
        }

        if (selectedStep >= 0) {
            for (int i = 0; i < noteRowSteps.size(); i++) {
                if (noteRowSteps.get(i) == selectedStep) playheadRowIndices.add(i);
            }
        }
        for (int i = 0; i < noteRowViews.size(); i++) {
            refreshRowStyle(i);
        }
        updateKeyboardSelectionHighlight();
        updateJumpButtonText();
        if (editing && selectedStep >= 0) {
            scrollToSelectedStep(false);
        }
        scheduleAutosave();
    }

    private void appendNoteRow(ArrNote n) {
        if (layoutNotes == null) return;
        int index = layoutNotes.getChildCount();
        String baseText = buildNoteRowText(index, n);
        TextView tv = createNoteRowView(n, baseText);
        layoutNotes.addView(tv);

        noteRowViews.add(tv);
        noteRowBaseTexts.add(baseText);
        noteRowSteps.add(n.startStep);
        noteRowNotes.add(n);

        if (isRecording) {
            updatePlayheadPosition(getCurrentPlayheadStep(), true);
        }
    }

    private void updateNoteRowText(ArrNote n) {
        int idx = noteRowNotes.indexOf(n);
        if (idx < 0) return;
        noteRowBaseTexts.set(idx, buildNoteRowText(idx, n));
        refreshRowStyle(idx);
    }

    private void updatePlayheadPosition(int step, boolean scroll) {
        int newStep = Math.max(0, step);
        int oldStep = selectedStep;
        selectedStep = newStep;
        playheadHighlightStep = newStep;
        lastPlayheadStep = newStep;

        List<Integer> newRows = new ArrayList<>();
        for (int i = 0; i < noteRowSteps.size(); i++) {
            if (noteRowSteps.get(i) == newStep) newRows.add(i);
        }

        boolean changed = !newRows.equals(playheadRowIndices);
        if (changed) {
            Set<Integer> affected = new HashSet<>(playheadRowIndices);
            affected.addAll(newRows);
            playheadRowIndices.clear();
            playheadRowIndices.addAll(newRows);
            for (int idx : affected) {
                if (idx >= 0 && idx < noteRowViews.size()) refreshRowStyle(idx);
            }
            if (scroll && !newRows.isEmpty()) {
                scrollToRows(newRows.get(0), newRows.get(newRows.size() - 1));
            }
        }
        if (changed || oldStep != newStep) {
            updateKeyboardSelectionHighlight();
            updateJumpButtonText();
        }
    }

    private void scrollToRows(int firstIndex, int lastIndex) {
        if (firstIndex < 0 || lastIndex >= noteRowViews.size()) return;
        final View first = noteRowViews.get(firstIndex);
        final View last = noteRowViews.get(lastIndex);
        View sv = findViewById(R.id.scroll_arr_notes);
        if (first == null || last == null || !(sv instanceof ScrollView)) return;
        final ScrollView scrollView = (ScrollView) sv;

        if (first.getHeight() == 0) {
            scrollView.post(() -> scrollToRows(firstIndex, lastIndex));
            return;
        }

        int h = scrollView.getHeight();
        if (h <= 0) return;

        int currentY = scrollView.getScrollY();
        int firstTop = layoutNotes.getTop() + first.getTop();
        int lastBottom = layoutNotes.getTop() + last.getBottom();

        int topSafe = currentY + (int) (h * 0.12f);
        int bottomSafe = currentY + (int) (h * 0.88f);
        if (firstTop >= topSafe && lastBottom <= bottomSafe) {
            return;
        }

        long now = SystemClock.uptimeMillis();
        if (lastUserScrollTime > 0 && now - lastUserScrollTime < 2000) {
            return;
        }

        int targetY = firstTop - (int) (h * 0.35f);
        int contentHeight = layoutNotes.getHeight() + scrollView.getPaddingTop() + scrollView.getPaddingBottom();
        int maxScroll = Math.max(0, contentHeight - h);
        if (targetY < 0) targetY = 0;
        if (targetY > maxScroll) targetY = maxScroll;
        if (targetY == currentY) return;

        lastScrollTargetY = targetY;
        lastScrollTime = now;
        scrollView.scrollTo(0, targetY);
    }

    private void clearPlayhead() {
        Set<Integer> affected = new HashSet<>(playheadRowIndices);
        playheadRowIndices.clear();
        for (int idx : affected) {
            if (idx >= 0 && idx < noteRowViews.size()) refreshRowStyle(idx);
        }
        playheadHighlightStep = -1;
        updateKeyboardSelectionHighlight();
    }

    private void updateStatus() {
        String state = isRecording ? "录" : (isPlaying ? "播" : "就绪");
        StringBuilder sb = new StringBuilder();
        sb.append(state)
                .append(" | 音:").append(current.notes.size())
                .append(" | 总:").append(current.getMaxStep());
        if (isPlaying || isRecording) {
            sb.append(" | ▶").append(selectedStep >= 0 ? selectedStep : lastPlayheadStep);
        }
        tvStatus.setText(sb.toString());
    }

    private boolean isToggleEditMode() {
        return selectedStep >= 0 && !isRecording && !isPlaying;
    }

    private boolean hasNoteAtStep(int step, int note) {
        for (ArrNote n : current.notes) {
            if (n.startStep == step && n.note == note) return true;
        }
        return false;
    }

    private int countNotesAtStep(int step) {
        int c = 0;
        for (ArrNote n : current.notes) {
            if (n.startStep == step) c++;
        }
        return c;
    }

    private void selectNoteRow(int rowIdx) {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止播放/录制", Toast.LENGTH_SHORT).show();
            return;
        }
        if (rowIdx < 0 || rowIdx >= noteRowViews.size()) return;
        int step = noteRowSteps.get(rowIdx);
        if (selectedStep == step) {
            clearSelection();
            return;
        }
        selectedStep = step;
        playbackResumeStep = selectedStep;
        recordResumeStep = selectedStep;
        selectedNoteIndex = -1;
        selectedNoteRef = null;
        for (int i = 0; i < current.notes.size(); i++) {
            if (current.notes.get(i).startStep == selectedStep) {
                selectedNoteIndex = i;
                selectedNoteRef = current.notes.get(i);
                break;
            }
        }
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void clearSelection() {
        selectedStep = -1;
        playbackResumeStep = 0;
        recordResumeStep = 0;
        selectedNoteIndex = -1;
        selectedNoteRef = null;
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void toggleNoteAtSelectedStep(int note) {
        if (selectedStep < 0 || isRecording || isPlaying) return;

        ArrNote found = null;
        for (ArrNote n : current.notes) {
            if (n.startStep == selectedStep && n.note == note) {
                found = n;
                break;
            }
        }
        if (found != null) {
            current.notes.remove(found);
        } else {
            current.notes.add(new ArrNote(note, selectedStep, 1));
        }

        current.sortNotes();
        selectedNoteIndex = -1;
        selectedNoteRef = null;
        for (int i = 0; i < current.notes.size(); i++) {
            if (current.notes.get(i).startStep == selectedStep) {
                selectedNoteIndex = i;
                selectedNoteRef = current.notes.get(i);
                break;
            }
        }
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void updateKeyboardSelectionHighlight() {
        for (int i = 0; i < keyViews.length; i++) {
            refreshKeyVisual(i);
        }
    }

    private void refreshKeyVisual(int idx) {
        if (idx < 0 || idx >= keyViews.length) return;
        TextView v = keyViews[idx];
        if (v == null) return;

        boolean on = selectedStep >= 0 && hasNoteAtStep(selectedStep, idx);

        if (on) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#4A5C70"));
            bg.setCornerRadius(dp(8));
            bg.setStroke(dp(3), themeColor);
            v.setBackground(bg);
            v.setTextColor(Color.WHITE);
            v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        } else {
            v.setBackground(makeKeyBgDrawable());
            v.setTextColor(themeColor);
            v.setTypeface(android.graphics.Typeface.DEFAULT);
        }
    }

    private boolean checkSelectionForOps() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止播放/录制", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (selectedStep < 0) {
            Toast.makeText(this, "请先点击列表选中一个步数", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void insertSelectedNote() {
        if (!checkSelectionForOps()) return;
        int newNote = -1;
        for (int n = 0; n < 15; n++) {
            if (!hasNoteAtStep(selectedStep, n)) {
                newNote = n;
                break;
            }
        }
        if (newNote < 0) {
            Toast.makeText(this, "该步数已包含全部 15 个音符", Toast.LENGTH_SHORT).show();
            return;
        }
        ArrNote note = new ArrNote(newNote, selectedStep, 1);
        current.notes.add(note);
        selectedNoteRef = note;
        current.sortNotes();
        selectedNoteIndex = current.notes.indexOf(note);
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void deleteSelectedNote() {
        if (!checkSelectionForOps()) return;
        if (selectedNoteIndex < 0 || selectedNoteIndex >= current.notes.size()) {
            Toast.makeText(this, "当前步没有音符", Toast.LENGTH_SHORT).show();
            return;
        }
        current.notes.remove(selectedNoteIndex);
        selectedNoteRef = null;
        selectedNoteIndex = -1;
        for (int i = 0; i < current.notes.size(); i++) {
            if (current.notes.get(i).startStep == selectedStep) {
                selectedNoteIndex = i;
                selectedNoteRef = current.notes.get(i);
                break;
            }
        }
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void movePointerStep(int delta) {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止播放/录制", Toast.LENGTH_SHORT).show();
            return;
        }
        if (selectedStep < 0) {
            Toast.makeText(this, "请先点击列表选中一个步数", Toast.LENGTH_SHORT).show();
            return;
        }
        int newStep = Math.max(0, selectedStep + delta);
        if (newStep == selectedStep) return;
        selectedStep = newStep;
        playbackResumeStep = selectedStep;
        recordResumeStep = selectedStep;
        selectedNoteIndex = -1;
        selectedNoteRef = null;
        for (int i = 0; i < current.notes.size(); i++) {
            if (current.notes.get(i).startStep == selectedStep) {
                selectedNoteIndex = i;
                selectedNoteRef = current.notes.get(i);
                break;
            }
        }
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
        scrollToSelectedStep(true);
    }

    private void adjustSelectedLength(int delta) {
        if (!checkSelectionForOps()) return;
        boolean any = false;
        for (ArrNote n : current.notes) {
            if (n.startStep == selectedStep) {
                n.lengthSteps = Math.max(1, n.lengthSteps + delta);
                any = true;
            }
        }
        if (!any) {
            Toast.makeText(this, "当前步没有音符", Toast.LENGTH_SHORT).show();
            return;
        }
        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
    }

    private void styleMiniButton(Button b) {
        if (b == null) return;
        b.setTextSize(10);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
    }

    private void updateNoteOpsUi() {
        TextView title = findViewById(R.id.tv_note_ops_title);
        boolean valid = selectedStep >= 0;
        boolean canOps = valid && !isRecording && !isPlaying;
        int count = valid ? countNotesAtStep(selectedStep) : 0;

        if (title != null) {
            if (valid) {
                title.setText("步" + selectedStep + " 键" + count + " ✕");
            } else {
                title.setText("未选中");
            }
        }

        if (opButtons != null) {
            for (Button b : opButtons) {
                if (b == null) continue;
                boolean enabled = canOps;
                int id = b.getId();
                if (id == R.id.btn_op_delete || id == R.id.btn_op_len_down || id == R.id.btn_op_len_up) {
                    enabled = canOps && count > 0;
                }
                b.setEnabled(enabled);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(enabled ? "#4A5C70" : "#2C313A"));
                bg.setCornerRadius(dp(3));
                b.setBackground(bg);
                b.setTextColor(Color.parseColor(enabled ? "#FFFFFF" : "#6A727E"));
            }
        }

        updateKeyboardSelectionHighlight();
        updateJumpButtonText();
    }

    private void setupNoteOps() {
        Button btnInsert = findViewById(R.id.btn_op_insert);
        Button btnDelete = findViewById(R.id.btn_op_delete);
        Button btnStepDown = findViewById(R.id.btn_op_step_down);
        Button btnStepUp = findViewById(R.id.btn_op_step_up);
        Button btnLenDown = findViewById(R.id.btn_op_len_down);
        Button btnLenUp = findViewById(R.id.btn_op_len_up);
        TextView title = findViewById(R.id.tv_note_ops_title);

        opButtons = new ArrayList<>();
        opButtons.add(btnInsert);
        opButtons.add(btnDelete);
        opButtons.add(btnStepDown);
        opButtons.add(btnStepUp);
        opButtons.add(btnLenDown);
        opButtons.add(btnLenUp);

        for (Button b : opButtons) styleMiniButton(b);

        if (title != null) {
            title.setOnClickListener(v -> clearSelection());
        }
        if (btnInsert != null) btnInsert.setOnClickListener(v -> insertSelectedNote());
        if (btnDelete != null) btnDelete.setOnClickListener(v -> deleteSelectedNote());
        if (btnStepDown != null) btnStepDown.setOnClickListener(v -> movePointerStep(-1));
        if (btnStepUp != null) btnStepUp.setOnClickListener(v -> movePointerStep(1));
        if (btnLenDown != null) btnLenDown.setOnClickListener(v -> adjustSelectedLength(-1));
        if (btnLenUp != null) btnLenUp.setOnClickListener(v -> adjustSelectedLength(1));

        updateNoteOpsUi();
    }

    private void updateJumpButtonText() {
        if (btnStop == null) return;
        if (selectedStep <= 0) {
            btnStop.setText("到末尾");
        } else {
            btnStop.setText("到开头");
        }
    }

    private void jumpToStartOrEnd() {
        if (isRecording) pauseRecording();
        if (isPlaying) pausePlayback();

        int maxStep = Math.max(1, current.getMaxStep());
        int target = (selectedStep <= 0) ? maxStep : 0;

        selectedStep = target;
        playbackResumeStep = target;
        recordResumeStep = target;
        isPlaying = false;
        isRecording = false;
        handler.removeCallbacksAndMessages(null);
        if (engine != null) engine.setMetronome(false, current.bpm);
        if (btnPlay != null) btnPlay.setText("▶ 播放");
        if (btnRecord != null) btnRecord.setText("● 录制");
        lastPlayheadStep = target;
        playheadHighlightStep = target;

        refreshNoteList();
        updateNoteOpsUi();
        updateStatus();
        scrollToSelectedStep(true);
    }

    private void scrollToSelectedStep(final boolean force) {
        if (selectedStep < 0) return;
        int first = -1, last = -1;
        for (int i = 0; i < noteRowSteps.size(); i++) {
            if (noteRowSteps.get(i) == selectedStep) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return;
        final int f = first, l = last;
        final View sv = findViewById(R.id.scroll_arr_notes);
        if (!(sv instanceof ScrollView)) return;
        final ScrollView scrollView = (ScrollView) sv;

        scrollView.post(new Runnable() {
            @Override public void run() {
                if (f >= noteRowViews.size() || l >= noteRowViews.size()) return;
                View firstView = noteRowViews.get(f);
                View lastView = noteRowViews.get(l);
                if (firstView == null || lastView == null) return;
                int h = scrollView.getHeight();
                if (h <= 0) { scrollView.post(this); return; }
                if (firstView.getHeight() == 0) { scrollView.post(this); return; }

                int firstTop = layoutNotes.getTop() + firstView.getTop();
                int lastBottom = layoutNotes.getTop() + lastView.getBottom();
                int currentY = scrollView.getScrollY();
                int topSafe = currentY + (int) (h * 0.12f);
                int bottomSafe = currentY + (int) (h * 0.88f);
                if (!force && firstTop >= topSafe && lastBottom <= bottomSafe) return;

                int targetY = firstTop - (int) (h * 0.35f);
                int contentHeight = layoutNotes.getHeight() + scrollView.getPaddingTop() + scrollView.getPaddingBottom();
                int maxScroll = Math.max(0, contentHeight - h);
                if (targetY < 0) targetY = 0;
                if (targetY > maxScroll) targetY = maxScroll;
                if (targetY == currentY) return;
                scrollView.scrollTo(0, targetY);
            }
        });
    }

    private void flashKey(int idx) {
        if (idx < 0 || idx >= 15) return;
        final TextView v = keyViews[idx];
        if (v == null) return;
        v.setTextColor(Color.WHITE);
        v.postDelayed(() -> refreshKeyVisual(idx), 120);
    }

    // ================= 自定义深色弹窗 =================
    private void showEditNoteDialog(final int editIndex) {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        ArrNote editing = (editIndex >= 0 && editIndex < current.notes.size())
                ? current.notes.get(editIndex) : null;

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView labelNote = makeLabel("音符");
        content.addView(labelNote);

        String[] noteOptions = new String[15];
        for (int i = 0; i < 15; i++) {
            noteOptions[i] = Arrangement.KEY_LABELS[i] + "  " + Arrangement.NOTE_LABELS[i];
        }
        final Spinner spinner = makeDarkSpinner(noteOptions);
        if (editing != null) spinner.setSelection(editing.note);
        content.addView(spinner, matchWrapWithTop(6));

        TextView labelStep = makeLabel("起始步 (>=0)");
        content.addView(labelStep, matchWrapWithTop(10));

        final EditText etStep = makeDarkEditText(false);
        etStep.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStep.setText(String.valueOf(editing != null ? editing.startStep : current.getMaxStep()));
        content.addView(etStep, matchWrapWithTop(6));

        TextView labelLen = makeLabel("持续步数 (>=1)");
        content.addView(labelLen, matchWrapWithTop(10));

        final EditText etLen = makeDarkEditText(false);
        etLen.setInputType(InputType.TYPE_CLASS_NUMBER);
        etLen.setText(String.valueOf(editing != null ? editing.lengthSteps : 1));
        content.addView(etLen, matchWrapWithTop(6));

        final Dialog[] holder = new Dialog[1];

        content.addView(makeDivider());

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(8), 0, 0);

        Button btnCancel = makeDarkButton("取消", false);
        btnCancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        btnRow.addView(btnCancel);

        if (editing != null) {
            Button btnDel = makeDarkButton("删除", false);
            btnDel.setOnClickListener(v -> {
                if (editIndex >= 0 && editIndex < current.notes.size()) {
                    current.notes.remove(editIndex);
                    current.sortNotes();
                    refreshAllUi();
                }
                if (holder[0] != null) holder[0].dismiss();
            });
            btnRow.addView(btnDel);
        }

        Button btnSave = makeDarkButton("保存", true);
        btnSave.setOnClickListener(v -> {
            int note = spinner.getSelectedItemPosition();
            int step = parseNonNegative(etStep.getText().toString(), 0);
            int len = Math.max(1, parseNonNegative(etLen.getText().toString(), 1));

            if (editing != null) {
                editing.note = note;
                editing.startStep = step;
                editing.lengthSteps = len;
            } else {
                current.notes.add(new ArrNote(note, step, len));
            }
            current.sortNotes();
            refreshAllUi();
            if (holder[0] != null) holder[0].dismiss();
        });
        btnRow.addView(btnSave);

        content.addView(btnRow);

        holder[0] = createDarkModal(
                editing != null ? "编辑音符" : "添加音符",
                content, null, null, null);
    }

    private int parseNonNegative(String s, int def) {
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(0, v);
        } catch (Exception e) {
            return def;
        }
    }

    private File getArrDir() {
        File dir = new File(getFilesDir(), "arrangements");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private String safeFileName(String name) {
        if (name == null || name.trim().isEmpty()) return "untitled";
        return name.trim().replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }

    private void loadDefaultArrangement() {
        File f = new File(getArrDir(), "default.sky");
        if (f.exists()) {
            current = readFileArrangement(f);
        } else {
            current = new Arrangement();
            current.name = "default";
            current.bpm = 100;
            current.stepsPerBeat = 4;
        }
    }

    private Arrangement readFileArrangement(File f) {
        try (FileInputStream fis = new FileInputStream(f);
             BufferedReader br = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return Arrangement.fromJson(sb.toString());
        } catch (Exception e) {
            return new Arrangement();
        }
    }

    private void showSaveDialog() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView label = makeLabel("编曲名称");
        content.addView(label);

        final EditText et = makeDarkEditText(false);
        et.setText(current.name);
        content.addView(et, matchWrapWithTop(6));

        createDarkModal("保存编曲", content, "保存", dialog -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) name = "untitled";
            current.name = name;
            File f = new File(getArrDir(), safeFileName(name) + ".sky");
            try (FileOutputStream fos = new FileOutputStream(f);
                 BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(fos, StandardCharsets.UTF_8))) {
                bw.write(current.toJson());
                bw.flush();
                Toast.makeText(this, "已保存: " + f.getName(), Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "保存失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }, "取消");
    }

    private void showLoadDialog() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        File[] files = getArrDir().listFiles((dir, name) -> name.endsWith(".sky"));
        if (files == null || files.length == 0) {
            Toast.makeText(this, "还没有保存的编曲", Toast.LENGTH_SHORT).show();
            return;
        }

        final Dialog[] holder = new Dialog[1];

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.min(dp(180), dp(44) * files.length + dp(16)));
        scroll.setLayoutParams(scrollLp);

        for (final File file : files) {
            TextView row = new TextView(this);
            row.setText(file.getName());
            row.setTextColor(Color.WHITE);
            row.setTextSize(13);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(Color.parseColor("#1E2228"));
            rowBg.setCornerRadius(dp(3));
            rowBg.setStroke(dp(1), Color.parseColor("#3A4250"));
            row.setBackground(rowBg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(2), 0, dp(2));
            row.setLayoutParams(lp);

            row.setOnClickListener(v -> {
                current = readFileArrangement(file);
                refreshAllUi();
                Toast.makeText(this, "已加载: " + file.getName(), Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
            });
            list.addView(row);
        }

        holder[0] = createDarkModal("加载编曲", scroll, "关闭", null, null);
    }

    private static final int REQ_IMPORT_TXT = 3001;
    private static final int REQ_EXPORT_TXT = 3002;
    private String pendingExportText;
    private String pendingExportExt = ".txt";

    private void showImportDialog() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView label = makeLabel("文本谱或 Sky Studio .txt（首行 <DontCopyThisLine>）");
        content.addView(label);

        Button btnPickFile = makeDarkButton("从 .txt 文件导入", false);
        btnPickFile.setOnClickListener(v -> pickTxtFile());
        content.addView(btnPickFile, matchWrapWithTop(6));

        Button btnNetImport = makeDarkButton("从网络导入 (URL / 自定义索引)", false);
        btnNetImport.setOnClickListener(v -> {
            closeImportDialogIfOpen();
            NetworkImportDialog.show(this, (contentText, sourceUrl) -> importFromText(contentText));
        });
        content.addView(btnNetImport, matchWrapWithTop(6));

        final EditText et = makeDarkEditText(true);
        et.setHint("粘贴文本谱，或 Sky Studio txt 内容");
        et.setText(current.toTextScore());
        et.setLayoutParams(matchWrapWithTop(6));
        et.setHeight(dp(104));
        content.addView(et);

        Dialog dlg = createDarkModal("导入谱", content, "解析并覆盖", dialog -> {
            importFromText(et.getText().toString());
        }, "取消");
        importDialogRef = dlg;
    }

    private Dialog importDialogRef;

    private void closeImportDialogIfOpen() {
        if (importDialogRef != null) {
            try { importDialogRef.dismiss(); } catch (Exception ignored) {}
            importDialogRef = null;
        }
    }

    private void pickTxtFile() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/*", "application/xml", "application/octet-stream"
        });
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, "选择 txt 文件"), REQ_IMPORT_TXT);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String stripBomAndTrim(String s) {
        if (s == null) return "";
        int start = 0;
        int len = s.length();
        while (start < len) {
            char c = s.charAt(start);
            if (c == '\uFEFF' || Character.isWhitespace(c)) {
                start++;
                continue;
            }
            break;
        }
        return s.substring(start).trim();
    }

    private static byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static String decodeTextBytes(byte[] data) {
        if (data == null || data.length == 0) return "";
        int offset = 0;
        String charset = "UTF-8";
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            offset = 3;
            charset = "UTF-8";
        } else if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            offset = 2;
            charset = "UTF-16LE";
        } else if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
            offset = 2;
            charset = "UTF-16BE";
        } else {
            int zeroEven = 0, zeroOdd = 0;
            int limit = Math.min(data.length, 200);
            for (int i = 0; i < limit; i++) {
                if (data[i] == 0) {
                    if ((i & 1) == 0) zeroEven++; else zeroOdd++;
                }
            }
            if (zeroOdd > limit / 8 && zeroEven < zeroOdd / 2) charset = "UTF-16LE";
            else if (zeroEven > limit / 8 && zeroOdd < zeroEven / 2) charset = "UTF-16BE";
        }
        try {
            return new String(data, offset, data.length - offset, charset);
        } catch (Exception e) {
            try { return new String(data, offset, data.length - offset, "UTF-8"); }
            catch (Exception e2) { return ""; }
        }
    }

    private void importFromText(String rawText) {
        if (rawText == null) return;
        String trimmed = stripBomAndTrim(rawText);
        if (trimmed.isEmpty()) {
            Toast.makeText(this, "内容为空", Toast.LENGTH_SHORT).show();
            return;
        }

        // JSON 格式（Sky Studio / SkyKey）
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            importFromSkyJson(trimmed);
            return;
        }

        // MusicXML
        if (trimmed.startsWith("<?xml")
                || trimmed.startsWith("<score-partwise")
                || trimmed.startsWith("<score-timewise")) {
            importFromMusicXml(trimmed);
            return;
        }

        // Sky Studio ABC1/5 文本
        int ssIdx = trimmed.indexOf("<DontCopyThisLine>");
        if (ssIdx >= 0) {
            trimmed = trimmed.substring(ssIdx);
            importFromSkyAbc(trimmed);
            return;
        }

        // 旧 SkyKey 文本谱
        String text = rawText
                .replace('；', ';')
                .replace('，', ',')
                .replace('。', '.')
                .replace('／', '/')
                .replace('－', '-')
                .replace('【', '[')
                .replace('】', ']');
        Arrangement parsed = Arrangement.fromTextScore(text);
        current.notes.clear();
        current.notes.addAll(parsed.notes);
        current.sortNotes();
        refreshAllUi();
        scheduleAutosave();
        Toast.makeText(this, "已导入 " + current.notes.size() + " 个音符", Toast.LENGTH_SHORT).show();
    }

    private void importFromSkyJson(String raw) {
        try {
            JSONObject obj;
            if (raw.startsWith("[")) {
                JSONArray arr = new JSONArray(raw);
                if (arr.length() == 0) {
                    Toast.makeText(this, "JSON 为空", Toast.LENGTH_SHORT).show();
                    return;
                }
                obj = arr.getJSONObject(0);
            } else {
                obj = new JSONObject(raw);
            }

            String name = obj.optString("name", "untitled");
            int skyBpm = obj.optInt("bpm", 120);
            int pitchLevel = obj.optInt("pitchLevel", 0);
            JSONArray notesArr = obj.optJSONArray("songNotes");
            if (notesArr == null) {
                Toast.makeText(this, "JSON 缺少 songNotes", Toast.LENGTH_SHORT).show();
                return;
            }

            Arrangement arr = new Arrangement();
            arr.name = name;
            arr.bpm = 80;
            arr.stepsPerBeat = 4;

            JSONObject meta = obj.optJSONObject("skykey");
            boolean hasMeta = meta != null;
            if (hasMeta) {
                arr.bpm = meta.optInt("bpm", arr.bpm);
                arr.stepsPerBeat = meta.optInt("spb", arr.stepsPerBeat);
                if (arr.bpm < 40) arr.bpm = 40;
                if (arr.bpm > 240) arr.bpm = 240;
                if (arr.stepsPerBeat < 1) arr.stepsPerBeat = 1;
                if (arr.stepsPerBeat > 8) arr.stepsPerBeat = 8;
            } else {
                int[] converted = convertSkyBpm(skyBpm);
                arr.bpm = converted[0];
                arr.stepsPerBeat = converted[1];
            }

            double stepMs = 60000.0 / (arr.bpm * arr.stepsPerBeat);
            if (stepMs <= 0) stepMs = 1;

            for (int i = 0; i < notesArr.length(); i++) {
                JSONObject n = notesArr.optJSONObject(i);
                if (n == null) continue;
                long time = n.optLong("time", 0L);
                String key = n.optString("key", "");
                int noteIdx = parseSkyKeyName(key);
                if (noteIdx < 0) continue;
                int startStep = (int) Math.round(time / stepMs);
                if (startStep < 0) startStep = 0;
                arr.notes.add(new ArrNote(noteIdx, startStep, 1));
            }

            current.name = arr.name;
            current.bpm = arr.bpm;
            current.stepsPerBeat = arr.stepsPerBeat;
            current.notes.clear();
            current.notes.addAll(arr.notes);
            current.sortNotes();

            if (hasMeta) {
                applyImportedMeta(meta);
            } else {
                SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
                int tr = ((pitchLevel % 12) + 12) % 12;
                int oc = pitchLevel / 12;
                if (oc < -2) oc = -2;
                if (oc > 2) oc = 2;
                sp.edit().putInt("transpose", tr).putInt("octaveShift", oc).apply();
                reloadImportedUi();
            }

            selectedStep = -1;
            refreshAllUi();
            scheduleAutosave();
            Toast.makeText(this, "已导入 JSON: " + current.notes.size() + " 音符", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "JSON 解析失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void importFromSkyAbc(String text) {
        try {
            Arrangement parsed = Arrangement.fromSkyStudioTxt(text);
            if (parsed.notes.isEmpty()) {
                Toast.makeText(this, "ABC 解析结果为空", Toast.LENGTH_SHORT).show();
                return;
            }

            JSONObject meta = extractSkyKeyMetaFromHeader(text);
            current.notes.clear();
            current.notes.addAll(parsed.notes);
            current.name = parsed.name;
            current.bpm = parsed.bpm;
            current.stepsPerBeat = parsed.stepsPerBeat;
            current.sortNotes();

            if (meta != null) {
                current.bpm = meta.optInt("bpm", current.bpm);
                current.stepsPerBeat = meta.optInt("spb", current.stepsPerBeat);
                if (current.bpm < 40) current.bpm = 40;
                if (current.bpm > 240) current.bpm = 240;
                if (current.stepsPerBeat < 1) current.stepsPerBeat = 1;
                if (current.stepsPerBeat > 8) current.stepsPerBeat = 8;
                String nm = meta.optString("name", current.name);
                if (nm != null && !nm.trim().isEmpty()) current.name = nm;
                applyImportedMeta(meta);
            }

            selectedStep = -1;
            refreshAllUi();
            scheduleAutosave();
            Toast.makeText(this, "已导入 ABC: " + current.notes.size() + " 音符", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "ABC 解析失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private int[] convertSkyBpm(int skyBpm) {
        if (skyBpm <= 0) skyBpm = 320;
        int spb = 4;
        int bpm = (int) Math.round(skyBpm / 4.0);
        if (bpm > 240) {
            spb = 8;
            bpm = (int) Math.round(skyBpm / 8.0);
        }
        if (bpm > 240) bpm = 240;
        if (bpm < 40) {
            spb = 2;
            bpm = (int) Math.round(skyBpm / 2.0);
        }
        if (bpm < 40) {
            spb = 1;
            bpm = skyBpm;
        }
        if (bpm < 40) bpm = 40;
        return new int[]{bpm, spb};
    }

    private int parseSkyKeyName(String key) {
        if (key == null) return -1;
        int idx = key.lastIndexOf("Key");
        if (idx >= 0) {
            try {
                int n = Integer.parseInt(key.substring(idx + 3).trim());
                if (n >= 0 && n < 15) return n;
            } catch (Exception ignored) {}
        }
        // 兼容 A1..C5
        String k = key.trim().toUpperCase();
        if (k.length() == 2 && k.charAt(0) >= 'A' && k.charAt(0) <= 'C'
                && k.charAt(1) >= '1' && k.charAt(1) <= '5') {
            int row = k.charAt(0) - 'A';
            int col = k.charAt(1) - '1';
            return row * 5 + col;
        }
        return -1;
    }

    private void importFromMusicXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            try { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false); } catch (Exception ignored) {}
            try { factory.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (Exception ignored) {}
            try { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (Exception ignored) {}
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xml)));

            Element root = doc.getDocumentElement();
            String rootTag = root.getTagName();
            if (!"score-partwise".equals(rootTag)) {
                Toast.makeText(this, "暂不支持 " + rootTag + "，请用 score-partwise", Toast.LENGTH_SHORT).show();
                return;
            }

            NodeList partNodes = root.getElementsByTagName("part");
            if (partNodes.getLength() == 0) {
                Toast.makeText(this, "MusicXML 无 part", Toast.LENGTH_SHORT).show();
                return;
            }
            Element part = (Element) partNodes.item(0);

            int bpm = 120;
            NodeList sounds = root.getElementsByTagName("sound");
            for (int i = 0; i < sounds.getLength(); i++) {
                Element s = (Element) sounds.item(i);
                String t = s.getAttribute("tempo");
                if (t != null && !t.trim().isEmpty()) {
                    try {
                        int parsed = (int) Math.round(Double.parseDouble(t.trim()));
                        if (parsed >= 40 && parsed <= 240) { bpm = parsed; break; }
                    } catch (Exception ignored) {}
                }
            }

            int divisions = 1;
            double timeQ = 0;
            List<int[]> rawNotes = new ArrayList<>();  // {midi, startStep, lenStep} after we know spb
            List<double[]> rawPitches = new ArrayList<>();  // {midi, startQ, lenQ}

            NodeList measures = part.getElementsByTagName("measure");
            for (int mi = 0; mi < measures.getLength(); mi++) {
                Element measure = (Element) measures.item(mi);
                NodeList kids = measure.getChildNodes();
                for (int ci = 0; ci < kids.getLength(); ci++) {
                    Node n = kids.item(ci);
                    if (!(n instanceof Element)) continue;
                    Element el = (Element) n;
                    String tag = el.getTagName();

                    if ("attributes".equals(tag)) {
                        String d = firstChildText(el, "divisions");
                        if (d != null) {
                            try { divisions = Math.max(1, Integer.parseInt(d.trim())); } catch (Exception ignored) {}
                        }
                    } else if ("sound".equals(tag)) {
                        String t = el.getAttribute("tempo");
                        if (t != null && !t.trim().isEmpty()) {
                            try {
                                int parsed = (int) Math.round(Double.parseDouble(t.trim()));
                                if (parsed >= 40 && parsed <= 240) bpm = parsed;
                            } catch (Exception ignored) {}
                        }
                    } else if ("direction".equals(tag)) {
                        NodeList ss = el.getElementsByTagName("sound");
                        for (int si = 0; si < ss.getLength(); si++) {
                            Element s = (Element) ss.item(si);
                            String t = s.getAttribute("tempo");
                            if (t != null && !t.trim().isEmpty()) {
                                try {
                                    int parsed = (int) Math.round(Double.parseDouble(t.trim()));
                                    if (parsed >= 40 && parsed <= 240) bpm = parsed;
                                } catch (Exception ignored) {}
                            }
                        }
                    } else if ("note".equals(tag)) {
                        boolean isChord = hasChildEl(el, "chord");
                        boolean isRest = hasChildEl(el, "rest");
                        String durStr = firstChildText(el, "duration");
                        int dur = 0;
                        if (durStr != null) {
                            try { dur = Integer.parseInt(durStr.trim()); } catch (Exception ignored) {}
                        }
                        double durQ = dur / (double) divisions;
                        if (!isRest) {
                            Element pitch = firstChildElement(el, "pitch");
                            if (pitch != null) {
                                String step = firstChildText(pitch, "step");
                                String oct = firstChildText(pitch, "octave");
                                String alter = firstChildText(pitch, "alter");
                                int alterI = 0;
                                if (alter != null) {
                                    try { alterI = (int) Math.round(Double.parseDouble(alter.trim())); } catch (Exception ignored) {}
                                }
                                if (step != null && oct != null) {
                                    int octI;
                                    try { octI = Integer.parseInt(oct.trim()); } catch (Exception e) { octI = 4; }
                                    int midi = pitchToMidi(step.trim(), alterI, octI);
                                    if (midi >= 0) rawPitches.add(new double[]{midi, timeQ, durQ});
                                }
                            }
                        }
                        if (!isChord) timeQ += durQ;
                    } else if ("backup".equals(tag)) {
                        String durStr = firstChildText(el, "duration");
                        if (durStr != null) {
                            try { timeQ -= Integer.parseInt(durStr.trim()) / (double) divisions; } catch (Exception ignored) {}
                            if (timeQ < 0) timeQ = 0;
                        }
                    } else if ("forward".equals(tag)) {
                        String durStr = firstChildText(el, "duration");
                        if (durStr != null) {
                            try { timeQ += Integer.parseInt(durStr.trim()) / (double) divisions; } catch (Exception ignored) {}
                        }
                    }
                }
            }

            if (rawPitches.isEmpty()) {
                Toast.makeText(this, "MusicXML 未解析出音符", Toast.LENGTH_SHORT).show();
                return;
            }

            // 找最佳 transpose/octave：让尽量多的音落在 C4-C6 白键
            List<Integer> midis = new ArrayList<>();
            for (double[] p : rawPitches) midis.add((int) p[0]);
            int[] best = findBestTransposeOctave(midis);
            int T = best[0], O = best[1];

            int spb = 4;
            Arrangement arr = new Arrangement();
            arr.name = "musicxml";
            arr.bpm = bpm;
            arr.stepsPerBeat = spb;

            for (double[] p : rawPitches) {
                int midi = (int) p[0];
                double startQ = p[1];
                double lenQ = p[2];
                int baseSemi = midi - 60 - T - O * 12;
                int idx = semitoneToSkyIndex(baseSemi);
                if (idx < 0) idx = snapToWhiteKey(baseSemi);
                if (idx < 0) continue;
                int startStep = (int) Math.round(startQ * spb);
                int lenStep = Math.max(1, (int) Math.round(lenQ * spb));
                arr.notes.add(new ArrNote(idx, Math.max(0, startStep), lenStep));
            }

            if (arr.notes.isEmpty()) {
                Toast.makeText(this, "MusicXML 音高均不在 Sky 15 键范围内", Toast.LENGTH_SHORT).show();
                return;
            }

            current.name = arr.name;
            current.bpm = arr.bpm;
            current.stepsPerBeat = arr.stepsPerBeat;
            current.notes.clear();
            current.notes.addAll(arr.notes);
            current.sortNotes();

            SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            sp.edit().putInt("transpose", T).putInt("octaveShift", O).apply();
            themeColor = sp.getInt("themeColor", themeColor);
            for (TextView v : keyViews) if (v != null) v.setTextColor(themeColor);
            reloadImportedUi();

            selectedStep = -1;
            refreshAllUi();
            scheduleAutosave();
            Toast.makeText(this,
                    "已导入 MusicXML: " + current.notes.size() + " 音符 (T=" + T + ", O=" + O + ")",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "MusicXML 解析失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String firstChildText(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) return null;
        Node n = list.item(0);
        return n != null ? n.getTextContent() : null;
    }

    private static Element firstChildElement(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) return null;
        Node n = list.item(0);
        return (n instanceof Element) ? (Element) n : null;
    }

    private static boolean hasChildEl(Element parent, String tag) {
        return parent.getElementsByTagName(tag).getLength() > 0;
    }

    private static int pitchToMidi(String step, int alter, int octave) {
        int base;
        switch (step.toUpperCase()) {
            case "C": base = 0; break;
            case "D": base = 2; break;
            case "E": base = 4; break;
            case "F": base = 5; break;
            case "G": base = 7; break;
            case "A": base = 9; break;
            case "B": base = 11; break;
            default: return -1;
        }
        return 12 * (octave + 1) + base + alter;
    }

    private static int semitoneToSkyIndex(int semi) {
        int[] map = {0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23, 24};
        for (int i = 0; i < map.length; i++) if (map[i] == semi) return i;
        return -1;
    }

    private static boolean isWhiteSemi(int semi) {
        int pc = ((semi % 12) + 12) % 12;
        return pc == 0 || pc == 2 || pc == 4 || pc == 5 || pc == 7 || pc == 9 || pc == 11;
    }

    private static int snapToWhiteKey(int semi) {
        for (int d = 1; d <= 2; d++) {
            int up = semitoneToSkyIndex(semi + d);
            if (up >= 0) return up;
            int down = semitoneToSkyIndex(semi - d);
            if (down >= 0) return down;
        }
        return -1;
    }

    private static int[] findBestTransposeOctave(List<Integer> midis) {
        int bestT = 0, bestO = 0, bestScore = -1, bestFit = 0;
        for (int O = -2; O <= 2; O++) {
            for (int T = -6; T <= 6; T++) {
                int white = 0, fit = 0;
                for (int m : midis) {
                    int semi = m - 60 - T - O * 12;
                    if (semi >= 0 && semi <= 24) {
                        fit++;
                        if (isWhiteSemi(semi)) white++;
                    }
                }
                int score = white * 100 + fit;
                if (score > bestScore) {
                    bestScore = score;
                    bestFit = fit;
                    bestT = T;
                    bestO = O;
                }
            }
        }
        return new int[]{bestT, bestO, bestFit};
    }

    private String buildMusicXmlExport() {
        try {
            SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            int transpose = sp.getInt("transpose", 0);
            int octave = sp.getInt("octaveShift", 0);
            int totalShift = transpose + octave * 12;
            int divs = Math.max(1, current.stepsPerBeat);
            int maxStep = Math.max(1, current.getMaxStep());

            JSONObject meta = buildSkyKeyMetaJson();
            meta.remove("transpose");
            meta.remove("octave");

            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            sb.append("<!DOCTYPE score-partwise PUBLIC \"-//Recordare//DTD MusicXML 3.1 Partwise//EN\" \"http://www.musicxml.org/dtds/partwise.dtd\">\n");
            sb.append("<score-partwise version=\"3.1\">\n");
            sb.append("  <work><work-title>").append(xmlEscape(current.name != null ? current.name : "SkyKey")).append("</work-title></work>\n");
            sb.append("  <identification>\n");
            sb.append("    <encoding>\n");
            sb.append("      <software>SkyKey</software>\n");
            sb.append("    </encoding>\n");
            sb.append("    <miscellaneous>\n");
            sb.append("      <miscellaneous-field name=\"skykey_meta\">").append(xmlEscape(meta.toString())).append("</miscellaneous-field>\n");
            sb.append("    </miscellaneous>\n");
            sb.append("  </identification>\n");
            sb.append("  <part-list>\n");
            sb.append("    <score-part id=\"P1\"><part-name>Sky</part-name></score-part>\n");
            sb.append("  </part-list>\n");
            sb.append("  <part id=\"P1\">\n");

            // Group by step
            Map<Integer, List<ArrNote>> byStep = new HashMap<>();
            for (ArrNote n : current.notes) {
                byStep.computeIfAbsent(n.startStep, k -> new ArrayList<>()).add(n);
            }

            int stepsPerMeasure = 4 * current.stepsPerBeat;
            int totalMeasures = Math.max(1, (maxStep + stepsPerMeasure - 1) / stepsPerMeasure);
            int baseMidi[] = {60,62,64,65,67,69,71,72,74,76,77,79,81,83,84};

            for (int m = 0; m < totalMeasures; m++) {
                sb.append("    <measure number=\"").append(m + 1).append("\">\n");
                if (m == 0) {
                    sb.append("      <attributes>\n");
                    sb.append("        <divisions>").append(divs).append("</divisions>\n");
                    sb.append("        <key><fifths>0</fifths></key>\n");
                    sb.append("        <time><beats>4</beats><beat-type>4</beat-type></time>\n");
                    sb.append("        <clef><sign>G</sign><line>2</line></clef>\n");
                    sb.append("      </attributes>\n");
                    sb.append("      <direction placement=\"above\">\n");
                    sb.append("        <direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>").append(current.bpm).append("</per-minute></metronome></direction-type>\n");
                    sb.append("        <sound tempo=\"").append(current.bpm).append("\"/>\n");
                    sb.append("      </direction>\n");
                }
                int mStart = m * stepsPerMeasure;
                int mEnd = mStart + stepsPerMeasure;
                int step = mStart;
                while (step < mEnd) {
                    List<ArrNote> group = byStep.get(step);
                    if (group == null || group.isEmpty()) {
                        sb.append("      <note>\n");
                        sb.append("        <rest/>\n");
                        sb.append("        <duration>1</duration>\n");
                        sb.append("        <type>").append(durationType(1, divs)).append("</type>\n");
                        sb.append("      </note>\n");
                        step++;
                        continue;
                    }
                    int maxLen = 1;
                    for (ArrNote n : group) if (n.lengthSteps > maxLen) maxLen = n.lengthSteps;
                    int remain = mEnd - step;
                    int durStep = Math.min(maxLen, remain);
                    boolean first = true;
                    for (ArrNote n : group) {
                        int midi = baseMidi[n.note] + totalShift;
                        int pc = ((midi % 12) + 12) % 12;
                        int oct = (midi / 12) - 1;
                        String stepName; int alter = 0;
                        switch (pc) {
                            case 0: stepName = "C"; break;
                            case 1: stepName = "C"; alter = 1; break;
                            case 2: stepName = "D"; break;
                            case 3: stepName = "D"; alter = 1; break;
                            case 4: stepName = "E"; break;
                            case 5: stepName = "F"; break;
                            case 6: stepName = "F"; alter = 1; break;
                            case 7: stepName = "G"; break;
                            case 8: stepName = "G"; alter = 1; break;
                            case 9: stepName = "A"; break;
                            case 10: stepName = "A"; alter = 1; break;
                            default: stepName = "B"; break;
                        }
                        sb.append("      <note>\n");
                        if (!first) sb.append("        <chord/>\n");
                        sb.append("        <pitch>\n");
                        sb.append("          <step>").append(stepName).append("</step>\n");
                        if (alter != 0) sb.append("          <alter>").append(alter).append("</alter>\n");
                        sb.append("          <octave>").append(oct).append("</octave>\n");
                        sb.append("        </pitch>\n");
                        sb.append("        <duration>").append(durStep).append("</duration>\n");
                        sb.append("        <type>").append(durationType(durStep, divs)).append("</type>\n");
                        sb.append("      </note>\n");
                        first = false;
                    }
                    step += durStep;
                }
                sb.append("    </measure>\n");
            }
            sb.append("  </part>\n");
            sb.append("</score-partwise>\n");
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String durationType(int dur, int divs) {
        if (dur == 4 * divs) return "whole";
        if (dur == 2 * divs) return "half";
        if (dur == divs) return "quarter";
        if (dur == divs / 2) return "eighth";
        if (dur == divs / 4) return "16th";
        if (dur == divs / 8) return "32nd";
        return "16th";
    }

    private static String xmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private JSONObject extractSkyKeyMetaFromHeader(String text) {
        try {
            int idx = text.indexOf("SKYKEY:");
            if (idx < 0) return null;
            int start = text.indexOf('{', idx);
            if (start < 0) return null;
            int depth = 0;
            int end = -1;
            for (int i = start; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) { end = i; break; }
                }
            }
            if (end < 0) return null;
            return new JSONObject(text.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private void applyImportedMeta(JSONObject meta) {
        if (meta == null) return;
        try {
            SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            if (meta.has("transpose")) ed.putInt("transpose", meta.optInt("transpose", 0));
            if (meta.has("octave")) ed.putInt("octaveShift", meta.optInt("octave", 0));
            if (meta.has("inst")) ed.putInt("instrumentMode", meta.optInt("inst", 0));
            if (meta.has("wave")) ed.putInt("synthWaveform", meta.optInt("wave", 0));
            if (meta.has("attack")) ed.putFloat("synthAttackTime", (float) meta.optDouble("attack", 0.05));
            if (meta.has("decay")) ed.putFloat("synthDecayTime", (float) meta.optDouble("decay", 1.0));
            if (meta.has("detune")) ed.putFloat("synthDetune", (float) meta.optDouble("detune", 0.0));
            if (meta.has("vibrato")) ed.putFloat("synthVibrato", (float) meta.optDouble("vibrato", 0.0));
            String themeStr = meta.optString("theme", "");
            if (themeStr != null && themeStr.startsWith("#")) {
                try {
                    int c = Color.parseColor(themeStr);
                    ed.putInt("themeColor", c);
                    themeColor = c;
                    for (TextView v : keyViews) if (v != null) v.setTextColor(themeColor);
                } catch (Exception ignored) {}
            }
            ed.apply();
            reloadImportedUi();
        } catch (Exception ignored) {}
    }

    private void reloadImportedUi() {
        if (engine != null) engine.reloadSettings();
        refreshSubKeyState();
        updateInstrumentSidebarLabel();
        refreshAllUi();
        scheduleAutosave();
    }

    private JSONObject buildSkyKeyMetaJson() {
        JSONObject meta = new JSONObject();
        try {
            SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            meta.put("bpm", current.bpm);
            meta.put("spb", current.stepsPerBeat);
            meta.put("transpose", sp.getInt("transpose", 0));
            meta.put("octave", sp.getInt("octaveShift", 0));
            meta.put("inst", sp.getInt("instrumentMode", 0));
            meta.put("wave", sp.getInt("synthWaveform", 0));
            meta.put("attack", sp.getFloat("synthAttackTime", 0.05f));
            meta.put("decay", sp.getFloat("synthDecayTime", 1.0f));
            meta.put("detune", sp.getFloat("synthDetune", 0.0f));
            meta.put("vibrato", sp.getFloat("synthVibrato", 0.0f));
            int tc = sp.getInt("themeColor", themeColor);
            meta.put("theme", String.format("#%06X", 0xFFFFFF & tc));
            meta.put("name", current.name != null ? current.name : "untitled");
        } catch (Exception ignored) {}
        return meta;
    }

    private String buildAbcExport() {
        SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        int transpose = sp.getInt("transpose", 0);
        int octave = sp.getInt("octaveShift", 0);
        int skyBpm = Math.max(40, current.bpm * current.stepsPerBeat);
        int pitchLevel = transpose + octave * 12;
        int bitsPerPage = Math.max(16, current.stepsPerBeat * 4);

        JSONObject meta = buildSkyKeyMetaJson();
        StringBuilder sb = new StringBuilder();
        sb.append("<DontCopyThisLine> ")
                .append(skyBpm).append(' ')
                .append(pitchLevel).append(' ')
                .append(bitsPerPage)
                .append(" Unknown Unknown 0 0 0 1 6 0 0 1 8 0 0 1 6 0 0 1 8 ")
                .append("SKYKEY:").append(meta.toString())
                .append('\n');

        int maxStep = Math.max(1, current.getMaxStep());
        int tokenInLine = 0;
        for (int step = 0; step < maxStep; step++) {
            StringBuilder stepToken = new StringBuilder();
            boolean has = false;
            for (ArrNote n : current.notes) {
                if (n.startStep == step) {
                    int row = n.note / 5;
                    int col = n.note % 5 + 1;
                    if (row >= 0 && row < 3) {
                        stepToken.append((char) ('A' + row)).append(col);
                        has = true;
                    }
                }
            }
            if (!has) stepToken.append('.');
            sb.append(stepToken).append(' ');
            tokenInLine++;
            if (tokenInLine >= 16) {
                sb.append('\n');
                tokenInLine = 0;
            }
        }
        return sb.toString().trim();
    }

    private String buildJsonExport() {
        try {
            SharedPreferences sp = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
            int transpose = sp.getInt("transpose", 0);
            int octave = sp.getInt("octaveShift", 0);
            double stepMs = current.getStepMs();
            if (stepMs <= 0) stepMs = 250;
            int skyBpm = (int) Math.round(60000.0 / stepMs);
            int bitsPerPage = Math.max(16, current.stepsPerBeat * 4);
            int pitchLevel = transpose + octave * 12;

            JSONArray songNotes = new JSONArray();
            for (ArrNote n : current.notes) {
                JSONObject o = new JSONObject();
                o.put("time", Math.round(n.startStep * stepMs));
                o.put("key", "2Key" + n.note);
                songNotes.put(o);
            }

            JSONObject root = new JSONObject();
            root.put("name", current.name != null ? current.name : "untitled");
            root.put("author", "Unknown");
            root.put("transcribedBy", "SkyKey");
            root.put("isComposed", true);
            root.put("bpm", skyBpm);
            root.put("bitsPerPage", bitsPerPage);
            root.put("pitchLevel", pitchLevel);
            root.put("isEncrypted", false);
            root.put("songNotes", songNotes);
            root.put("skykey", buildSkyKeyMetaJson());

            JSONArray arr = new JSONArray();
            arr.put(root);
            return arr.toString(2);
        } catch (Exception e) {
            return "[]";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (BackgroundColorDialog.handleResult(this, requestCode, resultCode, data)) {
            onSidebarConfigChanged();
            return;
        }
        if (requestCode == REQ_IMPORT_TXT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri uri = data.getData();
                InputStream is = getContentResolver().openInputStream(uri);
                if (is == null) {
                    Toast.makeText(this, "无法读取文件", Toast.LENGTH_SHORT).show();
                    return;
                }
                byte[] bytes = readAllBytes(is);
                is.close();
                String content = decodeTextBytes(bytes);
                importFromText(content);
                closeImportDialogIfOpen();
            } catch (Exception e) {
                Toast.makeText(this, "读取失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_EXPORT_TXT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri uri = data.getData();
                java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                if (os != null) {
                    os.write((pendingExportText != null ? pendingExportText : "").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    os.close();
                    Toast.makeText(this, "导出文件已保存", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "保存失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showExportDialog() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView label = makeLabel("选择导出格式（均兼容 Sky Studio；MusicXML 可导入 MuseScore）");
        content.addView(label);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(8), 0, 0);

        Button btnAbc = makeDarkButton("ABC1/5", true);
        Button btnJson = makeDarkButton("Json", true);
        Button btnXml = makeDarkButton("MusicXML", true);
        btnAbc.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));
        btnJson.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));
        btnXml.setLayoutParams(new LinearLayout.LayoutParams(0, dp(36), 1f));
        btnRow.addView(btnAbc);
        btnRow.addView(btnJson);
        btnRow.addView(btnXml);
        content.addView(btnRow);

        final EditText preview = makeDarkEditText(true);
        preview.setTextIsSelectable(true);
        preview.setHeight(dp(160));
        preview.setLayoutParams(matchWrapWithTop(8));
        content.addView(preview);

        Button btnSaveFile = makeDarkButton("保存为文件", false);
        btnSaveFile.setLayoutParams(matchWrapWithTop(6));
        content.addView(btnSaveFile);

        btnAbc.setOnClickListener(v -> {
            pendingExportText = buildAbcExport();
            pendingExportExt = ".txt";
            preview.setText(pendingExportText);
            copyToClipboard(pendingExportText);
            Toast.makeText(this, "已生成 ABC1/5 并复制到剪贴板", Toast.LENGTH_SHORT).show();
        });

        btnJson.setOnClickListener(v -> {
            pendingExportText = buildJsonExport();
            pendingExportExt = ".txt";
            preview.setText(pendingExportText);
            copyToClipboard(pendingExportText);
            Toast.makeText(this, "已生成 JSON 并复制到剪贴板", Toast.LENGTH_SHORT).show();
        });

        btnXml.setOnClickListener(v -> {
            pendingExportText = buildMusicXmlExport();
            pendingExportExt = ".xml";
            preview.setText(pendingExportText);
            copyToClipboard(pendingExportText);
            Toast.makeText(this, "已生成 MusicXML 并复制到剪贴板", Toast.LENGTH_SHORT).show();
        });

        btnSaveFile.setOnClickListener(v -> {
            if (pendingExportText == null || pendingExportText.isEmpty()) {
                Toast.makeText(this, "请先选择导出格式", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                boolean isXml = pendingExportExt.equals(".xml");
                intent.setType(isXml ? "text/xml" : "text/plain");
                String base = current.name != null && !current.name.trim().isEmpty()
                        ? current.name : "skykey_export";
                intent.putExtra(Intent.EXTRA_TITLE, safeFileName(base) + pendingExportExt);
                startActivityForResult(intent, REQ_EXPORT_TXT);
            } catch (Exception e) {
                Toast.makeText(this, "无法打开保存对话框: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        pendingExportText = buildAbcExport();
        pendingExportExt = ".txt";
        preview.setText(pendingExportText);
        copyToClipboard(pendingExportText);

        createDarkModal("导出谱", content, "关闭", null, null);
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("SkyKeyScore", text));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (engine != null) engine.reloadSettings();

        SharedPreferences prefs = getSharedPreferences("SkyKeyConfig", MODE_PRIVATE);
        themeColor = prefs.getInt("themeColor", Color.parseColor("#FF7F24"));
        keyBgColor = prefs.getInt("keyBgColor", keyBgColor);
        noteListBgColor = prefs.getInt("noteListBgColor", noteListBgColor);
        keyScale = prefs.getFloat("keyboardScale", keyScale);
        if (keyScale < 0.4f) keyScale = 0.4f;
        if (keyScale > 2.0f) keyScale = 2.0f;

        sidebarScale = prefs.getFloat("sidebarScale", sidebarScale);
        if (sidebarScale < 0.5f) sidebarScale = 0.5f;
        if (sidebarScale > 2.0f) sidebarScale = 2.0f;

        applyKeyScale(true);
        applySidebarScale(sidebarScale);
        for (TextView v : keyViews) {
            if (v != null) {
                v.setBackground(makeKeyBgDrawable());
                v.setTextColor(themeColor);
            }
        }
        refreshNoteList();
        updateSidebarLabels();
        updateInstrumentSidebarLabel();
        refreshSubKeyState();
        applyArrRootBackground();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (sidebarMenu != null) sidebarMenu.handleOutsideTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isRecording) pauseRecording();
        if (isPlaying) pausePlayback();
        if (engine != null) engine.setMetronome(false, current.bpm);
        handler.removeCallbacks(autosaveRunnable);
        writeAutosaveNow();
        if (bgVideoPlayer != null) {
            try { if (bgVideoPlayer.isPlaying()) bgVideoPlayer.pause(); } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        writeAutosaveNow();
        if (engine != null) engine.release();
        stopBgVideo();
    }
}

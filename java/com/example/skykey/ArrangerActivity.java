package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ArrangerActivity extends Activity {

    private Arrangement current = new Arrangement();
    private ArrangerAudioEngine engine;
    private final Handler handler = new Handler(Looper.getMainLooper());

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
        setupSubKeySidebar();
        setupButtons();

        loadDefaultArrangement();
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
        View btnMenu = findViewById(R.id.btn_arr_menu);
        if (btnMenu != null) btnMenu.setOnClickListener(v -> toggleSidebar());

        findViewById(R.id.btn_side_instrument).setOnClickListener(v -> showInstrumentDialog());
        findViewById(R.id.btn_side_key).setOnClickListener(v -> toggleSubKeySidebar());
        findViewById(R.id.btn_side_tempo).setOnClickListener(v -> showTempoDialog());
        findViewById(R.id.btn_side_grid).setOnClickListener(v -> showGridDialog());
        findViewById(R.id.btn_side_keysize).setOnClickListener(v -> showResizeDialog());
        findViewById(R.id.btn_side_save).setOnClickListener(v -> showSaveDialog());
        findViewById(R.id.btn_side_load).setOnClickListener(v -> showLoadDialog());
        findViewById(R.id.btn_side_import).setOnClickListener(v -> showImportDialog());
        findViewById(R.id.btn_side_export).setOnClickListener(v -> showExportDialog());

        recordSidebarUi(sidebarView);
        applySidebarScale(sidebarScale);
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
        seek.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track));
        seek.setThumb(getResources().getDrawable(R.drawable.sb_thumb));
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
        applySidebarScale(sidebarScale);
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
        seekKey.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track));
        seekKey.setThumb(getResources().getDrawable(R.drawable.sb_thumb));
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
        seekSide.setProgressDrawable(getResources().getDrawable(R.drawable.sb_track));
        seekSide.setThumb(getResources().getDrawable(R.drawable.sb_thumb));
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
            if (isRecording) stopRecording();
            else startRecording();
        });

        btnPlay.setOnClickListener(v -> {
            if (isPlaying) stopPlayback();
            else startPlayback();
        });

        btnStop.setOnClickListener(v -> {
            if (isRecording) stopRecording();
            if (isPlaying) stopPlayback();
        });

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
            }
            downStartStep[idx] = step;
            downNoteRef[idx] = existing;
            refreshNoteList();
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
            }
            downStartStep[idx] = -1;
            downNoteRef[idx] = null;
            current.sortNotes();
            refreshNoteList();
            updateStatus();
        }
    }

    private void startRecording() {
        if (isPlaying) stopPlayback();
        isRecording = true;
        recordStartUptime = SystemClock.uptimeMillis();
        for (int i = 0; i < 15; i++) {
            downStartStep[i] = -1;
            downNoteRef[i] = null;
        }
        btnRecord.setText("● 录制中...");
        engine.setMetronome(chkMetro.isChecked(), current.bpm);
        updateStatus();
    }

    private void stopRecording() {
        if (!isRecording) return;
        isRecording = false;

        double stepMs = current.getStepMs();
        int nowStep = (int) Math.round((SystemClock.uptimeMillis() - recordStartUptime) / stepMs);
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

        engine.setMetronome(false, current.bpm);
        btnRecord.setText("● 录制");
        current.sortNotes();
        refreshAllUi();
    }

    private void startPlayback() {
        if (current.notes.isEmpty()) {
            Toast.makeText(this, "还没有音符", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isRecording) stopRecording();
        stopPlayback();

        isPlaying = true;
        engine.reloadSettings();
        engine.setMetronome(chkMetro.isChecked(), current.bpm);
        btnPlay.setText("▶ 播放中...");
        updateStatus();

        schedulePlaybackLoop();
    }

    private void schedulePlaybackLoop() {
        handler.removeCallbacksAndMessages(null);
        if (!isPlaying) return;

        final int maxStep = Math.max(1, current.getMaxStep());
        final double stepMs = current.getStepMs();

        Map<Integer, List<ArrNote>> startMap = new HashMap<>();
        for (ArrNote n : current.notes) {
            List<ArrNote> list = startMap.get(n.startStep);
            if (list == null) {
                list = new ArrayList<>();
                startMap.put(n.startStep, list);
            }
            list.add(n);
        }

        for (final Map.Entry<Integer, List<ArrNote>> entry : startMap.entrySet()) {
            int step = entry.getKey();
            long delay = Math.round(step * stepMs);
            handler.postDelayed(() -> {
                if (!isPlaying) return;
                for (ArrNote n : entry.getValue()) {
                    engine.playNote(n.note);
                    flashKey(n.note);
                }
                tvStatus.setText("播放中 步 " + entry.getKey() + " | 音符 " + current.notes.size());
            }, delay);
        }

        long totalMs = Math.round(maxStep * stepMs) + 200;
        handler.postDelayed(() -> {
            if (!isPlaying) return;
            if (chkLoop.isChecked()) {
                schedulePlaybackLoop();
            } else {
                stopPlayback();
            }
        }, totalMs);
    }

    private void stopPlayback() {
        isPlaying = false;
        handler.removeCallbacksAndMessages(null);
        engine.setMetronome(false, current.bpm);
        btnPlay.setText("▶ 播放");
        updateStatus();
    }

    private void refreshAllUi() {
        if (tvBpm != null) tvBpm.setText("BPM: " + current.bpm);
        refreshNoteList();
        updateStatus();
        updateSidebarLabels();
    }

    private void refreshNoteList() {
        View scrollNotes = findViewById(R.id.scroll_arr_notes);
        if (scrollNotes != null) {
            scrollNotes.setBackgroundColor(noteListBgColor);
        }
        layoutNotes.removeAllViews();
        int rowBg = adjustColorForRow(noteListBgColor);
        int textColor = isDarkColor(rowBg) ? Color.WHITE : Color.BLACK;
        for (int i = 0; i < current.notes.size(); i++) {
            final int index = i;
            ArrNote n = current.notes.get(i);
            TextView tv = new TextView(this);
            tv.setText("#" + (i + 1)
                    + "  步:" + n.startStep
                    + "  键:" + Arrangement.KEY_LABELS[n.note]
                    + " (" + Arrangement.NOTE_LABELS[n.note] + ")"
                    + "  长:" + n.lengthSteps);
            tv.setTextColor(textColor);
            tv.setTextSize(12);
            tv.setPadding(6, 6, 6, 6);
            tv.setBackgroundColor(rowBg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, 2);
            tv.setLayoutParams(lp);
            tv.setOnClickListener(v -> showEditNoteDialog(index));
            layoutNotes.addView(tv);
        }
    }

    private void updateStatus() {
        String state = isRecording ? "录制中" : (isPlaying ? "播放中" : "就绪");
        tvStatus.setText("状态: " + state
                + " | 音符: " + current.notes.size()
                + " | 总步数: " + current.getMaxStep());
    }

    private void flashKey(int idx) {
        if (idx < 0 || idx >= 15) return;
        final TextView v = keyViews[idx];
        if (v == null) return;
        v.setTextColor(Color.WHITE);
        v.postDelayed(() -> v.setTextColor(themeColor), 120);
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

    private void showImportDialog() {
        if (isRecording || isPlaying) {
            Toast.makeText(this, "请先停止录制/播放", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView label = makeLabel("文本谱（支持 Y U I O P / H J K L ; / N M , . /、0、-、[和弦]）");
        content.addView(label);

        final EditText et = makeDarkEditText(true);
        et.setHint("例：Y U I O P / H J K L ; / 0 - / [YHN]");
        et.setText(current.toTextScore());
        et.setLayoutParams(matchWrapWithTop(6));
        et.setHeight(dp(104));
        content.addView(et);

        createDarkModal("导入文本谱", content, "解析并覆盖", dialog -> {
            String text = et.getText().toString()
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
            Toast.makeText(this, "已导入 " + current.notes.size() + " 个音符", Toast.LENGTH_SHORT).show();
        }, "取消");
    }

    private void showExportDialog() {
        String score = current.toTextScore();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("SkyKeyScore", score));
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView label = makeLabel("已复制到剪贴板，可长按选择文本：");
        content.addView(label);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(matchWrapWithTop(6));

        TextView tv = new TextView(this);
        tv.setText(score);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E2228"));
        bg.setCornerRadius(dp(3));
        tv.setBackground(bg);

        scroll.addView(tv);
        scroll.getLayoutParams().height = dp(104);
        content.addView(scroll);

        createDarkModal("导出文本谱", content, "关闭", null, null);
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
        if (ev.getAction() == MotionEvent.ACTION_DOWN && subSidebarKey != null
                && subSidebarKey.getVisibility() == View.VISIBLE) {
            Rect rect = new Rect();
            subSidebarKey.getGlobalVisibleRect(rect);
            if (!rect.contains((int) ev.getRawX(), (int) ev.getRawY())) {
                subSidebarKey.setVisibility(View.GONE);
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isRecording) stopRecording();
        if (isPlaying) stopPlayback();
        if (engine != null) engine.setMetronome(false, current.bpm);
        if (bgVideoPlayer != null) {
            try { if (bgVideoPlayer.isPlaying()) bgVideoPlayer.pause(); } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (engine != null) engine.release();
        stopBgVideo();
    }
}

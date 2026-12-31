package com.example.skykey;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public final class DarkUiHelper {
    private DarkUiHelper() {}

    private static final String[] KEY_NAMES = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};
    private static final String[] KEY_COLORS = {
            "#FF7F24", "#4DD0E1", "#FFD54F", "#AED581", "#81C784", "#4DB6AC",
            "#64B5F6", "#7986CB", "#9575CD", "#BA68C8", "#E57373", "#FF8A65"
    };

    public static int dp(Activity a, float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    public static void fitWidth(AlertDialog dialog, Activity a, float ratio, int maxDp) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window win = dialog.getWindow();
        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams();
        wlp.copyFrom(win.getAttributes());
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int targetW = Math.min((int) (screenW * ratio), dp(a, maxDp));
        targetW = Math.max(dp(a, 280), Math.min(screenW - dp(a, 24), targetW));
        wlp.width = targetW;
        wlp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        win.setAttributes(wlp);
    }

    public static void styleButton(Activity a, Button b) {
        if (b == null) return;
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SkyKeyConfig.getSidebarButtonColor(a));
        bg.setCornerRadius(dp(a, 3));
        b.setBackground(bg);
    }

    public static void styleModeButton(Activity a, Button b, boolean selected) {
        styleButton(a, b);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(selected ? Color.parseColor("#6B8EB8") : SkyKeyConfig.getSidebarButtonColor(a));
        bg.setCornerRadius(dp(a, 3));
        if (selected) bg.setStroke(dp(a, 1), Color.WHITE);
        b.setBackground(bg);
    }

    public static Button makeDarkButton(Activity a, String text, boolean primary) {
        Button b = new Button(a);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(a, 12), 0, dp(a, 12), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? SkyKeyConfig.getSidebarButtonColor(a) : SkyKeyConfig.getSidebarItemBgColor(a));
        bg.setCornerRadius(dp(a, 3));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 36));
        lp.setMargins(dp(a, 6), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    public static Button makeMenuButton(Activity a, String text) {
        Button b = new Button(a);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(a, 12), dp(a, 6), dp(a, 12), dp(a, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SkyKeyConfig.getSidebarButtonColor(a));
        bg.setCornerRadius(dp(a, 3));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(a, 4), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    public static AlertDialog makeDarkDialog(Activity a, String title, View content) {
        return makeDarkDialog(a, title, content, null, null, null);
    }

    public static AlertDialog makeDarkDialog(Activity a, String title, View content,
                                             String posText, Runnable onPos, String negText) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#2C313A"));
        root.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 12));

        if (title != null) {
            TextView tv = new TextView(a);
            tv.setText(title);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(16);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setPadding(0, 0, 0, dp(a, 8));
            root.addView(tv);
        }
        if (content != null) root.addView(content);

        AlertDialog.Builder builder = new AlertDialog.Builder(a);
        builder.setView(root);
        final AlertDialog dialog = builder.create();

        if (posText != null || negText != null) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.END);
            row.setPadding(0, dp(a, 10), 0, 0);

            if (negText != null) {
                Button cancel = makeDarkButton(a, negText, false);
                cancel.setOnClickListener(v -> dialog.dismiss());
                row.addView(cancel);
            }
            if (posText != null) {
                Button ok = makeDarkButton(a, posText, true);
                ok.setOnClickListener(v -> {
                    if (onPos != null) onPos.run();
                    dialog.dismiss();
                });
                row.addView(ok);
            }
            root.addView(row);
        }

        dialog.show();
        fitWidth(dialog, a, 0.56f, 420);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
        return dialog;
    }

    public static void applyDarkSpinner(Activity a, final Spinner spinner, String[] items) {
        if (spinner == null) return;
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(a,
                android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(12);
                tv.setPadding(dp(a, 8), dp(a, 4), dp(a, 8), dp(a, 4));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(12);
                tv.setBackgroundColor(Color.parseColor("#2C313A"));
                tv.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
                return tv;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E2228"));
        bg.setCornerRadius(dp(a, 3));
        bg.setStroke(dp(a, 1), Color.parseColor("#4A5C70"));
        spinner.setBackground(bg);
        spinner.setPopupBackgroundDrawable(new ColorDrawable(Color.parseColor("#2C313A")));
    }

    public static void showInstrumentDialog(final Activity a, final Runnable onChanged) {
        int cur = SkyKeyConfig.getInstrumentMode(a);
        String[] names = {"Piano (无损 WAV)", "Synth (实时合成)"};
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];

        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            Button b = makeMenuButton(a, (i == cur ? "● " : "   ") + names[i]);
            b.setOnClickListener(v -> {
                SkyKeyConfig.setInstrumentMode(a, mode);
                if (holder[0] != null) holder[0].dismiss();
                Toast.makeText(a, "已切换音源: " + names[mode], Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            });
            content.addView(b);
        }
        holder[0] = makeDarkDialog(a, "选择乐器", content);
    }

    public static void showKeyDialog(final Activity a, final Runnable onChanged) {
        final int[] oct = {SkyKeyConfig.getOctaveShift(a)};
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);

        final TextView tvOct = new TextView(a);
        tvOct.setTextColor(Color.WHITE);
        tvOct.setTextSize(13);
        tvOct.setText("八度偏移: " + (oct[0] > 0 ? "+" : "") + oct[0]);
        content.addView(tvOct);

        LinearLayout octRow = new LinearLayout(a);
        octRow.setOrientation(LinearLayout.HORIZONTAL);
        octRow.setPadding(0, dp(a, 4), 0, dp(a, 4));

        Button btnDown = makeMenuButton(a, "-1 低八度");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(a, 34), 1f);
        lp1.setMargins(0, 0, dp(a, 4), 0);
        btnDown.setLayoutParams(lp1);
        btnDown.setOnClickListener(v -> {
            oct[0] = Math.max(-2, oct[0] - 1);
            SkyKeyConfig.setOctaveShift(a, oct[0]);
            tvOct.setText("八度偏移: " + (oct[0] > 0 ? "+" : "") + oct[0]);
            if (onChanged != null) onChanged.run();
        });

        Button btnUp = makeMenuButton(a, "+1 高八度");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(a, 34), 1f);
        lp2.setMargins(dp(a, 4), 0, 0, 0);
        btnUp.setLayoutParams(lp2);
        btnUp.setOnClickListener(v -> {
            oct[0] = Math.min(2, oct[0] + 1);
            SkyKeyConfig.setOctaveShift(a, oct[0]);
            tvOct.setText("八度偏移: " + (oct[0] > 0 ? "+" : "") + oct[0]);
            if (onChanged != null) onChanged.run();
        });

        octRow.addView(btnDown);
        octRow.addView(btnUp);
        content.addView(octRow);

        TextView keyLabel = new TextView(a);
        keyLabel.setText("选择调性");
        keyLabel.setTextColor(Color.parseColor("#B0B0B0"));
        keyLabel.setTextSize(11);
        keyLabel.setPadding(0, dp(a, 4), 0, dp(a, 2));
        content.addView(keyLabel);

        for (int row = 0; row < 2; row++) {
            LinearLayout rowLayout = new LinearLayout(a);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 6; col++) {
                final int position = row * 6 + col;
                final int color = Color.parseColor(KEY_COLORS[position]);

                TextView tv = new TextView(a);
                tv.setText(KEY_NAMES[position]);
                tv.setTextColor(color);
                tv.setTextSize(12);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setGravity(Gravity.CENTER);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#1E2228"));
                bg.setCornerRadius(dp(a, 3));
                bg.setStroke(dp(a, 1), color);
                tv.setBackground(bg);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(a, 32), 1f);
                lp.setMargins(dp(a, 2), dp(a, 2), dp(a, 2), dp(a, 2));
                tv.setLayoutParams(lp);
                tv.setOnClickListener(v -> {
                    SkyKeyConfig.setThemeColor(a, color);
                    SkyKeyConfig.setTranspose(a, position);
                    Toast.makeText(a, "已切换调性: " + KEY_NAMES[position], Toast.LENGTH_SHORT).show();
                    if (onChanged != null) onChanged.run();
                });
                rowLayout.addView(tv);
            }
            content.addView(rowLayout);
        }

        makeDarkDialog(a, "调性与八度", content);
    }

    public static void showSynthDialog(final Activity a, final Runnable onChanged) {
        View view = LayoutInflater.from(a).inflate(R.layout.dialog_synth, null);
        AlertDialog.Builder builder = new AlertDialog.Builder(a);
        builder.setView(view);
        final AlertDialog dialog = builder.create();

        Spinner spinner = view.findViewById(R.id.spinner_waveform);
        String[] waves = {"正弦波 (柔和)", "方波 (8-bit)", "锯齿波 (电子)", "三角波 (空灵)"};
        applyDarkSpinner(a, spinner, waves);
        spinner.setSelection(SkyKeyConfig.getSynthWaveform(a));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                SkyKeyConfig.setSynthWaveform(a, position);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        final float[] attack = {SkyKeyConfig.getSynthAttack(a)};
        SeekBar seekAttack = view.findViewById(R.id.seek_attack);
        TextView tvAttack = view.findViewById(R.id.tv_attack_val);
        seekAttack.setMax(100);
        seekAttack.setProgress((int) (attack[0] * 100));
        tvAttack.setText(String.format("%.2fs", attack[0]));
        seekAttack.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                attack[0] = Math.max(0.01f, progress / 100.0f);
                tvAttack.setText(String.format("%.2fs", attack[0]));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                SkyKeyConfig.setSynthAttack(a, attack[0]);
            }
        });

        final float[] decay = {SkyKeyConfig.getSynthDecay(a)};
        SeekBar seekDecay = view.findViewById(R.id.seek_decay);
        TextView tvDecay = view.findViewById(R.id.tv_decay_val);
        seekDecay.setMax(50);
        seekDecay.setProgress(Math.max(0, (int) (decay[0] * 10) - 1));
        tvDecay.setText(String.format("%.1fs", decay[0]));
        seekDecay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                decay[0] = (progress + 1) / 10.0f;
                tvDecay.setText(String.format("%.1fs", decay[0]));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                SkyKeyConfig.setSynthDecay(a, decay[0]);
            }
        });

        final float[] detune = {SkyKeyConfig.getSynthDetune(a)};
        SeekBar seekDetune = view.findViewById(R.id.seek_detune);
        TextView tvDetune = view.findViewById(R.id.tv_detune_val);
        seekDetune.setMax(100);
        seekDetune.setProgress((int) (detune[0] * 10));
        tvDetune.setText(String.format("%.1f", detune[0]));
        seekDetune.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                detune[0] = progress / 10.0f;
                tvDetune.setText(String.format("%.1f", detune[0]));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                SkyKeyConfig.setSynthDetune(a, detune[0]);
            }
        });

        final float[] vibrato = {SkyKeyConfig.getSynthVibrato(a)};
        SeekBar seekVibrato = view.findViewById(R.id.seek_vibrato);
        TextView tvVibrato = view.findViewById(R.id.tv_vibrato_val);
        seekVibrato.setMax(100);
        seekVibrato.setProgress((int) (vibrato[0] * 100));
        tvVibrato.setText(String.format("%.0f%%", vibrato[0] * 100));
        seekVibrato.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                vibrato[0] = progress / 100.0f;
                tvVibrato.setText(String.format("%.0f%%", vibrato[0] * 100));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                SkyKeyConfig.setSynthVibrato(a, vibrato[0]);
            }
        });

        Button btnOk = view.findViewById(R.id.btn_synth_ok);
        if (btnOk != null) btnOk.setOnClickListener(v -> dialog.dismiss());

        dialog.setOnDismissListener(d -> {
            if (onChanged != null) onChanged.run();
        });
        dialog.show();
        fitWidth(dialog, a, 0.56f, 420);
        if (dialog.getWindow() != null) dialog.getWindow().setDimAmount(0.3f);
    }
}

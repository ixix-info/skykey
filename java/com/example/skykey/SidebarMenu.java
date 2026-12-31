package com.example.skykey;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SidebarMenu {

    public interface Callback {
        void onConfigChanged();
        void onResize(float keyboardScale, float sidebarScale);
        float getKeyboardScale();
        void onRebuildMedia();
    }

    private static final String[] KEY_NAMES = {"C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"};
    private static final String[] KEY_COLORS = {
            "#FF7F24", "#4DD0E1", "#FFD54F", "#AED581", "#81C784", "#4DB6AC",
            "#64B5F6", "#7986CB", "#9575CD", "#BA68C8", "#E57373", "#FF8A65"
    };

    private final Activity activity;
    private final ScrollView sidebarScroll;
    private final LinearLayout sidebarContainer;
    private final View subKeySidebar;
    private final LinearLayout keyList;
    private final TextView tvOct;
    private final Callback callback;

    private final List<View> scaleViews = new ArrayList<>();
    private final Map<View, int[]> sizes = new HashMap<>();
    private final Map<TextView, Float> textSizes = new HashMap<>();
    private final Map<ImageView, int[]> iconSizes = new HashMap<>();
    private final Map<View, int[]> paddings = new HashMap<>();
    private final Map<View, int[]> margins = new HashMap<>();

    private int sidebarBaseWidth;
    private int subBaseWidth;
    private int sidebarTopMargin;
    private int subTopMargin;
    private float currentScale = 1.0f;

    private LinearLayout instrumentItem;
    private LinearLayout keyItem;
    private LinearLayout sizeItem;

    public SidebarMenu(Activity activity, int sidebarId, int subKeySidebarId, Callback callback) {
        this.activity = activity;
        this.callback = callback;
        this.sidebarScroll = activity.findViewById(sidebarId);
        if (this.sidebarScroll == null || !(sidebarScroll.getChildAt(0) instanceof LinearLayout)) {
            throw new IllegalStateException("sidebar container not found: " + sidebarId);
        }
        this.sidebarContainer = (LinearLayout) sidebarScroll.getChildAt(0);

        this.subKeySidebar = subKeySidebarId != 0 ? activity.findViewById(subKeySidebarId) : null;
        if (subKeySidebar != null) {
            this.keyList = subKeySidebar.findViewById(R.id.layout_key_list);
            this.tvOct = subKeySidebar.findViewById(R.id.tv_oct_shift);
        } else {
            this.keyList = null;
            this.tvOct = null;
        }

        this.sidebarBaseWidth = sidebarScroll.getLayoutParams().width;
        if (sidebarBaseWidth <= 0) sidebarBaseWidth = dp(90);
        if (sidebarScroll.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            sidebarTopMargin = ((ViewGroup.MarginLayoutParams) sidebarScroll.getLayoutParams()).topMargin;
        }
        if (subKeySidebar != null) {
            this.subBaseWidth = subKeySidebar.getLayoutParams().width;
            if (subBaseWidth <= 0) subBaseWidth = dp(68);
            if (subKeySidebar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                subTopMargin = ((ViewGroup.MarginLayoutParams) subKeySidebar.getLayoutParams()).topMargin;
            }
        }

        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(SkyKeyConfig.getSidebarPanelColor(activity));
        panelBg.setCornerRadius(dp(3));
        sidebarScroll.setBackground(panelBg);
        sidebarScroll.setClipToOutline(true);

        sidebarScroll.setVisibility(View.GONE);
        if (subKeySidebar != null) {
            GradientDrawable subBg = new GradientDrawable();
            subBg.setColor(SkyKeyConfig.getSidebarPanelColor(activity));
            subBg.setCornerRadius(dp(3));
            subKeySidebar.setBackground(subBg);
            subKeySidebar.setClipToOutline(true);
            subKeySidebar.setVisibility(View.GONE);
        }
        sidebarContainer.removeAllViews();
        if (keyList != null) keyList.removeAllViews();

        buildCommonItems();
        if (keyList != null) buildKeyList();
        setupOctButtons();

        recordScaleViews(sidebarScroll);
        if (subKeySidebar != null) recordScaleViews(subKeySidebar);
        applyScale(SkyKeyConfig.getSidebarScale(activity));
    }

    private int dp(float v) { return DarkUiHelper.dp(activity, v); }

    private void buildCommonItems() {
        instrumentItem = addItem("乐器: Piano", android.R.drawable.ic_menu_view, () -> {
            DarkUiHelper.showInstrumentDialog(activity, () -> {
                refreshLabels();
                if (callback != null) callback.onConfigChanged();
            });
        });
        keyItem = addItem("调性: C", android.R.drawable.ic_menu_sort_by_size, () -> {
            if (subKeySidebar != null) {
                if (subKeySidebar.getVisibility() == View.VISIBLE) {
                    subKeySidebar.setVisibility(View.GONE);
                } else {
                    refreshLabels();
                    subKeySidebar.setVisibility(View.VISIBLE);
                }
            }
        });
        addItem("背景颜色", android.R.drawable.ic_menu_gallery, () -> {
            BackgroundColorDialog.show(activity, () -> {
                if (callback != null) callback.onConfigChanged();
            }, () -> {
                if (callback != null) callback.onRebuildMedia();
            });
        });
        addItem("合成器", android.R.drawable.ic_menu_sort_by_size, () -> {
            DarkUiHelper.showSynthDialog(activity, () -> {
                if (callback != null) callback.onConfigChanged();
            });
        });
        sizeItem = addItem("调整大小", android.R.drawable.ic_menu_zoom, this::showResizeDialog);
        refreshLabels();
    }

    public LinearLayout addItem(String text, int iconRes, Runnable action) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(8), 0, dp(8));
        item.setClickable(true);
        item.setFocusable(true);

        ImageView icon = new ImageView(activity);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        icon.setLayoutParams(iconLp);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(SkyKeyConfig.getSidebarItemBgColor(activity));
        iconBg.setCornerRadius(dp(3));
        icon.setBackground(iconBg);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        icon.setImageResource(iconRes);

        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(Color.WHITE);
        label.setTextSize(12);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.setMargins(0, dp(4), 0, 0);
        label.setLayoutParams(labelLp);

        item.addView(icon);
        item.addView(label);
        item.setOnClickListener(v -> {
            if (action != null) action.run();
        });

        sidebarContainer.addView(item);
        recordScaleViews(item);
        if (currentScale != 1.0f) scaleRecursive(item, currentScale);
        return item;
    }

    private void setItemText(LinearLayout item, String text) {
        if (item == null) return;
        for (int i = 0; i < item.getChildCount(); i++) {
            View c = item.getChildAt(i);
            if (c instanceof TextView) {
                ((TextView) c).setText(text);
                break;
            }
        }
    }

    public void refreshColors() {
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(SkyKeyConfig.getSidebarPanelColor(activity));
        panelBg.setCornerRadius(dp(3));
        sidebarScroll.setBackground(panelBg);
        sidebarScroll.setClipToOutline(true);

        if (subKeySidebar != null) {
            GradientDrawable subBg = new GradientDrawable();
            subBg.setColor(SkyKeyConfig.getSidebarPanelColor(activity));
            subBg.setCornerRadius(dp(3));
            subKeySidebar.setBackground(subBg);
            subKeySidebar.setClipToOutline(true);
            styleOctButton(subKeySidebar.findViewById(R.id.btn_oct_down));
            styleOctButton(subKeySidebar.findViewById(R.id.btn_oct_up));
        }

        for (int i = 0; i < sidebarContainer.getChildCount(); i++) {
            View item = sidebarContainer.getChildAt(i);
            if (item instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) item;
                for (int j = 0; j < g.getChildCount(); j++) {
                    View c = g.getChildAt(j);
                    if (c instanceof ImageView) {
                        GradientDrawable iconBg = new GradientDrawable();
                        iconBg.setColor(SkyKeyConfig.getSidebarItemBgColor(activity));
                        iconBg.setCornerRadius(dp(3));
                        c.setBackground(iconBg);
                    }
                }
            }
        }
        refreshLabels();
    }

    public void refreshLabels() {
        int inst = SkyKeyConfig.getInstrumentMode(activity);
        setItemText(instrumentItem, "乐器: " + (inst == 0 ? "Piano" : "Synth"));
        int tr = SkyKeyConfig.getTranspose(activity);
        if (tr < 0 || tr >= KEY_NAMES.length) tr = 0;
        setItemText(keyItem, "调性: " + KEY_NAMES[tr]);
        refreshOctLabel();
    }

    private void refreshOctLabel() {
        if (tvOct == null) return;
        int oct = SkyKeyConfig.getOctaveShift(activity);
        tvOct.setText("八度: " + (oct > 0 ? "+" : "") + oct);
    }

    private void buildKeyList() {
        if (keyList == null) return;
        keyList.removeAllViews();
        for (int i = 0; i < KEY_NAMES.length; i++) {
            final int position = i;
            final int color = Color.parseColor(KEY_COLORS[i]);

            TextView tv = new TextView(activity);
            tv.setText(KEY_NAMES[i]);
            tv.setTextColor(color);
            tv.setTextSize(12);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.CENTER);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#1E2228"));
            bg.setCornerRadius(dp(3));
            bg.setStroke(dp(1), color);
            tv.setBackground(bg);

            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(54), dp(38));
            blp.setMargins(0, 0, 0, dp(4));
            tv.setLayoutParams(blp);
            tv.setClickable(true);
            tv.setOnClickListener(v -> {
                SkyKeyConfig.setThemeColor(activity, color);
                SkyKeyConfig.setTranspose(activity, position);
                Toast.makeText(activity, "已切换调性: " + KEY_NAMES[position], Toast.LENGTH_SHORT).show();
                refreshLabels();
                if (subKeySidebar != null) subKeySidebar.setVisibility(View.GONE);
                if (callback != null) callback.onConfigChanged();
            });
            keyList.addView(tv);
        }
    }

    private void styleOctButton(View view) {
        if (!(view instanceof Button)) return;
        Button b = (Button) view;
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(10);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SkyKeyConfig.getSidebarButtonColor(activity));
        bg.setCornerRadius(dp(3));
        b.setBackground(bg);
        b.setStateListAnimator(null);
        b.setElevation(0);
    }

    private void setupOctButtons() {
        if (subKeySidebar == null) return;
        View btnDown = subKeySidebar.findViewById(R.id.btn_oct_down);
        View btnUp = subKeySidebar.findViewById(R.id.btn_oct_up);
        styleOctButton(btnDown);
        styleOctButton(btnUp);
        if (btnDown != null) {
            btnDown.setOnClickListener(v -> {
                int oct = Math.max(-2, SkyKeyConfig.getOctaveShift(activity) - 1);
                SkyKeyConfig.setOctaveShift(activity, oct);
                refreshOctLabel();
                if (callback != null) callback.onConfigChanged();
            });
        }
        if (btnUp != null) {
            btnUp.setOnClickListener(v -> {
                int oct = Math.min(2, SkyKeyConfig.getOctaveShift(activity) + 1);
                SkyKeyConfig.setOctaveShift(activity, oct);
                refreshOctLabel();
                if (callback != null) callback.onConfigChanged();
            });
        }
        refreshOctLabel();
    }

    public void toggle() {
        sidebarScroll.setVisibility(sidebarScroll.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        if (sidebarScroll.getVisibility() == View.GONE && subKeySidebar != null) {
            subKeySidebar.setVisibility(View.GONE);
        }
    }

    public void hideSidebar() {
        sidebarScroll.setVisibility(View.GONE);
        if (subKeySidebar != null) subKeySidebar.setVisibility(View.GONE);
    }

    public boolean isSidebarVisible() {
        return sidebarScroll.getVisibility() == View.VISIBLE;
    }

    public void handleOutsideTouch(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN && subKeySidebar != null
                && subKeySidebar.getVisibility() == View.VISIBLE) {
            Rect rect = new Rect();
            subKeySidebar.getGlobalVisibleRect(rect);
            if (!rect.contains((int) ev.getRawX(), (int) ev.getRawY())) {
                subKeySidebar.setVisibility(View.GONE);
            }
        }
    }

    public void applyScale(float scale) {
        if (scale < 0.5f) scale = 0.5f;
        if (scale > 2.0f) scale = 2.0f;
        currentScale = scale;

        ViewGroup.LayoutParams lp = sidebarScroll.getLayoutParams();
        lp.width = (int) (sidebarBaseWidth * scale);
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).topMargin = sidebarTopMargin;
        }
        sidebarScroll.setLayoutParams(lp);
        scaleRecursive(sidebarScroll, scale);

        if (subKeySidebar != null) {
            ViewGroup.LayoutParams slp = subKeySidebar.getLayoutParams();
            slp.width = (int) (subBaseWidth * scale);
            if (slp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) slp;
                mlp.topMargin = subTopMargin;
                if (slp instanceof FrameLayout.LayoutParams) {
                    mlp.rightMargin = (int) (sidebarBaseWidth * scale);
                }
            }
            subKeySidebar.setLayoutParams(slp);
            scaleRecursive(subKeySidebar, scale);
        }
    }

    private void recordScaleViews(View v) {
        if (v == null) return;
        if (!scaleViews.contains(v)) scaleViews.add(v);
        if (v.getLayoutParams() != null
                && v.getLayoutParams().width > 0
                && v.getLayoutParams().height > 0) {
            sizes.put(v, new int[]{v.getLayoutParams().width, v.getLayoutParams().height});
        }
        if (v instanceof TextView) {
            textSizes.put((TextView) v, ((TextView) v).getTextSize());
        } else if (v instanceof ImageView) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.width > 0 && lp.height > 0) {
                iconSizes.put((ImageView) v, new int[]{lp.width, lp.height});
            }
        }
        paddings.put(v, new int[]{v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()});
        if (v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            margins.put(v, new int[]{mlp.leftMargin, mlp.topMargin, mlp.rightMargin, mlp.bottomMargin});
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                recordScaleViews(g.getChildAt(i));
            }
        }
    }

    private void scaleRecursive(View v, float scale) {
        if (v == null) return;
        int[] sz = sizes.get(v);
        if (sz != null && v.getLayoutParams() != null) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = (int) (sz[0] * scale);
            lp.height = (int) (sz[1] * scale);
            v.setLayoutParams(lp);
        }
        Float ts = textSizes.get(v);
        if (ts != null && v instanceof TextView) {
            ((TextView) v).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ts * scale);
        }
        int[] is = iconSizes.get(v);
        if (is != null && v instanceof ImageView) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = (int) (is[0] * scale);
            lp.height = (int) (is[1] * scale);
            v.setLayoutParams(lp);
        }
        int[] p = paddings.get(v);
        if (p != null) {
            v.setPadding((int) (p[0] * scale), (int) (p[1] * scale),
                    (int) (p[2] * scale), (int) (p[3] * scale));
        }
        if (v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                && v != sidebarScroll && v != subKeySidebar) {
            int[] m = margins.get(v);
            if (m != null) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                mlp.leftMargin = (int) (m[0] * scale);
                mlp.topMargin = (int) (m[1] * scale);
                mlp.rightMargin = (int) (m[2] * scale);
                mlp.bottomMargin = (int) (m[3] * scale);
                v.setLayoutParams(mlp);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                scaleRecursive(g.getChildAt(i), scale);
            }
        }
    }

    private void showResizeDialog() {
        float keyScale = callback != null ? callback.getKeyboardScale() : SkyKeyConfig.getKeyboardScale(activity);
        float sideScale = SkyKeyConfig.getSidebarScale(activity);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);

        final TextView tvKey = new TextView(activity);
        tvKey.setTextColor(Color.parseColor("#D0D6E0"));
        tvKey.setTextSize(12);
        tvKey.setText("键盘大小: " + Math.round(keyScale * 100) + "%");
        content.addView(tvKey);

        final SeekBar seekKey = new SeekBar(activity);
        seekKey.setMax(200);
        seekKey.setProgress((int) (keyScale * 100));
        seekKey.setProgressDrawable(activity.getResources().getDrawable(R.drawable.sb_track, activity.getTheme()));
        seekKey.setThumb(activity.getResources().getDrawable(R.drawable.sb_thumb, activity.getTheme()));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skLp.setMargins(0, dp(4), 0, 0);
        seekKey.setLayoutParams(skLp);
        content.addView(seekKey);

        final TextView tvSide = new TextView(activity);
        tvSide.setTextColor(Color.parseColor("#D0D6E0"));
        tvSide.setTextSize(12);
        tvSide.setText("侧边栏大小: " + Math.round(sideScale * 100) + "%");
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.setMargins(0, dp(8), 0, 0);
        tvSide.setLayoutParams(tvLp);
        content.addView(tvSide);

        final SeekBar seekSide = new SeekBar(activity);
        seekSide.setMax(150);
        seekSide.setProgress((int) (sideScale * 100));
        seekSide.setProgressDrawable(activity.getResources().getDrawable(R.drawable.sb_track, activity.getTheme()));
        seekSide.setThumb(activity.getResources().getDrawable(R.drawable.sb_thumb, activity.getTheme()));
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.setMargins(0, dp(4), 0, 0);
        seekSide.setLayoutParams(ssLp);
        content.addView(seekSide);

        seekKey.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < 40) { seekBar.setProgress(40); return; }
                float s = progress / 100f;
                tvKey.setText("键盘大小: " + progress + "%");
                SkyKeyConfig.setKeyboardScale(activity, s);
                if (callback != null) callback.onResize(s, SkyKeyConfig.getSidebarScale(activity));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekSide.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress < 50) { seekBar.setProgress(50); return; }
                float s = progress / 100f;
                tvSide.setText("侧边栏大小: " + progress + "%");
                SkyKeyConfig.setSidebarScale(activity, s);
                applyScale(s);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        DarkUiHelper.makeDarkDialog(activity, "调整大小", content);
    }
}

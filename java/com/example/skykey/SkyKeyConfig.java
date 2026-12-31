package com.example.skykey;

import android.content.Context;
import android.content.SharedPreferences;

public final class SkyKeyConfig {
    private static final String PREFS = "SkyKeyConfig";

    private SkyKeyConfig() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int getBgColor(Context c) { return prefs(c).getInt("bgColor", 0xFF2C313A); }
    public static int getKeyBgColor(Context c) { return prefs(c).getInt("keyBgColor", 0xFF525F6E); }
    public static int getThemeColor(Context c) { return prefs(c).getInt("themeColor", 0xFFFF7F24); }
    public static int getNoteListBgColor(Context c) { return prefs(c).getInt("noteListBgColor", 0xFF1E2228); }
    public static int getTranspose(Context c) { return prefs(c).getInt("transpose", 0); }
    public static int getOctaveShift(Context c) { return prefs(c).getInt("octaveShift", 0); }
    public static int getInstrumentMode(Context c) { return prefs(c).getInt("instrumentMode", 0); }
    public static int getSynthWaveform(Context c) { return prefs(c).getInt("synthWaveform", 0); }
    public static float getSynthAttack(Context c) { return prefs(c).getFloat("synthAttackTime", 0.05f); }
    public static float getSynthDecay(Context c) { return prefs(c).getFloat("synthDecayTime", 1.0f); }
    public static float getSynthDetune(Context c) { return prefs(c).getFloat("synthDetune", 0.0f); }
    public static float getSynthVibrato(Context c) { return prefs(c).getFloat("synthVibrato", 0.0f); }
    public static int getBgMediaType(Context c) { return prefs(c).getInt("bgMediaType", 0); }
    public static float getKeyboardScale(Context c) { return prefs(c).getFloat("keyboardScale", 1.0f); }
    public static float getSidebarScale(Context c) { return prefs(c).getFloat("sidebarScale", 1.0f); }

    public static void setBgColor(Context c, int v) { prefs(c).edit().putInt("bgColor", v).apply(); }
    public static void setKeyBgColor(Context c, int v) { prefs(c).edit().putInt("keyBgColor", v).apply(); }
    public static void setThemeColor(Context c, int v) { prefs(c).edit().putInt("themeColor", v).apply(); }
    public static void setNoteListBgColor(Context c, int v) { prefs(c).edit().putInt("noteListBgColor", v).apply(); }
    public static void setTranspose(Context c, int v) { prefs(c).edit().putInt("transpose", v).apply(); }
    public static void setOctaveShift(Context c, int v) { prefs(c).edit().putInt("octaveShift", v).apply(); }
    public static void setInstrumentMode(Context c, int v) { prefs(c).edit().putInt("instrumentMode", v).apply(); }
    public static void setSynthWaveform(Context c, int v) { prefs(c).edit().putInt("synthWaveform", v).apply(); }
    public static void setSynthAttack(Context c, float v) { prefs(c).edit().putFloat("synthAttackTime", v).apply(); }
    public static void setSynthDecay(Context c, float v) { prefs(c).edit().putFloat("synthDecayTime", v).apply(); }
    public static void setSynthDetune(Context c, float v) { prefs(c).edit().putFloat("synthDetune", v).apply(); }
    public static void setSynthVibrato(Context c, float v) { prefs(c).edit().putFloat("synthVibrato", v).apply(); }
    public static void setBgMediaType(Context c, int v) { prefs(c).edit().putInt("bgMediaType", v).apply(); }

    public static int getSidebarPanelColor(Context c) { return prefs(c).getInt("sidebarPanelColor", 0xFF1A1A1A); }
    public static int getSidebarItemBgColor(Context c) { return prefs(c).getInt("sidebarItemBgColor", 0xFF3A4250); }
    public static int getSidebarButtonColor(Context c) { return prefs(c).getInt("sidebarButtonColor", 0xFF4A5C70); }
    public static void setSidebarPanelColor(Context c, int v) { prefs(c).edit().putInt("sidebarPanelColor", v).apply(); }
    public static void setSidebarItemBgColor(Context c, int v) { prefs(c).edit().putInt("sidebarItemBgColor", v).apply(); }
    public static void setSidebarButtonColor(Context c, int v) { prefs(c).edit().putInt("sidebarButtonColor", v).apply(); }
    public static void setKeyboardScale(Context c, float v) { prefs(c).edit().putFloat("keyboardScale", v).apply(); }
    public static void setSidebarScale(Context c, float v) { prefs(c).edit().putFloat("sidebarScale", v).apply(); }
}

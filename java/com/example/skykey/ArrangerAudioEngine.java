package com.example.skykey;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.SoundPool;

import java.util.ArrayList;
import java.util.List;

public class ArrangerAudioEngine {

    private final Context context;
    private final SharedPreferences prefs;
    private final int SAMPLE_RATE = 44100;

    private final String[] noteNames = {
            "c4", "d4", "e4", "f4", "g4",
            "a4", "b4", "c5", "d5", "e5",
            "f5", "g5", "a5", "b5", "c6"
    };

    private SoundPool soundPool;
    private int[] soundIds = new int[15];

    private AudioTrack synthTrack;
    private volatile boolean running = false;
    private final List<SynthNote> activeNotes = new ArrayList<>();

    // 从主应用配置读取
    private int instrumentMode = 0;
    private int transpose = 0;
    private int octaveShift = 0;
    private int synthWaveform = 0;
    private double synthAttackTime = 0.05;
    private double synthDecayTime = 1.0;
    private double synthDetune = 0.0;
    private double synthVibrato = 0.0;

    // 节拍器
    private volatile boolean metroEnabled = false;
    private volatile int metroBpm = 100;
    private volatile int metroBeatsPerBar = 4;

    private static class SynthNote {
        double phase1, phase2, freq, time;

        SynthNote(double freq) {
            this.freq = freq;
            this.phase1 = 0;
            this.phase2 = 0;
            this.time = 0;
        }
    }

    public ArrangerAudioEngine(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences("SkyKeyConfig", Context.MODE_PRIVATE);
        reloadSettings();
        initSoundPool();
        initSynthEngine();
    }

    public void reloadSettings() {
        instrumentMode = prefs.getInt("instrumentMode", 0);
        transpose = prefs.getInt("transpose", 0);
        octaveShift = prefs.getInt("octaveShift", 0);
        synthWaveform = prefs.getInt("synthWaveform", 0);
        synthAttackTime = prefs.getFloat("synthAttackTime", 0.05f);
        synthDecayTime = prefs.getFloat("synthDecayTime", 1.0f);
        synthDetune = prefs.getFloat("synthDetune", 0.0f);
        synthVibrato = prefs.getFloat("synthVibrato", 0.0f);
    }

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
            int resId = context.getResources().getIdentifier(resName, "raw", context.getPackageName());
            if (resId != 0) {
                soundIds[i] = soundPool.load(context, resId, 1);
            }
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

        running = true;
        synthTrack.play();

        new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            int chunkSize = 256;
            short[] mixBuffer = new short[chunkSize];

            boolean metroWasRunning = false;
            double metroSampleCounter = 0;
            int metroBeatCounter = 0;

            int clickSamplesLeft = 0;
            double clickPhase = 0;
            double clickFreq = 1600.0;
            double clickAmp = 0.85;
            final int CLICK_TOTAL_SAMPLES = 1500;

            while (running) {
                for (int i = 0; i < chunkSize; i++) mixBuffer[i] = 0;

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

                if (metroEnabled) {
                    double samplesPerBeat = SAMPLE_RATE * 60.0 / Math.max(1, metroBpm);
                    boolean triggered = false;
                    boolean accent = false;

                    if (!metroWasRunning) {
                        metroWasRunning = true;
                        metroSampleCounter = 0;
                        metroBeatCounter = 0;
                        triggered = true;
                        accent = true;
                    } else {
                        metroSampleCounter += chunkSize;
                        while (metroSampleCounter >= samplesPerBeat) {
                            metroSampleCounter -= samplesPerBeat;
                            metroBeatCounter = (metroBeatCounter + 1) % Math.max(1, metroBeatsPerBar);
                            triggered = true;
                            accent = (metroBeatCounter == 0);
                        }
                    }

                    if (triggered) {
                        clickFreq = accent ? 1600.0 : 1000.0;
                        clickAmp = accent ? 0.85 : 0.55;
                        clickSamplesLeft = CLICK_TOTAL_SAMPLES;
                        clickPhase = 0;
                    }
                } else {
                    metroWasRunning = false;
                }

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

    public void playNote(int index) {
        if (index < 0 || index >= 15) return;

        int totalSemitoneShift = transpose + (octaveShift * 12);

        if (instrumentMode == 0) {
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

    public void setMetronome(boolean enabled, int bpm) {
        this.metroEnabled = enabled;
        this.metroBpm = Math.max(40, Math.min(240, bpm));
    }

    public void release() {
        running = false;
        metroEnabled = false;
        if (synthTrack != null) {
            try {
                synthTrack.stop();
            } catch (Exception ignored) {
            }
            synthTrack.release();
            synthTrack = null;
        }
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
    }
}

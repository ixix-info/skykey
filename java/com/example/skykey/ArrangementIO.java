package com.example.skykey;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

public final class ArrangementIO {
    private ArrangementIO() {}

    public static Arrangement parse(Context ctx, String raw) {
        if (raw == null) return null;
        String trimmed = stripBomAndTrim(raw);
        if (trimmed.isEmpty()) return null;

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return parseJson(ctx, trimmed);
        }
        if (trimmed.startsWith("<?xml")
                || trimmed.startsWith("<score-partwise")
                || trimmed.startsWith("<score-timewise")) {
            return parseMusicXml(ctx, trimmed);
        }
        int ss = trimmed.indexOf("<DontCopyThisLine>");
        if (ss >= 0) {
            return parseSkyAbc(ctx, trimmed.substring(ss));
        }

        String text = raw.replace('；', ';')
                .replace('，', ',')
                .replace('。', '.')
                .replace('／', '/')
                .replace('－', '-')
                .replace('【', '[')
                .replace('】', ']');
        return Arrangement.fromTextScore(text);
    }

    private static Arrangement parseJson(Context ctx, String raw) {
        try {
            if (raw.startsWith("[")) {
                JSONArray arr = new JSONArray(raw);
                if (arr.length() == 0) return null;
                JSONObject first = arr.optJSONObject(0);
                if (first != null && first.has("songNotes")) {
                    return parseSkyStudioObject(ctx, first);
                }
            } else {
                JSONObject root = new JSONObject(raw);
                if (root.has("songNotes")) {
                    return parseSkyStudioObject(ctx, root);
                }
            }
            return Arrangement.fromJson(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private static Arrangement parseSkyStudioObject(Context ctx, JSONObject obj) {
        try {
            Arrangement arr = new Arrangement();
            arr.name = obj.optString("name", "untitled");
            int skyBpm = obj.optInt("bpm", 120);
            int pitchLevel = obj.optInt("pitchLevel", 0);
            JSONArray songNotes = obj.optJSONArray("songNotes");
            if (songNotes == null) return null;

            JSONObject meta = obj.optJSONObject("skykey");
            boolean hasMeta = meta != null;
            if (hasMeta) {
                arr.bpm = clamp(meta.optInt("bpm", 80), 40, 240);
                arr.stepsPerBeat = clamp(meta.optInt("spb", 4), 1, 8);
                String nm = meta.optString("name", "");
                if (!nm.trim().isEmpty()) arr.name = nm;
                applyMeta(ctx, meta);
            } else {
                int[] converted = convertSkyBpm(skyBpm);
                arr.bpm = converted[0];
                arr.stepsPerBeat = converted[1];
                int oc = pitchLevel / 12;
                if (pitchLevel < 0 && pitchLevel % 12 != 0) oc--;
                int tr = pitchLevel - oc * 12;
                oc = Math.max(-2, Math.min(2, oc));
                SkyKeyConfig.setTranspose(ctx, tr);
                SkyKeyConfig.setOctaveShift(ctx, oc);
            }

            double stepMs = 60000.0 / (arr.bpm * arr.stepsPerBeat);
            if (stepMs <= 0) stepMs = 1;

            for (int i = 0; i < songNotes.length(); i++) {
                JSONObject n = songNotes.optJSONObject(i);
                if (n == null) continue;
                long time = n.optLong("time", 0L);
                String key = n.optString("key", "");
                int noteIdx = parseKeyName(key);
                if (noteIdx < 0) continue;
                int startStep = (int) Math.round(time / stepMs);
                if (startStep < 0) startStep = 0;
                arr.notes.add(new ArrNote(noteIdx, startStep, 1));
            }
            arr.sortNotes();
            return arr;
        } catch (Exception e) {
            return null;
        }
    }

    private static Arrangement parseSkyAbc(Context ctx, String text) {
        try {
            Arrangement arr = Arrangement.fromSkyStudioTxt(text);
            if (arr == null) return null;
            JSONObject meta = extractSkyKeyMetaFromHeader(text);
            if (meta != null) {
                arr.bpm = clamp(meta.optInt("bpm", arr.bpm), 40, 240);
                arr.stepsPerBeat = clamp(meta.optInt("spb", arr.stepsPerBeat), 1, 8);
                String nm = meta.optString("name", arr.name);
                if (!nm.trim().isEmpty()) arr.name = nm;
                applyMeta(ctx, meta);
            }
            arr.sortNotes();
            return arr;
        } catch (Exception e) {
            return null;
        }
    }

    private static Arrangement parseMusicXml(Context ctx, String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            try { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false); } catch (Exception ignored) {}
            try { factory.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (Exception ignored) {}
            try { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (Exception ignored) {}
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xml)));

            Element root = doc.getDocumentElement();
            if (!"score-partwise".equals(root.getTagName())) return null;

            NodeList partNodes = root.getElementsByTagName("part");
            if (partNodes.getLength() == 0) return null;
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
            List<double[]> rawPitches = new ArrayList<>();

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

            if (rawPitches.isEmpty()) return null;

            List<Integer> midis = new ArrayList<>();
            for (double[] p : rawPitches) midis.add((int) p[0]);
            int[] best = findBestTransposeOctave(midis);
            int T = best[0], O = best[1];

            int spb = 4;
            Arrangement arr = new Arrangement();
            arr.name = "musicxml";
            arr.bpm = clamp(bpm, 40, 240);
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

            if (arr.notes.isEmpty()) return null;
            arr.sortNotes();

            SkyKeyConfig.setTranspose(ctx, T);
            SkyKeyConfig.setOctaveShift(ctx, O);
            return arr;
        } catch (Exception e) {
            return null;
        }
    }

    private static void applyMeta(Context ctx, JSONObject meta) {
        if (meta == null) return;
        if (meta.has("transpose")) SkyKeyConfig.setTranspose(ctx, meta.optInt("transpose", 0));
        if (meta.has("octave")) SkyKeyConfig.setOctaveShift(ctx, meta.optInt("octave", 0));
        if (meta.has("inst")) SkyKeyConfig.setInstrumentMode(ctx, meta.optInt("inst", 0));
        if (meta.has("wave")) SkyKeyConfig.setSynthWaveform(ctx, meta.optInt("wave", 0));
        if (meta.has("attack")) SkyKeyConfig.setSynthAttack(ctx, (float) meta.optDouble("attack", 0.05));
        if (meta.has("decay")) SkyKeyConfig.setSynthDecay(ctx, (float) meta.optDouble("decay", 1.0));
        if (meta.has("detune")) SkyKeyConfig.setSynthDetune(ctx, (float) meta.optDouble("detune", 0.0));
        if (meta.has("vibrato")) SkyKeyConfig.setSynthVibrato(ctx, (float) meta.optDouble("vibrato", 0.0));
        String theme = meta.optString("theme", "");
        if (theme.startsWith("#")) {
            try { SkyKeyConfig.setThemeColor(ctx, Color.parseColor(theme)); } catch (Exception ignored) {}
        }
    }

    private static JSONObject extractSkyKeyMetaFromHeader(String text) {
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

    private static int parseKeyName(String key) {
        if (key == null) return -1;
        int idx = key.lastIndexOf("Key");
        if (idx >= 0) {
            try {
                int n = Integer.parseInt(key.substring(idx + 3).trim());
                if (n >= 0 && n < 15) return n;
            } catch (Exception ignored) {}
        }
        String k = key.trim().toUpperCase();
        if (k.length() == 2 && k.charAt(0) >= 'A' && k.charAt(0) <= 'C'
                && k.charAt(1) >= '1' && k.charAt(1) <= '5') {
            int row = k.charAt(0) - 'A';
            int col = k.charAt(1) - '1';
            return row * 5 + col;
        }
        return -1;
    }

    private static int[] convertSkyBpm(int skyBpm) {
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

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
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

    public static byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    public static String decodeTextBytes(byte[] data) {
        if (data == null || data.length == 0) return "";
        int offset = 0;
        String charset = "UTF-8";
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            offset = 3;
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

    public static Arrangement readAutosave(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("SkyKeyAutosave", Context.MODE_PRIVATE);
            String json = sp.getString("json", null);
            if (json == null || json.trim().isEmpty()) return null;
            return Arrangement.fromJson(json);
        } catch (Exception e) {
            return null;
        }
    }

    public static void writeAutosave(Context ctx, Arrangement arr) {
        if (arr == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences("SkyKeyAutosave", Context.MODE_PRIVATE);
            sp.edit()
                    .putString("json", arr.toJson())
                    .putInt("selectedStep", -1)
                    .putInt("bpm", arr.bpm)
                    .putInt("stepsPerBeat", arr.stepsPerBeat)
                    .putString("name", arr.name != null ? arr.name : "untitled")
                    .apply();
        } catch (Exception ignored) {}
    }

    public static Arrangement readArrangementFile(File f) {
        if (f == null || !f.exists()) return null;
        try (FileInputStream fis = new FileInputStream(f);
             BufferedReader br = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return Arrangement.fromJson(sb.toString());
        } catch (Exception e) {
            return null;
        }
    }

    public static Arrangement loadDefault(Context ctx) {
        Arrangement arr = readAutosave(ctx);
        if (arr != null) return arr;
        File f = new File(ctx.getFilesDir(), "arrangements/default.sky");
        return readArrangementFile(f);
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
        int bestT = 0, bestO = 0, bestScore = -1;
        for (int O = -2; O <= 2; O++) {
            for (int T = 0; T <= 11; T++) {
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
                    bestT = T;
                    bestO = O;
                }
            }
        }
        return new int[]{bestT, bestO};
    }
}

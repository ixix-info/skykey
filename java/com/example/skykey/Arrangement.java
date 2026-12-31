package com.example.skykey;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class Arrangement {

    public static final String[] KEY_LABELS = {
            "Y", "U", "I", "O", "P",
            "H", "J", "K", "L", ";",
            "N", "M", ",", ".", "/"
    };

    public static final String[] NOTE_LABELS = {
            "c4", "d4", "e4", "f4", "g4",
            "a4", "b4", "c5", "d5", "e5",
            "f5", "g5", "a5", "b5", "c6"
    };

    public String name = "untitled";
    public int bpm = 100;
    public int stepsPerBeat = 4; // 4 = 十六分音符网格
    public List<ArrNote> notes = new ArrayList<>();

    public double getStepMs() {
        return 60000.0 / Math.max(1, bpm) / Math.max(1, stepsPerBeat);
    }

    public int getMaxStep() {
        int max = 0;
        for (ArrNote n : notes) {
            max = Math.max(max, n.startStep + n.lengthSteps);
        }
        return max;
    }

    public void sortNotes() {
        notes.sort((a, b) -> {
            if (a.startStep != b.startStep) return Integer.compare(a.startStep, b.startStep);
            return Integer.compare(a.note, b.note);
        });
    }

    public static int charToNoteIndex(char c) {
        char lc = Character.toLowerCase(c);
        switch (lc) {
            case 'y': return 0;
            case 'u': return 1;
            case 'i': return 2;
            case 'o': return 3;
            case 'p': return 4;

            case 'h': return 5;
            case 'j': return 6;
            case 'k': return 7;
            case 'l': return 8;
            case ';': case ':': return 9;

            case 'n': return 10;
            case 'm': return 11;
            case ',': case '<': return 12;
            case '.': case '>': return 13;
            case '/': case '?': return 14;
        }
        if (lc >= '1' && lc <= '7') {
            return lc - '1'; // 简谱 1-7 映射到 c4-b4
        }
        return -1;
    }

    public String toJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("name", name);
            root.put("bpm", bpm);
            root.put("stepsPerBeat", stepsPerBeat);

            JSONArray arr = new JSONArray();
            for (ArrNote n : notes) {
                JSONObject o = new JSONObject();
                o.put("n", n.note);
                o.put("s", n.startStep);
                o.put("l", n.lengthSteps);
                arr.put(o);
            }
            root.put("notes", arr);
            return root.toString(2);
        } catch (JSONException e) {
            return "{}";
        }
    }

    public static Arrangement fromJson(String json) {
        Arrangement res = new Arrangement();
        try {
            JSONObject root = new JSONObject(json);
            res.name = root.optString("name", "untitled");
            res.bpm = root.optInt("bpm", 100);
            res.stepsPerBeat = root.optInt("stepsPerBeat", 4);
            JSONArray arr = root.optJSONArray("notes");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    int n = o.optInt("n", 0);
                    int s = o.optInt("s", 0);
                    int l = o.optInt("l", 1);
                    if (n >= 0 && n < 15) {
                        res.notes.add(new ArrNote(n, s, Math.max(1, l)));
                    }
                }
            }
            res.sortNotes();
        } catch (Exception e) {
            // 返回空编曲
        }
        return res;
    }

    /**
     * 文本谱格式：
     * Y U I O P H J K L ; N M , . /  为 15 键音符
     * 1-7 为 c4-b4
     * 0 或 _ 表示休止 1 步
     * - 表示延长前一个音符 1 步
     * [YHN] 表示同一步和弦
     * 空格、换行、| 仅为排版，忽略
     */
        public static Arrangement fromSkyStudioTxt(String text) {
        Arrangement arr = new Arrangement();
        arr.name = "skystudio";
        arr.bpm = 120;
        arr.stepsPerBeat = 4;

        if (text == null || text.trim().isEmpty()) return arr;

        String normalized = text.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = normalized.split("\n", -1);
        int startLine = 0;

        if (lines.length > 0 && lines[0].trim().startsWith("<DontCopyThisLine>")) {
            String header = lines[0].trim().substring("<DontCopyThisLine>".length()).trim();
            String[] parts = header.split("\\s+");
            if (parts.length > 0) {
                try {
                    int bpm = Integer.parseInt(parts[0]);
                    if (bpm >= 40) arr.bpm = bpm;
                } catch (NumberFormatException ignored) {}
            }
            startLine = 1;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = startLine; i < lines.length; i++) {
            sb.append(lines[i]).append(' ');
        }
        String[] tokens = sb.toString().trim().split("\\s+");

        int step = 0;
        for (String token : tokens) {
            if (token == null || token.isEmpty()) continue;
            if (token.equals(".")) {
                step++;
                continue;
            }
            int len = token.length();
            if (len < 2 || (len % 2) != 0) {
                step++;
                continue;
            }
            java.util.List<Integer> notes = new java.util.ArrayList<>();
            for (int i = 0; i < len; i += 2) {
                char letter = Character.toUpperCase(token.charAt(i));
                char digit = token.charAt(i + 1);
                if (letter < 'A' || letter > 'C') continue;
                if (digit < '1' || digit > '5') continue;
                int row = letter - 'A';
                int col = digit - '1';
                notes.add(row * 5 + col);
            }
            for (int note : notes) {
                arr.notes.add(new ArrNote(note, step, 1));
            }
            step++;
        }

        arr.sortNotes();

        // 换算：Sky Studio 的 BPM 视为每分钟步数，换算到 SkyKey 支持网格/BPM 范围
        // 默认 1/16（spb=4）；越界时在 {1,2,4,8} 中调整
        int bpmRaw = arr.bpm;
        int spbNew = 4;
        int bpmNew = (int) Math.round(bpmRaw / 4.0);
        if (bpmNew > 240) {
            spbNew = 8;
            bpmNew = (int) Math.round(bpmRaw / 8.0);
        }
        if (bpmNew > 240) bpmNew = 240;
        if (bpmNew < 40) {
            spbNew = 2;
            bpmNew = (int) Math.round(bpmRaw / 2.0);
        }
        if (bpmNew < 40) {
            spbNew = 1;
            bpmNew = bpmRaw;
        }
        if (bpmNew < 40) bpmNew = 40;
        arr.bpm = bpmNew;
        arr.stepsPerBeat = spbNew;

        return arr;
    }

    public static Arrangement fromTextScore(String text) {
        Arrangement arr = new Arrangement();
        int cursor = 0;
        ArrNote lastNote = null;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '|') continue;

            if (c == '[') {
                int end = text.indexOf(']', i + 1);
                if (end == -1) end = text.length();
                boolean added = false;
                for (int j = i + 1; j < end; j++) {
                    int idx = charToNoteIndex(text.charAt(j));
                    if (idx >= 0) {
                        arr.notes.add(new ArrNote(idx, cursor, 1));
                        added = true;
                    }
                }
                if (added) cursor++;
                lastNote = null;
                i = end;
                continue;
            }

            if (c == '-') {
                if (lastNote != null && lastNote.startStep + lastNote.lengthSteps == cursor) {
                    lastNote.lengthSteps++;
                }
                cursor++;
                continue;
            }

            if (c == '0' || c == '_') {
                cursor++;
                lastNote = null;
                continue;
            }

            int idx = charToNoteIndex(c);
            if (idx >= 0) {
                ArrNote note = new ArrNote(idx, cursor, 1);
                arr.notes.add(note);
                lastNote = note;
                cursor++;
            }
        }

        arr.sortNotes();
        return arr;
    }

    public String toTextScore() {
        if (notes.isEmpty()) return "";

        TreeMap<Integer, List<ArrNote>> startMap = new TreeMap<>();
        for (ArrNote n : notes) {
            List<ArrNote> list = startMap.get(n.startStep);
            if (list == null) {
                list = new ArrayList<>();
                startMap.put(n.startStep, list);
            }
            list.add(n);
        }

        StringBuilder sb = new StringBuilder();
        int cursor = 0;
        int maxStep = getMaxStep();

        for (Map.Entry<Integer, List<ArrNote>> e : startMap.entrySet()) {
            int step = e.getKey();
            if (step < cursor) continue;

            while (cursor < step) {
                sb.append("0 ");
                cursor++;
            }

            List<ArrNote> group = e.getValue();
            int maxLen = 1;
            if (group.size() > 1) {
                sb.append('[');
                for (ArrNote n : group) {
                    sb.append(KEY_LABELS[n.note]);
                    maxLen = Math.max(maxLen, n.lengthSteps);
                }
                sb.append(']');
            } else {
                ArrNote n = group.get(0);
                sb.append(KEY_LABELS[n.note]);
                maxLen = Math.max(1, n.lengthSteps);
            }

            for (int k = 1; k < maxLen; k++) {
                sb.append(" -");
            }
            sb.append(' ');
            cursor += maxLen;
        }

        while (cursor < maxStep) {
            sb.append("0 ");
            cursor++;
        }

        return sb.toString().trim();
    }
}

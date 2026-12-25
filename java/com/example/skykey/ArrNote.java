package com.example.skykey;

public class ArrNote {
    public int note;        // 0..14
    public int startStep;   // 起始步
    public int lengthSteps; // 持续步数

    public ArrNote(int note, int startStep, int lengthSteps) {
        this.note = note;
        this.startStep = startStep;
        this.lengthSteps = Math.max(1, lengthSteps);
    }
}

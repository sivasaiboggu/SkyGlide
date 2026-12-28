package dev.glidecue;

import static dev.glidecue.SpeechBoundary.State.*;

/** Same engine as the microphone, with deliberately fragmented input reads. */
public class BoundaryChecks {
    static void replay(int floor, int burst, int mode, SpeechBoundary.State expected) {
        SpeechBoundary detector = new SpeechBoundary();
        byte[] pcm = new byte[320];
        for (int i = 0; i < 240; i++) {
            int amplitude = i >= 40 && i < 112 ? burst : floor;
            if (mode == 1) amplitude = i < 144 && i % 36 < 4 ? 900 : 0;
            if (mode == 2) amplitude = i < 112 ? (i % 2 == 0 ? 2300 : 700) : 0;
            for (int j = 0; j < 160; j++) {
                int v = mode == 3 ? 32767 : (int)Math.round(amplitude * Math.sin(Math.PI * j / 20));
                pcm[2*j] = (byte)v;
                pcm[2*j+1] = (byte)(v >> 8);
            }
            detector.feed(pcm, 0, 86);
            SpeechBoundary.State state = detector.feed(pcm, 86, 234);
            if (state == COMPLETE && i < 176) throw new AssertionError("Premature end");
        }
        if (detector.feed(pcm, 0, 320) != expected) throw new AssertionError("Unexpected endpoint " + mode);
    }

    public static void main(String[] args) {
        replay(420, 1800, 0, COMPLETE);
        replay(5, 110, 0, COMPLETE);
        replay(420, 420, 0, LISTENING);
        replay(0, 0, 1, LISTENING);
        replay(0, 0, 2, COMPLETE);
        replay(0, 0, 3, CLIPPED);
        System.out.println("PASS six Android speech boundaries with fragmented PCM");
    }
}

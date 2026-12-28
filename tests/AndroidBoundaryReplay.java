package dev.glidecue;

import java.io.IOException;

/** Pipe one generated mono clip through the real Android detector. */
public final class AndroidBoundaryReplay {
    public static void main(String[] args) throws IOException {
        var detector = new SpeechBoundary();
        byte[] packet = new byte[1280];
        int packets = 0;
        while (packets < 300 && System.in.readNBytes(packet, 0, packet.length) == packet.length) {
            packets++;
            if (detector.feed(packet, 0, packet.length) == SpeechBoundary.State.COMPLETE) {
                System.out.println(packets * 4);
                return;
            }
        }
        System.out.println(-1);
    }
}

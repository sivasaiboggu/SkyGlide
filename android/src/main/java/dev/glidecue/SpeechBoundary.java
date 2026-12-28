package dev.glidecue;

/** One Android voice turn. Raw little-endian mono PCM at 16 kHz.
 * The caller retains the full audio, including the initial noise probe. */
final class SpeechBoundary {
    enum State { LISTENING, COMPLETE, CLIPPED }
    private State state = State.LISTENING;
    private int samples, total, rails, frames, probe, minimum = 32768, maximum;
    private int run, longest, voiced, quiet, clipped;
    private float floor = 65;
    private boolean probing = true;

    boolean hasSpeech() { return longest >= 6 && voiced >= 12; }

    State feed(byte[] pcm, int offset, int length) {
        if (offset < 0 || length <= 0 || length % 2 != 0 || offset > pcm.length - length)
            throw new IllegalArgumentException("Invalid PCM");
        for (int i = offset; state == State.LISTENING && i < offset + length; i += 2) {
            int magnitude = Math.abs((pcm[i] & 255) | (pcm[i + 1] << 8));
            total += magnitude;
            if (magnitude >= 32760) rails++;
            if (++samples == 160) {
                frame(total / 160);
                total = samples = rails = 0;
            }
        }
        return state;
    }

    private void frame(int level) {
        if (rails >= 8 && ++clipped >= 12) {
            state = State.CLIPPED;
            return;
        }
        if (probing) {
            probe += level;
            minimum = Math.min(minimum, level);
            maximum = Math.max(maximum, level);
            // Variable speech may already be present at sample zero.
            if (maximum > 42 && maximum * 10 > minimum * 16) {
                probing = false;
                floor = Math.min(floor, minimum);
            } else {
                if (++frames == 10) {
                    probing = false;
                    floor = Math.min(900, probe / 10f);
                }
                return;
            }
        }
        int threshold = Math.max(42, Math.min(2400, (int)(floor * 2.35f)));
        if (level > (run >= 2 ? threshold * 3 / 4 : threshold)) {
            longest = Math.max(longest, ++run);
            voiced++;
            quiet = 0;
        } else {
            run = 0;
            if (voiced == 0) floor += .025f * (Math.min(level, 900) - floor);
            if (++quiet >= 65) {
                if (hasSpeech()) state = State.COMPLETE;
                else voiced = longest = clipped = 0;
            }
        }
    }
}

package com.legacymusic.app;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;

/**
 * v25.3: THE SOUND, inside the app (same filters as the approved demo, so the phone plays it the same way
 * on every phone - no dependence on the phone's own Equalizer / BassBoost).
 *
 * chain: side x0.85 -> high-pass 24 Hz -> bass (OFF: +7 dB shelf 100 Hz, +3.5 dB 60 Hz | ON: +14 dB shelf 90 Hz, +8 dB 55 Hz, -2.5 dB 280 Hz)
 *        -> tune lowered (1.2k -1.5, 2.5k -4, 4k -6, 6k -5.5 dB, highs -3.5 dB) -> volume (OFF 1.15 / ON 0.72) -> look-ahead peak limiter 0.95.
 * Bass power slider (ON only): 85 % = the demo, lower / higher scales the bass gains.
 * 16-bit PCM, mono or stereo; any other format passes through untouched.
 */
public final class LmFx extends BaseAudioProcessor {
    public static volatile boolean sOn = false;
    public static volatile int sPct = 85;
    public static volatile boolean sLite = false;   // free users: a little less clear (extra cut in the upper mids / highs)

    private static final int NF = 9;
    private static final double LIM = 0.95;

    private int ch = 2;
    private int fs = 44100;
    private int n = 110;
    private int rs = 448;
    private boolean curOn = false;
    private boolean curLite = false;
    private int curPct = -1;
    private double vol = 1.15;
    private final double[][] co = new double[NF][5];
    private final double[][][] z = new double[NF][2][2];

    // limiter state
    private float[] bufL = new float[1];
    private float[] bufR = new float[1];
    private float[] rq = new float[1];
    private float[] mp = new float[1];
    private long[] dq = new long[1];
    private long dh = 0;
    private long dt = 0;
    private long t = 0;
    private double gr = 1.0;
    private double sum = 0.0;
    private double relA = 0.0005;
    private double oL = 0.0;
    private double oR = 0.0;

    @Override
    protected AudioFormat onConfigure(AudioFormat in) throws UnhandledAudioFormatException {
        if (in.encoding != C.ENCODING_PCM_16BIT || in.channelCount < 1 || in.channelCount > 2 || in.sampleRate < 8000) {
            return AudioFormat.NOT_SET;
        }
        ch = in.channelCount;
        fs = in.sampleRate;
        n = Math.max(8, (int) Math.round(0.0025 * fs));
        rs = 4 * n + 8;
        relA = 1.0 - Math.exp(-1.0 / (0.05 * fs));
        curPct = -1;
        resetState();
        return in;
    }

    @Override
    protected void onFlush() {
        resetState();
    }

    @Override
    protected void onReset() {
        resetState();
    }

    private void resetState() {
        bufL = new float[rs];
        bufR = new float[rs];
        rq = new float[rs];
        mp = new float[rs];
        for (int i = 0; i < rs; i++) {
            rq[i] = 1f;
            mp[i] = 1f;
        }
        dq = new long[2 * n + 2];
        dh = 0;
        dt = 0;
        t = n;          // the first n frames are "before the song" (silence): that is the look-ahead delay
        gr = 1.0;
        sum = n;
        for (int f = 0; f < NF; f++) {
            z[f][0][0] = 0;
            z[f][0][1] = 0;
            z[f][1][0] = 0;
            z[f][1][1] = 0;
        }
        curPct = -1;   // coefficients are rebuilt on the next block
    }

    /** kind: 0 high-pass, 1 peaking, 2 low-shelf, 3 high-shelf (RBJ biquads, same as ffmpeg's) */
    private void setF(int idx, int kind, double f, double q, double g) {
        double[] o = co[idx];
        if (kind != 0 && g == 0.0) {
            o[0] = 1; o[1] = 0; o[2] = 0; o[3] = 0; o[4] = 0;
            return;
        }
        double a = Math.pow(10.0, g / 40.0);
        double w0 = 2.0 * Math.PI * f / fs;
        double c = Math.cos(w0);
        double s = Math.sin(w0);
        double al = s / (2.0 * q);
        double sa = 2.0 * Math.sqrt(a) * al;
        double b0, b1, b2, a0, a1, a2;
        if (kind == 0) {
            b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2;
            a0 = 1 + al; a1 = -2 * c; a2 = 1 - al;
        } else if (kind == 1) {
            b0 = 1 + al * a; b1 = -2 * c; b2 = 1 - al * a;
            a0 = 1 + al / a; a1 = -2 * c; a2 = 1 - al / a;
        } else if (kind == 2) {
            b0 = a * ((a + 1) - (a - 1) * c + sa);
            b1 = 2 * a * ((a - 1) - (a + 1) * c);
            b2 = a * ((a + 1) - (a - 1) * c - sa);
            a0 = (a + 1) + (a - 1) * c + sa;
            a1 = -2 * ((a - 1) + (a + 1) * c);
            a2 = (a + 1) + (a - 1) * c - sa;
        } else {
            b0 = a * ((a + 1) + (a - 1) * c + sa);
            b1 = -2 * a * ((a - 1) + (a + 1) * c);
            b2 = a * ((a + 1) + (a - 1) * c - sa);
            a0 = (a + 1) - (a - 1) * c + sa;
            a1 = 2 * ((a - 1) - (a + 1) * c);
            a2 = (a + 1) - (a - 1) * c - sa;
        }
        o[0] = b0 / a0; o[1] = b1 / a0; o[2] = b2 / a0; o[3] = a1 / a0; o[4] = a2 / a0;
    }

    private void rebuild(boolean on, int pct, boolean lite) {
        double sc = Math.max(0.0, Math.min(1.3, pct / 85.0));
        if (on) {
            setF(0, 0, 24, 0.7071, 0);
            setF(1, 2, 90, 0.7, 14.0 * sc);
            setF(2, 1, 55, 1.0, 8.0 * sc);
            setF(3, 1, 280, 1.0, -2.5 * sc);
            vol = 0.72;
        } else {
            setF(0, 0, 24, 0.7071, 0);
            setF(1, 2, 100, 0.8, 7.0);
            setF(2, 1, 60, 1.0, 3.5);
            setF(3, 1, 280, 1.0, 0.0);
            vol = 1.15;
        }
        setF(4, 1, 1200, 1.0, -1.5);
        setF(5, 1, 2500, 1.0, lite ? -6.0 : -4.0);
        setF(6, 1, 4000, 0.9, lite ? -8.5 : -6.0);
        setF(7, 1, 6000, 0.9, lite ? -8.5 : -5.5);
        setF(8, 3, 9000, 0.5, lite ? -6.5 : -3.5);
        curLite = lite;
        curOn = on;
        curPct = pct;
    }

    private void step(double inL, double inR) {
        double xl = inL;
        double xr = inR;
        if (ch == 2) {
            double m = (xl + xr) * 0.5;
            double s = (xl - xr) * 0.5 * 0.85;
            xl = m + s;
            xr = m - s;
        }
        for (int f = 0; f < NF; f++) {
            double[] c = co[f];
            double[] z0 = z[f][0];
            double y = c[0] * xl + z0[0];
            z0[0] = c[1] * xl - c[3] * y + z0[1];
            z0[1] = c[2] * xl - c[4] * y;
            xl = y;
            if (ch == 2) {
                double[] z1 = z[f][1];
                double y2 = c[0] * xr + z1[0];
                z1[0] = c[1] * xr - c[3] * y2 + z1[1];
                z1[1] = c[2] * xr - c[4] * y2;
                xr = y2;
            }
        }
        xl *= vol;
        xr *= vol;

        // look-ahead limiter: min over [t-2n, t] (window centred on t-n), release 50 ms, then a moving average over n+1 = no overshoot
        int rsz = rs;
        int dsz = 2 * n + 2;
        int i = (int) (t % rsz);
        bufL[i] = (float) xl;
        bufR[i] = (float) xr;
        double pk = Math.abs(xl);
        if (ch == 2) {
            double pr = Math.abs(xr);
            if (pr > pk) {
                pk = pr;
            }
        }
        float rv = pk > LIM ? (float) (LIM / pk) : 1f;
        rq[i] = rv;
        while (dt > dh && rq[(int) (dq[(int) ((dt - 1) % dsz)] % rsz)] >= rv) {
            dt--;
        }
        dq[(int) (dt % dsz)] = t;
        dt++;
        while (dq[(int) (dh % dsz)] < t - 2L * n) {
            dh++;
        }
        float mn = rq[(int) (dq[(int) (dh % dsz)] % rsz)];
        if (mn < gr) {
            gr = mn;
        } else {
            gr += (1.0 - gr) * relA;
        }
        long tp = t - n;
        sum += gr;
        if (tp >= 1) {
            long old = tp - n - 1;
            sum -= old >= 0 ? mp[(int) (old % rsz)] : 1.0;
        }
        mp[(int) (tp % rsz)] = (float) gr;
        double g = sum / (n + 1);
        if (g > 1.0) {
            g = 1.0;
        }
        int o = (int) (tp % rsz);
        oL = clip(bufL[o] * g);
        oR = clip(bufR[o] * g);
        t++;
    }

    private static double clip(double v) {
        return v > 0.98 ? 0.98 : (v < -0.98 ? -0.98 : v);
    }

    private static short s16(double v) {
        return (short) Math.round(v * 32767.0);
    }

    @Override
    public void queueInput(ByteBuffer in) {
        int frames = in.remaining() / (2 * ch);
        if (frames <= 0) {
            in.position(in.limit());
            return;
        }
        boolean on = sOn;
        int pct = sPct;
        boolean lite = sLite;
        if (curPct < 0 || on != curOn || pct != curPct || lite != curLite) {
            rebuild(on, pct, lite);
        }
        ByteBuffer out = replaceOutputBuffer(frames * 2 * ch);
        for (int k = 0; k < frames; k++) {
            double l = in.getShort() / 32768.0;
            double r = ch == 2 ? in.getShort() / 32768.0 : l;
            step(l, r);
            out.putShort(s16(oL));
            if (ch == 2) {
                out.putShort(s16(oR));
            }
        }
        in.position(in.limit());
        out.flip();
    }

    @Override
    protected void onQueueEndOfStream() {
        if (curPct < 0) {
            rebuild(sOn, sPct, sLite);
        }
        ByteBuffer out = replaceOutputBuffer(n * 2 * ch);
        for (int k = 0; k < n; k++) {
            step(0.0, 0.0);
            out.putShort(s16(oL));
            if (ch == 2) {
                out.putShort(s16(oR));
            }
        }
        out.flip();
    }
}

package ro.adrian.ytmtest;

import android.media.audiofx.Visualizer;

/**
 * 1.14.0: the music's beats for the car's ambient lights (Road 0.6.1, Lights - Rhythm).
 *
 * Android's Visualizer on the output mix (session 0: what the phone plays, YouTube Music included, before it goes to the
 * car over Bluetooth; it needs the microphone permission, which Road already has for dictation). Its FFT ~20 times a
 * second; the bass (about 40-170 Hz) against its own last second: a jump over it is a beat. Each beat goes to the car as
 * {"beat":{"e":0..1}} (e: how strong); nothing about what plays. On only while the car asks ({"cmd":"beat","on":true},
 * again every few seconds): off by itself 25 s after the last ask, and when the car goes.
 */
final class Beat {
    interface Out { void beat(double e); }

    // 1.14.1: what it hears, for the car's Rhythm tab (no beats: is the capture silent, or the threshold wrong?)
    private int frames = 0, zero = 0;
    private double top = 0;
    /** {frames, frames all zero, the bass's top} since the last call. */
    synchronized double[] stats() { double[] r = { frames, zero, top }; frames = 0; zero = 0; top = 0; return r; }

    private Visualizer vis;
    private final double[] hist = new double[24];
    private int n = 0;
    private long last = 0, asked = 0;
    private Out out;
    String err = null;

    synchronized boolean on() { return vis != null; }

    /** Started (or kept on) for the car: null, else why not. */
    synchronized String start(Out o) {
        out = o; asked = System.currentTimeMillis();
        if (vis != null) return null;
        try {
            Visualizer v = new Visualizer(0);
            v.setEnabled(false);
            int[] r = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(r[0], Math.min(r[1], 1024)));
            v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);   // (1.14.1: not by the volume)
            final int rate = v.getSamplingRate();   // (mHz)
            final int size = v.getCaptureSize();
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                public void onWaveFormDataCapture(Visualizer x, byte[] w, int sr) { }
                public void onFftDataCapture(Visualizer x, byte[] f, int sr) { fft(f, rate, size); }
            }, Math.min(Visualizer.getMaxCaptureRate(), 20000), false, true);
            v.setEnabled(true);
            vis = v; n = 0; last = 0; err = null;
            return null;
        } catch (Throwable e) {
            err = "ritmul nu se poate citi pe telefon (" + e.getClass().getSimpleName() + ")";
            return err;
        }
    }

    synchronized void stop() {
        if (vis == null) return;
        try { vis.setEnabled(false); } catch (Throwable e) { }
        try { vis.release(); } catch (Throwable e) { }
        vis = null; out = null;
    }

    /** Off when the car stopped asking (25 s). */
    synchronized void idle() { if (vis != null && System.currentTimeMillis() - asked > 25000) stop(); }

    private void fft(byte[] f, int rateMilliHz, int size) {
        double hz = rateMilliHz / 1000.0 / size;   // one bin
        int k0 = Math.max(1, (int) Math.floor(40 / hz)), k1 = Math.max(k0, (int) Math.ceil(170 / hz));
        double e = 0;
        boolean silent = true;
        for (int i = 2; i < f.length && silent; i++) if (f[i] != 0) silent = false;
        for (int k = k0; k <= k1 && 2 * k + 1 < f.length; k++) { double re = f[2 * k], im = f[2 * k + 1]; e += re * re + im * im; }
        Out o;
        boolean hit = false;
        double strength = 0;
        synchronized (this) {
            o = out;
            double avg = 0, m = Math.min(n, hist.length);
            for (int i = 0; i < m; i++) avg += hist[i];
            avg = m > 0 ? avg / m : 0;
            long now = System.currentTimeMillis();
            frames++; if (silent) zero++; if (e > top) top = e;
            // 1.14.1: relative only (the level differs from phone to phone): over its own last second by half
            if (m >= 8 && e > 4 && avg > 0 && e > avg * 1.5 && now - last > 280) {
                hit = true; last = now;
                strength = Math.max(0.2, Math.min(1, (e / Math.max(1, avg) - 1) / 2));
            }
            hist[n % hist.length] = e; n++;
        }
        if (hit && o != null) o.beat(strength);
    }
}

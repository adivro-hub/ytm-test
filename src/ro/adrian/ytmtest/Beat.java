package ro.adrian.ytmtest;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.Visualizer;

/**
 * 1.14.0: the music's beats for the car's ambient lights (Road 0.6.1+, Lights - Rhythm).
 *
 * First Android's Visualizer on the output mix (session 0: what the phone plays, before it goes to the car over
 * Bluetooth). 1.15.0: where Android gives it only silence (Samsung, Android 17: 1.14.1 in the car), the microphone:
 * what the car's speakers play, heard in the cabin. Either way only the bass's energy (about 40-170 Hz) is computed,
 * frame by frame, and thrown away; nothing is recorded, kept or sent but each beat ({"beat":{"e":0..1}}) and every
 * 3 s how much it hears. A beat: the bass over its own last second by half. On only while the car asks ({"cmd":"beat",
 * "on":true}, again every few seconds): off by itself 25 s after the last ask, and when the car goes.
 */
final class Beat {
    interface Out { void beat(double e); }

    private Visualizer vis;
    private volatile boolean micOn = false;
    private volatile String src = "mix";
    private final double[] hist = new double[48];
    private int n = 0, win = 20, loud = 0;
    private long last = 0, asked = 0;
    private Out out;
    String err = null;
    // what it hears, for the car's Rhythm tab
    private int frames = 0, zero = 0;
    private double top = 0;

    /** {frames, silent ones, the bass's top} since the last call. */
    synchronized double[] stats() { double[] r = { frames, zero, top }; frames = 0; zero = 0; top = 0; return r; }
    String source() { return src; }
    synchronized boolean on() { return vis != null || micOn; }

    /** Started (or kept on) for the car: null, else why not. */
    synchronized String start(Out o) {
        out = o; asked = System.currentTimeMillis();
        if (on()) return null;
        n = 0; last = 0; loud = 0; err = null;
        try {
            Visualizer v = new Visualizer(0);
            v.setEnabled(false);
            int[] r = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(r[0], Math.min(r[1], 1024)));
            v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            final int rate = v.getSamplingRate();   // (mHz)
            final int size = v.getCaptureSize();
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                public void onWaveFormDataCapture(Visualizer x, byte[] w, int sr) { }
                public void onFftDataCapture(Visualizer x, byte[] f, int sr) { fft(f, rate, size); }
            }, Math.min(Visualizer.getMaxCaptureRate(), 20000), false, true);
            v.setEnabled(true);
            vis = v; src = "mix"; win = 20;
            return null;
        } catch (Throwable e) {
            return mic();   // (no Visualizer at all: the microphone)
        }
    }

    synchronized void stop() {
        if (vis != null) {
            try { vis.setEnabled(false); } catch (Throwable e) { }
            try { vis.release(); } catch (Throwable e) { }
            vis = null;
        }
        micOn = false;
        out = null;
    }

    /** Off when the car stopped asking (25 s). */
    synchronized void idle() { if (on() && System.currentTimeMillis() - asked > 25000) stop(); }

    private void fft(byte[] f, int rateMilliHz, int size) {
        double hz = rateMilliHz / 1000.0 / size;   // one bin
        int k0 = Math.max(1, (int) Math.floor(40 / hz)), k1 = Math.max(k0, (int) Math.ceil(170 / hz));
        double e = 0;
        boolean silent = true;
        for (int i = 2; i < f.length && silent; i++) if (f[i] != 0) silent = false;
        for (int k = k0; k <= k1 && 2 * k + 1 < f.length; k++) { double re = f[2 * k], im = f[2 * k + 1]; e += re * re + im * im; }
        frame(e, silent);
        // 1.15.0: two seconds of nothing but zeros: Android gives the app silence; the microphone then
        boolean swap;
        synchronized (this) { swap = vis != null && n >= 40 && loud == 0; }
        if (swap) new Thread(new Runnable() { public void run() { toMic(); } }).start();
    }

    private void toMic() {
        synchronized (this) {
            if (vis == null) return;
            try { vis.setEnabled(false); } catch (Throwable e) { }
            try { vis.release(); } catch (Throwable e) { }
            vis = null;
        }
        String e = mic();
        if (e != null) err = e;
    }

    /** The microphone: 44.1 kHz mono, a low-pass at ~150 Hz, the energy of each 1024 samples (~43 a second). */
    private synchronized String mic() {
        if (micOn) return null;
        micOn = true; src = "mic"; win = 43; n = 0; loud = 0;
        new Thread(new Runnable() { public void run() {
            AudioRecord r = null;
            try {
                int sr = 44100, min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                r = new AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 8192));
                if (r.getState() != AudioRecord.STATE_INITIALIZED) { err = "microfonul nu porneste"; return; }
                r.startRecording();
                short[] b = new short[1024];
                double rc = 2 * Math.PI * 150.0 / sr, a = rc / (1 + rc), lp = 0, lp2 = 0;
                while (micOn) {
                    int k = r.read(b, 0, b.length);
                    if (k <= 0) { Thread.sleep(20); continue; }
                    double e = 0;
                    boolean silent = true;
                    for (int i = 0; i < k; i++) {
                        int x = b[i];
                        if (x != 0) silent = false;
                        lp += a * (x - lp); lp2 += a * (lp - lp2);   // (two poles: the bass)
                        e += lp2 * lp2;
                    }
                    frame(e / k / 1e4, silent);
                }
            } catch (Throwable t) {
                err = "microfonul: " + t.getClass().getSimpleName();
            } finally {
                micOn = false;
                if (r != null) { try { r.stop(); } catch (Throwable t) { } try { r.release(); } catch (Throwable t) { } }
            }
        } }).start();
        return null;
    }

    /** One frame's bass energy: a beat when over its last second by half (no more than one each 280 ms). */
    private void frame(double e, boolean silent) {
        Out o;
        boolean hit = false;
        double strength = 0;
        synchronized (this) {
            o = out;
            int m = Math.min(n, win);
            double avg = 0;
            for (int i = 1; i <= m; i++) avg += hist[(n - i + hist.length * 4) % hist.length];
            avg = m > 0 ? avg / m : 0;
            long now = System.currentTimeMillis();
            frames++; if (silent) zero++; else loud++;
            if (e > top) top = e;
            if (m >= 8 && e > 4 && avg > 0 && e > avg * 1.5 && now - last > 280) {
                hit = true; last = now;
                strength = Math.max(0.2, Math.min(1, (e / Math.max(1, avg) - 1) / 2));
            }
            hist[n % hist.length] = e; n++;
        }
        if (hit && o != null) o.beat(strength);
    }
}

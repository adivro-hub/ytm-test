package ro.adrian.ytmtest;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/**
 * The field the car asked for, written on the phone (a password masked). 1.2: or spoken: "Vorbește" puts the words in the
 * field, to be corrected, then sent. Opened from the Claude page ("say" in the intent) it is a message for Claude, which
 * the car shows in its message bar, sent from there. Nothing written here is ever logged.
 */
public class Type extends Activity {
    static volatile Type shown;
    String forId;
    boolean say;
    volatile boolean sent;   // sent: a moment for the car's next field (a user, then a password) in this same screen
    EditText field;
    TextView mic, note;
    SpeechRecognizer rec;
    boolean hearing;

    /** the car asked another field, or took this one back: the screen follows (on the UI thread) */
    static void refresh() {
        final Type t = shown;
        if (t == null || t.say) return;
        t.runOnUiThread(() -> {
            if (t.sent) return;
            Car c = Car.self;
            Car.Asked a = c == null ? null : c.asked;
            if (a == null) { Ui.toast(t, "Mașina nu mai așteaptă câmpul"); t.finish(); }
            else if (!a.id.equals(t.forId)) t.recreate();
        });
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        say = getIntent() != null && getIntent().hasExtra("say");
        boolean speak = say && "mic".equals(getIntent().getStringExtra("say"));
        Car c = Car.self;
        final Car.Asked a = say || c == null ? null : c.asked;
        if (!say && a == null) { Ui.toast(this, "Mașina nu cere nimic acum"); finish(); return; }
        if (a != null) {
            forId = a.id;
            try { getSystemService(android.app.NotificationManager.class).cancel(Car.NOTE_ASK); } catch (Exception x) { }
        }
        getWindow().setSoftInputMode((speak ? WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN : WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        android.widget.ScrollView page = new android.widget.ScrollView(this);   // (a small screen with the keyboard up)
        page.setBackgroundColor(Ui.BG);
        page.addView(view(this, say ? "Mesaj pentru Claude" : a.title, a != null && a.mask));
        setContentView(page);
        field.requestFocus();
        if (speak && b == null) mic();
    }

    LinearLayout view(Context c, String title, boolean mask) {
        LinearLayout root = Ui.box(c, true);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(c, 20), Ui.dp(c, 48), Ui.dp(c, 20), Ui.dp(c, 20));
        Ui.text(root, title, 24, Ui.TEXT, true);
        field = Ui.field(root, mask ? "Parola" : "Scrie sau apasă Vorbește", "", mask);
        field.setBackground(Ui.shape(c, Ui.CARD, 14));
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        if (!mask) {   // a message: several lines, the keyboard's own Send key kept
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            field.setHorizontallyScrolling(false);
            field.setMaxLines(8);
            field.setMinHeight(Ui.dp(c, 110));
            field.setGravity(Gravity.TOP | Gravity.START);
        }
        field.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_DONE || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) { send(); return true; }
            return false;
        });
        if (!mask) mic = Ui.button(root, "Vorbește", Ui.CLAUDE, Ui.TEXT, this::mic);
        Ui.button(root, "Trimite", Ui.BLUE, Ui.TEXT, this::send);
        Ui.button(root, "Renunță", Ui.GREY, Ui.TEXT, () -> { if (say) finish(); else done(null, true); });
        note = Ui.text(root, mask ? "Parola nu se salvează pe telefon: doar se trimite mașinii."
            : say ? "Textul apare în mașină, pe ecranul Claude, la sesiunea aleasă acolo. Îl trimiți de pe ecran." : "Textul se trimite în mașină.", 14, Ui.DIM, false);
        note.setPadding(0, Ui.dp(c, 14), 0, 0);
        return root;
    }

    // ---------------- the voice ----------------
    void mic() {
        if (hearing) { try { rec.stopListening(); } catch (Exception e) { } return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 7);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { note.setText("Telefonul nu are recunoaștere vocală."); return; }
        try { getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0); } catch (Exception e) { }
        final String before = field.getText().toString().trim();   // spoken again: added after what is there
        try {
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle b) { note.setText("Te ascult…"); }
                public void onBeginningOfSpeech() { }
                public void onRmsChanged(float v) { }
                public void onBufferReceived(byte[] b) { }
                public void onEndOfSpeech() { }
                public void onError(int e) {
                    if (!hearing) return;
                    quiet();
                    note.setText(e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "N-am auzit nimic. Mai încearcă sau scrie."
                        : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "Fără internet. Poți scrie." : "Nu pot asculta (eroare " + e + "). Poți scrie.");
                }
                public void onResults(Bundle b) { if (hearing) { put(b); quiet(); note.setText("Verifică textul, apoi apasă Trimite."); } }
                public void onPartialResults(Bundle b) { if (hearing) put(b); }
                public void onEvent(int t, Bundle b) { }
                void put(Bundle b) {
                    ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r == null || r.isEmpty() || r.get(0).isEmpty()) return;
                    field.setText(before.isEmpty() ? r.get(0) : before + " " + r.get(0));
                    field.setSelection(field.length());
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, getSharedPreferences("ytm", 0).getString("lang", "ro-RO"));
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
            hearing = true;
            mic.setText("Gata");
            rec.startListening(i);
        } catch (Exception e) { quiet(); note.setText("Nu pot asculta. Poți scrie."); }
    }

    void quiet() {
        hearing = false;
        if (rec != null) { try { rec.destroy(); } catch (Exception e) { } rec = null; }
        if (mic != null) mic.setText("Vorbește");
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != 7) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) mic();
        else note.setText("Fără acces la microfon poți doar să scrii.");
    }

    // ---------------- sent ----------------
    void send() {
        String t = field.getText().toString();
        quiet();
        if (!say) { done(t, false); return; }
        if (t.trim().isEmpty()) { note.setText("Scrie sau spune mesajul întâi."); return; }
        if (Car.self == null || !Car.self.sendSay(t.trim())) { note.setText("Mașina nu e conectată la Road. Textul a rămas aici."); return; }
        Ui.toast(this, "E pe ecranul mașinii: apasă Trimite acolo");
        finish();
    }

    void done(String text, boolean cancel) {
        Car c = Car.self;
        boolean ok = c != null && c.typed(forId, text == null ? "" : text, cancel);
        if (!cancel) Ui.toast(this, ok ? "Trimis la mașină" : "Mașina nu e conectată");
        if (cancel || !ok) { finish(); return; }
        sent = true;
        getWindow().getDecorView().postDelayed(() -> {
            Car c2 = Car.self;
            Car.Asked a = c2 == null ? null : c2.asked;
            if (a != null && !a.id.equals(forId)) { sent = false; recreate(); } else finish();
        }, 900);
    }

    @Override protected void onResume() { super.onResume(); shown = this; }
    @Override protected void onPause() { if (shown == this) shown = null; quiet(); super.onPause(); }
}

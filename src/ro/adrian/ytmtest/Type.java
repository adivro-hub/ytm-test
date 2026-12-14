package ro.adrian.ytmtest;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 1.0.2: the field the car asked for, written on the phone (a password masked); Trimite / Renunta. Never logged. */
public class Type extends Activity {
    static volatile Type shown;
    String forId;
    volatile boolean sent;   // sent: a moment for the car's next field (a user, then a password) in this same screen

    /** the car asked another field, or took this one back: the screen follows (on the UI thread) */
    static void refresh() {
        final Type t = shown;
        if (t == null) return;
        t.runOnUiThread(new Runnable() { public void run() {
            if (t.sent) return;
            Car c = Car.self;
            Car.Asked a = c == null ? null : c.asked;
            if (a == null) { Toast.makeText(t, "Masina nu mai asteapta campul", Toast.LENGTH_SHORT).show(); t.finish(); }
            else if (!a.id.equals(t.forId)) t.recreate();
        } });
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Car c = Car.self;
        final Car.Asked a = c == null ? null : c.asked;
        if (a == null) { Toast.makeText(this, "Masina nu cere nimic acum", Toast.LENGTH_SHORT).show(); finish(); return; }
        forId = a.id;
        try { getSystemService(android.app.NotificationManager.class).cancel(Car.NOTE_ASK); } catch (Exception x) { }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 96, 48, 48);
        TextView h = new TextView(this);
        h.setText("Masina cere: " + a.title);
        h.setTextSize(22);
        root.addView(h);
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(a.mask ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
            : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_SEND);
        root.addView(e);
        LinearLayout row = new LinearLayout(this);
        Button send = new Button(this), no = new Button(this);
        send.setText("Trimite");
        no.setText("Renunta");
        row.addView(send);
        row.addView(no);
        root.addView(row);
        TextView note = new TextView(this);
        note.setText(a.mask ? "Parola nu se salveaza pe telefon si nu apare in jurnal: doar se trimite masinii." : "Textul apare in campul din masina.");
        note.setPadding(0, 24, 0, 0);
        root.addView(note);
        setContentView(root);
        e.requestFocus();
        final Runnable go = new Runnable() { public void run() { done(e.getText().toString(), false); } };
        send.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go.run(); } });
        no.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { done(null, true); } });
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                if (id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_DONE || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) { go.run(); return true; }
                return false;
            }
        });
    }

    void done(String text, boolean cancel) {
        Car c = Car.self;
        boolean ok = c != null && c.typed(forId, text == null ? "" : text, cancel);
        if (!cancel) Toast.makeText(this, ok ? "Trimis la masina" : "Masina nu e conectata", Toast.LENGTH_SHORT).show();
        if (cancel || !ok) { finish(); return; }
        sent = true;
        getWindow().getDecorView().postDelayed(new Runnable() { public void run() {
            Car c2 = Car.self;
            Car.Asked a = c2 == null ? null : c2.asked;
            if (a != null && !a.id.equals(forId)) { sent = false; recreate(); } else finish();
        } }, 900);
    }

    @Override protected void onResume() { super.onResume(); shown = this; }
    @Override protected void onPause() { if (shown == this) shown = null; super.onPause(); }
}

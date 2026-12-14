package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;

/** 0.3.2: the launcher. Shows the last crash (if any) with a copy button, else opens Main. */
public class Start extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final File f = new File(getFilesDir(), "crash.txt");
        String crash = null;
        if (f.exists()) {
            try {
                FileInputStream in = new FileInputStream(f);
                byte[] buf = new byte[(int) f.length()];
                int n = 0;
                while (n < buf.length) { int r = in.read(buf, n, buf.length - n); if (r < 0) break; n += r; }
                in.close();
                crash = new String(buf, 0, n, "UTF-8");
            } catch (Exception e) { crash = "crash.txt necitit: " + e; }
        }
        if (crash == null) { startActivity(new Intent(this, Main.class)); finish(); return; }
        final String text = crash;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 48, 24, 24);
        Button copy = new Button(this);
        copy.setText("Copiaza eroarea");
        copy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("YTM test crash", text));
            Toast.makeText(Start.this, "Copiat", Toast.LENGTH_SHORT).show();
        } });
        root.addView(copy);
        Button again = new Button(this);
        again.setText("Sterge si incearca din nou");
        again.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            f.delete(); startActivity(new Intent(Start.this, Main.class)); finish();
        } });
        root.addView(again);
        TextView t = new TextView(this);
        t.setTextSize(11);
        t.setTextIsSelectable(true);
        t.setText(text);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }
}

package ro.adrian.ytmtest;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 1.1: the parts the screens are made of (Figma "Road telefon 1.1"): cards, rows, buttons, icons, the bottom sheet. */
class Ui {
    static final int BG = 0xff0f131a, CARD = 0xff1a2029, SHEET = 0xff242c38, TEXT = 0xfff4f7fb, DIM = 0xff9aa4b2, LINE = 0xff2a313c,
        BLUE = 0xff2f7fe0, LIGHT = 0xff4fa3ff, GREY = 0xff353f4d, GREEN = 0xff2bd46a, AMBER = 0xffffb020, RED = 0xffff6b6b, CLAUDE = 0xffd97757;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable shape(Context c, int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, r));
        return g;
    }

    static RippleDrawable tappable(Context c, int color, float r) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x30ffffff), shape(c, color, r), shape(c, Color.WHITE, r));
    }

    static LinearLayout box(Context c, boolean vertical) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        return l;
    }

    static TextView text(LinearLayout p, String s, float size, int color, boolean bold) {
        TextView t = new TextView(p.getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.addView(t);
        return t;
    }

    static LinearLayout.LayoutParams full(Context c, float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, top);
        return lp;
    }

    static LinearLayout card(LinearLayout root, int color, float pad) {
        Context c = root.getContext();
        LinearLayout l = box(c, true);
        l.setBackground(shape(c, color, 20));
        l.setClipToOutline(true);
        int p = dp(c, pad);
        l.setPadding(p, p, p, p);
        root.addView(l, full(c, 14));
        return l;
    }

    /** A row of a list: icon, name, a line under it; `end` (a switch) or an arrow. Gives back the line under the name. */
    static TextView row(LinearLayout card, String icon, int color, String name, String sub, View end, final Runnable tap) {
        Context c = card.getContext();
        if (card.getChildCount() > 0) {
            View l = new View(c);
            l.setBackgroundColor(LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 1)));
            lp.leftMargin = dp(c, 70);
            card.addView(l, lp);
        }
        LinearLayout r = box(c, false);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 68));
        r.setPadding(dp(c, 16), dp(c, 12), dp(c, 14), dp(c, 12));
        Icon i = new Icon(c, icon, Color.WHITE);
        i.setBackground(shape(c, color, 12));
        int p = dp(c, 8);
        i.setPadding(p, p, p, p);
        r.addView(i, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        LinearLayout col = box(c, true);
        col.setPadding(dp(c, 14), 0, dp(c, 8), 0);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        text(col, name, 16, TEXT, true);
        TextView s = text(col, sub, 13, DIM, false);
        if (end != null) r.addView(end);
        else if (tap != null) r.addView(new Icon(c, "chev", DIM), new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
        if (tap != null) {
            r.setBackground(tappable(c, 0, 0));
            r.setOnClickListener(v -> tap.run());
        }
        card.addView(r);
        return s;
    }

    static TextView button(LinearLayout p, String label, int color, int ink, final Runnable run) {
        Context c = p.getContext();
        TextView b = text(p, label, 15, ink, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 50));
        b.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        b.setBackground(tappable(c, color, 25));
        b.setOnClickListener(v -> run.run());
        b.setLayoutParams(full(c, 12));
        return b;
    }

    /** The switch of the design: 46 x 26, blue when on. */
    static android.widget.Switch toggle(Context c) {
        android.widget.Switch s = new android.widget.Switch(c);
        GradientDrawable on = shape(c, LIGHT, 13), off = shape(c, 0xff3a4350, 13), dot = shape(c, Color.WHITE, 10);
        on.setSize(dp(c, 46), dp(c, 26));
        off.setSize(dp(c, 46), dp(c, 26));
        dot.setSize(dp(c, 20), dp(c, 20));
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
        track.addState(new int[] { android.R.attr.state_checked }, on);
        track.addState(new int[0], off);
        s.setTrackDrawable(track);
        s.setThumbDrawable(new android.graphics.drawable.InsetDrawable(dot, dp(c, 3)));
        s.setSwitchMinWidth(dp(c, 46));
        return s;
    }

    static EditText field(LinearLayout p, String hint, String val, boolean secret) {
        Context c = p.getContext();
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        e.setText(val);
        e.setBackground(shape(c, BG, 14));
        int h = dp(c, 16), v = dp(c, 14);
        e.setPadding(h, v, h, v);
        p.addView(e, full(c, 12));
        return e;
    }

    interface Fill { void add(LinearLayout body, Dialog d); }

    /** The bottom sheet: a title, a text, then what `fill` adds. */
    static Dialog sheet(Activity a, String title, String help, Fill fill) {
        Dialog d = new Dialog(a, android.R.style.Theme_Material_NoActionBar);
        LinearLayout b = sheetBody(a, title, help);
        fill.add(b, d);
        d.setContentView(b, new ViewGroup.LayoutParams(-1, -2));
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.6f);
        w.setNavigationBarColor(SHEET);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setCanceledOnTouchOutside(true);
        d.show();
        return d;
    }

    static LinearLayout sheetBody(Context a, String title, String help) {
        LinearLayout b = box(a, true);
        GradientDrawable g = new GradientDrawable();
        float r = dp(a, 28);
        g.setColor(SHEET);
        g.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        b.setBackground(g);
        b.setPadding(dp(a, 24), dp(a, 10), dp(a, 24), dp(a, 24));
        View bar = new View(a);
        bar.setBackground(shape(a, 0xff5a6575, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(a, 40), dp(a, 4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(a, 18);
        b.addView(bar, lp);
        text(b, title, 20, TEXT, true);
        if (help != null) text(b, help, 14, DIM, false).setPadding(0, dp(a, 8), 0, dp(a, 4));
        return b;
    }

    static String clipboard(Context c) {
        ClipData d = ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        CharSequence s = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(c);
        return s == null ? "" : s.toString().trim();
    }

    static void copy(Context c, String s) {
        ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Road", s));
        toast(c, "Copiat");
    }

    static void toast(Context c, String s) { android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_LONG).show(); }

    static void openApp(Context c, String pkg, String name) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { toast(c, name + " nu e instalat"); return; }
        c.startActivity(i);
    }

    /** The icons, drawn on a 24 x 24 grid (the app has no resource files). */
    static class Icon extends View {
        final String k;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context c, String kind, int color) {
            super(c);
            k = kind;
            p.setColor(color);
            p.setStrokeWidth(2);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        void line(Canvas c, float... a) {
            Path t = new Path();
            t.moveTo(a[0], a[1]);
            for (int i = 2; i < a.length; i += 2) t.lineTo(a[i], a[i + 1]);
            c.drawPath(t, p);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth() - getPaddingLeft() - getPaddingRight();
            c.translate(getPaddingLeft(), getPaddingTop());
            c.scale(w / 24, w / 24);
            p.setStyle(Paint.Style.STROKE);
            switch (k) {
                case "music": line(c, 9, 18, 9, 5, 20, 3, 20, 16); c.drawCircle(6, 18, 3, p); c.drawCircle(17, 16, 3, p); break;
                case "video": {
                    c.drawRoundRect(3, 5, 21, 19, 3, 3, p);
                    p.setStyle(Paint.Style.FILL);
                    Path t = new Path(); t.moveTo(10, 9); t.lineTo(15, 12); t.lineTo(10, 15); t.close();
                    c.drawPath(t, p);
                    break;
                }
                case "claude": line(c, 12, 3, 12, 21); line(c, 3, 12, 21, 12); line(c, 5.6f, 5.6f, 18.4f, 18.4f); line(c, 18.4f, 5.6f, 5.6f, 18.4f); break;
                case "bulb": c.drawArc(6, 3, 18, 15, 130, 280, false, p); line(c, 9, 14, 9, 17, 15, 17, 15, 14); line(c, 10, 21, 14, 21); break;
                case "pc": c.drawRoundRect(3, 4, 21, 16, 2, 2, p); line(c, 8, 20, 16, 20); line(c, 12, 16, 12, 20); break;
                case "person": c.drawCircle(12, 8, 4, p); c.drawArc(4, 14, 20, 28, 180, 180, false, p); break;
                case "plus": line(c, 12, 5, 12, 19); line(c, 5, 12, 19, 12); break;
                case "mic": c.drawRoundRect(9, 3, 15, 14, 3, 3, p); c.drawArc(5, 4, 19, 18, 0, 180, false, p); line(c, 12, 18, 12, 21); break;
                case "log": line(c, 5, 6, 19, 6); line(c, 5, 12, 19, 12); line(c, 5, 18, 14, 18); break;
                case "car": line(c, 3, 17, 3, 12, 6, 6, 18, 6, 21, 12, 21, 17, 3, 17); line(c, 3, 12, 21, 12); break;
                case "chev": line(c, 9, 6, 15, 12, 9, 18); break;
                case "back": line(c, 15, 5, 8, 12, 15, 19); break;
                default: p.setStyle(Paint.Style.FILL); c.drawCircle(5, 12, 1.7f, p); c.drawCircle(12, 12, 1.7f, p); c.drawCircle(19, 12, 1.7f, p);
            }
        }
    }
}

package cv.todaysign.vpn;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Design-2 styled dialog (off-white sheet, black pill primary button)
 *  replacing default system AlertDialogs. Builder API mirrors the subset
 *  of AlertDialog.Builder this app uses. */
public class AppDialog extends Dialog {
    public static final int BUTTON_POSITIVE = -1;
    public static final int BUTTON_NEGATIVE = -2;
    public static final int BUTTON_NEUTRAL = -3;

    static final int SHEET = 0xFFF5F2EC, INK = 0xFF141414, MUTED = 0xFF6E6A61,
            BORDER = 0xFFE3DDD2, CARD = 0xFFFFFFFF;

    private final Builder b;
    private Button posBtn, negBtn, neuBtn;

    private AppDialog(Builder b) {
        super(b.ctx);
        this.b = b;
    }

    public Button getButton(int which) {
        if (which == BUTTON_POSITIVE) return posBtn;
        if (which == BUTTON_NEGATIVE) return negBtn;
        return neuBtn;
    }

    private int dp(float v) {
        return (int) (v * getContext().getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable round(int color, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private void styleInputs(View v) {
        if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setBackground(round(CARD, 14, BORDER));
            e.setTextColor(INK);
            e.setHintTextColor(0xFFA39C8E);
            e.setTextSize(15);
            int p = dp(14);
            e.setPadding(p, dp(12), p, dp(12));
            ViewGroup.LayoutParams lp = e.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).bottomMargin = dp(10);
                e.setLayoutParams(lp);
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) styleInputs(g.getChildAt(i));
        }
    }

    private Button makeButton(CharSequence label, boolean primary,
                              final DialogInterface.OnClickListener listener, final int which) {
        Button btn = new Button(getContext());
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(primary ? Color.WHITE : INK);
        btn.setBackground(round(primary ? INK : CARD, 999, primary ? 0 : BORDER));
        btn.setPadding(dp(18), dp(12), dp(18), dp(12));
        btn.setMinHeight(dp(50));
        btn.setOnClickListener(v -> {
            if (listener != null) listener.onClick(this, which);
            dismiss();
        });
        return btn;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(getContext());
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(SHEET, 28, 0));
        sheet.setPadding(dp(22), dp(20), dp(22), dp(18));

        if (b.title != null) {
            TextView t = new TextView(getContext());
            t.setText(b.title);
            t.setTextSize(19);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextColor(INK);
            t.setPadding(0, 0, 0, dp(6));
            sheet.addView(t);
        }
        ScrollView scroll = new ScrollView(getContext());
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        if (b.message != null) {
            TextView m = new TextView(getContext());
            m.setText(b.message);
            m.setTextSize(15);
            m.setTextColor(MUTED);
            m.setLineSpacing(0, 1.25f);
            m.setPadding(0, dp(2), 0, dp(10));
            body.addView(m);
        }
        if (b.view != null) {
            styleInputs(b.view);
            body.addView(b.view);
        }
        if (b.items != null) {
            for (int i = 0; i < b.items.length; i++) {
                final int idx = i;
                TextView row = new TextView(getContext());
                String label = b.items[i];
                if (b.singleChoice) label = (idx == b.checkedItem ? "●  " : "○  ") + label;
                row.setText(label);
                row.setTextSize(16);
                row.setTextColor(INK);
                row.setBackground(round(CARD, 14, BORDER));
                row.setPadding(dp(16), dp(14), dp(16), dp(14));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(8);
                row.setLayoutParams(lp);
                row.setOnClickListener(v -> {
                    if (b.itemsListener != null) b.itemsListener.onClick(this, idx);
                    dismiss();
                });
                body.addView(row);
            }
        }
        scroll.addView(body);
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, dp(14), 0, 0);
        if (b.neuLabel != null) {
            neuBtn = makeButton(b.neuLabel, false, b.neuListener, BUTTON_NEUTRAL);
            buttons.addView(neuBtn);
            space(buttons);
        }
        if (b.negLabel != null) {
            negBtn = makeButton(b.negLabel, false, b.negListener, BUTTON_NEGATIVE);
            buttons.addView(negBtn);
            space(buttons);
        }
        if (b.posLabel != null) {
            posBtn = makeButton(b.posLabel, true, b.posListener, BUTTON_POSITIVE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            posBtn.setLayoutParams(lp);
            buttons.addView(posBtn);
        }
        if (buttons.getChildCount() > 0) sheet.addView(buttons);

        setContentView(sheet);
        setCancelable(b.cancelable);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams p = w.getAttributes();
            p.width = (int) (getContext().getResources().getDisplayMetrics().widthPixels * 0.92);
            p.gravity = Gravity.BOTTOM;
            p.y = dp(14);
            w.setAttributes(p);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void space(LinearLayout parent) {
        View s = new View(getContext());
        s.setLayoutParams(new LinearLayout.LayoutParams(dp(10), 1));
        parent.addView(s);
    }

    public static class Builder {
        final Context ctx;
        CharSequence title, message;
        View view;
        String[] items;
        DialogInterface.OnClickListener itemsListener;
        boolean singleChoice;
        int checkedItem = -1;
        CharSequence posLabel, negLabel, neuLabel;
        DialogInterface.OnClickListener posListener, negListener, neuListener;
        boolean cancelable = true;

        public Builder(Context ctx) { this.ctx = ctx; }
        public Builder setTitle(CharSequence t) { title = t; return this; }
        public Builder setMessage(CharSequence m) { message = m; return this; }
        public Builder setView(View v) { view = v; return this; }
        public Builder setCancelable(boolean c) { cancelable = c; return this; }
        public Builder setItems(CharSequence[] it, DialogInterface.OnClickListener l) {
            items = new String[it.length];
            for (int i = 0; i < it.length; i++) items[i] = String.valueOf(it[i]);
            itemsListener = l;
            return this;
        }
        public Builder setSingleChoiceItems(CharSequence[] it, int checked,
                                            DialogInterface.OnClickListener l) {
            setItems(it, l);
            singleChoice = true;
            checkedItem = checked;
            return this;
        }
        public Builder setPositiveButton(CharSequence label, DialogInterface.OnClickListener l) {
            posLabel = label; posListener = l; return this;
        }
        public Builder setNegativeButton(CharSequence label, DialogInterface.OnClickListener l) {
            negLabel = label; negListener = l; return this;
        }
        public Builder setNeutralButton(CharSequence label, DialogInterface.OnClickListener l) {
            neuLabel = label; neuListener = l; return this;
        }
        public AppDialog create() { return new AppDialog(this); }
        public AppDialog show() {
            AppDialog d = create();
            d.show();
            return d;
        }
    }
}

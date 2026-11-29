package com.sakib.portebo.ui;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.message.MessageManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.List;

public class NotificationsActivity extends PaletteActivity {
    private int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(@Nullable Bundle b) {
        super.onCreate(b);
        MessageManager.markAllAsRead(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg_app));
        root.setPadding(dp(16), dp(12), dp(16), dp(16));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(30f);
        back.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(44)));

        TextView title = new TextView(this);
        title.setText(LanguageManager.text(this, "Notifications", "নোটিফিকেশন"));
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(19f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        List<MessageManager.MessageItem> items = MessageManager.getHistory(this);
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(LanguageManager.text(this, "No notifications yet.", "এখন কোনো নোটিফিকেশন নেই।"));
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setGravity(Gravity.CENTER);
            list.addView(empty, new LinearLayout.LayoutParams(-1, dp(220)));
        } else {
            for (MessageManager.MessageItem item : items) {
                list.addView(card(item));
            }
        }
        setContentView(root);
    }

    private boolean isUpdate(String id) {
        return id != null && id.startsWith("release_");
    }

    private String version(String id) {
        if (id == null) return "";
        String s = id.startsWith("release_") ? id.substring(8) : id;
        return s.startsWith("v") || s.startsWith("V") ? s : "v" + s;
    }

    private int compare(String a, String b) {
        try {
            String[] x = a.replaceFirst("^[vV]", "").split("\\.");
            String[] y = b.replaceFirst("^[vV]", "").split("\\.");
            for (int i = 0; i < Math.max(x.length, y.length); i++) {
                int q = i < x.length ? Integer.parseInt(x[i]) : 0;
                int r = i < y.length ? Integer.parseInt(y[i]) : 0;
                if (q != r) return q > r ? 1 : -1;
            }
            return 0;
        } catch (Exception e) {
            return a.compareTo(b);
        }
    }

    private View card(MessageManager.MessageItem item) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.bottomMargin = dp(10);
        card.setLayoutParams(cp);
        card.setRadius(dp(20));
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ContextCompat.getColor(this, R.color.border_card));
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.bg_card));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.addView(box);

        boolean release = isUpdate(item.id);
        TextView time = new TextView(this);
        time.setText(BengaliDateFormat.format(this, item.date));
        time.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        time.setTextSize(11f);
        box.addView(time);

        TextView heading = new TextView(this);
        heading.setText(release
                ? LanguageManager.text(this, "New version available", "নতুন Version পাওয়া গেছে")
                : item.title);
        heading.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        heading.setTextSize(15f);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(6);
        box.addView(heading, hp);

        if (release) {
            TextView ver = new TextView(this);
            ver.setText(version(item.id));
            ver.setTextColor(ThemePaletteManager.resolvePrimaryColor(this));
            ver.setTextSize(12f);
            ver.setTypeface(null, android.graphics.Typeface.BOLD);
            box.addView(ver);

            TextView details = new TextView(this);
            details.setVisibility(View.GONE);
            details.setText(LanguageManager.text(
                    this,
                    "Running version: " + UpdateManager.getCurrentVersionName(this)
                            + "\nNew version: " + version(item.id)
                            + "\nRelease notes: " + item.content,
                    "বর্তমান Version: " + UpdateManager.getCurrentVersionName(this)
                            + "\nনতুন Version: " + version(item.id)
                            + "\nনতুন কী কী আছে: " + item.content
            ));
            details.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            details.setTextSize(12f);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
            dLp.topMargin = dp(8);
            box.addView(details, dLp);
            card.setOnClickListener(v -> details.setVisibility(details.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));

            MaterialButton action = new MaterialButton(this);
            boolean newer = compare(version(item.id), UpdateManager.getCurrentVersionName(this)) > 0;
            action.setAllCaps(false);
            action.setTextSize(12f);
            action.setText(newer
                    ? LanguageManager.text(this, "Update", "Update করো")
                    : LanguageManager.text(this, "Updated ✓", "আপডেট করা ✓"));
            action.setEnabled(newer);
            if (newer) {
                ThemePaletteManager.applyAccentBackground(action, 12);
                action.setTextColor(0xFFFFFFFF);
            } else {
                ThemePaletteManager.applyNeutralOutline(action, 12);
                action.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            }
            action.setOnClickListener(v ->
                    UpdateManager.downloadAndInstall(this, null, (ok, msg, url) ->
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show())
            );
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, dp(38));
            aLp.topMargin = dp(10);
            box.addView(action, aLp);
        } else {
            TextView body = new TextView(this);
            body.setText(item.content);
            body.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            body.setTextSize(13f);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = dp(6);
            box.addView(body, bp);
        }
        return card;
    }
}
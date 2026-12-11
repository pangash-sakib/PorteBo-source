package com.sakib.portebo.ui;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.lang.ref.WeakReference;
import java.util.List;

public class NotificationsActivity extends PaletteActivity {
    private static final long PROGRESS_ANIM_MS = 220L;
    private ProgressBar activeProgressBar;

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
        AnimUtils.attachPress(back);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(44)));

        TextView title = new TextView(this);
        title.setText(LanguageManager.text(this, "Notifications", "নোটিফিকেশন"));
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(19f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView bellIcon = new ImageView(this);
        bellIcon.setImageResource(R.drawable.ic_notification_bell);
        bellIcon.setColorFilter(ContextCompat.getColor(this, R.color.text_primary));
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        bellLp.setMarginEnd(dp(4));
        top.addView(bellIcon, bellLp);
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
            if (b == null) {
                AnimUtils.staggerListItem(empty, 0);
            }
        } else {
            for (int i = 0; i < items.size(); i++) {
                View cardView = card(items.get(i), list);
                list.addView(cardView);
                if (b == null) {
                    AnimUtils.staggerListItem(cardView, i);
                }
            }
        }
        setContentView(root);
        if (b == null && MessageManager.hasNewReleaseItem(this)) {
            bellIcon.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    AnimUtils.swingBell(bellIcon);
                }
            });
        }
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

    private View card(MessageManager.MessageItem item, LinearLayout listContainer) {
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
            AnimUtils.attachPress(card);
            card.setOnClickListener(v -> {
                boolean show = details.getVisibility() != View.VISIBLE;
                AnimUtils.setSectionExpanded(listContainer, details, null, show, true);
            });

            TextView statusText = new TextView(this);
            statusText.setVisibility(View.GONE);
            statusText.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            statusText.setTextSize(12f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = dp(8);
            box.addView(statusText, sLp);

            ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progressBar.setVisibility(View.GONE);
            progressBar.setMax(100);
            progressBar.setProgress(0);
            int accent = ThemePaletteManager.resolvePrimaryColor(this);
            progressBar.setProgressTintList(ColorStateList.valueOf(accent));
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(accent));
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, dp(8));
            pbLp.topMargin = dp(6);
            box.addView(progressBar, pbLp);

            LinearLayout buttonsRow = new LinearLayout(this);
            buttonsRow.setOrientation(LinearLayout.HORIZONTAL);
            buttonsRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
            rowLp.topMargin = dp(10);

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
            action.setOnClickListener(v -> {
                boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(this));
                action.setEnabled(false);
                action.setText(bn ? "ডাউনলোড হচ্ছে…" : "Downloading…");
                statusText.setVisibility(View.VISIBLE);
                statusText.setText(bn ? "ডাউনলোড শুরু হচ্ছে…" : "Starting download…");
                AnimUtils.cancelProgressAnimation(activeProgressBar);
                activeProgressBar = progressBar;
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setIndeterminate(true);
                final WeakReference<NotificationsActivity> actRef = new WeakReference<>(this);
                final WeakReference<TextView> statusRef = new WeakReference<>(statusText);
                final WeakReference<ProgressBar> pbRef = new WeakReference<>(progressBar);
                final WeakReference<MaterialButton> actionRef = new WeakReference<>(action);
                UpdateManager.downloadAndInstall(
                        this,
                        null,
                        (percent, stage, eta) -> {
                            NotificationsActivity act = actRef.get();
                            TextView st = statusRef.get();
                            ProgressBar bar = pbRef.get();
                            if (act == null || act.isFinishing() || act.isDestroyed() || st == null || bar == null) {
                                return;
                            }
                            String statusLine = (eta != null && !eta.trim().isEmpty())
                                    ? (stage + " · " + eta)
                                    : stage;
                            st.setText(statusLine);
                            if (percent > 0) {
                                if (bar.isIndeterminate()) {
                                    bar.setIndeterminate(false);
                                    bar.setMax(100);
                                    bar.setProgress(0);
                                }
                                AnimUtils.animateProgress(bar, Math.min(100, percent), PROGRESS_ANIM_MS, true);
                            } else {
                                AnimUtils.cancelProgressAnimation(bar);
                                bar.setIndeterminate(true);
                            }
                        },
                        (ok, msg, url) -> {
                            NotificationsActivity act = actRef.get();
                            TextView st = statusRef.get();
                            ProgressBar bar = pbRef.get();
                            MaterialButton btn = actionRef.get();
                            if (act == null || act.isFinishing() || act.isDestroyed()) {
                                return;
                            }
                            if (ok) {
                                if (bar != null) {
                                    if (bar.isIndeterminate()) {
                                        bar.setIndeterminate(false);
                                        bar.setMax(100);
                                        bar.setProgress(0);
                                    }
                                    AnimUtils.animateProgress(bar, 100, PROGRESS_ANIM_MS, true);
                                }
                                if (st != null) {
                                    st.setText(msg);
                                }
                                if (btn != null) {
                                    btn.setEnabled(true);
                                    btn.setText(LanguageManager.text(act, "Update", "Update করো"));
                                }
                            } else {
                                if (btn != null) {
                                    btn.setEnabled(true);
                                    btn.setText(bn ? "আবার চেষ্টা করো" : "Try again");
                                }
                                if (bar != null) {
                                    AnimUtils.cancelProgressAnimation(bar);
                                    bar.setVisibility(View.GONE);
                                }
                                if (st != null) {
                                    st.setText(msg);
                                }
                            }
                            Toast.makeText(act.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
                        }
                );
            });
            buttonsRow.addView(action, new LinearLayout.LayoutParams(-2, dp(38)));

            MaterialButton openRelease = new MaterialButton(this);
            openRelease.setAllCaps(false);
            openRelease.setTextSize(12f);
            openRelease.setText(getString(R.string.btn_open_release_page));
            ThemePaletteManager.applyNeutralOutline(openRelease, 12);
            openRelease.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            AnimUtils.attachPress(action, openRelease);
            openRelease.setOnClickListener(v -> UpdateManager.openReleasePage(this));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, dp(38));
            rLp.setMarginStart(dp(8));
            buttonsRow.addView(openRelease, rLp);

            box.addView(buttonsRow, rowLp);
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

    @Override
    protected void onDestroy() {
        AnimUtils.cancelProgressAnimation(activeProgressBar);
        activeProgressBar = null;
        super.onDestroy();
    }
}
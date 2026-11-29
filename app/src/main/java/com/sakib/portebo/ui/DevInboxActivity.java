package com.sakib.portebo.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.sakib.portebo.R;
import com.sakib.portebo.message.MessageManager;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DevInboxActivity extends PaletteActivity {
    private LinearLayout list;
    private ProgressBar progress;
    private TextView error;
    private String token, filter = "All";
    private int page = 0;
    private List<MessageManager.MessageItem> all = new ArrayList<>();
    private final List<TextView> filterButtons = new ArrayList<>();
    private MaterialButton older, newer;

    private int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(@Nullable Bundle b) {
        super.onCreate(b);
        token = getSharedPreferences("dev_auth", MODE_PRIVATE).getString("id_token", "");
        build();
        load();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(14));
        root.setBackgroundColor(ContextCompat.getColor(this, R.color.bg_app));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(30f);
        back.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(44)));

        TextView title = new TextView(this);
        title.setText(LanguageManager.text(this, "Developer Inbox", "Developer ইনবক্স"));
        title.setTextSize(18f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        MaterialButton refresh = new MaterialButton(this);
        refresh.setText("Refresh");
        refresh.setAllCaps(false);
        refresh.setTextColor(0xFFFFFFFF);
        refresh.setTextSize(12f);
        ThemePaletteManager.applyAccentBackground(refresh, 10);
        refresh.setOnClickListener(v -> load());
        top.addView(refresh, new LinearLayout.LayoutParams(-2, dp(38)));
        root.addView(top);

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(-1, -2);
        crp.topMargin = dp(10);
        crp.bottomMargin = dp(8);
        String[] names = {"All", "Feedback", "Suggestion", "Issue"};
        filterButtons.clear();
        for (String name : names) {
            TextView pill = new TextView(this);
            pill.setText(name);
            pill.setTag(name);
            pill.setTextSize(11f);
            pill.setTypeface(null, android.graphics.Typeface.BOLD);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, dp(32));
            pp.setMarginEnd(dp(6));
            pill.setOnClickListener(v -> {
                filter = name;
                page = 0;
                styleFilterChips();
                render();
            });
            filterButtons.add(pill);
            chipRow.addView(pill, pp);
        }
        styleFilterChips();
        root.addView(chipRow, crp);

        progress = new ProgressBar(this);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.gravity = Gravity.CENTER;
        root.addView(progress, pp);

        error = new TextView(this);
        error.setGravity(Gravity.CENTER);
        error.setTextColor(ContextCompat.getColor(this, R.color.tier_blacklist));
        root.addView(error, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout pages = new LinearLayout(this);
        pages.setGravity(Gravity.CENTER);
        newer = new MaterialButton(this);
        newer.setText(LanguageManager.text(this, "Newer", "নতুন"));
        newer.setAllCaps(false);
        ThemePaletteManager.applyNeutralOutline(newer, 12);
        older = new MaterialButton(this);
        older.setText(LanguageManager.text(this, "Older", "পুরনো"));
        older.setAllCaps(false);
        ThemePaletteManager.applyNeutralOutline(older, 12);
        older.setOnClickListener(v -> { page++; render(); });
        newer.setOnClickListener(v -> { if (page > 0) page--; render(); });

        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, dp(40));
        np.setMarginEnd(dp(8));
        pages.addView(newer, np);
        pages.addView(older, new LinearLayout.LayoutParams(-2, dp(40)));
        root.addView(pages);

        setContentView(root);
    }

    private void styleFilterChips() {
        int secondary = ContextCompat.getColor(this, R.color.text_secondary);
        for (TextView pill : filterButtons) {
            boolean active = filter.equals(pill.getTag());
            if (active) {
                ThemePaletteManager.applyAccentBackground(pill, 16);
                pill.setTextColor(0xFFFFFFFF);
            } else {
                pill.setBackgroundResource(R.drawable.bg_card_dark);
                pill.setTextColor(secondary);
            }
        }
    }

    private void load() {
        if (token.isEmpty()) {
            error.setText(LanguageManager.text(this, "Please sign in again.", "আবার লগইন করো।"));
            progress.setVisibility(View.GONE);
            return;
        }
        progress.setVisibility(View.VISIBLE);
        error.setText("");
        MessageManager.getDeveloperInboxAsync(this, (items, code, offline) -> {
            progress.setVisibility(View.GONE);
            if (isFinishing()) return;
            if (code != 200) {
                error.setText(offline
                        ? LanguageManager.text(this, "No internet connection.", "ইন্টারনেট সংযোগ নেই।")
                        : code == 401
                        ? LanguageManager.text(this, "Developer session expired. Log out and sign in again from Settings.", "Developer লগইন মেয়াদ শেষ। Settings থেকে logout করে আবার login করো।")
                        : LanguageManager.text(this, "Could not load inbox (code " + (code == 0 ? "?" : code) + ").", "ইনবক্স লোড হয়নি (কোড " + (code == 0 ? "?" : code) + ")।"));
                all.clear();
            } else {
                token = getSharedPreferences("dev_auth", MODE_PRIVATE).getString("id_token", token);
                all = items;
                page = 0;
            }
            render();
        });
    }

    private List<MessageManager.MessageItem> filtered() {
        List<MessageManager.MessageItem> out = new ArrayList<>();
        for (MessageManager.MessageItem x : all) {
            if ("All".equals(filter) || filter.equalsIgnoreCase(x.category)) out.add(x);
        }
        return out;
    }

    private void render() {
        list.removeAllViews();
        List<MessageManager.MessageItem> data = filtered();
        int begin = Math.min(page * 10, data.size());
        int end = Math.min(begin + 10, data.size());
        for (int i = begin; i < end; i++) {
            list.addView(messageCard(data.get(i)));
        }
        if (data.isEmpty() && error.getText().length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(LanguageManager.text(this, "No messages yet.", "এখন কোনো মেসেজ নেই।"));
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setGravity(Gravity.CENTER);
            list.addView(empty, new LinearLayout.LayoutParams(-1, dp(220)));
        }
        newer.setVisibility(page > 0 ? View.VISIBLE : View.GONE);
        older.setVisibility(end < data.size() ? View.VISIBLE : View.GONE);
    }

    private View messageCard(MessageManager.MessageItem item) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(0, dp(4), 0, dp(8));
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

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView cat = new TextView(this);
        String category = item.category == null || item.category.isEmpty() ? "Feedback" : item.category;
        cat.setText(category.substring(0, 1).toUpperCase(Locale.ROOT) + category.substring(1).toLowerCase(Locale.ROOT));
        cat.setTextColor(category.equalsIgnoreCase("issue")
                ? ContextCompat.getColor(this, R.color.tier_blacklist)
                : category.equalsIgnoreCase("suggestion")
                ? ContextCompat.getColor(this, R.color.tier_greylist)
                : ContextCompat.getColor(this, R.color.tier_whitelist));
        cat.setTextSize(12f);
        cat.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(cat, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView time = new TextView(this);
        time.setText(BengaliDateFormat.format(this, item.date));
        time.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        time.setTextSize(11f);
        header.addView(time);
        box.addView(header);

        TextView body = new TextView(this);
        body.setText(item.content);
        body.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        body.setTextSize(13f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(8);
        box.addView(body, bp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(10);

        if (item.hasImage) {
            MaterialButton photo = new MaterialButton(this);
            photo.setText(LanguageManager.text(this, "View image", "ছবি দেখো"));
            photo.setAllCaps(false);
            photo.setTextSize(11f);
            photo.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            ThemePaletteManager.applyNeutralOutline(photo, 10);
            photo.setOnClickListener(v -> {
                photo.setEnabled(false);
                photo.setText(LanguageManager.text(this, "Loading…", "লোড হচ্ছে…"));
                MessageManager.getFeedbackImageAsync(this, item.id, (bytes, code, offline) -> {
                    if (isFinishing()) return;
                    photo.setEnabled(true);
                    photo.setText(LanguageManager.text(this, "View image", "ছবি দেখো"));
                    if (bytes == null) {
                        Toast.makeText(
                                this,
                                offline
                                        ? LanguageManager.text(this, "No internet connection.", "ইন্টারনেট সংযোগ নেই।")
                                        : LanguageManager.text(this, "Could not load image.", "ছবি লোড হয়নি।"),
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }
                    Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bitmap == null) {
                        Toast.makeText(this, LanguageManager.text(this, "Could not open image.", "ছবিটি খোলা যায়নি।"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ImageView image = new ImageView(this);
                    image.setImageBitmap(bitmap);
                    image.setAdjustViewBounds(true);
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    image.setMaxHeight(dp(480));
                    ScrollView viewer = new ScrollView(this);
                    viewer.addView(image, new ScrollView.LayoutParams(-1, -2));
                    AlertDialog imgDialog = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_PorteBo_Dialog)
                            .setTitle(LanguageManager.text(this, "Attached screenshot", "সংযুক্ত ছবি"))
                            .setView(viewer)
                            .setPositiveButton(LanguageManager.text(this, "Close", "বন্ধ"), null)
                            .create();
                    ThemePaletteManager.styleDialog(imgDialog, this);
                    imgDialog.show();
                });
            });
            LinearLayout.LayoutParams photoLp = new LinearLayout.LayoutParams(-2, dp(36));
            photoLp.setMarginEnd(dp(8));
            actions.addView(photo, photoLp);
        }

        MaterialButton like = new MaterialButton(this);
        like.setAllCaps(false);
        like.setTextSize(11f);
        like.setText(item.liked ? "Liked ✓" : "Like");
        like.setEnabled(!item.liked);
        if (item.liked) {
            ThemePaletteManager.applyNeutralOutline(like, 10);
            like.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        } else {
            ThemePaletteManager.applyAccentBackground(like, 10);
            like.setTextColor(0xFFFFFFFF);
        }
        like.setOnClickListener(v -> {
            like.setEnabled(false);
            MessageManager.getFreshDevToken(this, (authOk, freshToken) -> {
                if (!authOk) {
                    like.setEnabled(true);
                    Toast.makeText(this, freshToken, Toast.LENGTH_LONG).show();
                    return;
                }
                token = freshToken;
                MessageManager.likeMessage(item.id, item.senderId, item.category, item.content, freshToken, (ok, msg) -> {
                    if (ok) {
                        item.liked = true;
                        like.setText("Liked ✓");
                        like.setEnabled(false);
                        ThemePaletteManager.applyNeutralOutline(like, 10);
                        like.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
                    } else {
                        like.setEnabled(true);
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                });
            });
        });
        actions.addView(like, new LinearLayout.LayoutParams(-2, dp(36)));
        box.addView(actions, ap);

        return card;
    }
}
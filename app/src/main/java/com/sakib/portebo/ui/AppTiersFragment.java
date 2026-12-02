package com.sakib.portebo.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.adapter.AppPickerAdapter;
import com.sakib.portebo.ui.adapter.AppTierAdapter;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.List;

public class AppTiersFragment extends Fragment {
    private RecyclerView list;
    private AppTierAdapter adapter;
    private TextView title, all, w, g, b;
    private int whiteCount, greyCount, blackCount;
    private EditText search, greyWarning, blackWarning, doomscrollQuestion;
    private AppItem.Tier selectedTier;
    private MaterialButton addAppButton, saveWarningsButton;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup c, @Nullable Bundle s) {
        View r = i.inflate(R.layout.fragment_app_tiers, c, false);
        title = r.findViewById(R.id.tvAppTiersTitle);
        list = r.findViewById(R.id.rvAppTiers);
        all = r.findViewById(R.id.tvCountAll);
        w = r.findViewById(R.id.tvCountWhitelist);
        g = r.findViewById(R.id.tvCountGreylist);
        b = r.findViewById(R.id.tvCountBlacklist);
        search = r.findViewById(R.id.etSearchApps);
        greyWarning = r.findViewById(R.id.etGreylistWarning);
        blackWarning = r.findViewById(R.id.etBlacklistWarning);
        doomscrollQuestion = r.findViewById(R.id.etDoomscrollQuestion);
        saveWarningsButton = r.findViewById(R.id.btnSaveWarnings);
        addAppButton = r.findViewById(R.id.btnAddNewApp);

        greyWarning.setText(PrefsManager.getGreylistWarning());
        blackWarning.setText(PrefsManager.getBlacklistWarning());
        if (doomscrollQuestion != null) {
            doomscrollQuestion.setText(PrefsManager.getDoomscrollQuestion());
        }

        saveWarningsButton.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            PrefsManager.saveGreylistWarning(greyWarning.getText().toString());
            PrefsManager.saveBlacklistWarning(blackWarning.getText().toString());
            if (doomscrollQuestion != null) {
                PrefsManager.saveDoomscrollQuestion(doomscrollQuestion.getText().toString());
            }
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Warning messages saved.", "মেসেজ Save হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        });

        addAppButton.setOnClickListener(v -> {
            if (ParentControlManager.requireEditAccess(requireContext())) {
                showPicker();
            }
        });

        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setItemAnimator(null);
        adapter = new AppTierAdapter(requireContext(), AppTierManager.getAllApps(), this::onTierChanged);
        list.setAdapter(adapter);

        all.setOnClickListener(v -> selectTier(null));
        w.setOnClickListener(v -> selectTier(AppItem.Tier.WHITELIST));
        g.setOnClickListener(v -> selectTier(AppItem.Tier.GREYLIST));
        b.setOnClickListener(v -> selectTier(AppItem.Tier.BLACKLIST));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int st, int before, int count) {
                adapter.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable e) {}
        });

        applyBrandingAndCopy();
        count();
        applyFilterHighlights();
        applyAccess();
        return r;
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        ThemePaletteManager.applyAccentBackground(addAppButton, 12);
        ThemePaletteManager.applyNeutralOutline(saveWarningsButton, 12);
        title.setText(LanguageManager.text(requireContext(), "Manage app rules", "App-এর Rule ঠিক করো"));
        search.setHint(LanguageManager.text(requireContext(), "Search apps", "App সার্চ করো"));
        greyWarning.setHint(LanguageManager.text(requireContext(), "Time-up message", "টাইম শেষের মেসেজ"));
        blackWarning.setHint(LanguageManager.text(requireContext(), "Block message", "Block মেসেজ"));
        if (doomscrollQuestion != null) {
            doomscrollQuestion.setHint(LanguageManager.text(
                    requireContext(),
                    "Check-in prompt (e.g., Are you doomscrolling?)",
                    "চেক-ইন প্রশ্ন (যেমন: তুমি কি অকারণে Scroll করছো?)"
            ));
        }
        saveWarningsButton.setText(LanguageManager.text(requireContext(), "Save messages", "মেসেজ Save করো"));
        addAppButton.setText(LanguageManager.text(requireContext(), "Add app", "App অ্যাড করো"));
    }

    @Override
    public void onResume() {
        super.onResume();
        applyBrandingAndCopy();
        if (adapter != null) {
            adapter.updateData(AppTierManager.getAllApps());
        }
        count();
        applyFilterHighlights();
        applyAccess();
    }

    public void refreshAccess() {
        if (isAdded()) applyAccess();
    }

    private void applyAccess() {
        if (!isAdded()) return;
        boolean edit = ParentControlManager.canEdit(requireContext());
        if (saveWarningsButton != null) {
            saveWarningsButton.setEnabled(edit);
            saveWarningsButton.setAlpha(edit ? 1f : 0.45f);
        }
        if (addAppButton != null) {
            addAppButton.setEnabled(edit);
            addAppButton.setAlpha(edit ? 1f : 0.45f);
        }
        if (greyWarning != null) greyWarning.setEnabled(edit);
        if (blackWarning != null) blackWarning.setEnabled(edit);
        if (doomscrollQuestion != null) doomscrollQuestion.setEnabled(edit);
        if (adapter != null) adapter.setEditingEnabled(edit);
    }

    private void selectTier(AppItem.Tier tier) {
        selectedTier = tier;
        adapter.setTierFilter(tier);
        applyFilterHighlights();
        drawCounts(AppTierManager.getAllApps().size());
    }

    private void applyFilterHighlights() {
        applyTabStyle(all, selectedTier == null);
        applyTabStyle(w, selectedTier == AppItem.Tier.WHITELIST);
        applyTabStyle(g, selectedTier == AppItem.Tier.GREYLIST);
        applyTabStyle(b, selectedTier == AppItem.Tier.BLACKLIST);
    }

    private void applyTabStyle(TextView tab, boolean selected) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_card_dark);
            tab.setAlpha(1f);
        } else {
            tab.setBackground(null);
            tab.setAlpha(0.75f);
        }
    }

    private void count() {
        List<AppItem> a = AppTierManager.getAllApps();
        whiteCount = 0;
        greyCount = 0;
        blackCount = 0;
        for (AppItem q : a) {
            if (q.getTier() == AppItem.Tier.WHITELIST) whiteCount++;
            else if (q.getTier() == AppItem.Tier.GREYLIST) greyCount++;
            else blackCount++;
        }
        drawCounts(a.size());
    }

    private void onTierChanged(AppItem.Tier oldTier, AppItem.Tier newTier) {
        if (oldTier == AppItem.Tier.WHITELIST) whiteCount--;
        else if (oldTier == AppItem.Tier.GREYLIST) greyCount--;
        else blackCount--;

        if (newTier == AppItem.Tier.WHITELIST) whiteCount++;
        else if (newTier == AppItem.Tier.GREYLIST) greyCount++;
        else blackCount++;

        if (selectedTier != null && newTier != selectedTier) {
            adapter.removeItemOutsideFilter(selectedTier);
        }
        drawCounts(AppTierManager.getAllApps().size());
    }

    private void drawCounts(int total) {
        all.setText(LanguageManager.text(requireContext(), "All · " + total, "সব · " + BengaliDateFormat.toBengaliDigits(String.valueOf(total))));
        w.setText(LanguageManager.text(requireContext(), "Open · " + whiteCount, "খোলা · " + BengaliDateFormat.toBengaliDigits(String.valueOf(whiteCount))));
        g.setText(LanguageManager.text(requireContext(), "Timer · " + greyCount, "Timer · " + BengaliDateFormat.toBengaliDigits(String.valueOf(greyCount))));
        b.setText(LanguageManager.text(requireContext(), "Block · " + blackCount, "Block · " + BengaliDateFormat.toBengaliDigits(String.valueOf(blackCount))));
    }

    private void showPicker() {
        if (!ParentControlManager.requireEditAccess(requireContext())) return;
        View v = getLayoutInflater().inflate(R.layout.dialog_app_picker, null);
        TextView pickerTitle = v.findViewById(R.id.tvPickerTitle);
        EditText pickerSearch = v.findViewById(R.id.etPickerSearch);
        RecyclerView rv = v.findViewById(R.id.rvPickerApps);
        MaterialButton doneBtn = v.findViewById(R.id.btnDonePicker);

        pickerTitle.setText(LanguageManager.text(requireContext(), "Choose app (add to Greylist)", "অ্যাপ বেছে নাও (Greylist-এ যোগ)"));
        pickerSearch.setHint(LanguageManager.text(requireContext(), "Search installed apps…", "অ্যাপ খুঁজো…"));
        doneBtn.setText(LanguageManager.text(requireContext(), "Done", "হয়ে গেছে"));
        ThemePaletteManager.applyAccentBackground(doneBtn, 14);

        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        AppPickerAdapter a = new AppPickerAdapter(requireContext(), (p, n) -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            AppTierManager.addApp(requireContext(), p, n);
            adapter.updateData(AppTierManager.getAllApps());
            count();
        });
        rv.setAdapter(a);

        pickerSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                a.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        AlertDialog d = new AlertDialog.Builder(requireContext()).setView(v).create();
        doneBtn.setOnClickListener(x -> d.dismiss());
        ThemePaletteManager.styleDialog(d, requireContext());
        d.show();
    }
}
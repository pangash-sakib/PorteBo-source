package com.sakib.portebo.ui;

import android.app.TimePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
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
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.ui.adapter.ExamAdapter;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public class RoutineFragment extends Fragment {
    private RecyclerView rv;
    private ExamAdapter adapter;
    private final List<ExamItem> exams = new ArrayList<>();
    private EditText start, end;
    private SharedPreferences prefs;
    private View rootView;
    private TextView noCancelTitle, noCancelDesc, dailyTitle, dailyDesc, quickTitle, quickDesc, examTitle, examDesc;
    private MaterialButton saveRoutineBtn, lock1hBtn, lock2hBtn, lock4hBtn, addExamBtn;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        rootView = inflater.inflate(R.layout.fragment_routine, container, false);
        prefs = requireContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);

        noCancelTitle = rootView.findViewById(R.id.tvNoCancelTitle);
        noCancelDesc = rootView.findViewById(R.id.tvNoCancelDesc);
        dailyTitle = rootView.findViewById(R.id.tvDailyRoutineTitle);
        dailyDesc = rootView.findViewById(R.id.tvDailyRoutineDesc);
        quickTitle = rootView.findViewById(R.id.tvQuickLockTitle);
        quickDesc = rootView.findViewById(R.id.tvQuickLockDesc);
        examTitle = rootView.findViewById(R.id.tvExamRoutineTitle);
        examDesc = rootView.findViewById(R.id.tvExamRoutineDesc);
        saveRoutineBtn = rootView.findViewById(R.id.btnSaveRoutine);
        lock1hBtn = rootView.findViewById(R.id.btnLock1Hour);
        lock2hBtn = rootView.findViewById(R.id.btnLock2Hour);
        lock4hBtn = rootView.findViewById(R.id.btnLock4Hour);
        addExamBtn = rootView.findViewById(R.id.btnAddExam);
        start = rootView.findViewById(R.id.etRoutineStart);
        end = rootView.findViewById(R.id.etRoutineEnd);

        rv = rootView.findViewById(R.id.rvExams);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        loadExams();
        adapter = new ExamAdapter(requireContext(), exams);
        rv.setAdapter(adapter);

        DailyRoutine routine = PrefsManager.getDailyRoutine(requireContext());
        start.setText(routine.getStartTime());
        end.setText(routine.getEndTime());
        start.setOnClickListener(v -> { if (canEdit()) pickTime(start); });
        end.setOnClickListener(v -> { if (canEdit()) pickTime(end); });

        lock1hBtn.setOnClickListener(v -> startLock(60));
        lock2hBtn.setOnClickListener(v -> startLock(120));
        lock4hBtn.setOnClickListener(v -> startLock(240));

        saveRoutineBtn.setOnClickListener(v -> {
            if (!canEdit()) return;
            String from = start.getText().toString();
            String to = end.getText().toString();
            PrefsManager.saveDailyRoutine(requireContext(), new DailyRoutine(true, from, to));
            AlarmScheduler.scheduleDaily(requireContext(), from, to);
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Daily routine saved.", "Routine Save হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        });

        addExamBtn.setOnClickListener(v -> showAdd());

        applyBrandingAndCopy();
        applyAccess();
        return rootView;
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        ThemePaletteManager.applyAccentBackground(saveRoutineBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock1hBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock2hBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock4hBtn, 14);
        ThemePaletteManager.applyAccentOutline(addExamBtn, 1, 14);

        noCancelTitle.setText(LanguageManager.text(requireContext(), "NO CANCEL rule", "NO CANCEL রুল"));
        noCancelDesc.setText(LanguageManager.text(
                requireContext(),
                "Once lockdown starts, it cannot be stopped until the timer finishes.",
                "Lockdown একবার শুরু হলে টাইম শেষ না হওয়া পর্যন্ত Cancel করা যাবে না।"
        ));
        dailyTitle.setText(LanguageManager.text(requireContext(), "Daily routine", "ডেইলি Routine"));
        dailyDesc.setText(LanguageManager.text(
                requireContext(),
                "Choose a start and end time, then save the routine.",
                "Start আর End টাইম সিলেক্ট করে Routine Save করো।"
        ));
        saveRoutineBtn.setText(LanguageManager.text(requireContext(), "Save routine", "Routine Save করো"));
        quickTitle.setText(LanguageManager.text(requireContext(), "Quick lockdown", "কুইক Lockdown"));
        quickDesc.setText(LanguageManager.text(
                requireContext(),
                "Choose a duration and start lockdown when you begin studying.",
                "পড়তে বসলে টাইম বেছে সাথে সাথে Lockdown অন করো।"
        ));
        lock1hBtn.setText(LanguageManager.text(requireContext(), "1 hour", BengaliDateFormat.toBengaliDigits("1 ঘণ্টা")));
        lock2hBtn.setText(LanguageManager.text(requireContext(), "2 hours", BengaliDateFormat.toBengaliDigits("2 ঘণ্টা")));
        lock4hBtn.setText(LanguageManager.text(requireContext(), "4 hours", BengaliDateFormat.toBengaliDigits("4 ঘণ্টা")));
        examTitle.setText(LanguageManager.text(requireContext(), "Exam routine", "Exam রুটিন"));
        examDesc.setText(LanguageManager.text(
                requireContext(),
                "The evening before each exam, a 4-hour lockdown starts at 6 PM.",
                "প্রতিটা Exam-এর আগের দিন সন্ধ্যা ৬টায় ৪ ঘণ্টার Lockdown অটো অন হবে।"
        ));
        addExamBtn.setText(LanguageManager.text(requireContext(), "Add exam", "Exam অ্যাড করো"));
    }

    private boolean canEdit() {
        return ParentControlManager.requireEditAccess(requireContext());
    }

    private void pickTime(EditText target) {
        if (!canEdit()) return;
        int hour = 18;
        int minute = 0;
        try {
            String raw = target.getText().toString().trim()
                    .replace('০', '0').replace('১', '1').replace('২', '2')
                    .replace('৩', '3').replace('৪', '4').replace('৫', '5')
                    .replace('৬', '6').replace('৭', '7').replace('৮', '8')
                    .replace('৯', '9');
            String[] parts = raw.split(":");
            if (parts.length == 2) {
                hour = Math.max(0, Math.min(23, Integer.parseInt(parts[0].trim())));
                minute = Math.max(0, Math.min(59, Integer.parseInt(parts[1].trim())));
            }
        } catch (Exception ignored) {
            Calendar cal = Calendar.getInstance();
            hour = cal.get(Calendar.HOUR_OF_DAY);
            minute = cal.get(Calendar.MINUTE);
        }
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(requireContext()));
        boolean isStart = target == start;
        String title = isStart
                ? (bn ? "Start টাইম সিলেক্ট করো" : "Select start time")
                : (bn ? "End টাইম সিলেক্ট করো" : "Select end time");
        ThemedTimePickerDialog.show(requireContext(), title, hour, minute, (h, m) -> {
            if (canEdit()) {
                target.setText(String.format(Locale.US, "%02d:%02d", h, m));
            }
        });
    }

    private void startLock(int minutes) {
        if (!canEdit()) return;
        LockdownManager.startLockdown(requireContext(), minutes, LockdownManager.LockdownSource.QUICK);
        Toast.makeText(
                requireContext(),
                LanguageManager.text(requireContext(), "Study lockdown started.", "Lockdown শুরু হয়েছে।"),
                Toast.LENGTH_SHORT
        ).show();
    }

    private void loadExams() {
        exams.clear();
        try {
            JSONArray data = new JSONArray(prefs.getString("exams", "[]"));
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.getJSONObject(i);
                exams.add(new ExamItem(item.getString("id"), item.getString("subject"), item.getString("date")));
            }
        } catch (Exception ignored) { }
    }

    private void saveExams() {
        if (!ParentControlManager.canEdit(requireContext())) return;
        try {
            JSONArray data = new JSONArray();
            for (ExamItem item : exams) {
                JSONObject json = new JSONObject();
                json.put("id", item.getId());
                json.put("subject", item.getSubject());
                json.put("date", item.getDate());
                data.put(json);
            }
            prefs.edit().putString("exams", data.toString()).apply();
            AlarmScheduler.scheduleExams(requireContext(), exams);
        } catch (Exception ignored) { }
    }

    private void showAdd() {
        if (!canEdit()) return;
        View form = getLayoutInflater().inflate(R.layout.dialog_edit_exam, null);
        TextView title = form.findViewById(R.id.tvAddExamTitle);
        EditText subject = form.findViewById(R.id.etExamSubject);
        EditText date = form.findViewById(R.id.etExamDate);
        MaterialButton saveBtn = form.findViewById(R.id.btnSaveExam);

        title.setText(LanguageManager.text(requireContext(), "Add exam", "Exam যোগ করো"));
        subject.setHint(LanguageManager.text(requireContext(), "Subject (e.g. Physics 1st Paper)", "বিষয়ের নাম (যেমন: Physics 1st Paper)"));
        date.setHint(LanguageManager.text(requireContext(), "Date (YYYY-MM-DD)", "তারিখ (YYYY-MM-DD)"));
        saveBtn.setText(LanguageManager.text(requireContext(), "Save exam", "Save করো"));
        ThemePaletteManager.applyAccentBackground(saveBtn, 14);

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(form).create();
        saveBtn.setOnClickListener(view -> {
            if (!canEdit()) return;
            String name = subject.getText().toString().trim();
            String examDate = date.getText().toString().trim();
            if (name.isEmpty() || examDate.isEmpty()) {
                Toast.makeText(
                        requireContext(),
                        LanguageManager.text(requireContext(), "Enter subject and date.", "বিষয় আর তারিখ দাও।"),
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }
            exams.add(new ExamItem(UUID.randomUUID().toString(), name, examDate));
            saveExams();
            adapter.notifyItemInserted(exams.size() - 1);
            dialog.dismiss();
        });
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    public void refreshAccess() {
        if (isAdded()) applyAccess();
    }

    private void applyAccess() {
        if (!isAdded() || rootView == null) return;
        boolean edit = ParentControlManager.canEdit(requireContext());
        setEditable(start, edit);
        setEditable(end, edit);
        setEditable(saveRoutineBtn, edit);
        setEditable(addExamBtn, edit);
        setEditable(lock1hBtn, edit);
        setEditable(lock2hBtn, edit);
        setEditable(lock4hBtn, edit);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void setEditable(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.45f);
    }

    @Override
    public void onResume() {
        super.onResume();
        applyBrandingAndCopy();
        applyAccess();
    }

    @Override
    public void onPause() {
        saveExams();
        super.onPause();
    }
}
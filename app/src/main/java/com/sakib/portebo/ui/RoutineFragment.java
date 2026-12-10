package com.sakib.portebo.ui;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.transition.AutoTransition;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.ui.adapter.ExamAdapter;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public class RoutineFragment extends Fragment {
    private static final ExecutorService EXAMS_IO = Executors.newSingleThreadExecutor();
    private static volatile List<ExamItem> cachedExamsSnapshot = null;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean firstDrawLogged;
    private RecyclerView rv;
    private ViewGroup examListContainer;
    private ExamAdapter adapter;
    private final List<ExamItem> exams = new ArrayList<>();
    private EditText start, end;
    private String dailyStart24 = "18:00";
    private String dailyEnd24 = "22:00";
    private SharedPreferences prefs;
    @Nullable
    private String lastKnownExamsJson;
    private boolean isWritingExamsSelf;
    private boolean pendingSave;
    private final Runnable saveExamsRunnable = this::saveExamsNow;
    private final Runnable refreshExamsRunnable = () -> {
        if (!isAdded() || adapter == null || adapter.hasPendingDeletes() || pendingSave) return;
        loadExamsAsync();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener =
            (sharedPreferences, key) -> {
                if (!"exams".equals(key)) return;
                if (isWritingExamsSelf || pendingSave) return;
                String currentJson = sharedPreferences.getString("exams", "[]");
                if (currentJson.equals(lastKnownExamsJson)) return;
                scheduleExamRefresh();
            };
    private View rootView;
    private TextView noCancelTitle, noCancelDesc, dailyTitle, dailyDesc, quickTitle, quickDesc, examTitle, examDesc;
    private MaterialButton saveRoutineBtn, lock1hBtn, lock2hBtn, lock4hBtn, addExamBtn;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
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
        examListContainer = rootView.findViewById(R.id.layoutExamListContainer);
        rv = rootView.findViewById(R.id.rvExams);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        syncExamItemAnimator();
        if (cachedExamsSnapshot != null) {
            exams.clear();
            exams.addAll(cachedExamsSnapshot);
            lastKnownExamsJson = serializeExamsJson(exams);
        } else {
            lastKnownExamsJson = null;
        }
        adapter = new ExamAdapter(requireContext(), exams, this::scheduleSaveExams, null);
        rv.setAdapter(adapter);
        if (cachedExamsSnapshot == null) {
            loadExamsAsync();
        }

        DailyRoutine routine = PrefsManager.getDailyRoutine(requireContext());
        dailyStart24 = routine.getStartTime();
        dailyEnd24 = routine.getEndTime();
        start.setText(BengaliDateFormat.formatTime(requireContext(), dailyStart24));
        end.setText(BengaliDateFormat.formatTime(requireContext(), dailyEnd24));
        start.setOnClickListener(v -> { if (canEdit()) pickTime(start, true); });
        end.setOnClickListener(v -> { if (canEdit()) pickTime(end, false); });
        lock1hBtn.setOnClickListener(v -> startLock(60));
        lock2hBtn.setOnClickListener(v -> startLock(120));
        lock4hBtn.setOnClickListener(v -> startLock(240));
        saveRoutineBtn.setOnClickListener(v -> {
            if (!canEdit()) return;
            String from = dailyStart24;
            String to = dailyEnd24;
            String tzId = TimeZone.getDefault().getID();
            PrefsManager.saveDailyRoutine(requireContext(), new DailyRoutine(true, from, to, tzId));
            AlarmScheduler.scheduleDaily(requireContext(), from, to, tzId);
            if (LockdownManager.isLockdownActive(requireContext())) {
                AppMonitorService.checkImmediateForegroundLock(requireContext());
            }
            long startMs = AlarmScheduler.getNextDailyStartMillis(requireContext(), from, tzId);
            long trustedNow = PrefsManager.syncClockAndGetTrustedNow(requireContext());
            String snackText;
            if (startMs > trustedNow) {
                long totalMins = Math.max(1L, (startMs - trustedNow + 59_999L) / 60_000L);
                long hours = totalMins / 60L;
                long mins = totalMins % 60L;
                String durationText;
                if (!LanguageManager.isBangla(requireContext())) {
                    if (hours > 0L && mins > 0L) durationText = hours + "h " + mins + "m";
                    else if (hours > 0L) durationText = hours + "h";
                    else durationText = mins + "m";
                } else {
                    if (hours > 0L && mins > 0L) {
                        durationText = BengaliDateFormat.toBengaliDigits(hours + " ঘণ্টা " + mins + " মিনিট");
                    } else if (hours > 0L) {
                        durationText = BengaliDateFormat.toBengaliDigits(hours + " ঘণ্টা");
                    } else {
                        durationText = BengaliDateFormat.toBengaliDigits(mins + " মিনিট");
                    }
                }
                snackText = getString(R.string.routine_saved_starts_in, durationText);
            } else {
                snackText = LanguageManager.text(requireContext(), "Daily routine saved.", "Routine Save হয়েছে।");
            }
            Snackbar snackbar = Snackbar.make(rootView, snackText, Snackbar.LENGTH_LONG);
            if (getActivity() != null) {
                View nav = getActivity().findViewById(R.id.floatingNavContainer);
                if (nav != null) {
                    snackbar.setAnchorView(nav);
                }
            }
            snackbar.show();
        });
        addExamBtn.setOnClickListener(v -> showAdd());
        AnimUtils.attachPress(saveRoutineBtn, lock1hBtn, lock2hBtn, lock4hBtn, addExamBtn, start, end);
        applyBrandingAndCopy();
        applyAccess();
        DebugLog.add("Perf: RoutineFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return rootView;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        super.onViewCreated(view, savedInstanceState);
        view.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = view.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                if (!firstDrawLogged) {
                    firstDrawLogged = true;
                    DebugLog.add("Perf: RoutineFragment.firstDraw " + (SystemClock.elapsedRealtime() - t0) + "ms");
                }
                return true;
            }
        });
        DebugLog.add("Perf: RoutineFragment.onViewCreated " + (SystemClock.elapsedRealtime() - t0) + "ms");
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
        examTitle.setText(LanguageManager.text(requireContext(), "Scheduled Lockdown", "Scheduled Lockdown"));
        examDesc.setText(LanguageManager.text(
                requireContext(),
                "Pick a start and end date & time, or toggle Exam Mode for an exam countdown.",
                "নির্দিষ্ট Start ও End তারিখ-সময় সেট করো, অথবা Exam Mode অন করে কাউন্টডাউন দাও।"
        ));
        addExamBtn.setText(LanguageManager.text(requireContext(), "Add scheduled lockdown", "Scheduled Lockdown যোগ করো"));
        start.setHint(BengaliDateFormat.formatTime(requireContext(), 18, 0));
        end.setHint(BengaliDateFormat.formatTime(requireContext(), 22, 0));
        start.setText(BengaliDateFormat.formatTime(requireContext(), dailyStart24));
        end.setText(BengaliDateFormat.formatTime(requireContext(), dailyEnd24));
    }

    private boolean canEdit() {
        return ParentControlManager.canEdit(requireContext());
    }

    private void pickTime(EditText target, boolean isStart) {
        if (!canEdit()) return;
        String stored24 = isStart ? dailyStart24 : dailyEnd24;
        int[] fallback = parseStoredOrNow(stored24);
        int hour = fallback[0];
        int minute = fallback[1];
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(requireContext()));
        String title = isStart
                ? (bn ? "Start টাইম সিলেক্ট করো" : "Select start time")
                : (bn ? "End টাইম সিলেক্ট করো" : "Select end time");
        ThemedTimePickerDialog.show(requireContext(), title, hour, minute, (h, m) -> {
            String value24 = String.format(Locale.US, "%02d:%02d", h, m);
            if (isStart) {
                dailyStart24 = value24;
            } else {
                dailyEnd24 = value24;
            }
            target.setText(BengaliDateFormat.formatTime(requireContext(), h, m));
        });
    }

    private int[] parseStoredOrNow(String raw24) {
        try {
            String raw = normalizeDigits(raw24 == null ? "" : raw24.trim());
            String[] parts = raw.split(":");
            if (parts.length == 2) {
                int h = Math.max(0, Math.min(23, Integer.parseInt(parts[0].trim())));
                int m = Math.max(0, Math.min(59, Integer.parseInt(parts[1].trim())));
                return new int[]{h, m};
            }
        } catch (Exception ignored) { }
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(PrefsManager.syncClockAndGetTrustedNow(requireContext()));
        return new int[]{cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)};
    }

    private void pickDate(EditText target, @Nullable Runnable afterPicked) {
        if (!canEdit()) return;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(PrefsManager.syncClockAndGetTrustedNow(requireContext()));
        try {
            String raw = normalizeDigits(target.getText().toString().trim());
            Date parsed = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw);
            if (parsed != null) cal.setTime(parsed);
        } catch (Exception ignored) { }
        DatePickerDialog dp = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    target.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth));
                    if (afterPicked != null) afterPicked.run();
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        AnimUtils.prepareDialogEntrance(dp.getWindow(), requireContext());
        dp.show();
    }

    private void startLock(int minutes) {
        if (!canEdit()) return;
        LockdownManager.startLockdown(requireContext(), minutes);
        Toast.makeText(
                requireContext(),
                LanguageManager.text(requireContext(), "Study lockdown started.", "Lockdown শুরু হয়েছে।"),
                Toast.LENGTH_SHORT
        ).show();
    }

    private void scheduleExamRefresh() {
        mainHandler.removeCallbacks(refreshExamsRunnable);
        mainHandler.postDelayed(refreshExamsRunnable, 120L);
    }

    private void loadExamsAsync() {
        final SharedPreferences sp = prefs;
        EXAMS_IO.execute(() -> {
            final String rawJson = sp.getString("exams", "[]");
            List<ExamItem> parsed = new ArrayList<>();
            try {
                JSONArray data = new JSONArray(rawJson);
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.getJSONObject(i);
                    String id = item.getString("id");
                    String subject = item.getString("subject");
                    String tzId = item.optString("timezoneId", TimeZone.getDefault().getID());
                    if (item.has("startDate") && item.has("endDate")) {
                        parsed.add(new ExamItem(
                                id,
                                subject,
                                item.getString("startDate"),
                                item.optString("startTime", "18:00"),
                                item.getString("endDate"),
                                item.optString("endTime", "22:00"),
                                item.optBoolean("examMode", false),
                                tzId
                        ));
                    } else {
                        String legacyDate = item.optString("date", "");
                        parsed.add(new ExamItem(id, subject, legacyDate, "18:00", legacyDate, "22:00", true, tzId));
                    }
                }
            } catch (Exception ignored) { }
            cachedExamsSnapshot = new ArrayList<>(parsed);
            mainHandler.post(() -> {
                if (!isAdded() || adapter == null || adapter.hasPendingDeletes() || pendingSave) return;
                lastKnownExamsJson = rawJson;
                adapter.submitList(parsed);
            });
        });
    }

    private String serializeExamsJson(List<ExamItem> items) {
        JSONArray data = new JSONArray();
        try {
            for (ExamItem item : items) {
                JSONObject json = new JSONObject();
                json.put("id", item.getId());
                json.put("subject", item.getSubject());
                json.put("date", item.getEndDate());
                json.put("startDate", item.getStartDate());
                json.put("startTime", item.getStartTime());
                json.put("endDate", item.getEndDate());
                json.put("endTime", item.getEndTime());
                json.put("examMode", item.isExamMode());
                json.put("timezoneId", item.getTimezoneId());
                data.put(json);
            }
        } catch (Exception ignored) { }
        return data.toString();
    }

    private void scheduleSaveExams() {
        if (!isAdded() || !ParentControlManager.canEdit(requireContext())) return;
        cachedExamsSnapshot = new ArrayList<>(exams);
        pendingSave = true;
        mainHandler.removeCallbacks(saveExamsRunnable);
        mainHandler.postDelayed(saveExamsRunnable, 180L);
    }

    private void saveExamsNow() {
        mainHandler.removeCallbacks(saveExamsRunnable);
        pendingSave = false;
        if (!isAdded() || !ParentControlManager.canEdit(requireContext())) return;
        cachedExamsSnapshot = new ArrayList<>(exams);
        String jsonStr = serializeExamsJson(exams);
        lastKnownExamsJson = jsonStr;
        isWritingExamsSelf = true;
        try {
            prefs.edit().putString("exams", jsonStr).apply();
            AlarmScheduler.scheduleExams(requireContext(), exams);
        } catch (Exception ignored) {
        } finally {
            isWritingExamsSelf = false;
        }
    }

    private void showAdd() {
        if (!canEdit()) return;
        View form = getLayoutInflater().inflate(R.layout.dialog_edit_exam, null);
        TextView title = form.findViewById(R.id.tvAddExamTitle);
        TextView subtitle = form.findViewById(R.id.tvAddExamSubtitle);
        TextView startLabel = form.findViewById(R.id.tvSchedStartLabel);
        TextView endLabel = form.findViewById(R.id.tvSchedEndLabel);
        TextView examModeLabel = form.findViewById(R.id.tvExamModeLabel);
        TextView examModeDesc = form.findViewById(R.id.tvExamModeDesc);
        TextView countdownPreview = form.findViewById(R.id.tvExamCountdownPreview);
        EditText subject = form.findViewById(R.id.etExamSubject);
        EditText startDateEt = form.findViewById(R.id.etSchedStartDate);
        EditText startTimeEt = form.findViewById(R.id.etSchedStartTime);
        EditText endDateEt = form.findViewById(R.id.etSchedEndDate);
        EditText endTimeEt = form.findViewById(R.id.etSchedEndTime);
        SwitchCompat cbExamMode = form.findViewById(R.id.cbExamMode);
        View presetsLayout = form.findViewById(R.id.layoutExamPresets);
        MaterialButton p1 = form.findViewById(R.id.btnExamPreset1d);
        MaterialButton p3 = form.findViewById(R.id.btnExamPreset3d);
        MaterialButton p7 = form.findViewById(R.id.btnExamPreset7d);
        MaterialButton saveBtn = form.findViewById(R.id.btnSaveExam);

        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(requireContext()));
        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        int offThumb = ContextCompat.getColor(requireContext(), R.color.text_secondary);
        int offTrack = ContextCompat.getColor(requireContext(), R.color.border_card);
        int onTrack = ColorUtils.setAlphaComponent(accent, 110);
        final String tzId = TimeZone.getDefault().getID();

        title.setText("Scheduled Lockdown");
        subtitle.setText(bn ? "Start ও End তারিখ এবং সময় সেট করো।" : "Set exact start and end date & time.");
        subject.setHint(bn ? "নাম দাও (যেমন: Deep Work বা Physics Exam)" : "Title (e.g. Deep Work or Physics Exam)");
        startLabel.setText(bn ? "শুরু (Start Date & Time)" : "Starts");
        endLabel.setText(bn ? "শেষ (End Date & Time)" : "Ends");
        examModeLabel.setText(bn ? "Exam Mode (কাউন্টডাউন অটো-ফিল)" : "Exam Mode");
        examModeDesc.setText(bn ? "End Date স্বয়ংক্রিয়ভাবে Exam কাউন্টডাউনে সেট হবে" : "Auto-fills End Date to an exam countdown");
        saveBtn.setText(bn ? "Scheduled Lockdown Save করো" : "Save scheduled lockdown");
        ThemePaletteManager.applyAccentBackground(saveBtn, 14);
        AnimUtils.animateSwitchColors(cbExamMode, cbExamMode.isChecked(), offThumb, accent, offTrack, onTrack, false);
        countdownPreview.setTextColor(accent);

        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(requireContext());
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String todayIso = dateFmt.format(new Date(trustedNow));
        final String[] schedStart24 = {"18:00"};
        final String[] schedEnd24 = {"22:00"};
        startTimeEt.setHint(BengaliDateFormat.formatTime(requireContext(), 18, 0));
        endTimeEt.setHint(BengaliDateFormat.formatTime(requireContext(), 22, 0));
        startDateEt.setText(todayIso);
        startTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), schedStart24[0]));
        endDateEt.setText(todayIso);
        endTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), schedEnd24[0]));

        final int[] selectedDays = {3};
        Runnable refreshPresetsAndCountdown = () -> {
            stylePresetButton(p1, selectedDays[0] == 1, bn ? "১ দিন" : "1d");
            stylePresetButton(p3, selectedDays[0] == 3, bn ? "৩ দিন" : "3d");
            stylePresetButton(p7, selectedDays[0] == 7, bn ? "৭ দিন" : "7d");
            long startMs = parseDateTimeMs(startDateEt.getText().toString(), schedStart24[0], tzId);
            long endMs = parseDateTimeMs(endDateEt.getText().toString(), schedEnd24[0], tzId);
            long diffMs = Math.max(0L, endMs - startMs);
            long d = diffMs / 86_400_000L;
            long h = (diffMs % 86_400_000L) / 3_600_000L;
            countdownPreview.setText(bn
                    ? "Exam কাউন্টডাউন: " + BengaliDateFormat.toBengaliDigits(String.valueOf(d))
                    + " দিন " + BengaliDateFormat.toBengaliDigits(String.valueOf(h)) + " ঘণ্টা"
                    : "Exam countdown: " + d + "d " + h + "h until " + endDateEt.getText().toString());
        };
        Runnable autoFillExamEnd = () -> {
            endDateEt.setText(addDaysIso(startDateEt.getText().toString(), selectedDays[0]));
            schedEnd24[0] = "09:00";
            endTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), schedEnd24[0]));
            refreshPresetsAndCountdown.run();
        };

        startDateEt.setOnClickListener(v -> pickDate(startDateEt, () -> {
            if (cbExamMode.isChecked()) autoFillExamEnd.run();
            else refreshPresetsAndCountdown.run();
        }));
        startTimeEt.setOnClickListener(v -> {
            if (!canEdit()) return;
            int[] hm = parseStoredOrNow(schedStart24[0]);
            ThemedTimePickerDialog.show(requireContext(),
                    bn ? "Start টাইম সিলেক্ট করো" : "Select start time",
                    hm[0], hm[1],
                    (h, m) -> {
                        schedStart24[0] = String.format(Locale.US, "%02d:%02d", h, m);
                        startTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), h, m));
                        refreshPresetsAndCountdown.run();
                    });
        });
        endDateEt.setOnClickListener(v -> pickDate(endDateEt, refreshPresetsAndCountdown));
        endTimeEt.setOnClickListener(v -> {
            if (!canEdit()) return;
            int[] hm = parseStoredOrNow(schedEnd24[0]);
            ThemedTimePickerDialog.show(requireContext(),
                    bn ? "End টাইম সিলেক্ট করো" : "Select end time",
                    hm[0], hm[1],
                    (h, m) -> {
                        schedEnd24[0] = String.format(Locale.US, "%02d:%02d", h, m);
                        endTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), h, m));
                        refreshPresetsAndCountdown.run();
                    });
        });

        cbExamMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            AnimUtils.animateSwitchColors(cbExamMode, isChecked, offThumb, accent, offTrack, onTrack, true);
            if (AnimUtils.areAnimationsEnabled(requireContext()) && presetsLayout.getParent() instanceof ViewGroup) {
                AutoTransition transition = new AutoTransition();
                transition.setDuration(200L);
                transition.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
                TransitionManager.beginDelayedTransition((ViewGroup) presetsLayout.getParent(), transition);
            }
            presetsLayout.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            if (isChecked) {
                autoFillExamEnd.run();
            }
        });
        form.findViewById(R.id.rowExamModeToggle).setOnClickListener(v -> cbExamMode.toggle());
        p1.setOnClickListener(v -> { selectedDays[0] = 1; autoFillExamEnd.run(); });
        p3.setOnClickListener(v -> { selectedDays[0] = 3; autoFillExamEnd.run(); });
        p7.setOnClickListener(v -> { selectedDays[0] = 7; autoFillExamEnd.run(); });

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(form).create();
        AnimUtils.attachPress(startDateEt, startTimeEt, endDateEt, endTimeEt, p1, p3, p7, saveBtn);
        saveBtn.setOnClickListener(view -> {
            if (!canEdit()) return;
            String name = subject.getText().toString().trim();
            String sDate = startDateEt.getText().toString().trim();
            String sTime = schedStart24[0];
            String eDate = endDateEt.getText().toString().trim();
            String eTime = schedEnd24[0];
            if (name.isEmpty() || sDate.isEmpty() || eDate.isEmpty()) {
                Toast.makeText(
                        requireContext(),
                        LanguageManager.text(requireContext(), "Enter title, start, and end dates.", "নাম, Start এবং End তারিখ দাও।"),
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }
            if (parseDateTimeMs(eDate, eTime, tzId) <= parseDateTimeMs(sDate, sTime, tzId)) {
                Toast.makeText(
                        requireContext(),
                        LanguageManager.text(requireContext(), "End time must be after start time.", "End সময় অবশ্যই Start সময়ের পরে হতে হবে।"),
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }
            exams.add(new ExamItem(UUID.randomUUID().toString(), name, sDate, sTime, eDate, eTime, cbExamMode.isChecked(), tzId));
            saveExamsNow();
            prepareExamListTransition();
            adapter.onItemAdded(exams.size() - 1);
            dialog.dismiss();
        });
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void stylePresetButton(MaterialButton btn, boolean active, String label) {
        btn.setText(label);
        if (active) {
            ThemePaletteManager.applyAccentBackground(btn, 10);
            btn.setTextColor(0xFFFFFFFF);
        } else {
            ThemePaletteManager.applyNeutralOutline(btn, 10);
        }
    }

    private String addDaysIso(String isoDate, int days) {
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setLenient(false);
            Date d = fmt.parse(isoDate);
            if (d == null) return isoDate;
            Calendar cal = Calendar.getInstance();
            cal.setTime(d);
            cal.add(Calendar.DAY_OF_YEAR, days);
            return fmt.format(cal.getTime());
        } catch (Exception ignored) {
            return isoDate;
        }
    }

    private long parseDateTimeMs(String dateStr, String timeStr, String tzId) {
        try {
            String[] dp = (dateStr == null ? "" : dateStr.trim()).split("-");
            String[] tp = (timeStr == null ? "00:00" : timeStr.trim()).split(":");
            if (dp.length != 3 || tp.length != 2) return 0L;
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(tzId));
            cal.setLenient(false);
            cal.set(
                    Integer.parseInt(dp[0]),
                    Integer.parseInt(dp[1]) - 1,
                    Integer.parseInt(dp[2]),
                    Integer.parseInt(tp[0]),
                    Integer.parseInt(tp[1]),
                    0
            );
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String normalizeDigits(String raw) {
        return raw.replace('০', '0').replace('১', '1').replace('২', '2')
                .replace('৩', '3').replace('৪', '4').replace('৫', '5')
                .replace('৬', '6').replace('৭', '7').replace('৮', '8')
                .replace('৯', '9');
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
        if (adapter != null) adapter.refreshAccess();
    }

    private void setEditable(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.45f);
    }

    private DefaultItemAnimator createExamItemAnimator() {
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setAddDuration(220L);
        itemAnimator.setRemoveDuration(0L);
        itemAnimator.setMoveDuration(200L);
        itemAnimator.setChangeDuration(180L);
        return itemAnimator;
    }

    private void syncExamItemAnimator() {
        if (!isAdded() || rv == null) return;
        if (AnimUtils.areAnimationsEnabled(requireContext())) {
            if (rv.getItemAnimator() == null) {
                rv.setItemAnimator(createExamItemAnimator());
            }
        } else {
            rv.setItemAnimator(null);
        }
    }

    private void prepareExamListTransition() {
        if (!isAdded() || rv == null) return;
        syncExamItemAnimator();
        if (!AnimUtils.areAnimationsEnabled(requireContext())) {
            return;
        }
        if (examListContainer != null && examListContainer.isAttachedToWindow()) {
            TransitionManager.endTransitions(examListContainer);
            ChangeBounds transition = new ChangeBounds();
            transition.setDuration(200L);
            transition.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            transition.excludeChildren(rv, true);
            TransitionManager.beginDelayedTransition(examListContainer, transition);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (prefs != null) {
            prefs.registerOnSharedPreferenceChangeListener(prefsListener);
            if (lastKnownExamsJson != null
                    && !pendingSave
                    && (adapter == null || !adapter.hasPendingDeletes())) {
                String currentJson = prefs.getString("exams", "[]");
                if (!currentJson.equals(lastKnownExamsJson)) {
                    scheduleExamRefresh();
                }
            }
        }
        syncExamItemAnimator();
        applyBrandingAndCopy();
        applyAccess();
    }

    @Override
    public void onPause() {
        mainHandler.removeCallbacks(refreshExamsRunnable);
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        }
        if (adapter != null && adapter.flushPendingDeletes()) {
            pendingSave = true;
        }
        if (pendingSave) {
            saveExamsNow();
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacks(saveExamsRunnable);
        mainHandler.removeCallbacks(refreshExamsRunnable);
        if (examListContainer != null) {
            TransitionManager.endTransitions(examListContainer);
        }
        super.onDestroyView();
    }
}
package com.sakib.portebo.ui;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.util.Motion;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.ui.adapter.DailyRoutineAdapter;
import com.sakib.portebo.ui.adapter.ExamAdapter;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.SuccessSnackbar;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public class RoutineFragment extends Fragment {
    public static final int MAX_VISIBLE_ROWS = 3;

    private static final long UNDO_SNACKBAR_MS = 5000L;
    private static final float SWIPE_THRESHOLD = 0.40f;
    private static final float MAX_SWIPE_TILT_DEG = 8f;
    private static final ExecutorService EXAMS_IO = Executors.newSingleThreadExecutor();
    private static volatile List<ExamItem> cachedExamsSnapshot = null;

    private enum DailyChangeType {
        SINGLE_ADD,
        SINGLE_UPDATE,
        SINGLE_REMOVE,
        BULK_REPLACE
    }

    private enum ExamChangeType {
        SINGLE_ADD,
        SINGLE_REMOVE,
        BULK_REPLACE
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean firstDrawLogged;
    private RecyclerView rvDaily;
    private DailyRoutineAdapter dailyAdapter;
    private final List<DailyRoutine> dailyRoutines = new ArrayList<>();
    private int dailyListEpoch = 0;
    private boolean isWritingDailySelf;
    private final Runnable refreshDailyRunnable = () -> {
        if (!isAdded() || dailyAdapter == null || dailyAdapter.hasPendingDeletes()) return;
        syncDailyRoutineFromPrefs();
    };
    private final Runnable hideDailyIfEmptyRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAdded() || rvDaily == null || !dailyRoutines.isEmpty()) {
                return;
            }
            if (rvDaily.hasPendingAdapterUpdates()
                    || rvDaily.getChildCount() > 0
                    || (rvDaily.getItemAnimator() != null && rvDaily.getItemAnimator().isRunning())) {
                if (rvDaily.isAttachedToWindow()) {
                    rvDaily.postOnAnimation(this);
                } else {
                    mainHandler.postDelayed(this, 16L);
                }
                return;
            }
            rvDaily.setVisibility(View.GONE);
        }
    };
    private RecyclerView rv;
    private ExamAdapter adapter;
    private final List<ExamItem> exams = new ArrayList<>();
    private int cachedExamRowHeightPx = -1;
    private int examListEpoch = 0;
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
                if ("daily_enabled".equals(key)
                        || "start".equals(key)
                        || "end".equals(key)
                        || "timezone_id".equals(key)) {
                    if (!isWritingDailySelf) {
                        scheduleDailyRefresh();
                    }
                    return;
                }
                if (!"exams".equals(key)) return;
                if (isWritingExamsSelf || pendingSave) return;
                String currentJson = sharedPreferences.getString("exams", "[]");
                if (currentJson.equals(lastKnownExamsJson)) return;
                scheduleExamRefresh();
            };
    private View rootView;
    @Nullable
    private AppToast.Handle activeDeleteToast;
    private final Paint swipeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF swipeBgRect = new RectF();
    private TextView noCancelTitle, noCancelDesc, dailyTitle, dailyDesc, quickTitle, quickDesc, examTitle, examDesc;
    private ImageButton dailyInfoBtn, quickInfoBtn, examInfoBtn;
    private MaterialButton saveRoutineBtn, lock1hBtn, lock2hBtn, lock4hBtn, addExamBtn;
    @Nullable
    private AnimUtils.ScrollRevealHelper scrollRevealHelper;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
        cachedExamRowHeightPx = -1;
        rootView = inflater.inflate(R.layout.fragment_routine, container, false);
        prefs = requireContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        noCancelTitle = rootView.findViewById(R.id.tvNoCancelTitle);
        noCancelDesc = rootView.findViewById(R.id.tvNoCancelDesc);
        dailyTitle = rootView.findViewById(R.id.tvDailyRoutineTitle);
        dailyInfoBtn = rootView.findViewById(R.id.btnDailyRoutineInfo);
        dailyDesc = rootView.findViewById(R.id.tvDailyRoutineDesc);
        quickTitle = rootView.findViewById(R.id.tvQuickLockTitle);
        quickInfoBtn = rootView.findViewById(R.id.btnQuickLockInfo);
        quickDesc = rootView.findViewById(R.id.tvQuickLockDesc);
        examTitle = rootView.findViewById(R.id.tvExamRoutineTitle);
        examInfoBtn = rootView.findViewById(R.id.btnExamRoutineInfo);
        examDesc = rootView.findViewById(R.id.tvExamRoutineDesc);
        saveRoutineBtn = rootView.findViewById(R.id.btnSaveRoutine);
        lock1hBtn = rootView.findViewById(R.id.btnLock1Hour);
        lock2hBtn = rootView.findViewById(R.id.btnLock2Hour);
        lock4hBtn = rootView.findViewById(R.id.btnLock4Hour);
        addExamBtn = rootView.findViewById(R.id.btnAddExam);
        start = rootView.findViewById(R.id.etRoutineStart);
        end = rootView.findViewById(R.id.etRoutineEnd);

        rvDaily = rootView.findViewById(R.id.rvDailyRoutine);
        rvDaily.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvDaily.setClipChildren(false);
        syncDailyItemAnimator();
        dailyRoutines.clear();
        dailyAdapter = new DailyRoutineAdapter(
                requireContext(),
                dailyRoutines,
                new DailyRoutineAdapter.DeleteListener() {
                    @Override
                    public void onDeleteStarted(DailyRoutine item, int originalPosition) {
                        cancelScheduledDailyRefresh();
                        dailyListEpoch++;
                        cancelDailyRoutineNow(item);
                    }

                    @Override
                    public void onRemoveRequested(DailyRoutine item, int currentPosition, int originalPosition) {
                        applyDailyListChange(DailyChangeType.SINGLE_REMOVE, item, currentPosition, null);
                    }

                    @Override
                    public void onDeleteCompleted(DailyRoutine item, int originalPosition) {
                        showDailyUndoSnackbar(item);
                    }
                }
        );
        rvDaily.setAdapter(dailyAdapter);
        DailyRoutine routine = PrefsManager.getDailyRoutine(requireContext());
        List<DailyRoutine> initialDaily = new ArrayList<>();
        if (routine.isEnabled()) {
            initialDaily.add(routine);
        }
        applyDailyListChange(DailyChangeType.BULK_REPLACE, null, RecyclerView.NO_POSITION, initialDaily);
        attachSwipeToDelete(rvDaily, new SwipeHandler() {
            @Override
            public boolean isDeleting(RecyclerView.ViewHolder holder) {
                return dailyAdapter != null && dailyAdapter.isDeleting(holder);
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder holder) {
                if (dailyAdapter != null) {
                    dailyAdapter.onSwipedDelete(holder);
                }
            }
        });

        rv = rootView.findViewById(R.id.rvExams);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setNestedScrollingEnabled(true);
        rv.setClipChildren(false);
        rv.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView recyclerView, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN
                        && (recyclerView.canScrollVertically(-1) || recyclerView.canScrollVertically(1))) {
                    if (recyclerView.getParent() != null) {
                        recyclerView.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                return false;
            }
        });
        syncExamItemAnimator();
        adapter = new ExamAdapter(requireContext(), exams, this::scheduleSaveExams, null);
        adapter.setDeleteListener(new ExamAdapter.DeleteListener() {
            @Override
            public void onDeleteStarted(ExamItem item, int originalPosition) {
                cancelScheduledExamRefresh();
                examListEpoch++;
                saveExamsListNow(adapter.getActiveItemsSnapshot());
            }

            @Override
            public void onRemoveRequested(ExamItem item, int currentPosition, int originalPosition) {
                applyExamListChange(ExamChangeType.SINGLE_REMOVE, item, currentPosition, null);
            }

            @Override
            public void onDeleteCompleted(ExamItem item, int originalPosition) {
                showExamUndoSnackbar(item, originalPosition);
            }
        });
        rv.setAdapter(adapter);
        attachSwipeToDelete(rv, new SwipeHandler() {
            @Override
            public boolean isDeleting(RecyclerView.ViewHolder holder) {
                return adapter != null && adapter.isDeleting(holder);
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder holder) {
                if (adapter != null) {
                    adapter.onSwipedDelete(holder);
                }
            }
        });

        if (cachedExamsSnapshot != null) {
            applyExamListChange(ExamChangeType.BULK_REPLACE, null, RecyclerView.NO_POSITION, cachedExamsSnapshot);
            lastKnownExamsJson = serializeExamsJson(exams);
        } else {
            lastKnownExamsJson = null;
            syncExamContainerHeight(true);
            loadExamsAsync();
        }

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
            dismissDeleteSnackbar();
            String from = dailyStart24;
            String to = dailyEnd24;
            String tzId = TimeZone.getDefault().getID();
            DailyRoutine saved = new DailyRoutine(true, from, to, tzId);
            isWritingDailySelf = true;
            try {
                PrefsManager.saveDailyRoutine(requireContext(), saved);
                AlarmScheduler.scheduleDaily(requireContext(), from, to, tzId);
            } finally {
                isWritingDailySelf = false;
            }
            if (dailyAdapter != null && dailyAdapter.hasPendingDeletes()) {
                dailyAdapter.flushPendingDeletes();
            }
            applyDailyListChange(
                    dailyRoutines.isEmpty() ? DailyChangeType.SINGLE_ADD : DailyChangeType.SINGLE_UPDATE,
                    saved,
                    0,
                    null
            );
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
                String hStr = BengaliDateFormat.digits(requireContext(), String.valueOf(hours));
                String mStr = BengaliDateFormat.digits(requireContext(), String.valueOf(mins));
                if (hours > 0L && mins > 0L) {
                    durationText = getString(R.string.duration_hm_short, hStr, mStr);
                } else if (hours > 0L) {
                    durationText = getString(R.string.duration_h_short, hStr);
                } else {
                    durationText = getString(R.string.duration_m_short, mStr);
                }
                snackText = getString(R.string.routine_saved_starts_in, durationText);
            } else {
                snackText = getString(R.string.routine_daily_saved);
            }
            SuccessSnackbar.show(rootView, snackText);
        });
        addExamBtn.setOnClickListener(v -> showAdd());
        if (dailyInfoBtn != null) {
            dailyInfoBtn.setOnClickListener(v ->
                    InfoPopover.show(dailyInfoBtn, R.string.info_daily_routine_title, R.string.info_daily_routine_body)
            );
        }
        if (quickInfoBtn != null) {
            quickInfoBtn.setOnClickListener(v ->
                    InfoPopover.show(quickInfoBtn, R.string.info_quick_lock_title, R.string.info_quick_lock_body)
            );
        }
        if (examInfoBtn != null) {
            examInfoBtn.setOnClickListener(v ->
                    InfoPopover.show(examInfoBtn, R.string.info_exam_routine_title, R.string.info_exam_routine_body)
            );
        }
        AnimUtils.attachPress(saveRoutineBtn, lock1hBtn, lock2hBtn, lock4hBtn, addExamBtn, start, end, dailyInfoBtn, quickInfoBtn, examInfoBtn);
        applyBrandingAndCopy();
        applyAccess();
        DebugLog.add("Perf: RoutineFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return rootView;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        super.onViewCreated(view, savedInstanceState);
        if (view instanceof NestedScrollView) {
            scrollRevealHelper = AnimUtils.ScrollRevealHelper.attach((NestedScrollView) view);
        }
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

    private void applyExamListChange(
            ExamChangeType type,
            @Nullable ExamItem singleItem,
            int index,
            @Nullable List<ExamItem> bulkItems
    ) {
        if (!isAdded() || adapter == null || rv == null) return;
        cancelScheduledExamRefresh();

        if (type == ExamChangeType.BULK_REPLACE) {
            examListEpoch++;
            if (rv.getItemAnimator() != null) {
                rv.getItemAnimator().endAnimations();
            }
            List<ExamItem> deduped = new ArrayList<>();
            if (bulkItems != null) {
                Set<String> seen = new HashSet<>();
                for (ExamItem item : bulkItems) {
                    if (item != null && seen.add(ExamAdapter.itemKey(item))) {
                        deduped.add(item);
                    }
                }
            }
            adapter.submitList(deduped);
            syncExamContainerHeight(!deduped.isEmpty());
            return;
        }

        if (type == ExamChangeType.SINGLE_ADD) {
            if (singleItem == null) return;
            examListEpoch++;
            String targetKey = ExamAdapter.itemKey(singleItem);
            if (adapter.findPositionByKey(targetKey) != RecyclerView.NO_POSITION) {
                return;
            }
            int insertPos = Math.max(0, Math.min(index, exams.size()));
            boolean wasEmpty = exams.isEmpty();
            exams.add(insertPos, singleItem);
            saveExamsListNow(exams);
            if (wasEmpty) {
                if (rv.getItemAnimator() != null) {
                    rv.getItemAnimator().endAnimations();
                }
                syncExamContainerHeight(true);
            }
            adapter.onItemAdded(insertPos);
            scrollExamsToPosition(insertPos);
            return;
        }

        if (type == ExamChangeType.SINGLE_REMOVE) {
            examListEpoch++;
            int removePos = index;
            if (singleItem != null) {
                int found = adapter.findPositionByKey(ExamAdapter.itemKey(singleItem));
                if (found != RecyclerView.NO_POSITION) {
                    removePos = found;
                }
            }
            if (removePos < 0 || removePos >= exams.size()) return;
            exams.remove(removePos);
            adapter.notifyItemRemoved(removePos);
            if (exams.isEmpty()) {
                if (rv.getItemAnimator() != null) {
                    rv.getItemAnimator().endAnimations();
                }
                syncExamContainerHeight(false);
            }
        }
    }

    private void scrollExamsToPosition(int targetPosition) {
        if (rv == null) return;
        rv.post(() -> {
            if (!isAdded() || rv == null || targetPosition < 0 || targetPosition >= exams.size()) {
                return;
            }
            if (AnimUtils.areAnimationsEnabled(requireContext())) {
                rv.smoothScrollToPosition(targetPosition);
            } else {
                rv.scrollToPosition(targetPosition);
            }
        });
    }

    private void syncExamContainerHeight(boolean hasItems) {
        if (!isAdded() || rv == null) return;
        ViewGroup.LayoutParams lp = rv.getLayoutParams();
        if (lp == null) return;
        if (!hasItems || exams.isEmpty()) {
            if (rv.getVisibility() != View.GONE) {
                rv.setVisibility(View.GONE);
            }
            if (lp.height != 0) {
                lp.height = 0;
                rv.setLayoutParams(lp);
            }
            return;
        }
        int fixedHeight = measureSampleExamRowHeightPx() * MAX_VISIBLE_ROWS;
        if (rv.getVisibility() != View.VISIBLE) {
            rv.setVisibility(View.VISIBLE);
        }
        if (lp.height != fixedHeight) {
            lp.height = fixedHeight;
            rv.setLayoutParams(lp);
        }
    }

    private int measureSampleExamRowHeightPx() {
        if (cachedExamRowHeightPx > 0) {
            return cachedExamRowHeightPx;
        }
        Context ctx = requireContext();
        View sample = getLayoutInflater().inflate(R.layout.item_exam, rv, false);
        TextView sub = sample.findViewById(R.id.tvExamSubject);
        TextView date = sample.findViewById(R.id.tvExamDate);
        sub.setText("Sample");
        date.setText("2026-01-01 06:00 PM → 2026-01-01 10:00 PM");
        int availWidth = rv.getWidth();
        if (availWidth <= 0) {
            availWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels - ThemePaletteManager.dpToPx(ctx, 64));
        }
        int wSpec = View.MeasureSpec.makeMeasureSpec(availWidth, View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        sample.measure(wSpec, hSpec);
        int bottomMargin = 0;
        if (sample.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            bottomMargin = ((ViewGroup.MarginLayoutParams) sample.getLayoutParams()).bottomMargin;
        }
        cachedExamRowHeightPx = Math.max(ThemePaletteManager.dpToPx(ctx, 72), sample.getMeasuredHeight() + bottomMargin);
        return cachedExamRowHeightPx;
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        ThemePaletteManager.applyAccentBackground(saveRoutineBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock1hBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock2hBtn, 14);
        ThemePaletteManager.applyNeutralOutline(lock4hBtn, 14);
        ThemePaletteManager.applyAccentOutline(addExamBtn, 1, 14);

        noCancelTitle.setText(R.string.no_cancel_rule_title);
        noCancelDesc.setText(R.string.no_cancel_rule_desc);
        dailyTitle.setText(R.string.daily_focus_title);
        dailyDesc.setText(R.string.daily_focus_how_it_works);
        saveRoutineBtn.setText(R.string.btn_save_routine);
        quickTitle.setText(R.string.quick_lockdown_title);
        quickDesc.setText(R.string.quick_lockdown_desc);
        lock1hBtn.setText(R.string.btn_1_hour);
        lock2hBtn.setText(R.string.btn_2_hour);
        lock4hBtn.setText(R.string.btn_4_hour);
        examTitle.setText(R.string.exam_routine_title);
        examDesc.setText(R.string.exam_routine_desc);
        addExamBtn.setText(R.string.btn_add_exam_date);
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
        String stored = isStart ? dailyStart24 : dailyEnd24;
        int[] hm = parseStoredOrNow(stored);
        int hour = hm[0];
        int minute = hm[1];
        String title = getString(isStart ? R.string.routine_select_start_time : R.string.routine_select_end_time);
        ThemedTimePickerDialog.show(requireContext(), title, !isStart, hour, minute, (h, m) -> {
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
        PrefsManager.markQuickLockdownStarted(requireContext());
        AppToast.success(rootView != null ? rootView : getView(), getString(R.string.routine_lockdown_started));
    }

    private void cancelScheduledExamRefresh() {
        mainHandler.removeCallbacks(refreshExamsRunnable);
        if (rv != null) {
            rv.removeCallbacks(refreshExamsRunnable);
        }
    }

    private void scheduleExamRefresh() {
        cancelScheduledExamRefresh();
        if (rv != null && rv.isAttachedToWindow()) {
            rv.postOnAnimation(refreshExamsRunnable);
        } else {
            mainHandler.postDelayed(refreshExamsRunnable, 16L);
        }
    }

    private void loadExamsAsync() {
        final SharedPreferences sp = prefs;
        final int epochAtStart = examListEpoch;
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
            mainHandler.post(() -> {
                if (!isAdded() || adapter == null || epochAtStart != examListEpoch
                        || adapter.hasPendingDeletes() || pendingSave) {
                    return;
                }
                lastKnownExamsJson = rawJson;
                cachedExamsSnapshot = new ArrayList<>(parsed);
                applyExamListChange(ExamChangeType.BULK_REPLACE, null, RecyclerView.NO_POSITION, parsed);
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
        mainHandler.postDelayed(saveExamsRunnable, 16L);
    }

    private void saveExamsNow() {
        saveExamsListNow(exams);
    }

    private void saveExamsListNow(List<ExamItem> itemsToSave) {
        mainHandler.removeCallbacks(saveExamsRunnable);
        pendingSave = false;
        if (!isAdded() || !ParentControlManager.canEdit(requireContext())) return;
        List<ExamItem> snapshot = new ArrayList<>(itemsToSave);
        cachedExamsSnapshot = snapshot;
        String jsonStr = serializeExamsJson(snapshot);
        lastKnownExamsJson = jsonStr;
        isWritingExamsSelf = true;
        try {
            prefs.edit().putString("exams", jsonStr).apply();
            AlarmScheduler.scheduleExams(requireContext(), snapshot);
            lastKnownExamsJson = prefs.getString("exams", jsonStr);
        } catch (Exception ignored) {
        } finally {
            isWritingExamsSelf = false;
        }
    }

    private interface SwipeHandler {
        boolean isDeleting(RecyclerView.ViewHolder holder);
        void onSwiped(RecyclerView.ViewHolder holder);
    }

    private void resetSwipedViewState(View itemView) {
        Motion.cancelSwipeSpring(itemView);
        itemView.animate().cancel();
        itemView.setAlpha(1f);
        itemView.setTranslationX(0f);
        itemView.setTranslationY(0f);
        itemView.setRotation(0f);
        itemView.setScaleX(1f);
        itemView.setScaleY(1f);
    }

    private void attachSwipeToDelete(RecyclerView targetRv, SwipeHandler handler) {
        final RecyclerView.ViewHolder[] activeSwipeHolder = {null};
        final RecyclerView.ViewHolder[] pendingSpringHolder = {null};
        final float[] activeSwipeDx = {0f};
        final float[] activeSwipeRot = {0f};
        final float[] pendingSpringDx = {0f};
        final float[] pendingSpringRot = {0f};
        ItemTouchHelper.SimpleCallback callback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            @Override
            public long getAnimationDuration(
                    @NonNull RecyclerView recyclerView,
                    int animationType,
                    float animateDx,
                    float animateDy
            ) {
                if (animationType == ItemTouchHelper.ANIMATION_TYPE_SWIPE_CANCEL
                        && activeSwipeHolder[0] != null
                        && AnimUtils.areAnimationsEnabled(recyclerView.getContext())) {
                    pendingSpringHolder[0] = activeSwipeHolder[0];
                    pendingSpringDx[0] = animateDx;
                    pendingSpringRot[0] = activeSwipeRot[0];
                    return 0L;
                }
                return super.getAnimationDuration(recyclerView, animationType, animateDx, animateDy);
            }
            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                if (!isAdded() || !ParentControlManager.canEdit(requireContext())) {
                    return 0;
                }
                if (handler.isDeleting(viewHolder)) {
                    return 0;
                }
                return makeMovementFlags(0, ItemTouchHelper.LEFT);
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return isAdded() && ParentControlManager.canEdit(requireContext());
            }

            @Override
            public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder viewHolder) {
                return SWIPE_THRESHOLD;
            }

            @Override
            public boolean onMove(
                    @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder,
                    @NonNull RecyclerView.ViewHolder target
            ) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                if (!isAdded() || !ParentControlManager.canEdit(requireContext())) {
                    int pos = viewHolder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION && targetRv.getAdapter() != null) {
                        if (targetRv.isComputingLayout()) {
                            targetRv.post(() -> {
                                RecyclerView.Adapter<?> a = targetRv.getAdapter();
                                if (a != null && pos >= 0 && pos < a.getItemCount()) {
                                    a.notifyItemChanged(pos);
                                }
                            });
                        } else {
                            targetRv.getAdapter().notifyItemChanged(pos);
                        }
                    }
                    return;
                }
                handler.onSwiped(viewHolder);
            }

            @Override
            public void onChildDraw(
                    @NonNull Canvas c,
                    @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder,
                    float dX,
                    float dY,
                    int actionState,
                    boolean isCurrentlyActive
            ) {
                View itemView = viewHolder.itemView;
                if (actionState != ItemTouchHelper.ACTION_STATE_SWIPE) {
                    super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
                    return;
                }

                int width = itemView.getWidth();
                int height = itemView.getHeight();
                if (isCurrentlyActive) {
                    Motion.cancelSwipeSpring(itemView);
                    activeSwipeHolder[0] = viewHolder;
                    activeSwipeDx[0] = dX;
                    activeSwipeRot[0] = itemView.getRotation();
                }

                if (width > 0 && height > 0 && dX < -1f) {
                    Context ctx = itemView.getContext();
                    float density = ctx.getResources().getDisplayMetrics().density;
                    float swipeFraction = Math.min(1f, Math.abs(dX) / width);

                    if (AnimUtils.areAnimationsEnabled(ctx)) {
                        float tiltFraction = Math.min(1f, Math.abs(dX) / Math.max(1f, width * 0.5f));
                        itemView.setPivotX(width * 0.5f);
                        itemView.setPivotY(height * 0.5f);
                        itemView.setRotation(-MAX_SWIPE_TILT_DEG * tiltFraction);
                    } else {
                        itemView.setRotation(0f);
                    }

                    float rowAlpha = itemView.getAlpha();
                    int left = itemView.getLeft();
                    int top = itemView.getTop();
                    int right = itemView.getRight();
                    int bottom = itemView.getBottom();
                    float cornerPx = 20f * density;
                    float overlapPx = 24f * density;
                    float bgLeft = Math.max(left, right + dX - overlapPx);

                    int saveCount = c.save();
                    c.clipRect(bgLeft, top, right, bottom);

                    swipeBgPaint.setColor(ContextCompat.getColor(ctx, R.color.tier_blacklist));
                    swipeBgPaint.setAlpha(Math.round(255f * rowAlpha));
                    swipeBgRect.set(left, top, right, bottom);
                    c.drawRoundRect(swipeBgRect, cornerPx, cornerPx, swipeBgPaint);

                    Drawable bin = ContextCompat.getDrawable(ctx, R.drawable.ic_delete);
                    if (bin != null) {
                        Drawable icon = DrawableCompat.wrap(bin.mutate());
                        DrawableCompat.setTint(icon, Color.WHITE);
                        int iconSize = Math.round(24f * density);
                        int iconMargin = Math.round(20f * density);
                        int iconRight = right - iconMargin;
                        int iconLeft = iconRight - iconSize;
                        int iconTop = top + (height - iconSize) / 2;
                        int iconBottom = iconTop + iconSize;
                        float iconAlpha = Math.min(1f, swipeFraction * 3.5f) * rowAlpha;
                        icon.setAlpha(Math.round(255f * iconAlpha));
                        icon.setBounds(iconLeft, iconTop, iconRight, iconBottom);
                        icon.draw(c);
                    }
                    c.restoreToCount(saveCount);
                } else {
                    itemView.setRotation(0f);
                }

                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                boolean shouldSpring = viewHolder == pendingSpringHolder[0]
                        && !handler.isDeleting(viewHolder)
                        && Math.abs(pendingSpringDx[0]) > 2f
                        && AnimUtils.areAnimationsEnabled(viewHolder.itemView.getContext());
                float startTx = pendingSpringDx[0];
                float startRot = pendingSpringRot[0];
                if (viewHolder == pendingSpringHolder[0]) {
                    pendingSpringHolder[0] = null;
                }
                if (viewHolder == activeSwipeHolder[0]) {
                    activeSwipeHolder[0] = null;
                }
                if (shouldSpring) {
                    viewHolder.itemView.setAlpha(1f);
                    viewHolder.itemView.setTranslationY(0f);
                    viewHolder.itemView.setScaleX(1f);
                    viewHolder.itemView.setScaleY(1f);
                    Motion.springSwipeBack(viewHolder.itemView, startTx, startRot);
                } else {
                    resetSwipedViewState(viewHolder.itemView);
                }
                viewHolder.itemView.setElevation(0f);
                if (!handler.isDeleting(viewHolder)) {
                    ViewGroup.LayoutParams lp = viewHolder.itemView.getLayoutParams();
                    if (lp != null && lp.height == 0) {
                        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                        viewHolder.itemView.setLayoutParams(lp);
                    }
                }
            }
        };
        new ItemTouchHelper(callback).attachToRecyclerView(targetRv);
    }

    private void cancelScheduledDailyRefresh() {
        mainHandler.removeCallbacks(refreshDailyRunnable);
        if (rvDaily != null) {
            rvDaily.removeCallbacks(refreshDailyRunnable);
        }
    }

    private void scheduleDailyRefresh() {
        cancelScheduledDailyRefresh();
        if (rvDaily != null && rvDaily.isAttachedToWindow()) {
            rvDaily.postOnAnimation(refreshDailyRunnable);
        } else {
            mainHandler.postDelayed(refreshDailyRunnable, 16L);
        }
    }

    private void cancelHideDailyIfEmpty() {
        mainHandler.removeCallbacks(hideDailyIfEmptyRunnable);
        if (rvDaily != null) {
            rvDaily.removeCallbacks(hideDailyIfEmptyRunnable);
        }
    }

    private void scheduleHideDailyIfEmpty() {
        cancelHideDailyIfEmpty();
        if (!isAdded() || rvDaily == null || !dailyRoutines.isEmpty()) return;
        if (!rvDaily.hasPendingAdapterUpdates()
                && rvDaily.getChildCount() == 0
                && (rvDaily.getItemAnimator() == null || !rvDaily.getItemAnimator().isRunning())) {
            rvDaily.setVisibility(View.GONE);
            return;
        }
        if (rvDaily.isAttachedToWindow()) {
            rvDaily.postOnAnimation(hideDailyIfEmptyRunnable);
        } else {
            mainHandler.postDelayed(hideDailyIfEmptyRunnable, 16L);
        }
    }

    private void endDailyAnimations() {
        if (rvDaily != null && rvDaily.getItemAnimator() != null) {
            rvDaily.getItemAnimator().endAnimations();
        }
    }

    private void applyDailyListChange(
            DailyChangeType type,
            @Nullable DailyRoutine singleItem,
            int index,
            @Nullable List<DailyRoutine> bulkItems
    ) {
        if (!isAdded() || dailyAdapter == null || rvDaily == null) return;
        if (rvDaily.isComputingLayout()) {
            rvDaily.post(() -> applyDailyListChange(type, singleItem, index, bulkItems));
            return;
        }
        cancelScheduledDailyRefresh();

        if (type == DailyChangeType.BULK_REPLACE) {
            dailyListEpoch++;
            dailyAdapter.flushPendingDeletes();
            endDailyAnimations();
            List<DailyRoutine> next = new ArrayList<>();
            if (bulkItems != null) {
                for (DailyRoutine item : bulkItems) {
                    if (item != null && item.isEnabled()) {
                        next.add(item);
                        break;
                    }
                }
            }
            if (!next.isEmpty()) {
                cancelHideDailyIfEmpty();
                if (rvDaily.getVisibility() != View.VISIBLE) {
                    rvDaily.setVisibility(View.VISIBLE);
                }
            }
            dailyAdapter.submitList(next);
            if (dailyRoutines.isEmpty()) {
                scheduleHideDailyIfEmpty();
            }
            return;
        }

        if (type == DailyChangeType.SINGLE_ADD || type == DailyChangeType.SINGLE_UPDATE) {
            if (singleItem == null) return;
            dailyListEpoch++;
            dailyAdapter.flushPendingDeletes();
            endDailyAnimations();
            cancelHideDailyIfEmpty();
            if (rvDaily.getVisibility() != View.VISIBLE) {
                rvDaily.setVisibility(View.VISIBLE);
            }
            if (dailyRoutines.isEmpty()) {
                dailyRoutines.add(singleItem);
                dailyAdapter.onItemAdded(0);
            } else {
                dailyAdapter.replaceItemAt(0, singleItem);
            }
            return;
        }

        if (type == DailyChangeType.SINGLE_REMOVE) {
            dailyListEpoch++;
            endDailyAnimations();
            int removePos = singleItem != null ? dailyAdapter.findPositionByItem(singleItem) : index;
            if (removePos < 0 || removePos >= dailyRoutines.size()) return;
            dailyAdapter.removeItemAt(removePos);
            if (dailyRoutines.isEmpty()) {
                scheduleHideDailyIfEmpty();
            }
        }
    }

    private void cancelDailyRoutineNow(DailyRoutine item) {
        if (!isAdded() || !ParentControlManager.canEdit(requireContext())) return;
        isWritingDailySelf = true;
        try {
            PrefsManager.saveDailyRoutine(
                    requireContext(),
                    new DailyRoutine(false, item.getStartTime(), item.getEndTime(), item.getTimezoneId())
            );
            AlarmScheduler.cancelDailyAlarms(requireContext());
        } finally {
            isWritingDailySelf = false;
        }
    }

    private void showDailyUndoSnackbar(DailyRoutine deleted) {
        final int epochAtShow = dailyListEpoch;
        final boolean[] undone = {false};
        showUndoSnackbar(() -> {
            if (undone[0]) return;
            if (!isAdded() || dailyAdapter == null || epochAtShow != dailyListEpoch) return;
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            undone[0] = true;
            DailyRoutine restored = new DailyRoutine(true, deleted.getStartTime(), deleted.getEndTime(), deleted.getTimezoneId());
            isWritingDailySelf = true;
            try {
                PrefsManager.saveDailyRoutine(requireContext(), restored);
                AlarmScheduler.scheduleDaily(requireContext(), restored.getStartTime(), restored.getEndTime(), restored.getTimezoneId());
            } finally {
                isWritingDailySelf = false;
            }
            applyDailyListChange(
                    dailyRoutines.isEmpty() ? DailyChangeType.SINGLE_ADD : DailyChangeType.SINGLE_UPDATE,
                    restored,
                    0,
                    null
            );
        });
    }

    private void showExamUndoSnackbar(ExamItem deleted, int originalPosition) {
        showUndoSnackbar(() -> {
            if (!isAdded() || adapter == null || !ParentControlManager.requireEditAccess(requireContext())) return;
            int restorePos = Math.max(0, Math.min(originalPosition, exams.size()));
            applyExamListChange(ExamChangeType.SINGLE_ADD, deleted, restorePos, null);
        });
    }

    private void showUndoSnackbar(Runnable undoAction) {
        if (!isAdded() || rootView == null) return;
        dismissDeleteSnackbar();
        activeDeleteToast = AppToast.info(
                rootView,
                null,
                getString(R.string.routine_deleted_snackbar),
                getString(R.string.routine_undo),
                undoAction
        );
    }

    private void dismissDeleteSnackbar() {
        if (activeDeleteToast != null) {
            AppToast.Handle handle = activeDeleteToast;
            activeDeleteToast = null;
            handle.dismiss();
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

        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        int offThumb = ThemeColors.get(requireContext(), R.color.text_secondary);
        int offTrack = ThemeColors.get(requireContext(), R.color.border_card);
        int onTrack = ColorUtils.setAlphaComponent(accent, 110);
        final String tzId = TimeZone.getDefault().getID();

        title.setText(R.string.exam_routine_title);
        subtitle.setText(R.string.sched_lockdown_subtitle);
        subject.setHint(R.string.sched_lockdown_title_hint);
        startLabel.setText(R.string.sched_lockdown_starts);
        endLabel.setText(R.string.sched_lockdown_ends);
        examModeLabel.setText(R.string.sched_exam_mode_toggle_label);
        examModeDesc.setText(R.string.exam_mode_desc);
        saveBtn.setText(R.string.btn_save_scheduled_lockdown);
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
            stylePresetButton(p1, selectedDays[0] == 1, getString(R.string.exam_preset_1d));
            stylePresetButton(p3, selectedDays[0] == 3, getString(R.string.exam_preset_3d));
            stylePresetButton(p7, selectedDays[0] == 7, getString(R.string.exam_preset_7d));
            long startMs = parseDateTimeMs(startDateEt.getText().toString(), schedStart24[0], tzId);
            long endMs = parseDateTimeMs(endDateEt.getText().toString(), schedEnd24[0], tzId);
            long diffMs = Math.max(0L, endMs - startMs);
            long d = diffMs / 86_400_000L;
            long h = (diffMs % 86_400_000L) / 3_600_000L;
            countdownPreview.setText(getString(
                    R.string.sched_exam_countdown_preview,
                    BengaliDateFormat.digits(requireContext(), String.valueOf(d)),
                    BengaliDateFormat.digits(requireContext(), String.valueOf(h)),
                    endDateEt.getText().toString()
            ));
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
                    getString(R.string.routine_select_start_time),
                    false,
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
                    getString(R.string.routine_select_end_time),
                    true,
                    hm[0], hm[1],
                    (h, m) -> {
                        schedEnd24[0] = String.format(Locale.US, "%02d:%02d", h, m);
                        endTimeEt.setText(BengaliDateFormat.formatTime(requireContext(), h, m));
                        refreshPresetsAndCountdown.run();
                    });
        });

        cbExamMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            AnimUtils.animateSwitchColors(cbExamMode, isChecked, offThumb, accent, offTrack, onTrack, true);
            ViewGroup parent = presetsLayout.getParent() instanceof ViewGroup ? (ViewGroup) presetsLayout.getParent() : null;
            AnimUtils.setSectionExpanded(parent, presetsLayout, null, isChecked, true);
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
            dismissDeleteSnackbar();
            String name = subject.getText().toString().trim();
            String sDate = startDateEt.getText().toString().trim();
            String sTime = schedStart24[0];
            String eDate = endDateEt.getText().toString().trim();
            String eTime = schedEnd24[0];
            if (name.isEmpty() || sDate.isEmpty() || eDate.isEmpty()) {
                AppToast.warning(requireActivity(), getString(R.string.sched_lockdown_missing_fields));
                return;
            }
            if (parseDateTimeMs(eDate, eTime, tzId) <= parseDateTimeMs(sDate, sTime, tzId)) {
                AppToast.warning(requireActivity(), getString(R.string.sched_lockdown_end_before_start));
                return;
            }
            ExamItem created = new ExamItem(UUID.randomUUID().toString(), name, sDate, sTime, eDate, eTime, cbExamMode.isChecked(), tzId);
            applyExamListChange(ExamChangeType.SINGLE_ADD, created, exams.size(), null);
            dialog.dismiss();
            SuccessSnackbar.show(rootView, getString(R.string.scheduled_lockdown_saved));
        });
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void stylePresetButton(MaterialButton btn, boolean active, String label) {
        btn.setText(label);
        if (active) {
            ThemePaletteManager.applyAccentBackground(btn, 10);
            if (!ThemePaletteManager.isPaletteActive(btn.getContext())) {
                btn.setTextColor(0xFFFFFFFF);
            }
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
        if (dailyAdapter != null) dailyAdapter.refreshAccess();
        if (adapter != null) adapter.refreshAccess();
    }

    private void setEditable(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.45f);
    }

    private DefaultItemAnimator createRoutineItemAnimator() {
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setSupportsChangeAnimations(false);
        itemAnimator.setAddDuration(220L);
        itemAnimator.setRemoveDuration(0L);
        itemAnimator.setMoveDuration(200L);
        itemAnimator.setChangeDuration(0L);
        return itemAnimator;
    }

    private void syncDailyItemAnimator() {
        if (!isAdded() || rvDaily == null) return;
        if (AnimUtils.areAnimationsEnabled(requireContext())) {
            RecyclerView.ItemAnimator current = rvDaily.getItemAnimator();
            if (current == null) {
                rvDaily.setItemAnimator(createRoutineItemAnimator());
            } else if (current instanceof SimpleItemAnimator) {
                ((SimpleItemAnimator) current).setSupportsChangeAnimations(false);
            }
        } else {
            rvDaily.setItemAnimator(null);
        }
    }

    private void syncExamItemAnimator() {
        if (!isAdded() || rv == null) return;
        if (AnimUtils.areAnimationsEnabled(requireContext())) {
            if (rv.getItemAnimator() == null) {
                rv.setItemAnimator(createRoutineItemAnimator());
            }
        } else {
            rv.setItemAnimator(null);
        }
    }

    private void syncDailyRoutineFromPrefs() {
        if (!isAdded() || dailyAdapter == null || dailyAdapter.hasPendingDeletes()) return;
        DailyRoutine latest = PrefsManager.getDailyRoutine(requireContext());
        List<DailyRoutine> target = new ArrayList<>();
        if (latest.isEnabled()) {
            target.add(latest);
        }
        applyDailyListChange(DailyChangeType.BULK_REPLACE, null, RecyclerView.NO_POSITION, target);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            InfoPopover.dismiss();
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
        syncDailyItemAnimator();
        syncExamItemAnimator();
        scheduleDailyRefresh();
        if (dailyAdapter != null) {
            dailyAdapter.refreshCopy();
        }
        applyBrandingAndCopy();
        applyAccess();
    }

    @Override
    public void onPause() {
        cancelScheduledDailyRefresh();
        cancelHideDailyIfEmpty();
        cancelScheduledExamRefresh();
        dismissDeleteSnackbar();
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        }
        if (dailyAdapter != null) {
            dailyAdapter.flushPendingDeletes();
            endDailyAnimations();
            if (rvDaily != null && dailyRoutines.isEmpty()
                    && !rvDaily.hasPendingAdapterUpdates() && rvDaily.getChildCount() == 0) {
                rvDaily.setVisibility(View.GONE);
            }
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
        InfoPopover.dismiss();
        if (scrollRevealHelper != null) {
            scrollRevealHelper.unregister();
            scrollRevealHelper = null;
        }
        dismissDeleteSnackbar();
        mainHandler.removeCallbacks(saveExamsRunnable);
        cancelScheduledDailyRefresh();
        cancelHideDailyIfEmpty();
        cancelScheduledExamRefresh();
        if (dailyAdapter != null) {
            dailyAdapter.flushPendingDeletes();
            dailyAdapter.endRunningAnimations();
        }
        if (adapter != null) {
            adapter.endRunningAnimations();
        }
        super.onDestroyView();
    }
}
# PROTECTED BEHAVIOR (do not change unless a task explicitly says so)
Lockdown
- Saving a Daily routine whose start time is slightly in the past (e.g. 4:47 when it is 4:48) starts the lockdown immediately.
- Editing a routine's time re-evaluates it and can bypass that lockdown (useful if the time was set by mistake).
- Deleting a routine does not stop a lockdown that is already running.
- Clock-tamper protection: trustedNow, BOOT_COUNT, drift offset (PrefsManager.syncClockAndGetTrustedNow, LockdownManager). Quick lockdown survives reboot.
- Daily and Scheduled routines use the time zone saved when they were created.
Greylist and overlays
- Greylist quota does not drain while the screen is off; checkpoints survive process death.
- Doomscroll check: Yes closes the app and starts a 15 s cooldown; No has a daily skip limit.
- A Greylist app with used-up quota is blocked on every attempt.
- A Blacklist app is blocked during a lockdown on every attempt.
Updates and releases
- Update check uses the github.com releases/latest redirect (no API); download URL is releases/download/<tag>/PorteBo-<tag>.apk.
- Release tag format vX.Y.Z; asset named exactly PorteBo-vX.Y.Z.apk.
- Every release APK must be signed with the same key as before (Android debug key). Never create a new key.
- Release build: R8 on. mapping.txt stays private: never in git or on GitHub.
Do not modify unless the task says so
- AppMonitorService.java, OverlayManager.java, LockdownManager.java, AlarmScheduler.java, UpdateManager.java, PorteBoApp.java, the clock logic in PrefsManager.
Block overlay (Fix 20 and Fix 23)
- A pending app event is kept when a launcher or system-UI event arrives within STALE_REPLACE_MS (200 ms). This stops blocked apps slipping through.
- The Blacklist and Greylist "Time up" block overlay holds exactly 5 s (BLOCK_HOLD_MS). It is hidden only by Close, expiry, lockdown end, screen off or service shutdown. Soft hides from foreground checks are ignored during the hold. After Close or expiry it appears again only for a new open attempt of a blocked app.
- An active Greylist session ignores a launcher/transient event arriving within STALE_ACTIVE_EXIT_MS of the app's last event (ACTIVE keep).
## Fix 50 (Greylist timer vs floating window / split screen / PiP)
- resolveCurrentRootPackage() must keep returning null (legacy behavior). getWindows() (canRetrieveWindowContent=true, flagRetrieveInteractiveWindows) is used only for the Fix 50 decisions. Do not remove the WINDOWS, YES_EXIT_CHECK, START_CHECK, USED commit, BUBBLE state and WATCHDOG debug log lines.
- Stage 2: the Greylist session stays active while an application window (type 1) of activePkg is still listed (focused, floating, split or PiP). A launcher/transient event while activePkg is active and focused is ignored (KEEP_FOCUSED). It pauses only when no application window of activePkg remains (PAUSE), re-checked on empty-package TYPE_WINDOWS_CHANGED events while in KEEP_VISIBLE.
- Stage 3: the timer bubble stays visible in KEEP_VISIBLE for launcher, uncategorized and whitelist apps. It is still hidden for Blacklist, expired Greylist, quota expiry, doomscroll, pause, screen off and unbind.
- Stage 3b: the window decision is computed BEFORE clearDoomscrollPause(). A pending Doomscroll check is kept (keep_pending) while the window is still listed.
- Stage 3c: after "Yes" on the Doomscroll check, a 1.5 s check (yesExitCheckRunnable) looks at getWindows(). If the Greylist app still has an application window, a parallel session starts and counts while the cooldown runs independently; otherwise the normal cooldown logic applies. The cooldown re-entry path commits the live elapsed time before it re-reads used seconds.
- Stage 3d: onStableForeground() verifies with getWindows() that an application window of the package is listed before it starts a Greylist session (one 400 ms retry, then reject). A getWindows() failure counts as accepted.
- Stage 3e: while a Greylist session counts, sessionWatchdogRunnable checks every 1.5 s that an application window of activePkg is listed. After 2 consecutive misses the session is paused through pauseActiveGreylistSession(true), charging only up to the last time the window was seen (+1.5 s). A getWindows() failure counts as present. Do not remove or loosen the watchdog.

## Earlier additions
- Block overlay: it holds for BLOCK_HOLD_MS (5 s) and the re-open guard (REOPEN_GUARD_MS, 600 ms) stays.
- PENDING keep (STALE_REPLACE_MS, 200 ms) and ACTIVE keep (STALE_ACTIVE_EXIT_MS, 300 ms) stay as they are.
- (Applies from Fix 47 stage 3 on; until then tier changes are written immediately.) App Tiers uses staged edits: tier pills, quota steppers and mute toggles are written only by Save, in one transaction, with one notification, then the lockdown is re-evaluated through the same entry the routine save uses. Leaving with pending changes asks Save or Discard.
- Usage data stays on the device (daily snapshots for 45 days). Nothing is sent anywhere.
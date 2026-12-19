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
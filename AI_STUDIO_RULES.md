# AI STUDIO RULES (read this and PROTECTED.md before every task)
Project: PorteBo, native Android, Java, minSdk 24, targetSdk 34, package com.sakib.portebo. Sideloaded from GitHub Releases, offline, zero cost. I'm not a coder: give output I can apply without guessing.
1. Read the current repo files for every task. If you can't open a file, say so; never guess or restore code from memory or earlier chats.
2. Output: numbered steps; for each file: FILE path / FIND (exact text from the repo, unique) / REPLACE WITH. New files in full. Never return whole existing files. End with FILES CHANGED, FILES CHECKED BUT NOT TOUCHED, and how to test.
3. Before answering, check every class, method, resource id and import you use exists in the repo, and every reference to anything you remove or rename. You can't build, so say "not sure" where unsure.
4. Do only the task. No extra features, refactors or cleanups. Don't rename or delete classes, methods, fields, SharedPreferences keys, resource IDs or manifest entries unless the task requires it, and say what you removed and why.
5. No new permissions or dependencies without asking. Keep APIs usable on API 24 or guard with SDK_INT. Skip animations when AnimUtils.areAnimationsEnabled is false. English and Bengali strings: add only, never delete existing.
6. Don't touch unless the task says so: AppMonitorService, OverlayManager, LockdownManager, AlarmScheduler, UpdateManager, PorteBoApp, clock logic in PrefsManager. Never violate PROTECTED.md.
7. If a task has several parts, do one at a time and wait for me to say "next".
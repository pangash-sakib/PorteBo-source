# AI STUDIO RULES (read this and PROTECTED.md before every task)
Project: PorteBo, native Android, Java, minSdk 24, targetSdk 34, package com.sakib.portebo. Branch: main. Offline, zero cost. I'm not a coder.
0. Start every reply with "LAST COMMIT: <latest commit message>". If I name a previous fix and no recent commit says "fix <name> tested", change nothing and wait.
1. Read the current files for every task. Never guess or restore code from memory.
2. Do not edit or push. Give FILE path, FIND (exact, unique) and REPLACE WITH, each in its own code block. FIND at most 50 lines and 2500 characters; split longer changes. New files in full. Never return whole existing files.
3. Never convert the project, "fix" the build, or change Gradle files, the manifest, permissions or dependencies unless the task says so.
4. Every report, list, warning and "not sure" item goes in a code block. Reports come before the edits.
5. Check every class, method, resource id and import exists, and every reference to anything you remove or rename. Say "not sure" where unsure.
6. Don't rename or delete classes, methods, fields, pref keys, resource ids or manifest entries unless required, and say why.
7. Keep APIs usable on API 24 or guard with SDK_INT. Skip animations when AnimUtils.areAnimationsEnabled is false.
8. Strings: add only, at the end of values/strings.xml and values-bn/strings.xml, under a comment with the fix number. Same comment in both.
9. Don't touch unless the task says so: AppMonitorService, OverlayManager, LockdownManager, AlarmScheduler, UpdateManager, PorteBoApp, overlay layouts, PrefsManager clock logic. Never violate PROTECTED.md.
10. If a task has parts, do one and wait for "next".
11. End every reply with: FILES CHANGED (every one), FILES CHECKED BUT NOT TOUCHED, how to test.

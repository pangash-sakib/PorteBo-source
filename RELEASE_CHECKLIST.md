# RELEASE CHECKLIST (human steps; AI Studio does not read this file)
Before building
1. Everything committed (git status --short is empty) and pushed to the PRIVATE source remote, never the public release repo.
2. Ask AI Studio as a normal task: "Add NewFeatures entries for this release, EN+BN, introducedIn = this release's versionCode; features already shipped in v1.9.13 (versionCode 41) use 41."
3. Privacy contact is filled in; PRIVACY.md is copied to the public repo.
4. versionCode is higher than the last published release and the previous test builds; versionName is updated.
Build
5. Build the release APK in the IDE (15+ minutes; free RAM, charge the phone). Debug builds are for UI checks only.
6. Copy app/build/outputs/mapping/release/mapping.txt to private storage, named with the versionCode. Never commit it.
Test the release APK on both phones
7. Blacklist blocks 25 of 25; used-up Greylist blocks; Greylist timer keeps counting while scrolling (Instagram, FB); Doomscroll Yes, No and cooldown.
8. Quick, Daily and Scheduled lockdowns; change the clock; reboot during a lockdown; 5-minute warning; routine add, delete and Undo; wheel picker.
9. Fresh install: terms gate, restricted-settings dialog, notification permission, Get-started card, all apps Whitelist.
10. Update flow with the temporary-version trick against the latest release (notifications and alarms after the update).
11. Overnight: lockdown with the screen off for 8 hours; the service is still enabled and the alarms fired.
Publish
12. Commit a small change (README) to the public repo's main so releases/latest resolves to the new tag.
13. Create the release: tag vX.Y.Z, Latest, not Pre-release. Upload exactly PorteBo-vX.Y.Z.apk and wait for the upload to finish. Notes in English and Bengali with "If it says you're up to date, switch networks or try again in an hour."
14. Open github.com/pangash-sakib/PorteBo/releases/latest: it must redirect to the new tag. Ask Claude to verify the signing key, versionCode and debuggable=false of the published file.
After publishing
15. Update from a v1.8.3 phone and from a v1.9.13 phone to the new release.
16. Delete the old "do not download" v1.9.13 release and tag only after step 15 passes.
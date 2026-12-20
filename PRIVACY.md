# Privacy Policy & Terms of Use — Porte Bo! (পড়তে ব!)

**App Version:** v1.10.25 (versionCode 75)  
**Last Updated:** December 20, 2026  
**Contact:** pangash.sakib@gmail.com (Instagram: `@pangash.sakib`, Messenger: `https://m.me/Pangash.sakib`)

---

## English

### Privacy Policy

**No accounts, ads, or analytics**  
Porte Bo! runs on your device without user accounts, advertising SDKs, analytics, crash-reporting SDKs, or Firebase/cloud databases.

**Why Accessibility is used**  
Porte Bo! uses Android's Accessibility Service (`AppMonitorService`) only to detect when you switch apps by reading the package name from window-state (`TYPE_WINDOW_STATE_CHANGED`) and window-change (`TYPE_WINDOWS_CHANGED`) events, with `canRetrieveWindowContent` set to `false`. It does not read screen text, messages, passwords, or keystrokes. This runs solely on your device to enforce your app tiers, daily Greylist timers, doomscroll check-ins, and lockdowns.

**Permissions and local storage**  
- **Display over other apps (`SYSTEM_ALERT_WINDOW`)**: Draws block screens, check-in overlays, and the floating timer bubble locally.
- **Notification access & notifications (`BIND_NOTIFICATION_LISTENER_SERVICE`, `POST_NOTIFICATIONS`)**: `PorteBoNotificationListener` reads only notification package names and keys to dismiss notifications from apps you mute—never notification text or senders. `POST_NOTIFICATIONS` shows local lockdown reminders, setup reminders, and update alerts.
- **Usage access (`PACKAGE_USAGE_STATS`)**: Optional permission used only to read how long each app was in the foreground for the Home screen-time dashboard. It is shown only on your device, daily totals are stored in a private local file (`usage_daily_snapshots.json`) for up to 45 days, and this data is never sent anywhere. You can revoke Usage access anytime in Android Settings.
- **Installed apps (`QUERY_ALL_PACKAGES`)**: Reads launcher app names and icons locally so you can choose app rules; saves package names, labels, tiers, quotas, and mute choices in private app storage.
- **Exact alarms & boot (`SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`)**: Schedules local routines, 5-minute reminders, setup reminders, and daily update checks, and re-anchors active lockdowns after device reboot or time/timezone changes.
- **Guardian PIN**: Stored locally in private preferences (`guardian_control`) as a salted PBKDF2-HMAC-SHA1 hash (100,000 iterations, 16-byte random salt)—never in plain text.
- **Preferences & local logs**: Settings, routines, timers, cached release notes, and local crash/debug logs (`crash_log.txt` and rotating `debug_log_a.txt` / `debug_log_b.txt` in app-private storage, plus `portebo_debug_log` preferences) remain on your device with Android backup disabled (`android:allowBackup="false"`). Crash logs (which include device model, Android version, app version, and stack trace) and exported debug logs (`portebo-debug-log.txt` via cache `FileProvider`) never leave your device unless you open Developer Tools and manually tap **Share**.

**Network requests and external apps**  
- **Update & release checks**: Automatic daily/startup checks and manual checks connect only to GitHub (`github.com` and `api.github.com`) to fetch the latest release tag, release notes, and APK downloads. These requests reveal your IP address and app version / client User-Agent to GitHub, and nothing else.
- **Install unknown apps (`REQUEST_INSTALL_PACKAGES`)**: Hands a downloaded, package-verified update APK from app cache via `FileProvider` to Android's system package installer.
- **Feedback & sharing intents**: Tapping **Send feedback**, **Open release page**, or **Share** opens the email, Messenger, Instagram, browser, or share app you choose; that app handles whatever you choose to send.

**How to delete everything**  
Uninstall Porte Bo! (or clear app storage in Android Settings) to erase all saved preferences, PIN hash, routines, daily usage data, cached APKs, and local logs.

### Terms of Use

- **Parental and owner note**: Porte Bo! is a personal focus and parental-control tool. The device owner, or a parent or guardian with proper authority, is responsible for configuring permissions, app rules, routines, and the Guardian PIN, and for lawful use of the device.
- **No warranty and lock limits**: Porte Bo! is provided "as is" with no warranty of any kind. Because it operates as a standard Android user app without device-owner or root privileges, its lock can be bypassed by uninstalling the app, clearing app storage, revoking Accessibility, Overlay, or Usage access permissions, booting into Safe Mode, or changing Android settings.
- **Contact**: `pangash.sakib@gmail.com` (`@pangash.sakib`)

---

## বাংলা (Bengali)

### গোপনীয়তা নীতি

**কোনো অ্যাকাউন্ট, বিজ্ঞাপন বা অ্যানালিটিক্স নেই**  
Porte Bo! আপনার ডিভাইসেই চলে—এতে কোনো অ্যাকাউন্ট, বিজ্ঞাপন SDK, অ্যানালিটিক্স, ক্র্যাশ-রিপোর্টিং SDK বা Firebase/ক্লাউড ডেটাবেস নেই।

**Accessibility কেন ব্যবহার করা হয়**  
অ্যাপ পরিবর্তনের সময় শুধু সক্রিয় উইন্ডোর প্যাকেজ নাম বুঝতে (`TYPE_WINDOW_STATE_CHANGED` ও `TYPE_WINDOWS_CHANGED` ইভেন্ট, যেখানে `canRetrieveWindowContent="false"`) Porte Bo! Android-এর Accessibility Service ব্যবহার করে। এটি স্ক্রিনের লেখা, মেসেজ, পাসওয়ার্ড বা কীস্ট্রোক পড়ে না। শুধু আপনার সেট করা অ্যাপ নিয়ম, Greylist টাইমার, চেক-ইন এবং লকডাউন চালাতেই এটি লোকালি ব্যবহৃত হয়।

**অনুমতি ও লোকাল ডেটা**  
- **Display over other apps**: ব্লক স্ক্রিন, চেক-ইন ও ভাসমান টাইমার বাবল দেখায়।
- **Notification access ও notifications**: `PorteBoNotificationListener` শুধু আপনার মিউট করা অ্যাপের নোটিফিকেশন সরাতে প্যাকেজ নাম ও কী পড়ে—নোটিফিকেশনের লেখা বা প্রেরকের নাম নয়। `POST_NOTIFICATIONS` লোকাল লকডাউন রিমাইন্ডার, সেটআপ রিমাইন্ডার ও আপডেট অ্যালার্ট দেখায়।
- **Usage access (`PACKAGE_USAGE_STATS`)**: ঐচ্ছিক অনুমতি, যা শুধু Home স্ক্রিন-টাইম ড্যাশবোর্ডের জন্য প্রতিটি অ্যাপ কতক্ষণ ফোরগ্রাউন্ডে ছিল তা পড়তে ব্যবহৃত হয়। এটি কেবল আপনার ডিভাইসেই দেখানো হয়, দৈনিক মোট সময় একটি প্রাইভেট লোকাল ফাইলে (`usage_daily_snapshots.json`) সর্বোচ্চ ৪৫ দিন সংরক্ষিত থাকে, এবং কখনোই কোথাও পাঠানো হয় না। আপনি যেকোনো সময় Android Settings থেকে এই অনুমতি বন্ধ করতে পারেন।
- **ইনস্টল থাকা অ্যাপ (`QUERY_ALL_PACKAGES`)**: অ্যাপ তালিকা দেখাতে ইনস্টল করা লঞ্চার অ্যাপের নাম ও আইকন লোকালি পড়ে এবং প্যাকেজ নাম, লেবেল, টিয়ার, টাইমার ও মিউট সেটিং প্রাইভেট স্টোরেজে রাখে।
- **Exact alarm ও Boot**: রুটিন, রিমাইন্ডার ও দৈনিক আপডেট চেক চালায় এবং ফোন রিবুট বা সময় পরিবর্তনের পরও সক্রিয় লকডাউন ধরে রাখে।
- **Guardian PIN**: সল্টসহ PBKDF2-HMAC-SHA1 হ্যাশ (১,০০,০০০ ইটারেশন, ১৬-বাইট র‍্যান্ডম সল্ট) হিসেবে লোকালি সংরক্ষিত থাকে—কখনোই প্লেইন টেক্সটে নয়।
- **সেটিংস ও লগ**: সব সেটিংস, রুটিন, টাইমার এবং ক্র্যাশ/ডিবাগ লগ (`crash_log.txt` ও ঘূর্ণায়মান `debug_log_a.txt` / `debug_log_b.txt`) কেবল অ্যাপের নিজস্ব স্টোরেজে থাকে এবং Android ব্যাকআপ বন্ধ (`allowBackup="false"`)। আপনি নিজে Developer টুলস থেকে **Share** না করলে কোনো লগ (বা এক্সপোর্ট করা `portebo-debug-log.txt`) ডিভাইসের বাইরে যায় না।

**নেটওয়ার্ক অনুরোধ ও বাইরের অ্যাপ**  
- **আপডেট চেক**: স্বয়ংক্রিয় ও ম্যানুয়াল আপডেট/রিলিজ চেক শুধু GitHub-এ (`github.com` এবং `api.github.com`) অনুরোধ পাঠায়, যাতে শুধু আপনার IP ঠিকানা ও অ্যাপ ভার্সন/ইউজার-এজেন্ট GitHub-এর কাছে যায়—আর কিছুই নয়। ডাউনলোড করা APK যাচাই করে Android সিস্টেম ইনস্টলারের মাধ্যমে ইনস্টল করা হয়।
- **ফিডব্যাক ও শেয়ার**: Feedback বা Share-এ ট্যাপ করলে আপনার বেছে নেওয়া ইমেইল, মেসেঞ্জার, ইনস্টাগ্রাম বা ব্রাউজার অ্যাপ খোলে।

**সবকিছু মুছে ফেলা**  
Porte Bo! আনইনস্টল করলে (অথবা Android Settings থেকে অ্যাপ স্টোরেজ ক্লিয়ার করলে) সব সেটিংস, পিন হ্যাশ, রুটিন, দৈনিক ব্যবহারের তথ্য, ক্যাশ APK ও লগ সম্পূর্ণ মুছে যায়।

### ব্যবহারের শর্তাবলী

- **অভিভাবক ও মালিকের দায়িত্ব**: Porte Bo! একটি পড়াশোনায় মনোযোগ ও অভিভাবকীয় নিয়ন্ত্রণের সহায়ক টুল। অনুমতি, অ্যাপ নিয়ম, রুটিন ও Guardian PIN সেট করা এবং ডিভাইসটির বৈধ ও সঠিক ব্যবহারের দায়িত্ব ডিভাইসের মালিক বা অনুমোদিত অভিভাবকের।
- **ওয়ারেন্টি নেই ও লকের সীমাবদ্ধতা**: Porte Bo! কোনো ওয়ারেন্টি ছাড়াই "যেমন আছে তেমন" অবস্থায় দেওয়া হয়েছে। এটি কোনো ডিভাইস-ওনার বা রুট অ্যাপ নয়; তাই অ্যাপ আনইনস্টল করে, অ্যাপ ডেটা ক্লিয়ার করে, Accessibility, Overlay বা Usage access অনুমতি বন্ধ করে, Safe Mode-এ গিয়ে বা Android সেটিংস বদলে এই লক এড়িয়ে যাওয়া সম্ভব।
- **যোগাযোগ**: `pangash.sakib@gmail.com` (`@pangash.sakib`)
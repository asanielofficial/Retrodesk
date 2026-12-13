# Retrodesk

Android home-screen launcher in the style of Windows Classic, with Luna and Aero themes.
Kotlin + Jetpack Compose, minSdk 26, targetSdk 35.

## Build and install
1. Open this folder in Android Studio (Ladybug or newer). It downloads Gradle 8.14.3 and the dependencies.
2. Plug in the phone with USB debugging on, then Run.
3. Press Home, choose **Retrodesk**, then **Always**.
4. Control Panel → Behavior → **Allow notification access** to fill the tray.

To build from a terminal instead, run `gradle wrapper` once to create `gradlew`, then `./gradlew installDebug`.

## Not done yet
- Work-profile apps are not listed.
- Stand By is an overlay. Turning the screen off needs device-admin rights.
- Windows have no resize handles. Double-tap the title bar to maximize.
- Aero glass is translucent but not blurred.

## v1.0 notes
- Web Explorer runs on GeckoView (Firefox's engine). uBlock Origin is downloaded by the workflow and bundled; add-ons install from the Add-ons window or any .xpi link.
- Build needs Gradle 8.14.3, AGP 8.13.0, Kotlin 2.4.21 and compileSdk 36 (GeckoView's requirement). GeckoView is pulled as `161.+` from maven.mozilla.org.
- Deleted files go to a hidden `.RetroDeskBin` folder on the same storage; Recycle Bin restores them.

## v1.1 notes
- Drop files from Explorer onto the desktop for shortcuts ("file:" keys); the desktop Recycle Bin icon fills when real files are in the bin.
- Start → Run opens programs, folders and web addresses by name. Command Prompt runs shell commands (as the shell user when Shizuku is on); DOS names like dir, type, copy map to their Android equivalents.

## v1.2 notes
- Several windows of one program: "Open in new window" on desktop icons, Start entries and Explorer folders, or "New window" in a window's title-bar menu. Works for My Phone, File Explorer, Calculator, Image Viewer, Media Player, Task Manager, Web Explorer, Command Prompt and Android apps (RetroDesk windows or Android floating windows). Notepad stays single because it holds one global document. Extra windows are titled "(2)", "(3)".
- Start menu: "RetroDesk Programs" folder with RetroDesk's own programs, above All Programs (and above Programs in the Classic look).
- Hardware keyboard shortcuts (Shortcuts.kt): Control Panel → Keyboard lists every action; tap one and press new keys to rebind, clear it, restore defaults or switch shortcuts off. Chords need a modifier; the Windows key alone opens Start. Android may swallow some combinations (Alt+Tab on certain phones) before the app sees them.

## v1.3 notes
- Task Manager: new Processes tab (PID, memory, owner; sort by memory/name/PID; apps only or all; End force-stops an app under Shizuku, otherwise a background kill). Performance adds per-core load (Shizuku), storage and battery. Applications tab gets "New task…" and End uses force-stop under Shizuku.
- File Explorer: Duplicate, Copy path, Command Prompt here, Invert selection, Open in new window, selected size in the status bar. Hardware keys inside Explorer: Ctrl+A/C/X/V/D, Delete, F2, F5, Alt+Left/Right/Up, Ctrl+Shift+N (ignored while typing in the address or search box).
- Control Panel → Apps: Android apps (filter All/Installed/System; Uninstall, ⋯ menu with Open, App info, Properties, Force stop, desktop/Start/Quick Launch) and, separately, RetroDesk programs (choose Desktop/Start/Quick Launch for each). System apps can be disabled only under Shizuku.

## v1.4 notes
- Desktop icons: hold (Control Panel → Behavior: Short/Normal/Long) before an icon lifts and can be dragged; a quick swipe does nothing. Let go without moving and the icon's menu opens. Hovering over another icon (default 0.9 s) arms grouping, filing into a folder or deleting on the Recycle Bin; the target highlights and buzzes. Dropping before it arms just lands in the nearest free cell.
- Date and Time: tappable days, year/month jumps, Today, week-start Monday option, events from the phone's calendar (asks for Calendar permission) as dots plus a day agenda, New event / Open event / Open Calendar.
- Control Panel → Apps: ⋯ menu on each RetroDesk program (Open, Properties, Force stop closes all its windows).
- Control Panel → Start menu: open to All Programs, pinned/most-used counts, hide right-side items, show or hide RetroDesk Programs, user banner, Run, Stand By; All Programs ordering; reset.

## v1.5 notes
- Control Panel → Behavior → Menu size (Small / Normal / Large / Extra large) scales context menus and the tray flyouts.
- Tray icons open flyouts: Battery (level bar, status, time to full, current, temperature, health, battery saver), Volume (media, ringtone and alarm sliders, ringer mode, mute) and Internet (Wi-Fi or mobile details, IP, speed estimate, shortcuts to Android's Internet panel and settings). Long-press still shows the tooltip.
- A notification bell with a divider sits at the far left of the tray (top bar or taskbar) and opens Notifications; a dot shows when something is waiting.
- Notifications → Open app: the PendingIntent is now sent with background-activity-start allowed (Android 14+ blocked it). v1.5.1: Open app launches the app through the normal launcher path, so it opens in a RetroDesk window when that is your setting.
- v1.5.2: tapping a notification (in Notifications or its pop-up) opens its app the same way as Open app; the new ⓘ button on each card opens the details window. Menu size gains Extra small.

## v1.6 notes
- Start menu banner: richer Luna/Aero header (bigger frame, bold name, phone model underneath). Control Panel → Start menu → Your banner: name, picture (silhouette, initial, phone, music, globe, terminal, gear, or your own picture, cropped square), phone model on/off, Classic side-strip text.
- Start menu size: Narrow / Normal / Wide, and Compact / Normal / Roomy rows.
- "Also on the right" adds any RetroDesk program to the right column. Hold a pinned app in Start for Move up / Move down.

## v1.7 notes
- Taskbar groups windows of the same program into one button with a count (Control Panel > Behavior > Taskbar to turn off).
- Notepad: every document has its own window; opening a file opens a new window unless the current one is empty.
- New Camera app: photos and video, front/back, flash, timer, zoom, thumbnail. Saves to Pictures/RetroDesk and Movies/RetroDesk. Needs camera and microphone permission.
- Full screen for RetroDesk programs: covers taskbar and top bar. Enter via window menu > Full screen, F11, or Control Panel > Behavior > Windows. Exit with the faded corner button, F11 or Back.

## v1.8 notes
- Windows: snapped and oversized windows are refitted when the screen rotates or changes size; dragging to a snap zone no longer rewrites state on every touch event; focusing the front window is a no-op.
- Notepad: asks to save on close when there are unsaved changes (including untitled extra windows); Edit > Replace with Replace and All.
- Camera: rule-of-thirds grid toggle; tap the thumbnail for the last capture (or the folder if empty), long-press it for the Pictures/RetroDesk folder in File Explorer.

## v1.9 notes
- Camera: preview and capture share one viewport, so photos and video match the framing on screen; controls re-laid out (round shutter, four equal option buttons).
- Widgets: hold the caption for a moment to lift a widget, then drag; let go without moving for its menu (same as desktop icons; uses the icon hold time).
- New RetroDesk widgets in Add Widget: Analog clock, Digital clock, Calendar, Battery and storage, Note.

## v2.0 notes
- New Clock program: Alarms (analog face, repeat days, label, custom sound file), Timer (several at once, pause/resume), Stopwatch (laps), World clocks (any city, offset from local).
- Alarms and timers ring even when RetroDesk is closed: an alarm service plays the sound and vibrates, with a Snooze (10 min) and Dismiss notification. They are scheduled as system alarm clocks, so no exact-alarm permission is needed, and they are restored after a restart. Allow notifications when asked (Android 13+).
- A small clock glyph appears in the tray while an alarm or timer is set; tap it to open Clock. The Analog and Digital clock widgets open Clock when tapped. Run: "clock".

## v2.1 notes (Secure Mode, step 1 of 3: Tor)
- Tor is built in (tor-android). Control Panel > Behavior > Tor: "Route Web Explorer through Tor". Web Explorer shows "Tor…" until a real request has gone through Tor and check.torproject.org confirms it, then "Tor".
- Fail closed: until Tor is confirmed, the browser's proxy points at a closed port, so nothing goes out directly. Turning the setting off puts the browser back on the normal network at once.
- While on: WebRTC, geolocation, DNS-over-HTTPS and prefetching are off, fingerprinting resistance is on, DNS is resolved at the Tor exit.
- This is not Tor Browser: fingerprinting protection is Firefox's, not Tor Browser's. Add-ons (uBlock Origin) still run.
- Next: v2.2 Secure Mode shell (Start/Control Panel entry, sandbox storage, wipe on exit, screen pinning); v2.3 Shizuku app disabling and recovery.

## v2.2 notes (Secure Mode, step 2 of 3: the session)
- Enter from Start (Secure Mode) or Control Panel > Secure. Needs Shizuku running. Entering: snapshots RetroDesk's settings, closes everything, forces Tor on, pins the screen (Shizuku turns Android's screen pinning on, then restores your setting on exit).
- Sandbox: File Explorer, Notepad, Camera, Images, Media Player and browser downloads work inside a private folder; real phone storage is not shown. Browser tabs are always private. The system file picker, Command Prompt, Android apps and other apps' notifications are blocked.
- Exit (padlock in the tray, or Start): the sandbox and caches are deleted, the clipboard cleared, settings restored from the snapshot, and RetroDesk restarts as a fresh process.
- If RetroDesk is closed, crashes or the phone restarts during a session, the session is erased and settings restored the next time RetroDesk opens, with a notice.
- Not yet: disabling Android apps at the OS level and recovery tools (v2.3). Save-image-from-page is off while Tor or Secure Mode is on, because Android's download service bypasses both.

## v2.3 notes (Secure Mode, step 3 of 3: app lockout and recovery)
- On entering, every app with a launcher icon is turned off with Shizuku (`pm disable-user`), except RetroDesk, Shizuku, Settings, the home screen, the keyboards in use and the phone app. Control Panel > Secure > "Keep these apps on" adds more.
- The list is written to disk before anything is disabled. On exit the apps are re-enabled first, then the session is erased.
- If Shizuku isn't running at exit, or RetroDesk was closed mid-session, the apps stay off until Shizuku is next running, then come back automatically. RetroDesk shows a notice with a shortcut to Android's app settings, and Control Panel > Secure has "Turn them back on".
- Manual recovery: Android Settings > Apps > (All apps) > pick the app > Enable, or from a computer: `adb shell pm enable <package>`.
- Screen pinning is re-applied whenever RetroDesk comes to the front, in case the pin was left with Back + Overview.

## v2.4 notes
- New companion app **RetroDesk Keyboard** (`:keyboard` module, `dev.retrodesk.keyboard`). The same workflow builds both APKs (artifact holds `RetroDesk.apk` and `RetroDesk-Keyboard.apk`); both use the same keystore.
- Install both. Turn the keyboard on in Control Panel > Keyboard > On-screen keyboard (Turn on, then Switch).
- Look follows RetroDesk's theme (Classic, Luna, Aero) through `ThemeProvider`, readable only by apps signed with the same key.
- QWERTY, symbols, shift/caps, suggestions and auto-correct (backspace right after a fix undoes it), clipboard history, emoji, PC key row (Esc Tab Ctrl Alt Win arrows Del, Fn for F1 to F12; Ctrl/Alt/Win are sticky: tap once for next key, twice to lock).
- Secure Mode: keyboard learns nothing, captures no clipboard, hides history. Password fields never learn or capture.
- Long-press a letter for alternates (drag up into the strip to choose); long-press space switches keyboard.

## v2.4.1 notes
- Control Panel keyboard status no longer crashes on Android 14+ (enabled keyboards are read through the input method manager).
- Keyboard leaves room for the gesture bar and shrinks its rows if the window is shorter than asked.

## v2.5 notes
- Themes renamed to match Classic-Look: Windows Classic is now Bevel, Luna is Gel, Aero is Glass. Saved settings and theme files that use the old ids (classic, luna, aero) still load.

## v2.6 notes
- Keyboard: fits itself to the part of its window that is really on screen (bottom row no longer cut off), plus a Bottom margin setting; landscape height capped.
- Keyboard: one-handed mode (left/right, expand button in the strip), key spacing, key text size, click sound, swipe along space to move the cursor, separate auto-correct / capital / double-space switches, a try-it field in Control Panel.

## v2.7 notes
- Keyboard: swipe typing. Drag over the letters; the best match is typed with a space, and two other matches show in the strip to swap in. Backspace right after a swipe removes the whole word. Switch it off in Control Panel > Keyboard > Typing.

## v2.8 notes
- Keyboard context: predicts the next word from word pairs (a small built-in list plus what you type), ranks completions and swipe results by the previous word. Nothing is learned in Secure Mode or password fields.
- Control Panel > Keyboard: My words (own words, and shortcuts like omw = on my way), My symbols (a user page reached with the star key, with presets), Long-press letters (extra items per key).

## v2.9 notes
- Follows Classic-Look commit a7ae73c (effects): Gel and Glass buttons get gloss, inner highlight and hover glow; window bodies get the top gradient and (Glass) the diagonal sheen; caption bars get the sheen, reflections and highlight; corner radii come from the theme. Theme files may carry an `effects` object (validated by name and range). The keyboard keys use the same radius, gloss and highlight.

## v3.0 notes
- Control Panel > Editor: live theme editor. Built-in themes are copied; saved themes are standard theme files (light and dark) with a `retrodesk` block for RetroDesk-only extras, which other frameworks ignore.
- Editable: every colour token (HSV picker and hex, optional tokens resettable), the 8 effects, style, text size, font (9 system families), title bar height, frame width, window shadow, window/taskbar/top-bar opacity, taskbar height, wallpaper dimming and tint, plus colour overrides for taskbar, top bar, menus, Start banner and desktop labels.
- Save, Discard, Share/Copy (JSON) and Delete. Edit a saved theme to update it in place.
- Theme file extras: `"retrodesk": {"font": "serif", "fontScale": 1.1, "taskbarHeight": 52, "light": {"taskbar": "#203040"}, "dark": {...}}`.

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

## v3.1 notes
- Synced to classic-look 3072f02 (selection and backgrounds). Seven new effects (selectionLift, selectionSink, selectionOutline, selectionRim, selectionGloss, inactiveSelection, fieldShade), valid in theme files and in the editor.
- Gel and glass draw selections (rows, menu items, progress blocks) as a gradient with outline, rim and gloss; bevel stays flat.
- Tabs: rounded tops, lightened front tab with a 4 dp selection bar, shaded back tabs. Tick marks use a darker selection. Fields and lists get the inner top shade (stronger on dark).
- Not yet done: gradient radio dot, selection look on menus drawn outside RetroDesk's list rows, inactive (unfocused) selections.

## v3.2 notes
- Finishes the classic-look 3072f02 sync: gradient radio dot (gel, glass), top shade on menus and flyouts, and muted selections inside windows without focus (`LocalActive`, set per window).

## v3.3 notes
- Package Manager (Start > Programs, Run: `packages`): a setup wizard that installs Android APKs and RetroDesk programs from a file (Browse, Downloads, or open an .apk/.rdpkg in File Explorer) or from a catalog URL.
- APKs install silently when Shizuku is running (`pm install`), otherwise through Android's installer (RetroDesk asks for "Install unknown apps" once).
- RetroDesk program = `.rdpkg` zip with `app.json` (`id`, `name`, `version`, `description`, `entry`) plus a web app. Installed under the app's private folder, opened in Web Explorer, listed in Start, can be put on the desktop, removed from the Programs tab.
- Catalog: JSON `{"packages":[{"id","name","version","description","url","type":"apk|rdpkg","sha256"}]}`; when `sha256` is given the download is verified. Downloads are blocked in Secure Mode.

## v3.4 notes
- RChat (bundled package, Package Manager > Install > Included with RetroDesk): encrypted group chat (room name + passphrase, AES-GCM, over any ntfy server, default ntfy.sh) and a Phone (SMS) view with threads, contact names and sending.
- RCS: Android gives no API for other apps to read or send RCS. RChat's "RCS" button opens your messaging app with the number and text ready; Google Messages sends it as RCS when both sides support it. RCS conversations are not shown in RChat.
- Programs get the current theme as query parameters (style, mode, radius, colour tokens). Programs that list `"permissions": ["sms"]` in app.json also get a localhost bridge (token-protected, local pages only) and SMS/Contacts permission is requested on launch.
- Sent texts only appear in the phone's database when RetroDesk is the default messaging app; RChat keeps its own copy otherwise.

## v3.5 notes
- Plugin APKs: native apps that run inside RetroDesk windows with no web engine. New module `:sdk` (the contract) and `:plugin-rchat` (RChat 2.0, native Compose: encrypted ntfy rooms and Phone SMS/RCS hand-off). CI now also outputs `RetroDesk-RChat.apk`; replace the workflow in your repo with `.github/workflows/build-apk.yml` from this zip.
- How it works: a plugin is an APK signed with the RetroDesk key whose manifest has a `dev.retrodesk.PLUGIN` service with meta-data naming its `RetroPlugin` class. RetroDesk loads the APK's code into its own process (parent-first class loader, so Compose and the SDK come from the launcher) and draws it with the current theme through `PluginUi` (labels, buttons, text fields, panels, selection look). It uses the launcher's permissions; SMS is requested on first launch for plugins that list `sms`.
- Install by opening the plugin APK in Package Manager (wizard says "RetroDesk plugin"); manage under Package Manager > Programs > Plugins. Plugins appear in Start and can go on the desktop.
- Only same-key plugins load. Plugin code has the launcher's full trust, so install only your own builds. SDK version is checked (`dev.retrodesk.plugin.sdk` = 1).
- The web RChat package (.rdpkg) is still included; the plugin is the preferred version and uses the same room format.

## v3.6 notes
- RetroDesk programs (.rdpkg) now open in a window of their own (`Builtin.PROGRAM`): the page fills the window with no address bar, tabs or toolbar, titled with the page title. It still uses the Gecko engine underneath, shares nothing visible with Web Explorer, keeps state while minimised, and closes with its window.

## v3.7 notes
- The keyboard is now **HyperBoard** (1.6). Package id is unchanged, so it updates in place and keeps learned words. The APK is `HyperBoard.apk`.
- Toolbar above the keys: quick settings, GIFs, stickers, image search, emoji, clipboard.
- GIFs and stickers: KLIPY or GIPHY, with a free API key. Images: Openverse or Wikimedia Commons, no key. Off in Secure Mode.
- A picture is sent directly where the app accepts it, otherwise its link is typed.
- New options: five layouts, corners, font, bold, popup, hints, long-press delay, vibration strength, cursor and delete speed, toolbar buttons.
- Keyboard-side changes hold until the same setting is changed in Control Panel.

## v3.8 notes
- HyperBoard 1.7: Google and Yahoo image search through SerpApi (your own key).
- Sticker packs on the phone: Signal links, Telegram links (your own bot token), and .wasticker, .zip or picture files. Manage them with + on the sticker page. Animated stickers are saved as stills.
- Secure Mode now always keeps HyperBoard and other enabled keyboards turned on.

## v3.9 notes
- HyperBoard 1.8: Google and Yahoo images open in a small system WebView inside the keyboard. Tap to browse, hold a picture to send it. No SerpApi key.

## v4.0 notes
- HyperBoard 1.9: text editing page, incognito, recently sent saved stickers, sums answered in the strip, swipe left from delete to remove words.
- New options: key borders, number row height, top strip height, space bar width, the key left of the space bar.

## v4.1 notes (HyperBoard 2.0)

- **Themes and layouts** screen (quick settings, Tools, or Control Panel): own theme with 7 presets, 4 key styles, 5 colours, a picture behind the keys with key opacity.
- **Custom layout** (up to 6 rows) and an **extra row** above the letters. Keys: `a|àá` long-press, `label=text` snippet, `*2` width, `{actions}`.
- **Tools** page: case, wrap, reverse, sort, de-duplicate, trim, date/time, password, UUID, random number, word count.
- Copy your theme and layouts as text, paste them on another phone (the picture is not included).

## v4.2 notes (HyperBoard 2.1)

- **Toolbar:** open Tools (first button on the toolbar), hold a tool and drag it onto the top strip. Drag it off the strip to put it back. It scrolls sideways when full.
- **Layout editor:** tap a key to change it, drag to move it, drop on the red bar to delete, + to add. Templates and undo included.
- **Kaomoji:** categories, recents, favorites (hold a face), your own (+), and search by word.

## v4.3 notes (HyperBoard 2.2)

- **Theme editor** rebuilt: a live keyboard on top (tap it to pick a part), themes as thumbnails, your own saved themes (hold to delete), a colour picker, style samples, shape sliders and Undo.
- A **Themes** button (palette) is added to the toolbar once; drag it off if unwanted.
- Theme changes apply to an open keyboard at once.

## v4.4 notes (HyperBoard 2.3)

- **Icons (RetroDesk):** Control Panel > Icons, or hold a desktop icon > Change icon. Any app, folder or system icon can take your picture or another built-in icon. Not part of settings backup.
- **Icons (keyboard):** Themes screen > Icons. Characters, emoji or a picture for any key or tool icon.
- **Layout editor:** drawn in your theme; drag new keys up from the tray, drag below the last row for a new row, select for width/copy/delete, undo and redo.
- **Theme editor (RetroDesk):** tap the preview to pick a part, colour square and hue bar, swatch grid, accent presets, sections, undo and redo.

## v4.5 notes (HyperBoard 2.4, RChat 2.1)

Install all three APKs together; RChat 2.1 needs RetroDesk 4.5.

- **Backup:** now includes your icons, Start picture, alarm sounds and HyperBoard settings (not clipboard, stickers or RChat passphrases). Manual backups also hold HyperBoard's learned words.
- **Profiles:** Control Panel > System. Save the current setup by name and switch between setups. History, alarms and notes stay as they are.
- **RChat:** room notifications and unread counts, picture messages from MMS, new message layout, search.

## v4.6 notes (HyperBoard 2.5)
- Autocorrect understands neighbouring-key slips, swapped letters and contractions.
- Spanish and Japanese: turn them on in HyperBoard quick settings, switch with the language key.
- Japanese: flick kana board (centre, left, up, right, down = a i u e o). Space steps through kanji, Enter accepts.
- Voice tool: the phone's speech recognizer. Off in Secure Mode, password and incognito fields.
- Snippets tool: saved text with {date} {time} {clip} {cursor}. Long-press a clipboard entry to edit it.

## v4.7 notes (HyperBoard 2.6, RChat 2.2)
- RChat: hold a message, thread or room tab for its dialog. Join, new message and settings are dialogs.
- Reactions: hold a message. In rooms everyone on 2.2 sees them. In texts they are sent as a text (👍 to “…”) unless you switch that off; incoming iPhone and Google reactions attach to their message.
- HyperBoard: suggestions run off the typing thread, overlapping taps type in press order, keys fade on release, lists fling.
- RetroDesk: animated Start menu, menus, flyouts, windows and taskbar buttons. Control Panel > Animations: Normal, Quick, Off.

## v5.0 notes: five new programs

Each is its own APK. Install RetroDesk 5.0 first, then whichever programs you want; they appear with the other programs.

- **Paint** (RetroDesk-Paint.apk): pencil, brush, eraser, fill, colour picker, lines, boxes, ovals, undo/redo. Saves to Pictures/Paint. A photo you open is never overwritten.
- **Games** (RetroDesk-Games.apk): Minesweeper (long-press does the other action) and Klondike solitaire. In solitaire, tap a card then tap where it goes, or tap it twice to send it automatically.
- **Gallery** (RetroDesk-Gallery.apk): pictures from DCIM, Pictures and Download, by folder. Share, edit in Paint, or move to the Recycle Bin.
- **Contacts** (RetroDesk-Contacts.apk): find, call, text and email. Editing opens the phone's contacts app. Off in Secure Mode.
- **Sound Recorder** (RetroDesk-Recorder.apk): record, play, rename, trim, share. Saves to Music/Recordings. Recording pauses if you leave RetroDesk, and closing its window stops and saves.

Plugin SDK is now 2 (files, sharing, permissions, Secure Mode). Plugins built for 1 still run.

## v4.9 notes (HyperBoard 2.8, RChat 2.4)

Speed:

- Each settings change is saved in one write instead of one per setting, so sliders no longer queue dozens of file writes.
- The daily backup runs in the background instead of holding up the switch to another app.
- Installing or updating an app redraws only that app's icon.
- Swipe typing does less work per swipe, with the same results.
- The keyboard only redraws a second time on opening a text field if the look has changed.

Polish:

- Closing a window draws a shrinking outline. It's off where window animation is off, which includes the Classic theme's default.
- The minimise and restore outline now follows the animation speed setting.

Fixes:

- RChat: a slow read could show the previous text conversation after you switched.
- RChat: a half-typed room message could carry over into another room.
- RChat: leaving a room quickly could leave its connection open.
- Unknown numbers were looked up in Contacts again on every SMS refresh.
- Two app changes at once could leave an out-of-date app list.
- Learned word pairs could be lost if Android closed the keyboard.
- An interrupted daily backup could leave a half-written file.

## v4.8 notes (HyperBoard 2.7, RChat 2.3)
- RetroDesk: Control Panel > "Customize visually…". Tap a part of the little screen: wallpaper, icons, windows, menus, Start menu, taskbar, text. Shape and colour changes stay on top of any theme until you reset them. Each thing has its own arrival style.
- HyperBoard: Customize > "Motion and feel…", with keys you can try it all on.
- RChat: ⚙ > "Appearance…", with a sample conversation.

## v5.1 notes: easier installs, better apps

- **Package Manager > Updates** reads the latest GitHub release and shows what is new, out of date or current. With Shizuku it installs without prompts; without it, "Install next" walks through them. RetroDesk itself goes last.
- **Files** also opens a .zip of APKs, such as the build download from GitHub Actions.
- The install screen shows the installed version, warns about older files and lists what the app may use.
- The build workflow now publishes each push to main as a release with `catalog.json`.
- Paint: pinch to zoom, unsaved work survives a restart. Games: 2048, win counts. Gallery: swipe, sort, hold to mark and delete. Contacts: favourites filter, letter headings, copy. Sound Recorder: quality, speed, tap to seek. RChat: drafts per conversation.

## Games 1.2

New: Blocks, Sudoku (notes, hints, three levels), Reversi against the phone, Snake. Minesweeper, Solitaire and 2048 are redrawn.

## v5.2 notes: fuller colour

- Gel and Glass use stronger blues, greens and reds, with layered gradients on title bars, the taskbar, Start and the title buttons.
- Luna and Aero wallpapers are deeper. Icons are richer and lit from the top.
- Bevel keeps its original palette.
- These built-in colours now differ from classic-look's themes.json.

## v5.3 notes: keyboard looks, more colour

HyperBoard 2.9, in its theme editor (changes show on the preview at once):
- Key shape: theme, square, round, pill, circle, cut.
- 3D depth, shine strength, outline style and colour.
- Own colours for function keys and Enter (Enter uses the accent unless you change it).
- Rainbow keys by row, across or diagonally; a two-colour fade behind the keys; picture darkening.
- Ten lettering styles, letter size, letter shadow, corner hints, key faces on or off.
- Ten new bright themes and "Surprise me". Saved themes and Copy as text include all of the above.

RetroDesk 5.3:
- Stronger accent colours, plus Blue, Sky, Lime, Gold and Pink; title bars follow their saturation.
- Gradient wallpapers: Sunset, Aurora, Ocean, Candy, Ember.
- The Themes preview draws the same title bar as real windows, and the Start side column has more colour.

## v5.4 notes: pages, gestures, automation, search

- Desktop pages (1 to 5): set the count in Control Panel > Gestures. Swipe or tap the dots to change page.
  Drag an icon past the side of the screen, or use "Move to page", to move it. Widgets stay on the page they were added to.
- Gestures on empty desktop: swipe up, down, left, right and double tap, each assignable, including opening an app.
- Automation rules: at a time, charger in or out, battery low, wired headphones in or out, to change dark mode,
  theme, wallpaper or quiet mode, start Stand By, or open an app (only while RetroDesk is on screen).
- Search also finds desktop folders, phone settings pages and files (needs file access), and works out sums.

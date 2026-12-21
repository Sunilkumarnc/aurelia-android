# Aurelia for Android

**See what matters next, act in one tap, and keep your phone beautiful.**

Aurelia is an offline Android planner, focus timer and wallpaper collection. It works alongside Android’s secure lock screen through normal notifications and system wallpaper controls. Android and the user’s lock-screen privacy settings always control what appears while locked.

## Build and run

Open the directory containing `settings.gradle.kts` in Android Studio Ladybug or newer. Use JDK 17, Android SDK Platform 34 and Build Tools 34.0.0. The project uses Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin 1.9.24 and Jetpack Compose. The app targets API 34 and supports Android 8.0 (API 26) and later.

Set `ANDROID_HOME` or point `sdk.dir` in `local.properties` at the installed Android SDK. Then run:

```sh
./gradlew :app:assembleGithubDebug
adb install -r app/build/outputs/apk/github/debug/app-github-debug.apk
adb shell am start -n studio.aurelia/.MainActivity
```

Use `gradlew.bat` on Windows. The APK above is debug-signed for testing. An update needs the same application ID and signing key as the installed app. Keep the signing key and export important data before switching builds.

The first development build and Robolectric test run need access to dependency repositories. Once the dependencies and Android test images are cached, run the complete local check with:

```sh
./gradlew clean test lint assembleGithubRelease assembleFdroidRelease --offline --max-workers=2 --console=plain
```

The installed app requires no account or network connection. The original `index.html`, `styles.css`, `app.js`, manifest and service worker remain at the project root for reference. The native app has its own data store and does not read browser storage.

Two flavors are built from the same source: `github` (includes the optional ML Kit / Gemini Nano integration) and `fdroid` (no proprietary ML Kit/AICore dependency; Nano reports unavailable and its UI stays hidden). `:app:assembleDebug` builds both debug variants.

## The five sections

On first launch, choose an intended use, reminders, visibility of task details and whether to enable Focus and Intent Gates. You can change these choices later. The initial database contains six editable examples: **Pay electricity bill**, **Submit assignment**, **Call family**, **Buy groceries**, **Plan weekly review** and **25-minute focus session**. An upgrade or reset does not add more examples.

### Today

Today is a next-action dashboard: large clock and date, an editable daily intention, one **Now** card, **Your Top 3**, an inline “Add a thought…” capture, a Focus shortcut and a compact “n of m complete today” line. There are no search, filter or advanced controls here.

- The **Now** card shows the first Top 3 task, or the highest-ranked candidate when nothing is pinned for today. It includes category, due time or next-reminder countdown, **Complete** and **Snooze**.
- **Your Top 3** rows show only a circular completion control, title and optional time. **Choose** opens the priority picker; due dates stay unchanged and open slots use priority and due time.
- “Add a thought…” saves directly to Inbox as a simple Personal task. The Focus shortcut shows your default focus length and opens Focus so you can choose a task before starting.
- With nothing to do, Today shows “Your day is clear.” with **Add a task** and **Plan tomorrow** instead of a blank ledger.

### Tasks

The header is simply **Tasks**, with a compact list selector (Today, Inbox, Upcoming, Later and Completed first; the remaining lists follow in the same menu), a search icon and Add. Search opens a bottom sheet for text, category, due date, priority, energy and completion filters rather than putting controls in the main layout.

Rows show a completion control, title and one useful detail line on the right. Swipe right to complete or reopen; swipe left to open **Snooze or move**. Tap a task for details, steps, shortcuts and archive; the editor is reached from details or the swipe sheet.

- **Quick Add:** the default creation flow asks only for a title and **When?** — Today, Tomorrow, Pick date/time or No reminder — then one **Save**. Voice dictation remains available where on-device recognition is supported.
- **More details:** notes, category, priority, energy, estimated duration, reminder and notification level, recurrence, subtasks, shortcut/link, templates and destination are collapsed behind “More details.” Saving from the collapsed flow preserves any values already present on an existing task.
- **Destination:** one selector replaces the old destination checkboxes: **Add to Today**, **Save to Inbox** or **Schedule for later**. Today pins the task for today; Tomorrow schedules it without pinning it today.
- **Planning:** Personal, Work, Study, Health, Home, Finance and Other categories; Low, Important and Urgent priorities (older rows stored as `Soft` display as Low); duration, energy, subtasks, templates, due date and optional time. Notification level is independent of priority.
- **Recurrence:** daily, weekdays, weekly, monthly or every 1–365 days. Monthly series keep their chosen day across shorter months. Completion records the occurrence and advances the series, resetting its steps and focus minutes. The calendar projects future occurrences without creating duplicate rows.
- **Alerts:** at the due time, ten minutes or one hour before, morning of, evening before or a custom lead of up to seven days. All-day alerts use 9 AM as the reference time. Snoozing changes the next reminder and keeps the due date.
- **Shortcuts:** web link, phone dialer, map search or a document selected with Android’s picker. Aurelia never places a call itself. Opening a shortcut hands the selected information to the receiving app.
- **Reviews:** **Still relevant?** offers ways to revisit overdue work. Daily closeout records one editable reflection and an optional first task for tomorrow. Weekly review summarizes the last seven days. Small Wins is a private timeline of completions, focus sessions and reflections.

### Wallpapers

Browse 18 original prints rendered locally with Android Canvas. Grid cards show only the artwork, theme name and a favourite shortcut. The filter button opens a compact sheet with Art, Minimal, Nature, Cinematic, Dark, Warm, Favourites and Downloads.

Open a print for the full preview, clock-safe-zone overlay, palette dots, mood/family tags, Still/Depth toggle, favourite, **Use on Today screen**, **Wallpaper of the Day**, download and device-wallpaper actions.

| Action | Effect |
| --- | --- |
| **Use on Today screen** | Selects a fixed background inside Aurelia. |
| **Wallpaper of the Day** | Rotates Today’s artwork daily. Daily and time-of-day rotations can also be previewed and installed through Android separately. |
| **Still → Home / Lock / Both → Use wallpaper** | Requires confirmation before writing the selected Android wallpaper destination. Device policies can restrict changes. |
| **Depth → Use wallpaper** | Opens Android’s live-wallpaper preview after confirmation. Choose **Set wallpaper** there to finish. Android determines supported destinations. |
| **Download PNG** | Writes a local render to a destination you choose, with a maximum long side of 2,560 pixels. Downloads tracks exported prints; the original art remains available even if a file is moved. |

Each print and each rotation mode has a separate live-wallpaper service, so cancelling another preview leaves the installed design alone. **Settings → Appearance** controls Today’s fixed, daily or time-of-day background. The live wallpaper checks the time while visible. Select a fixed wallpaper in Android to stop an installed rotation.

The five themes are **Quiet Luxury**, **Monsoon Room**, **Sunday Morning**, **Midnight Library** and **Celestial Atlas**. Glass intensity is Off, Soft or Rich. Battery Saver, Balanced and Premium control the rendering cost. Blur is confined to decorative artwork on compatible Android 12+ devices. Older and low-memory devices use tinted surfaces. Reduce transparency uses opaque panels. Reduce motion, system power saving and disabled Android animations stop decorative movement. Depth uses gravity or accelerometer readings only while visible; sensor data is never saved.

### Focus

Focus is task-first. Before a session starts, the screen asks “What deserves your attention?”, lets you choose a task or open focus, and offers 10, 25 or 50 minutes (plus a custom length). The inactive state reads **Ready**, never Paused. Once running, the timer and selected task take over; **Hide distractions** removes navigation and **Show controls** or Back restores it.

History, Habits and break length sit behind the overflow menu, and ambience sits behind a secondary bottom sheet so the running timer stays uncluttered. The deadline or paused remainder persists across activity and process recreation. Default focus and break lengths can be changed in **Settings → Focus**.

Completed sessions add history and credit their task once. Choose **Finished**, **Progressed** or **Need another session**, then finish, begin again or take a break. Finished also completes the selected task if that occurrence is still active. Ending early clears the timer. Optional Water, Walk, Read, Exercise and Meditate habits start without alerts and use a quiet channel. Silent, rain and library ambience are bundled locally; playback follows foreground visibility and audio focus.

### Settings

Settings opens as five grouped entries, each with its own clean sub-screen:

- **Appearance** — theme, wallpaper shortcut, warm/neutral palette, Aurelia Glass, blur quality, depth movement, reduce transparency, reduce motion and 12/24-hour clock.
- **Notifications & Lock Screen** — reminder and Quick Capture toggles, permission/channel status, exact-alarm access, lock-screen details and preview.
- **Focus** — enable focus, default focus length, break length, ambience and Focus notification settings.
- **Privacy & Data** — local-data explanation, export, reset and the Gemini Nano opt-in when the on-device model is available.
- **Advanced** — Planner intended use (the starting category for new full tasks; one-tap and notification captures always stay simple Personal Inbox items) and the existing Intent Gates entry.

## Reminders, lock screen and widget

Expand a reminder for **Complete**, **Snooze 10 min**, **Snooze 1 hour**, **Tomorrow** and **Open**. Completion offers a short-lived **Undo completion** notification. There is no lock-screen delete action. With **Show lock-screen details** off, even the unlocked notification uses a generic title. The public version asks the user to unlock for details. Android may hide actions or require authentication.

**Quick capture** is a separate, optional notification. Use **Add thought** for a typed Android reply or open the editor to type or dictate. A captured thought enters Inbox immediately with no forced category, date or priority. For 30 seconds Aurelia shows a quiet “Saved to Inbox” confirmation with **Undo**; Undo removes only that fresh, untouched capture and becomes inert after an edit, completion, new capture, timeout or reset. When Focus is running, its ongoing notification is sorted below Quick Capture on the same quiet channel treatment. Android 12+ devices with an available on-device speech recognizer can show **Dictate on device**. Only that action requests microphone permission. Recognition depends on the installed service and language support.

Long-press the home screen, select **Widgets → Aurelia → Aurelia · Today**, and place the widget. A launcher-hosted `TextClock` keeps time. The widget adapts to its height, displays up to three open tasks and supports completion, task details and quick capture. **The home-screen widget shows task names independently of notification privacy.** Launcher support and resize limits vary. Android 12+ supports the layout preview.

### Timing and permissions

| Android capability | Use and limits |
| --- | --- |
| `POST_NOTIFICATIONS` | Android 13+ asks when the user enables reminders or quick capture. Gentle, Important, Alarm-level, Habits, Focus and Quick capture have separate channels. Focus and short-session check-ins use the quiet Focus channel. Tasks and timers still work when notifications are blocked. |
| `SCHEDULE_EXACT_ALARM` | Only explicitly selected alarm-level tasks request exact scheduling. Android 12+ may require **Alarms & reminders** special access. Without it, alarm-level tasks use an inexact alarm. WorkManager backs up alarm delivery and handles regular reminders. Doze, device policy, force-stop and OEM power management can delay or prevent delivery. |
| `RECEIVE_BOOT_COMPLETED` | Restores scheduled work after reboot. App update, clock/time-zone changes, granting exact-alarm access and reopening the app also trigger reconciliation. Saved timestamps are instants; recurrence and calendar views use the device’s current local time zone. |
| `SET_WALLPAPER` | Writes confirmed still images. Only Android can bind the live services through `BIND_WALLPAPER`. |
| `RECORD_AUDIO` | Optional local dictation. Manual input is always available. |
| `PACKAGE_USAGE_STATS` | Optional special access for explicitly requested Intent Gate usage statistics. Pauses work without it. |
| AICore service binding | ML Kit checks whether a supported on-device model is installed. See below. |

WorkManager contributes wake-lock, network-state and foreground-service declarations. Aurelia does not request Internet, broad storage, location, overlay or keyguard access. It runs no persistent monitoring service. Pending work and exact alarms recheck the stored task, timestamp and opt-in before posting. Duplicate deliveries are ignored. An undelivered reminder delayed by the OS can be recovered for up to 24 hours, bounded by creation and opt-in time. Completion, snooze, edits and deletion reconcile obsolete work.

## Intent Gates

1. Open **Settings → Advanced → Apps, schedules & usage access** and enable Intent Gates.
2. Choose a supported installed entertainment app. Save a task, short focus session, 30-second pause with a typed intention, or limited session. Use Always, Work hours, Evening or a custom schedule, including overnight hours.
3. Tap **Pin** and accept the launcher prompt, or use **Open** from the rule. Use the Aurelia shortcut whenever you want the pause.

**Only the voluntary Aurelia shortcut and the Open button trigger a pause.** Original icons, notifications, links and Recents continue to work normally. **Skip once** is always available, a reason is optional, and you can disable gates in one tap. A limited session sends a quiet check-in when possible; it never closes another app or locks the device. Android controls pinned icon removal.

Selection uses a closed list of entertainment package IDs and checks protected roles and sensitive services. Unknown apps, phone and emergency tools, messages, settings, launcher, maps, camera, banking, payments, authentication, accessibility tools and Aurelia itself are excluded. No Accessibility Service is used, and no screen content is observed.

Gate outcomes and optional skip reasons stay in the local journal. Time redirected is an estimate based on completed pauses. The wait-and-type intention is transient. **Show usage** reads selected apps’ foreground totals on demand, only with Android Usage Access. These totals are not stored. Revoke Usage Access separately in Android settings.

## Aurelia Intelligence

The optional ML Kit GenAI Prompt integration checks Gemini Nano through AICore at runtime. Controls appear only when the feature reports `AVAILABLE`; an Android version or device model alone is insufficient. Unsupported devices, missing models and unavailable services use the normal manual interface. Aurelia initiates no model download and has no cloud fallback.

After explicit opt-in, request a draft to structure typed or dictated text into tasks, clarify a title, suggest subtasks, choose today’s Top 3, revisit an overdue task, write a focus intention or match a mood to an existing print. Review and edit each proposal before saving. Suggestions cannot independently change tasks, trigger alerts, open apps, download images or set wallpapers. Invalid responses return to manual editing.

## Privacy, export and reset

Room stores tasks and history. Preferences DataStore stores settings, timer state, favorites, exported print IDs and gate rules. Android cloud backup and device transfer are excluded. The database uses app-private storage; Aurelia adds no separate passphrase or database encryption. Use device security to protect local data.

**Export local data** writes readable JSON containing tasks, shortcut destinations, history, settings, gate choices and optional reasons. It excludes document contents, audio, sensor readings and usage totals. Select a private location: the destination provider may sync files independently. Export is a readable copy; there is no import flow.

**Reset all local data** requires confirmation and clears the journal, timer, settings and persisted document grants, cancels associated jobs and notices, and refreshes widgets. Onboarding returns with an empty task list. Android permissions, exported files and the installed wallpaper remain under user control.

## License, flavors and F-Droid

Aurelia’s code, artwork and bundled ambience are licensed under the **GNU General Public License v3.0 only** (see `LICENSE`). The Playfair Display font remains under the SIL Open Font License 1.1 (see `app/src/main/assets/licenses/Playfair-Display.txt`). AndroidX, Room, DataStore, WorkManager and Kotlin dependencies are Apache-2.0. The `github` flavor additionally depends on Google’s closed-source ML Kit GenAI Prompt SDK and the proprietary AICore service; the `fdroid` flavor excludes both (stub Nano reports unavailable), which keeps the F-Droid build dependency-clean with no Internet permission.

Store listing assets live in `fastlane/android/metadata/en-US/`, and the F-Droid recipe is in `fdroid/studio.aurelia.yml`. The source metadata is already in the supported Fastlane layout, so F-Droid can import it from this repository. The initial submission was closed under F-Droid Inclusion Policy Quality 6 because the project has not yet been publicly developed for six months; it can be resubmitted after that period (or sooner if an applicable exception applies). F-Droid’s build server builds the `fdroid` flavor from the tagged commit and signs the official-repository APK itself. For GitHub Releases, sign the `github` flavor locally with your own release keystore (never commit a keystore or `keystore.properties`); the CI workflow in `.github/workflows/build.yml` builds and tests both flavors on every push.

## Architecture and verification

Native code is under `app/src/main/java/studio/aurelia/`.

| Package | Responsibility |
| --- | --- |
| `domain` | Task rules, local-date recurrence and reminder projection, ranking, themes, original print catalog and gate safety policy. |
| `data` | Room DAO and schema migration, DataStore and `Journal`. Serialized writes and Room transactions coordinate occurrences, Undo, focus credit, alarm reconciliation and reset. |
| `ui` | Customized Material 3, Compose screens and previews, Playfair Display, glass surfaces and permission flows. `JournalViewModel` combines repository flows into lifecycle-collected `StateFlow`. |
| `reminders`, `widget` | NotificationCompat, RemoteInput, WorkManager, AlarmManager, receivers and resizable RemoteViews. All use the application’s journal. |
| `art` | Original Canvas artwork, sensor filtering, PNG rendering, wallpaper preview and service engines. |
| `gates`, `intelligence` | Launcher shortcuts, usage access and session reminders; model availability, prompt preparation and validated drafts. |

Room schema snapshots are in `app/schemas/`. Migration 1→2 preserves legacy tasks and maps the retired Creative category to Other. Font licensing is in `app/src/main/assets/licenses/`.

JVM and Robolectric tests cover scheduling and the inexact alarm fallback, calendar projection, snooze, delayed delivery, notification privacy and actions, task recreation, migration, completion and Undo from notifications and the widget, focus credit, closeout, collapsed-editor field preservation across recreation, exclusive Today/Tomorrow destinations, neutral capture with single-use Undo safety, immediate Today updates after snooze and completion, every wallpaper plate rendering opaquely and distinctly at phone and thumbnail sizes on API 26 and 34, gate safety, local model fallback and reset. Open the `@Preview` functions in the Compose screen files for layout checks. Reports are written to `app/build/reports/tests/testDebugUnitTest/index.html` and `app/build/reports/lint-results-debug.html`.

For device testing, check both granted and denied notification access, lock-screen privacy, a resized widget, rotation and large fonts, pausing and reopening Focus, and cancelling a live-wallpaper preview. Test physical parallax, dictation, Nano inference, Doze and lock-screen behavior on representative supported hardware; an AOSP emulator cannot establish device-specific behavior.

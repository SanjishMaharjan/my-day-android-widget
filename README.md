# My Day

An Android app (Android 10 and later) for your whole day: to-dos, notes, habits, daily goals, a focus timer,
screen time, data use and reports, with four home screen widgets. Everything stays on the phone. The app
has no internet permission, no account and no tracking, and it is left out of backups.

## Build the APK

**Android Studio**

1. Install the latest Android Studio from <https://developer.android.com/studio>.
2. **File > Open**, choose this project folder, and wait for the sync. Accept any SDK it offers to install.
3. In **Build > Select Build Variant**, choose **release**. A debug build is several times slower to scroll and open.
4. **Build > Generate App Bundles or APKs > Generate APKs**.

**Command line** (needs JDK 17 or later and the Android SDK, with `ANDROID_HOME` set)

    ./gradlew assembleRelease        # Windows: gradlew.bat assembleRelease

Either way the APK is `app/build/outputs/apk/release/app-release.apk`. It is signed with this computer's own
debug key, like a debug build, so the two install over each other. An APK built on another computer has another
key, and Android then asks you to uninstall the app first: save a copy in **Settings** before that.

## Install it on your phone

**By USB cable**

1. On the phone: **Settings > About phone**, tap **Build number** seven times.
2. In **Developer options**, turn on **USB debugging**.
3. Connect the phone and accept the prompt on its screen.
4. Press **Run** in Android Studio, or run `./gradlew installRelease`.

**By copying the APK**

1. Send `app-release.apk` to the phone and open it in the Files app.
2. Allow installs from that app when asked, then tap **Install**.

An update installs over the old version and keeps your data. "App not installed" usually means the copy on
the phone was built on another computer. Uninstall that one first. This deletes its data, so if it is version
3.0 or later, use **Settings > Privacy > Save a copy to a file** before, and **Restore from a file** after.

## First run

1. Open **My Day** and tap **Open Usage Access settings**.
2. Choose **My Day**, turn on **Permit usage access**, and go back to the app.
3. If the switch is greyed out or you see "Restricted setting" (Android 13 and later, when installed
   from an APK file): **Settings > Apps > My Day > ⋮ > Allow restricted settings**, then repeat step 2.
4. Add a widget in **Settings > Widgets**, or long-press the home screen and choose **Widgets > My Day**.
5. Long-press the widget and drag its edges to resize it.

## What it does

- **Today:** an overview with progress and quick add, to-dos with important ones first, tasks for tomorrow,
  habits, and daily goals with streaks. The menu beside an item renames, moves or deletes it, and a delete
  can be undone.
- **Habits:** yes or no, a count, or minutes; every day, on set days, or a number of days a week. Each has
  streaks, a completion rate, a calendar where a past day can be corrected, history and a reminder. Archiving
  hides a habit and keeps its history.
- **Notes:** written or spoken, with search. A note saves itself when you leave it. Tap the microphone, also
  beside **New task**, and talk. The microphone on a widget opens a small window that listens for a new task,
  because Android does not let a widget use the microphone itself.
- **Usage:** seven days of screen time, mobile data and Wi-Fi, and the most used apps of each day.
- **Focus:** 15, 25, 50 or 90 minutes, or any length up to 3 hours, with short and long breaks. A session can
  belong to a task. It blocks no other apps.
- **Reports:** a week or a month at a time, compared with the one before, with a calendar and the score.
- **Settings:** theme, glass, widgets, limits, targets, the timer, notifications, and your data.

| Widget | Shows |
| --- | --- |
| My Day | The full dashboard. Choose its sections in Settings. |
| Next up | The next thing to do, to tick off in place |
| Focus timer | Time left, with start, pause and stop |
| Usage | Screen time and data, today and this week |

Drag a widget's edges to resize it. A smaller one shows less.

## How it behaves

- **Refresh:** every 15 minutes, just after midnight, when you open the app, and with the refresh
  button. Android can delay background refreshes while the phone sleeps or saves battery. If they stop,
  set the app's battery use to **Unrestricted**. Without a widget or limit warnings nothing runs in the
  background.
- **Limits** show what is left and mark the number when you go over. They block nothing.
- **Limit warnings** are off until you turn them on in Settings. Each limit warns at 80% and again when
  reached, once a day each; changing the limit starts afresh. Usage is checked at each refresh, so a warning
  can come 15 minutes late, or later while the phone saves battery. They work without a widget too.
- **Screen time:** time with the screen on and an app or the home screen in front. The lock screen is not
  counted. Digital Wellbeing uses its own rules, so its total can differ a little.
- **History:** Android keeps the detail of app use for only a few days. My Day keeps what it reads, so its
  record grows from the day you install version 3.0. Days it does not know say "No record".
- **Data use:** Android records it in blocks of about an hour or more. Where midnight falls inside a block
  (for example in Nepal, UTC+5:45), the first part of the day is an estimate.
- **To-dos:** unfinished ones stay, marked "Carried over". Finished ones go the next day.
- **Goals:** untick themselves at midnight. A streak is lost only once a whole day is missed.
- **Habit streaks:** only planned days count, and rest days never break one. A habit with a number of days a
  week counts weeks. Weeks begin where your phone's language and region say. A new target applies from today.
- **Focus timer:** works from the clock, not from a running process, so it is right after the app was closed
  or the phone restarted. One alarm marks the end. Stop keeps an unfinished session, Reset discards it. A
  session past midnight belongs to the day it began.
- **Speech:** on Android 12 and later with speech recognition on the phone, your voice stays on the phone. It
  listens in the phone's first language, and stops after a silence, when you tap Stop, or when you leave.
  Otherwise the phone's own speech service can do it, but that may send your voice online, so My Day asks first.
  You can take this back in **Settings > Privacy**.
- **Android 10 and 11:** the tab bar is not blurred, and after a switch between light and dark the widgets
  change at their next refresh.

### The score

Each part is the share you finished that day, and the score is their weighted average from 0 to 100:

| Part | Weight | Share |
| --- | --- | --- |
| Tasks | 30 | done of all due, or of your target |
| Habits | 30 | done of those planned |
| Focus | 20 | time of your target; counts only if you set one |
| Goals | 20 | done of all |

A part with nothing planned is left out, and the others share its weight. A day without a record has no score,
not a zero. Averages and comparisons leave such days out, and today too, because it is not over. You can turn
the score off in Settings.

## Permissions

| Permission | For |
| --- | --- |
| Usage access | Screen time and data use. You grant it yourself. |
| Notifications | Reminders, warnings and the timer. Asked for when you turn one on. |
| Microphone | Speaking a note or task. Asked for on the first tap on the microphone. |
| Exact alarms | Ending a focus session and reminding you on the minute |
| Start after restart | Setting those alarms again |

WorkManager, the library behind the refresh, adds a few of its own, such as keeping the phone awake for a
moment. None gives internet access.

## Code

| Package | Holds |
| --- | --- |
| `domain` | The rules: streaks, timer, score, limits, screen time. No Android calls. |
| `data` | The Room database, settings, and the repositories that change them |
| `platform` | Android services: usage statistics, alarms, notifications, speech |
| `ui`, `design`, `widget` | Screens, the design system, the widgets |

The root package holds what Android starts by name. Do not rename `MainActivity`, `MyDayWidgetReceiver` or
`RefreshWorker`: placed widgets and scheduled work refer to them.

**Database:** Room holds everything but the settings, the timer and the last reading, which are in a DataStore
file. Versions before 3.0 had no database. On first start their tasks, goals and today's usage move into it in
one step that is safe to repeat. `app/schemas` holds the exported schema. To change a table, raise the version
in `MyDayDatabase`, add a migration, as version 2 did for notes, and commit the new schema file. There is no fallback that deletes data.

## Design system

- Colours: `app/src/main/res/values/colors.xml` (light) and `values-night/colors.xml` (dark), shared by
  the app and the widget.
- Type, spacing and corners: `design/Tokens.kt`. Glass parts: `design/Glass.kt`. Sky and sun: `design/Sky.kt`.
  Charts: `design/Charts.kt`.
- `ContrastTest` checks text on the glass against every hour's sky. Run it after changing a colour.
- Fonts: Bricolage Grotesque and Figtree, both under the SIL Open Font License (see `licenses`).

## Tests

    ./gradlew testDebugUnitTest

This also saves pictures of the widgets and app to `app/build/screenshots`.

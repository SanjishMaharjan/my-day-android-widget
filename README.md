# My Day

An Android app (Android 10 and later) with a resizable home screen widget: today's mobile and Wi-Fi
data, screen time, a to-do list and daily goals. Everything stays on the phone. The app has no
internet permission and is left out of backups.

## Build the APK

**Android Studio**

1. Install the latest Android Studio from <https://developer.android.com/studio>.
2. **File > Open**, choose this project folder, and wait for the sync. Accept any SDK it offers to install.
3. **Build > Generate App Bundles or APKs > Generate APKs**.

**Command line** (needs JDK 17 or later and the Android SDK, with `ANDROID_HOME` set)

    ./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug

Either way the APK is `app/build/outputs/apk/debug/app-debug.apk`.

## Install it on your phone

**By USB cable**

1. On the phone: **Settings > About phone**, tap **Build number** seven times.
2. In **Developer options**, turn on **USB debugging**.
3. Connect the phone and accept the prompt on its screen.
4. Press **Run** in Android Studio, or run `./gradlew installDebug`.

**By copying the APK**

1. Send `app-debug.apk` to the phone and open it in the Files app.
2. Allow installs from that app when asked, then tap **Install**.

"App not installed" usually means a copy built on another computer is already there. Uninstall that
one first; this deletes its tasks and goals.

## First run

1. Open **My Day** and tap **Open Usage Access settings**.
2. Choose **My Day**, turn on **Permit usage access**, and go back to the app.
3. If the switch is greyed out or you see "Restricted setting" (Android 13 and later, when installed
   from an APK file): **Settings > Apps > My Day > ⋮ > Allow restricted settings**, then repeat step 2.
4. Tap **Add widget to home screen**, or long-press the home screen and choose **Widgets > My Day**.
5. Long-press the widget and drag its edges to resize it.

## What it does

- **Today:** to-dos with important ones first, tasks for tomorrow, and daily goals with streaks. The
  menu beside an item renames, moves or deletes it, and a delete can be undone.
- **Usage:** seven days of screen time, mobile data and Wi-Fi, and today's most used apps. Tap a bar to
  see that day.
- **Settings:** daily limits for mobile data and screen time, and how solid the widget's glass is.
- **Widget:** tick items off, tap + to type a new task, or refresh. Below about four cells wide or three
  high it shows less.

## How it behaves

- **Refresh:** every 15 minutes, just after midnight, when you open the app, and with the refresh
  button. Android can delay background refreshes while the phone sleeps or saves battery. If they stop,
  set the app's battery use to **Unrestricted**.
- **Limits** show what is left and mark the number when you go over. They block nothing.
- **Limit warnings** are off until you turn them on in Settings. Each limit warns at 80% and again when
  reached, once a day each; changing the limit starts afresh. Usage is checked at each refresh, so a warning
  can come 15 minutes late, or later while the phone saves battery. They work without a widget too.
- **Screen time:** time with the screen on and an app or the home screen in front. The lock screen is not
  counted. Digital Wellbeing uses its own rules, so its total can differ a little.
- **Screen time history:** Android keeps the detail for only a few days on some phones. Days it has
  forgotten say "No record".
- **Data use:** Android records it in blocks of about an hour or more. Where midnight falls inside a block
  (for example in Nepal, UTC+5:45), the first part of the day is an estimate.
- **To-dos:** unfinished ones stay, marked "Carried over". Finished ones go the next day.
- **Goals:** untick themselves at midnight. A streak is lost only once a whole day is missed.
- **Android 10 and 11:** the tab bar is not blurred, and after a switch between light and dark the widget
  changes at its next refresh.

## Design system

- Colours: `app/src/main/res/values/colors.xml` (light) and `values-night/colors.xml` (dark), shared by
  the app and the widget.
- Type, spacing and corners: `design/Tokens.kt`. Glass parts: `design/Glass.kt`. Sky and sun: `design/Sky.kt`.
- `ContrastTest` checks text on the glass against every hour's sky. Run it after changing a colour.
- Fonts: Bricolage Grotesque and Figtree, both under the SIL Open Font License (see `licenses`).

## Tests

    ./gradlew testDebugUnitTest

This also saves pictures of the widget and app to `app/build/screenshots`.

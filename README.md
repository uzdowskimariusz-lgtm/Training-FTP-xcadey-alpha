# FIT Workout Player for XCADEY Alpha 800

A ride extension that runs a structured workout from a FIT file (for example, one exported from TrainingPeaks) on the XCADEY Alpha 800. It is built with the [XCADEY SDK](https://github.com/XCADEY-Studio/xcadey-sdk) (0.1.0-rc.3). This is a personal project, not an official XCADEY or TrainingPeaks product.

On the device, the app is listed as **XCADEY Ride Extension** (package `com.xcadey.template`).

## Features

- Loads a FIT workout with timed steps, open steps and repeats
- **Trening: ekran** (workout screen) field: 3 s power coloured by target (blue below, green on target, red above), target, step number, time left, workout chart and the next two steps
- Chart colours: current step green, remaining steps blue, completed steps grey; a black line marks your position
- **Trening: cel** (target) and **Trening: czas** (step and time) small fields
- Beep and on-screen reminder when the step changes
- **Pauza / wznów trening** shortcut: pauses or resumes the workout while the ride keeps recording
- **Dzwonek** (bell) shortcut
- **Następny interwał** / **Poprzedni interwał** shortcuts: jump to the start of the next or previous step

The user interface is in Polish.

## Repository files

| File | Purpose |
| --- | --- |
| `FitWorkout.java` | Reads the workout steps from a FIT file |
| `RideExtension.java` | Ride fields, reminders and shortcuts |
| `ExtensionActivity.java` | File selection and workout preview |
| `extension_info.xml` | Fields, shortcuts and permissions |
| `screen.xml` | Layout of the workout screen |
| `.github/workflows/build.yml` | Builds the APK with GitHub Actions |

## Build

Android Studio is not needed.

1. Open **Actions → APK → Run workflow**.
2. Download the **trening-apk** artifact from the finished run and unzip it.

The workflow downloads the latest version of the XCADEY SDK repository and uses its template. A later SDK change may require changes here.

## Install

1. Uninstall any previous build. Each workflow run may sign the APK with a different debug key.
2. Copy the APK to the device over USB and open it to install.
3. Enable the extension in **Extensions → Ride extensions** and allow reminders and shortcuts.

## Load a workout

Use **Wybierz plik FIT** (choose FIT file) in the app. If file selection does not work:

1. Open the app once.
2. Rename the workout to `workout.fit`.
3. Copy it over USB to `Android/data/com.xcadey.template/files/`.

The newer of the two files (selected in the app or copied over USB) is used.

## Ride

1. Add **Trening: ekran** to the largest slot on a data page.
2. Add the shortcuts under **Extension shortcuts**.
3. Start the ride. The workout starts with it.

During the ride, open the shortcuts menu to pause or resume the workout, move to the next or previous step, or ring the bell.

## Limitations

- The workout updates, and announces step changes, only while one of its fields is on the visible page.
- This is not a native XCADEY workout, and it does not control a smart trainer.
- Steps based on distance or other conditions are not supported.
- Only power targets are shown.
- A workout pause is not saved if the device or the extension restarts.
- The bell uses the device speaker and does not replace a real bicycle bell. It is silent when device sounds are off or Bluetooth audio is active.

# Antarāl (formerly Reef) Codebase Documentation - Before stripping

## 1. Overview
**Antarāl** (derived from the original open-source app *Reef*) is an Android app designed for digital wellbeing, focusing on mindful app consumption. The app employs accessibility services to intercept distracting apps and websites, prompting users with a "Mindful Launch" delay to rethink their immediate digital choices. 

Although stripped down in marketing to emphasize **Mindful Launch**, the codebase inherently retains robust features for Pomodoro timers, Scheduled Routines, Daily Limits, and Website Blocking.

### 1.1 Technical Stack
*   **Language:** Kotlin
*   **UI Toolkit:** Jetpack Compose (Material 3/Material You design system)
*   **Architecture:** MVVM (Model-View-ViewModel) + Single Activity Architecture (mostly)
*   **Build System:** Gradle (Kotlin DSL - `build.gradle.kts`)
*   **Min SDK:** 26 (Android 8.0)
*   **Target SDK:** 37
*   **Key Libraries:** Navigation Compose, WorkManager, Jetpack DataStore/SharedPreferences (with device-protected storage), Vico (for charts).

---

## 2. Project Structure & Modules

The repository is a multi-module Android project structured as follows:
*   `:Antaraal` (Main App Module) - Contains all core features, UI, services, and logic.
*   `:appintro` - A smaller module handling the onboarding/intro flow (imported from a Github repository or local module).

### 2.1 Package Breakdown (`com.gratus.antaraal`)
*   **`.accessibility`**: Core background intersection logic (`BlockerService`, `FocusModeService`, `RoutinesService`, `UsageTracker`).
*   **`.data`**: Data models and repositories (`FocusStats`, `Routine`).
*   **`.intro`**: Onboarding screens and logic.
*   **`.navigation`**: Type-safe navigation definitions (`Screen.kt`).
*   **`.receivers`**: Broadcast receivers for Boot and Alarms (`BootReceiver`, `RoutineAlarmReceiver`, `DailySummaryScheduler`).
*   **`.routine`**: Logic for managing scheduling and storing routines.
*   **`.screens`**: Jetpack Compose UI Screens (e.g., `MainScreen`, `TimerScreen`, `SettingsScreen`).
*   **`.services`**: Supplementary services for timers and app lifecycle.
*   **`.timer`**: State management and config models for the focus timer (`TimerConfig`, `TimerStateManager`).
*   **`.ui`**: Theming (Typography, Colors, Icons) defining the Antarāl Material-You aesthetic.
*   **`.util`**: Helpers for Permissions, Notifications, Usage Calculation, and Preferences.

---

## 3. Core Features & Capabilities

### 3.1 Mindful Launch
*   **How it Works:** When a user opens an app marked as "mindful," `BlockerService` detects the window state change. Instead of allowing immediate entry, it redirects the user to `MindfulLaunchActivity`.
*   **Phase 1 (Countdown):** A non-skippable countdown timer.
*   **Phase 2 (Duration Picker):** The user selects how long they intend to use the app (e.g., 5, 10, 15 mins).
*   **Phase 3 (Unlock):** The target package is temporarily whitelisted for the selected duration.

### 3.2 Deep Focus Timer & Pomodoro
*   **How it Works:** Users can start a strict timer via the `TimerScreen`.
*   **Modes:** Pomodoro (intervals with short/long breaks), Simple Countdown, or Count-Up.
*   **Service:** Handled by `FocusModeService`, a Foreground Service ensuring the timer isn't killed by Android's Doze mode.
*   **Strict Mode:** When active, `BlockerService` violently intercepts whitelisted/blocked app launches and returns the user to the home screen with a `showFocusModeNotification`.

### 3.3 Daily App Limits
*   **How it Works:** Tracks daily usage via Android's `UsageStatsManager`.
*   **Enforcement:** `BlockerService` periodically polls `UsageTracker`. If the daily limit is breached, the user is blocked with a "Limit Reached" overlay.

### 3.4 Website Blocking (Accessibility Scraping)
*   **How it Works:** Rather than using a VPN, the app uses Accessibility APIs to read the URL bar of supported browsers (Chrome, Brave, Firefox, Opera).
*   **Redirection:** If a blacklisted domain (or limited domain with expired time) is detected in the `url_bar` or `omnibox_suggestions_dropdown` Node Info, `BlockerService` physically mimics clicks to redirect the browser to `about:blank`.

### 3.5 Scheduled Routines
*   **How it Works:** Blocks specific apps/websites during specific times of the day (e.g., "Bedtime" from 10 PM to 7 AM).
*   **Triggering:** Uses `AlarmManager` alongside `RoutineAlarmReceiver` to start/stop enforcement gracefully.

---

## 4. Screens (UI Architecture)

The app employs a single-activity architecture nested under `MainActivity`'s Compose `NavHost`, with supplementary Activities for system-level interruptions.

### 4.1 Main Flow (`MainActivity`)
*   **`HomeContent` (`MainScreen.kt`):** The dashboard. Shows current focus state, quick actions (Timer, Routines, Whitelist), and a daily usage summary card.
*   **`UsageScreen` (`AppUsageScreen.kt`):** Displays a bar chart and list of apps sorted by screen time today. Tapping an app navigates to its `DailyLimitScreen`.
*   **`TimerContent` (`TimerScreen.kt`):** Configures and launches Focus/Pomodoro sessions. Features a beautiful circular countdown visualization.
*   **`SettingsContent` (`SettingsScreen.kt`):** Houses nested settings for Notifications, Pomodoro Sounds, Mindful Launch configs, and About sections.
*   **`RoutinesScreen` & `CreateRoutineScreen`:** Interfaces for building time-boxed restriction profiles.
*   **`WhitelistScreen`:** Allows selecting which apps bypass focus modes.

### 4.2 Interruption Activities
*   **`MindfulLaunchActivity`:** Excluded from recents (`excludeFromRecents="true"`). An intercept screen ensuring the user pauses before engaging with a restricted app.
*   **`PermissionsCheckActivity`:** Guided flow ensuring the app receives `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `POST_NOTIFICATIONS`, and `BIND_ACCESSIBILITY_SERVICE`.
*   **`DebugActivity`:** A crash-recovery screen spawned by a custom global `UncaughtExceptionHandler` in `App.kt`.

---

## 5. Background Architecture & Integrations

### 5.1 The `BlockerService` (Accessibility Service)
This is the heartbeat of the application.
*   **Configuration:** Bound via `<meta-data android:resource="@xml/blocker_configuration" />`.
*   **Event Handling:** Listens to `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED`.
*   **Optimization:** Uses a Handler loop to poll routine evaluation and website limits every 5-30 seconds, rather than recalculating intensely on every accessibility event.
*   **Redirection Logic:** It holds hardcoded view IDs for major browsers (`com.android.chrome:id/url_bar`) to safely extract the domain and perform an `ACTION_SET_TEXT` to rewrite the URL.

### 5.2 Foreground Services & State
*   `FocusModeService`: Maintains a persistent notification with the ongoing timer. Broadcasts `com.gratus.antaraal.TIMER_UPDATED` intents which `MainActivity` registers via a `BroadcastReceiver` to update the Compose UI in real-time.

### 5.3 WorkManager & Alarms
*   **WorkManager:** Used lightly for `DailySummaryWorker` and a background safety net (`AntaraalWorker` every 15 minutes) to ensure the accessibility service is alive.
*   **AlarmManager:** Used for exact routine scheduling (`RoutineAlarmReceiver`) since WorkManager is too inexact for to-the-minute blocking schedules.

### 5.4 Data Storage & State Persistence
*   **Device Protected Storage:** Preferences are initialized using `createDeviceProtectedStorageContext()` in `App.kt` so the accessibility service can operate even before the device is unlocked after a reboot (Direct Boot Aware).
*   **Datastore/Prefs:** Heavily relies on SharedPreferences (`prefs.edit { ... }`) for storing lists of whitelisted apps, limits, and timer configurations. 

---

## 6. Permissions & Security
To function as an absolute blocking mechanism, Antarāl requests aggressive permissions:
1.  **Usage Access (`PACKAGE_USAGE_STATS`):** To calculate screen time accurately.
2.  **Accessibility (`BIND_ACCESSIBILITY_SERVICE`):** For window injection and URL scraping.
3.  **Appear on Top (`SYSTEM_ALERT_WINDOW`):** Historically used for overlays, though Antarāl seems to prefer launching full intent activities (`MindfulLaunchActivity`).
4.  **Foreground Service & Alarms:** `FOREGROUND_SERVICE_SPECIAL_USE` and `USE_EXACT_ALARM`.

---

## 7. UI / UX & Theming
*   **Material You:** The app injects `dynamicLightColorScheme()` and `dynamicDarkColorScheme()` in `Theme.kt`, meaning the UI adapts its accent colors to the user's wallpaper.
*   **Animations:** Uses Compose's `AnimatedVisibility`, `slideIntoContainer`, and `spring` damping to create fluid, premium page transitions in the `NavHost`.
*   **Bottom Navigation Bar:** Custom-built rounded floating bottom navigation surface (`AntaraalBottomNavBar`) for navigating between Home, Stats, Focus, and Settings.

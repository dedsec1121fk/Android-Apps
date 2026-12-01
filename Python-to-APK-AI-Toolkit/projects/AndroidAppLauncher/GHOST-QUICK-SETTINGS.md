# ADB-free Ghost Mode

Ghost ON/OFF now use Android's native Quick Settings UI through the optional Ghost accessibility service. The user must enable the service explicitly in Android; no ADB, root or Shizuku authorization is required on this path. The prior ADB engine is retained as inactive legacy source; normal ON/OFF and onResume no longer call it. Older saved ADB sessions are not silently overwritten or restored.

## Setup
On an unlocked phone add Camera access, Mic access (or Microphone access), Location, Airplane/Flight mode, Wi-Fi and Bluetooth to the first expanded Quick Settings page. Android 12+ is required for the two native sensor tiles. If the sideloaded app's accessibility settings are restricted, use Android's normal App info authorization yourself; Ghost never approves that restriction. Select controls and press ON. The first use of airplane mode needs confirmation. Later ON/OFF actions use a single tap. Keep the Quick Settings panel visible while the bounded operation runs. OFF restores the original saved states, independent of current checkboxes. Try OFF again if any controls remain pending.

## Implementation and limits
- Only visible, unique, enabled, checkable SystemUI tiles under recognized Quick Settings containers with exact localized labels are clicked. No coordinate guessing, permission dialog approval, arbitrary app interaction or sensor capture. No persistent sensor reservation, network connection or background polling.
- Preflight reads the available target states before changing anything. An unreadable switch does not stop the other selected switches. A durable snapshot is committed before first click; airplane mode additionally snapshots Wi-Fi/Bluetooth, including their state if those radios were not selected. OFF applies airplane first, then radios and remaining controls.
- Each action is performed once and read back, with public location, airplane and radio state cross-checks where available; each original is cleared after its final OFF readback. Radio snapshots are retained while airplane restoration is pending. Interrupted, missing or ambiguous controls remain unconfirmed. OEM dialogs or differently exposed tiles require manual completion. Current status is a point-in-time UI readback, not continuous or hardware isolation.
- Camera/mic switches restrict normal apps' actual sensor data, not necessarily launching an app. Emergency call exceptions remain. Android 8-11 do not offer both native sensor tiles. AOSP devices with the combined Internet tile may not expose a separately readable Wi-Fi switch; deselect Wi-Fi and airplane or use Android manually. Samsung-specific UI still needs physical-device testing.
- Accessibility data is processed on-device only while an explicit operation is active; bounded traversal, no logging screen text or transmission, no automatic permission grants. The service remains idle outside a user-requested action.

## Mock GPS
In Developer options → Select mock location app, choose DedSec Launcher. Turn on Android Location and grant DedSec precise location. Start a standalone test or enable **Start Mock GPS with Ghost ON**. That option deselects **Disable location**. The app displays one random coordinate once Android accepts the GPS test fix. **Ghost OFF**, **Stop Mock GPS**, and the notification Stop action end the test. Android labels mock fixes and apps can ignore them or use other position sources.

## Ρύθμιση
Σε ξεκλείδωτη συσκευή, ενεργοποίησε την υπηρεσία προσβασιμότητας Ghost και βάλε τους διακόπτες κάμερας, μικροφώνου, τοποθεσίας, Wi-Fi, Bluetooth και λειτουργίας πτήσης στην πρώτη πλήρη σελίδα γρήγορων ρυθμίσεων. Η πρώτη χρήση της λειτουργίας πτήσης χρειάζεται επιβεβαίωση. Έπειτα το ON ενεργοποιεί τις επιλεγμένες προστασίες και το OFF επαναφέρει τις αρχικές ρυθμίσεις. Η εφαρμογή εμφανίζει ποιοι διακόπτες εκκρεμούν ώστε να μπορείς να δοκιμάσεις ξανά.

Για το εικονικό GPS, επίλεξε το DedSec Launcher ως εφαρμογή εικονικής τοποθεσίας στις Επιλογές προγραμματιστή. Ενεργοποίησε την Τοποθεσία Android και δώσε άδεια ακριβούς τοποθεσίας. Ξεκίνησε τη δοκιμή ξεχωριστά ή επίλεξε **Έναρξη εικονικού GPS με το Ghost ON**. Το OFF και το κουμπί διακοπής τερματίζουν τη δοκιμή. Το Android επισημαίνει τις εικονικές συντεταγμένες και άλλες εφαρμογές μπορούν να τις αγνοήσουν.

## Validation
The build gate compiles the production GhostQuickPrivacy and GhostAssistService in a small disposable Android 13 fixture and uses actual UI clicks to test ON/OFF plus partial ON, partial OFF, and OFF retry with missing tiles. ADB is used only by the external CI test harness for emulator setup and independent system readback, not by the app during its privacy operation. Tests cover the actual camera/mic/location switches and restoration; Samsung radio tiles and hardware sensor capture still need device testing.

AOSP sources: Android 13 SensorPrivacyToggleTile.java (state.value = !isBlocked), SystemUI QSTileViewImpl (checkable Switch semantics), qs_panel.xml (quick_settings_panel ID).

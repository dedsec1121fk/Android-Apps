# ADB-free Ghost Mode

Ghost ON/OFF now use Android's native Quick Settings UI through the optional Ghost accessibility service. The user must enable the service explicitly in Android; no ADB, root or Shizuku authorization is required on this path. The prior ADB engine is retained as inactive legacy source; normal ON/OFF and onResume no longer call it. Older saved ADB sessions are not silently overwritten or restored.

## Setup
On an unlocked phone add Camera access, Mic access (or Microphone access), Location, Airplane/Flight mode, Wi-Fi and Bluetooth to Quick Settings. Ghost navigates visible tile pages. It uses Android’s page actions or a horizontal swipe constrained to a recognized, numbered Quick Settings pager. Android 12+ is required for the two native sensor tiles. If the sideloaded app's accessibility settings are restricted, use Android's normal App info authorization yourself; Ghost never approves that restriction. Select controls and press ON. Airplane mode can interrupt calls and mobile data. ON and OFF each take one tap after Android accessibility approval. Ghost opens Quick Settings, processes the selected switches and closes the panel when it finishes on supported Android versions. OFF restores the original saved states, independent of current checkboxes. Try OFF again if any controls remain pending.

## Implementation and limits
- Only visible, unique, enabled, checkable SystemUI tiles under recognized Quick Settings containers with exact localized labels are clicked. Tile activation uses identified accessibility nodes. Pager gestures stay inside the recognized tile panel. The service never approves permission dialogs or captures sensor data. No persistent sensor reservation, network connection or background polling.
- Preflight reads the available target states before changing anything. An unreadable switch does not stop the other selected switches. A durable snapshot is committed before first click; airplane mode additionally snapshots Wi-Fi/Bluetooth, including their state if those radios were not selected. OFF applies airplane first, then radios and remaining controls.
- Each action is performed once and read back, with public location, airplane and radio state cross-checks where available; each original is cleared after its final OFF readback. Radio snapshots are retained while airplane restoration is pending. Interrupted, missing or ambiguous controls remain unconfirmed. OEM dialogs or differently exposed tiles require manual completion. Current status is a point-in-time UI readback, not continuous or hardware isolation.
- Camera/mic switches restrict normal apps' actual sensor data, not necessarily launching an app. Emergency call exceptions remain. Android 8-11 do not offer both native sensor tiles. On supported AOSP builds the Internet tile exposes a native Wi-Fi switch. Ghost targets Wi-Fi using SystemUI resource IDs and verifies the radio state. Vendor dialogs with different controls may need confirmation or manual action. Samsung-specific UI still needs physical-device testing.
- Accessibility data is processed on-device only while an explicit operation is active; bounded traversal, no logging screen text or transmission, no automatic permission grants. The service remains idle outside a user-requested action.

## Mock GPS
In Developer options → Select mock location app, choose DedSec Launcher. Turn on Android Location and grant DedSec precise location. Start a standalone test or enable **Start Mock GPS with Ghost ON**. That option deselects **Disable location**. The app displays one random coordinate once Android accepts the GPS test fix. **Ghost OFF**, **Stop Mock GPS**, and the notification Stop action end the test. Android labels mock fixes and apps can ignore them or use other position sources.

## Ρύθμιση
Σε ξεκλείδωτη συσκευή, ενεργοποίησε την υπηρεσία προσβασιμότητας Ghost και βάλε τους διακόπτες κάμερας, μικροφώνου, τοποθεσίας, Wi-Fi, Bluetooth και λειτουργίας πτήσης στις γρήγορες ρυθμίσεις. Το Ghost ανοίγει τις γρήγορες ρυθμίσεις και ψάχνει τους διακόπτες στις διαθέσιμες σελίδες. Όπου χρειάζεται, σύρει οριζόντια μέσα στο αναγνωρισμένο πλέγμα. Η λειτουργία πτήσης μπορεί να διακόψει κλήσεις και δεδομένα. Το ON ενεργοποιεί τις επιλεγμένες προστασίες και το OFF επαναφέρει τις αρχικές ρυθμίσεις. Η εφαρμογή εμφανίζει ποιοι διακόπτες εκκρεμούν ώστε να μπορείς να δοκιμάσεις ξανά.

Για το εικονικό GPS, επίλεξε το DedSec Launcher ως εφαρμογή εικονικής τοποθεσίας στις Επιλογές προγραμματιστή. Ενεργοποίησε την Τοποθεσία Android και δώσε άδεια ακριβούς τοποθεσίας. Ξεκίνησε τη δοκιμή ξεχωριστά ή επίλεξε **Έναρξη εικονικού GPS με το Ghost ON**. Το OFF και το κουμπί διακοπής τερματίζουν τη δοκιμή. Το Android επισημαίνει τις εικονικές συντεταγμένες και άλλες εφαρμογές μπορούν να τις αγνοήσουν.

## Validation
The build gate compiles the production GhostQuickPrivacy and GhostAssistService in a small disposable Android 13 fixture and uses actual UI clicks to test ON/OFF plus partial ON, partial OFF, and OFF retry with missing tiles. ADB is used only by the external CI test harness for emulator setup and independent system readback, not by the app during its privacy operation. Tests cover the actual camera/mic/location switches and restoration; Samsung radio tiles and hardware sensor capture still need device testing.

AOSP sources: Android 13 SensorPrivacyToggleTile.java (state.value = !isBlocked), SystemUI QSTileViewImpl (checkable Switch semantics), qs_panel.xml (quick_settings_panel ID).


### Custom switch profiles / Προσαρμογή διακοπτών

In Ghost Mode, choose **Customize switch targets**. Set a switch to ON, OFF or Skip. To add another visible two-state Quick Settings tile, enter its exact label in the phone’s current language. Ghost OFF retries any pending restorations using the original saved states, including tiles removed from the profile. For a repeatable GPS developer test, choose a latitude and longitude before starting. Mock fixes require Android’s mock-location app selection and precise location permission.

Στο Ghost Mode επίλεξε **Προσαρμογή διακοπτών**. Όρισε ON, OFF ή Παράλειψη. Για προσθήκη ορατού διακόπτη δύο καταστάσεων, πληκτρολόγησε το ακριβές όνομα όπως εμφανίζεται στο κινητό. Το Ghost OFF επαναφέρει τις αρχικές τιμές και για διακόπτες που αφαιρέθηκαν από το προφίλ. Για επαναλήψιμη δοκιμή GPS όρισε συντεταγμένες πριν από την εκκίνηση. Το Android απαιτεί επιλογή εφαρμογής εικονικής τοποθεσίας και άδεια ακριβούς τοποθεσίας.

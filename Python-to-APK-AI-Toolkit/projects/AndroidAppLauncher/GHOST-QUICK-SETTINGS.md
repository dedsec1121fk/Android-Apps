# ADB-free Ghost Mode (3.3.45 TEST)

Ghost ON/OFF now use Android's native Quick Settings UI through the optional Ghost accessibility service. The user must enable the service explicitly in Android; no ADB, root or Shizuku authorization is required on this path. The prior ADB engine is retained as inactive legacy source; normal ON/OFF and onResume no longer call it. Older saved ADB sessions are not silently overwritten or restored.

## Setup
On an unlocked phone add Camera access, Mic access (or Microphone access), Location, Airplane/Flight mode, Wi-Fi and Bluetooth to the first expanded Quick Settings page. Android 12+ is required for the two native sensor tiles. If the sideloaded app's accessibility settings are restricted, use Android's normal App info authorization yourself; Ghost never approves that restriction. Select controls, press ON, and confirm the airplane warning if enabled. Keep the Quick Settings panel visible while the bounded operation runs. OFF restores the original saved states, independent of current checkboxes.

## Implementation and limits
- Only visible, unique, enabled, checkable SystemUI tiles under recognized Quick Settings containers with exact localized labels are clicked. No coordinate guessing, permission dialog approval, arbitrary app interaction or sensor capture. No persistent sensor reservation, network connection or background polling.
- Preflight reads all target states before changing anything. A durable snapshot is committed before first click; airplane mode additionally snapshots Wi-Fi/Bluetooth, including their state if those radios were not selected. OFF applies airplane first, then radios and remaining controls.
- Each action is performed once and read back, with public location, airplane and radio state cross-checks where available; final readback is required before clearing the snapshot. Interrupted, missing or ambiguous controls remain unconfirmed. OEM dialogs or differently exposed tiles require manual completion. Current status is a point-in-time UI readback, not continuous or hardware isolation.
- Camera/mic switches restrict normal apps' actual sensor data, not necessarily launching an app. Emergency call exceptions remain. Android 8-11 do not offer both native sensor tiles. AOSP devices with the combined Internet tile may not expose a separately readable Wi-Fi switch; deselect Wi-Fi and airplane or use Android manually. Samsung-specific UI still needs physical-device testing.
- Accessibility data is processed on-device only while an explicit operation is active; bounded traversal, no logging screen text or transmission, no automatic permission grants. The service remains idle outside a user-requested action.

## Validation
The build gate compiles the production GhostQuickPrivacy and GhostAssistService in a small disposable Android 13 fixture and uses actual UI clicks to test ON/OFF plus missing-tile preflight. ADB is used only by the external CI test harness for emulator setup and independent system readback, not by the app during its privacy operation. Tests cover the actual camera/mic/location switches and restoration; Samsung radio tiles and hardware sensor capture still need device testing.

AOSP sources: Android 13 SensorPrivacyToggleTile.java (state.value = !isBlocked), SystemUI QSTileViewImpl (checkable Switch semantics), qs_panel.xml (quick_settings_panel ID).

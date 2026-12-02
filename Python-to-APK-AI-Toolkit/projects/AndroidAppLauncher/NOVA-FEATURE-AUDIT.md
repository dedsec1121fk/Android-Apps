# DedSec Launcher vs Nova Launcher / Σύγκριση δυνατοτήτων

Basis: Nova Launcher public Google Play description and official FAQ, checked November 21, 2026.
This is a feature-parity audit, not an endorsement or use of Nova source code, icons, brand or copyrighted assets.

## Implemented in DedSec source (still subject to device tests)

| Feature | DedSec implementation | State |
|---|---|---|
| Default Android Home app | HOME intent + RoleManager setup | Implemented; Android 16 tested |
| Home grid/pages | 3–7 columns, 3–8 rows, free-grid slots, 8 pages | Implemented |
| Drag home icons | Long-press drag between existing grid slots | Implemented; limited compared with Nova |
| Favorites, folders, shortcuts | Favorites, home folders (per-folder labels, images, palette, and reset controls), launcher shortcuts context menu | Implemented; deeper folder layouts remain incomplete |
| Dock | User-chosen shortcuts, multiple dock pages, centered drawer | Implemented |
| Widgets | System AppWidgetHost picker, permission/configuration, corner radius; optional half-cell widget canvas with per-page position and size; legacy strip | Implemented in source; widget-canvas runtime QA pending |
| Icon packs & individual icons | Original app icons, 24 original offline icon-frame styles, compatible appfilter.xml packs with mapped external activities and iconback/iconupon/scale fallback, per-app image and tint overrides, and five app icon masks | Added in v3.3.0 source; Android 8/16 preference QA passed; not every third-party mask |
| Hide/rename apps | Hide/restore, custom labels, images, colors, and separate swipe-up and swipe-down actions | Implemented |
| Drawer | Search, launcher-local Recents, hideable default tabs, editable and movable custom tabs, folders, sort modes, vertical list or paged horizontal layout | Implemented |
| Gestures | Swipes, double tap in empty workspace, pinch in/out, two-finger down and limited icon swipe action | Implemented; optional Accessibility for system actions |
| Color & night mode | 27 modes (dark/light/system + 24 original themed palettes), six fixed accents, Material You (Android 12+) and automatic selected-theme accent | Added in v3.3.0 source, Android 8/16 preference QA passed; no time-based theme scheduling |
| Notifications | Opt-in local NotificationListener-based dots or numeric counts | Implemented; requires user approval |
| Layout backup | JSON via Android Storage Access Framework, preferences/favorites/groups/workspace/gestures | Implemented; **not an Android app-data backup** |
| Bilingual | Greek/English UI for main launcher | Implemented |
| Built-in DedSec apps | Eight original modules, public Website, Offline Survival, Ghost-Mode, Phone Specs, FK assistant and DedSec Transfer | Source-integrated; individual behavior/OEM compatibility not exhaustively verified |

## Remaining gaps — not yet Nova feature parity

- **Unrestricted subgrid placement**: DedSec now has a half-cell widget canvas and drag handles, but not free-form overlapping/resizing gestures or every Nova layout behavior. Widget IDs are device-local and do not restore across devices.
- **Deep search**: contacts, inside-app content integrations, search suggestions, calculator micro-results, unit conversion and package tracking are not integrated into the native drawer.
- **Nova's complete gesture/icon-action matrix**: DedSec supports up/down actions on home app and folder tiles. Additional multi-finger and diagonal gestures and direct shortcut binding remain open.
- **Complete theme/icon masks and effects**: five selectable masks are available. Adaptive foreground/background remapping, every Material You dynamic token, full-screen transitions, dynamic badge media previews and every folder/scroll effect are not reproduced.
- **Per-app work-profile controls and Google Discover integration** depend on the device or third-party companion services; not implemented.
- **OEM-controlled system navigation and Recents screen** cannot be made identical by an ordinary third-party HOME launcher. Android and Samsung own those surfaces.
- **Absolute 1:1 interface parity** with commercial Nova is not the goal; DedSec has an independently authored purple/butterfly visual design.

## Android permissions / Δικαιώματα

Accessibility is **optional**, user-enabled, and used by DedSec only for explicit Quick Settings,
notification shade or lock-screen actions. It does not grant arbitrary camera/microphone/location/
airplane-mode control. Optional NotificationListener is separately enabled for badges.
No tool should display a false “all privacy sensors disabled” status.

## Release acceptance / Προϋποθέσεις κυκλοφορίας

1. Compilation, debug APK signing and checksum are verified.
2. On Android 16 emulator: default Home, home/drawer categories, widget picker,
   gesture preferences, theme modes, horizontal drawer, numeric badges and backup persistence.
3. Integrated ButSystem, network tools, Offline Website and Survival smoke tests.
4. On real Samsung device: launcher stability, system gestures, adaptive icon packs,
   widgets, accessibility approvals, privacy switches and battery/performance; emulator
   cannot establish all of these.

## Ελληνική σύνοψη

Ο DedSec Launcher αποκτά πολλές δυνατότητες τύπου Nova (χειρονομίες, χρώματα, θέματα,
συρτάρι εφαρμογών, dock, folders, icons, ειδοποιήσεις, widgets, backups).
Η παραπάνω λίστα ξεχωρίζει **τι υλοποιείται στον κώδικα** από **όσα δεν έχουν ακόμη
πλήρη ισοδυναμία**, όπως αυθαίρετη τοποθέτηση widgets και βαθιά αναζήτηση.
Για αλλαγές συστήματος απαιτείται επιβεβαίωση του Android· η Προσβασιμότητα
δεν αποτελεί άδεια καθολικού ελέγχου αισθητήρων.

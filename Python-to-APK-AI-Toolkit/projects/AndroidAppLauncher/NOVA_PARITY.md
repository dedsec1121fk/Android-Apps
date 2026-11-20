# Nova Launcher feature parity tracking — DedSec Launcher

This is a functional comparison, **not** a claim that DedSec is Nova Launcher or a copy of its proprietary implementation. This checklist is a maintenance and acceptance resource. The Android versions and device-specific restrictions still matter.

Sources:
- https://www.novalauncher.com/plugins
- https://www.novalauncher.com/faq/
- https://play.google.com/store/apps/details?id=com.teslacoilsw.launcher

| Function | Current DedSec implementation | Status |
|---|---|---|
| Default Android HOME role | Android RoleManager/default Home settings | Implemented, emulator-tested on Android 16 |
| Home screen rows/columns, size, spacing | Grid settings (3–7 columns, 3–8 rows), custom icons and labels | Implemented |
| Home pages | Paged favorites and swipe | Implemented; sequential slots rather than arbitrary free placement |
| Favorites and folders | Home favorites, editable folders | Implemented |
| Icon packs | appfilter.xml icon packs via selected package | Implemented; compatibility depends on pack |
| Individually customized app icons and labels | User-selected persistent image + local rename | Implemented in v2.7; device-test pending |
| Per-icon swipe-up action | Launch chosen application / show drawer / application info | Implemented in v2.6; additional gesture types remain |
| App drawer search, filter, sort, hidden apps | All, Favorites, DedSec and custom user tabs; 4 sorts | Implemented |
| Custom drawer groups | User-named tabs with app membership | Implemented in v2.6; test pending |
| Custom drawer folders | Dedicated Folders tab reuses home folder membership | Implemented in v2.8 (shared folder model) |
| User-selectable multi-page dock | Four shortcuts per page, up to 32, central drawer button | Implemented in v2.6; test pending |
| Dock folder support | Add home folders as dock shortcuts and open their contents | Implemented in v2.8 |
| Drag to arrange workspace icons | Optional sparse free grid with drag/drop and page/row/column placement | Implemented in v2.9, device-test pending |
| Home widget hosting | OS widget picker, display and removal | Implemented |
| Widget resizing | Three sizes in a horizontal widget strip | Partial; no arbitrary 2D placement |
| Notification badges/dots | Optional NotificationListenerService; package-level counts only | Implemented in v2.7; Android notification access required |
| Global gestures | Swipe-up drawer, swipe-down configurable, page swipes | Partial; pinch/double-tap and custom mappings absent |
| Folder appearance customization | Built-in folder editor; limited presentation | Partial |
| Drawer/desktop transition effects | Stock Android layout/dialog animations | Missing advanced effects |
| App shortcuts / Android Shortcuts API | Displays dynamic and manifest shortcuts when the default HOME app has host permission | Implemented in v2.8; installed-app support |
| Dark/light theme scheduling | DedSec wallpaper/color settings; no full scheduled theme | Missing |
| Layout backup/restore | JSON exported/imported via SAF for layout and settings | Implemented; widget IDs and local icon URI grants are not portable |
| Google Discover/companion integrations | Android OEM and third-party companion restrictions | Not guaranteed or universally available |
| OEM gesture navigation compatibility | Depends on Android and OEM | Device-specific, cannot promise equivalence |
| App library / original DedSec tools | 11 integrated source-backed apps and offline content | DedSec-specific feature, separate from Nova |

## Acceptance criteria for claiming full parity

- Core interactions must work from real user input, not just saved preferences or buttons in a list.
- Icon drag/drop and page moves need device QA; complete free-position widget hosting and folder merging remain.
- Notification access and custom icons must have sensible opt-in and reversible controls.
- No crashes, ANRs or state loss over repeated HOME/Back and process recreation.
- Android 8 and 16 emulator smoke and real-device checks on Samsung (particularly One UI navigation).
- No copying Nova source, proprietary visuals, trademarks or paid-only assets.
- All user-visible features must be available in English and Greek.
- Full parity may be impossible where Android/OEM limits third-party launchers.

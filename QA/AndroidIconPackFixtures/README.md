# DedSec icon-pack test fixtures / Δοκιμαστικές εφαρμογές

Two tiny independent Android APKs are built and installed only in disposable CI emulators.
**externalapp** is a normal, unrelated Android launcher target with its own green original icon.
**iconpack** deliberately does not advertise a launcher-theme action: it is discovered through its installed `res/xml/appfilter.xml` mapping. It maps the external launch Activity to a magenta icon and has no dependency on the DedSec launcher.

The Android UI smoke test must prove that the launcher discovers the external icon pack, resolves the **external app's full Activity**, paints the mapped icon, and launches the external application. It inspects debug Android logcat events emitted only when an actual mapped drawable is loaded. These APKs are **never** offered as user installs and are kept in a `qa-fixtures/` folder of the ephemeral build artifact, not the release folder.

Τα δύο προσωρινά APK είναι αποκλειστικά για ελέγχους emulator και δεν διανέμονται.

This pack also defines a local `iconback` fallback background and `scale` factor for unmapped installed applications. The test checks mapped external icons independently; unmapped fallback behavior is not a proof of compatibility with every third-party mask or animated icon extension.

# Maintenance Handbook / Εγχειρίδιο Συντήρησης

This handbook is for human maintainers. No conversational history or assistant is required. The project uses normal Git, Java/Android SDK, Gradle, Python, Tkinter, PyInstaller and GitHub Actions. Keep changes on main. Read the applicable project-specific README and maintenance JSON before editing.

| Guide | Scope |
|---|---|
| [Android builds and troubleshooting](Android.md) | Launcher, independent APKs, signatures and physical device QA |
| [Desktop builds](Desktop.md) | Windows, Linux native executable and Debian packages |
| [Publication and preservation](Release-and-Preservation.md) | Public Apps catalog, TEST site, verified downloads, update channels and preservation |
| [Optional assistant-assisted development](Optional-AI-Workflow.md) | Optional coding workflow; no assistant required |

## Start here
1. Clone the source repository and run `git status`, `git log -5 --oneline` and `git pull --ff-only origin main`. Never overwrite another maintainer's uncommitted work.
2. Record the exact source revision, versions, platform and expected behavior in your test notes.
3. Identify the smallest relevant source module and reproduce the bug before editing.
4. Review changes with `git diff --check` and `git diff`. Run the relevant tests, then build once. Do not repeatedly compile unrelated applications.
5. Only publish the exact artifacts which passed the applicable checks. Do not call a preview stable, and do not report untested physical-device behavior as verified.
6. Keep the previous release and its checksums available. Back up app data before attempting any signature migration.

## Source map
- `Python-to-APK-AI-Toolkit/projects/`: Android Gradle projects and original source archives (legacy directory name retained for build compatibility).
- `Desktop/`: desktop launcher, native UI, source preparation, packaging and tests.
- `APPS/`: independent APKs and maintenance records; these are not the embedded Launcher app sources.
- `.github/scripts/`: build staging, parity checks, emulator tests, checksum and preservation tools.
- `.github/workflows/`: exact CI commands, dependencies and publication gates.
- `DedSec Project Docs/`: structured reference and historical decisions; check the current source and workflow rather than assuming every historical statement remains current.

## Ελληνικά
Η συντήρηση γίνεται με Git, Gradle, Android SDK και Python χωρίς να απαιτείται βοηθός. Ελέγξτε τις εκδόσεις, τον πηγαίο κώδικα και τις δοκιμές πριν από κάθε δημοσίευση. Διατηρήστε τις υπογραφές, τα αντίγραφα ασφαλείας και τα προηγούμενα release assets. Μην δημοσιεύετε APK ή εκτελέσιμα που δεν έχουν ελεγχθεί. Τα TEST releases δεν είναι σταθερές εκδόσεις παραγωγής.

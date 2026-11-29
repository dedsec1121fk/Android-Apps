# Desktop maintenance — Windows and Linux

Desktop is a separate native Tkinter suite. Read [Desktop/README.md](../../Desktop/README.md) for the actual feature matrix and limitations. Android HOME, widgets, phone permissions and phone privacy controls do not have automatic desktop equivalents. Linux uses native ELF executables and .deb packages; Windows uses an EXE folder. APKs are Android installers, not desktop executables.

## Source setup and QA
Install Python 3.12 with Tkinter (Linux: python3-tk and X11 dependencies), Git and the platform build dependencies. Create a local virtual environment, activate it, then run:
```sh
python -m pip install -r Desktop/requirements-desktop.txt
python -m unittest discover -s Desktop/tests -p 'test_*.py' -v
python Desktop/prepare_desktop.py
python Desktop/prepare_desktop.py --check
python Desktop/dedsec_desktop.py --list
```
On Windows use Desktop/Start-DedSec-Windows.cmd, on Linux Desktop/Start-DedSec-Linux.sh. Change source under Desktop or the maintained original engines; generated Desktop/.generated is disposable. Preserve English and Greek UI behavior. Run GUI tests in a disposable account; use local fixtures and do not expose services without authorization.

## Native builds
Use .github/workflows/dedsec-desktop-windows-linux.yml. Choose both, windows, or linux via manual workflow dispatch. The current push request builds Linux only. The workflow uses PyInstaller onedir (not a single self-contained binary), imports the exact original engines, packages with Desktop/package_desktop.py, and creates Linux Debian packages with Desktop/package_linux_deb.py. The shared amd64 runtime is required by the individual menu-entry packages. Read the workflow for exact PyInstaller arguments; do not distribute only the executable without its libraries. Windows archive includes its required runtime files.

Linux QA: run native binary --list and --gui-smoke under xvfb, install all .deb files together on a disposable Ubuntu machine, and run each menu entry with --gui-smoke. Existing CI also tests Ubuntu 24.04 and Kali rolling containers. Verify actual Mint hardware separately. Windows QA: extract the full ZIP, launch every window and test import, export, settings and clean shutdown on Windows; a CLI/import smoke is not full GUI or physical-device QA.

## Release and install
Check archive structure and SHA256SUMS before installing. Linux .deb files must match the host architecture and each other. From the extracted Linux release directory: `sha256sum -c DEB-SHA256SUMS.txt`, inspect package metadata with `dpkg-deb -I file.deb`, then `sudo apt install ./*.deb` after reviewing package names. Run GUI as the ordinary user, not root. For portable tar.gz and Windows ZIP, verify the associated .sha256 first. Use a new release version when rebuilding; do not overwrite immutable release assets or describe partial ports as full parity.

If packaging fails, reproduce the first missing dependency or PyInstaller import from the log; check the architecture, Tkinter, glibc baseline, file permissions and display. Keep previous tested package available. Back up user data before rollback or upgrade.

# Linux desktop maintenance — Ubuntu, Kali Linux, Linux Mint

The supported desktop targets are Ubuntu, Kali Linux and Linux Mint. Android uses the separate APK build. Windows is retired and historical private releases are not supported or included in the public Apps catalog.

## Build and verify
Use Python 3.12, Tkinter, Git and the dependencies in Desktop/requirements-desktop.txt.
```sh
python -m pip install -r Desktop/requirements-desktop.txt
python -m unittest discover -s Desktop/tests -p 'test_*.py' -v
python Desktop/prepare_desktop.py
python Desktop/prepare_desktop.py --check
python Desktop/dedsec_desktop.py --list
```
Run Desktop/Start-DedSec-Linux.sh as an ordinary user. The Linux-only workflow .github/workflows/dedsec-desktop-windows-linux.yml (legacy filename) packages native amd64 ELF executables and matching .deb packages. The portable tar.gz includes required libraries. Individual .deb entries share the matching runtime. Verify DEB-SHA256SUMS.txt, inspect packages with dpkg-deb -I, and install the matching set with apt on a disposable test host first. CI runs GUI smoke checks on Ubuntu 22.04, Ubuntu 24.04 and Kali rolling. Test Linux Mint separately on a real installation; compatibility is not certified by Ubuntu smoke alone. Test supported tools using local fixtures and the original source. Do not run desktop applications as root. FK supports offline commands, calculations and system metrics, with optional espeak speech output. Full original Android feature parity is not certified. Keep previous checksums and source revisions for recovery.


Version 0.2.2 uses `--gui-interaction-smoke` to check unchanged panels, console zoom and idle scroll retention and independent launcher child lifetime. Run as an ordinary user under Xvfb. Linux Mint physical desktop QA remains required.

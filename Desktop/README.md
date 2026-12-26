> **Current supported platforms:** Android (including Termux-compatible tools), Ubuntu, Kali Linux and Linux Mint. Windows builds and distribution are retired. Any older Windows references below are historical only. Linux Mint runtime verification remains pending.

# DedSec Desktop for Linux

This is a **native desktop suite** for the DedSec Android apps, not a Linux replacement OS launcher or a copy of Nova Launcher. It uses Tkinter and retains the maintained Python engines where they are actually available.

## Linux 0.2.6

Open **PC Specs → File Type Checker and SHA-256** to inspect a local file without executing it. The check reads the file in chunks. A recognized header alone cannot prove a file is safe. Use **Savior Backup** for PC folders. The Linux packages contain desktop tools and reject Android installers during packaging.

Άνοιξε **Στοιχεία υπολογιστή → Τύπος αρχείου και SHA-256** για τοπικό έλεγχο χωρίς εκτέλεση. Η αναγνώριση τύπου δεν εγγυάται την ασφάλεια του αρχείου. Για αντίγραφα φακέλων του υπολογιστή επίλεξε **Αντίγραφα Savior**. Η δημιουργία πακέτων Linux σταματά αν εντοπιστούν πακέτα εγκατάστασης Android.

## Feature support — distinguish source reuse from full parity

| Module | Desktop implementation | Current limitations |
|---|---|---|
| DedSec's Network | Native DNS and local diagnostics | Basic port; not all Android diagnostics yet |
| ButSystem | Runs the original maintained `ButSystem.py` web engine | Requires optional packages; desktop server/tunnel device QA pending |
| Connections | Runs original `connections_core.py` / Flask-SocketIO | LAN disabled by default; remote connectivity requires testing |
| Dead Man's Switch | Original `dead_switch_core.py` used for local archive status/site generation | **No emergency monitoring, recording or alert service** |
| DedSec's Server | Runs original `dedsec_server_core.py` | Configure strong credentials before any external access |
| Devices Finder | Native opt-in private IPv4 reachability probe; bounded to 256 addresses | Only responsive HTTP(S) ports; not full device inventory |
| Digital Footprint Finder | Runs original `digital_footprint_core.py` | Optional modules, public API behavior and exports need desktop QA |
| Simple Websites Creator | Native save-and-preview responsive HTML editor | Basic desktop port, not every Android editor function |
| Phone / PC Specs | Read-only offline CPU/RAM/storage/OS report | Desktop extra |
| FK — Personal Assistant | Local English/Greek typed commands, optional OS text-to-speech | Does not provide desktop microphone hotword or general AI/LLM reasoning |
| DedSec Transfer | User-picked local files/folders to portable ZIP, program inventory, verified non-overwriting restore | Not full licensed-program relocation, private app databases or account/session transfer |

Android-only features such as widgets, Accessibility services, OEM HOME role, phone Ghost Mode, and the Android-specific Offline Survival/Website modules are **not** claimed to have identical Linux equivalents.

## Source installation

**Windows:** Install Python 3.12 or newer with Tkinter. From the repository root, install the requirements in a virtual environment, then run `Desktop\Start-DedSec-Windows.cmd`, or:

    py -3.12 Desktop\prepare_desktop.py
    py -3.12 Desktop\dedsec_desktop.py

**Linux:** Install Python 3.12 or newer, pip and Tkinter (e.g. `sudo apt install python3 python3-tk python3-pip`). Activate a virtual environment, install requirements, then run:

    python3.12 -m pip install -r Desktop/requirements-desktop.txt
    bash Desktop/Start-DedSec-Linux.sh

List tools without a graphical display: `python3.12 Desktop/dedsec_desktop.py --list`. Open just one module with e.g. `--app devices`. The original Python engines are read locally from the original app source ZIPs in this repository, not downloaded; the generated copies go to ignored `Desktop/.generated/`. The desktop launcher has Greek and English controls.

## Windows EXE and Linux native executable

The repository contains one **manual-only** workflow at `.github/workflows/dedsec-desktop-windows-linux.yml`, on `main`. One dispatch builds a native Windows EXE folder and a Linux executable folder, with separate app launcher shortcuts. It produces SHA-256 checksums and temporary TEST artifacts:

- `DedSecDesktop-Windows.zip`
- `DedSecDesktop-Linux.tar.gz`

These are test builds, **not a verified stable release**. Compilation and a command-line smoke test are not proof that every original Python engine, tunnel or UI operation works on both real operating systems. If the binary packaging fails, use the source version and inspect CI logs. Never present unverified artifacts as published stable installers.

## Privacy, networking and safety

The native LAN check requires an explicit ownership acknowledgement, accepts only private IPv4 subnets of at most 256 addresses and checks only TCP 80/443. It does not enumerate all devices. Hardware reporting is offline and never uploads device identifiers.

Original source scripts may attempt optional dependency installation if packages are absent. Install `Desktop/requirements-desktop.txt` in a virtual environment before launching them. Some modes require separately installed `tor` or `cloudflared`. The original server implementations contain inherited defaults; replace every default password and review bind addresses before exposing services.

**The desktop Dead Man's Switch is for local archives only.** It does not take camera/microphone recordings, perform background emergency monitoring or deliver alerts. Do not rely on it for emergencies. Nothing is automatically uploaded to GitHub or published on the production website.

## Local QA

    python3 -m unittest discover -s Desktop/tests -p 'test_*.py' -v
    python3.12 Desktop/prepare_desktop.py
    python3.12 Desktop/prepare_desktop.py --check
    python3.12 Desktop/dedsec_desktop.py --list

The automated tests check native functions, subnet limits and permission acknowledgement, HTML escaping, original-source extraction and SHA-256 integrity. Linux desktop UI testing must also be completed before public releases.

The maintained Digital Footprint Finder source includes modern f-string expressions that require **Python 3.12+**; Python 3.11 cannot compile it unmodified.

The Linux binary is assembled on Ubuntu 22.04 (older glibc baseline) and receives a real headless-display Tkinter startup test. GUI compatibility on other Linux distributions is not guaranteed.

Service Stop/Exit now terminates the spawned process tree: Linux uses a dedicated process group and Windows uses `taskkill /T /F`. This prevents the original Connections child HTTP service from continuing after its launcher process is stopped. Normal OS shutdown is still recommended for graceful server data persistence.


## Linux 0.2.6 TEST — individual native packages

The new Debian-family packaging job targets Ubuntu, Kali Linux and Linux Mint on 64-bit x86 (amd64). One `dedsec-desktop-runtime` package holds the executable and libraries; eleven individual app packages and the optional `dedsec-desktop` suite package share it. Each installs a distinct application menu entry, icon and command under `/usr/bin`. No Android APK, Termux, root-running GUI, or multiple copies of the runtime are required.

Download and verify the new release assets only after CI succeeds. From a folder containing all of the downloaded DEBs and DEB-SHA256SUMS.txt:

    sha256sum -c DEB-SHA256SUMS.txt
    sudo apt install ./*.deb

For a single application, install its own DEB together with the shared runtime in the same apt transaction, rather than installing the entire collection. Example:

    sudo apt install ./dedsec-desktop-runtime_0.2.6_amd64.deb ./dedsec-phonespecs_0.2.6_all.deb
    dedsec-phonespecs

The Linux CI checks real package creation, checksums, installation and every individual GUI in Ubuntu 22.04, Ubuntu 24.04 and Kali rolling containers. Ubuntu 22.04 is the binary build baseline; Linux Mint 21/22 target that Ubuntu/glibc family, but an actual Mint desktop test is still required. The packages currently target amd64; an ARM64 binary has not been built. The prior portable TAR remains available independently.

Standalone app language selection is retained, stored in the user's configuration directory, and no longer opens the entire suite navigation. Linux hardware reporting includes available RAM and distribution information, and the network panel exposes local interface/route diagnostics with asynchronous DNS resolution.

**Scope:** these package and startup tests do not demonstrate all interactive features or original Android-specific behavior. The table above still documents limitations, including the local-only Dead Man's Switch, basic native editor and network utilities, and FK without always-on microphone activation. The release must remain TEST until those gaps and physical desktop QA are resolved.


## Linux 0.2.2 TEST — independent application windows

The desktop launcher now opens each of its eleven supported tools in a separate OS window. The launcher does not close its child applications when it exits. The local monitor reports only windows started by the current launcher; installed software inventory is a separate on-demand read-only operation. It does not claim live CPU/RAM data for unrelated processes. The monitor changes rows only when its tracked window state changes. The shared console preserves monospaced line geometry, supports font zoom, horizontal scrolling and opt-in follow-output. The desktop theme uses black, neutral grey and lavender.

The 0.2.2 build requests actual DEB installation and interaction tests for every packaged GUI on Ubuntu 22.04, Ubuntu 24.04 and Kali rolling. Mint remains a separate physical desktop acceptance task. The Linux suite is not a system shell; wallpaper, Android widgets, Android Recents and mobile permissions are controlled by the host desktop or Android respectively, not emulated by this suite. No new Windows release is requested.

# Ghost Mode advanced privacy — 3.3.39 TEST

The launcher embeds LibADB Android 3.1.1 by Muntashir Al-Islam (Apache-2.0 option, https://github.com/MuntashirAkon/libadb-android/tree/3.1.1), with Conscrypt TLS and Bouncy Castle certificate generation. LibADB has not been independently security-audited. No Shizuku APK, remote host input, generic shell console, exported privileged endpoint or persistent privileged service is included.

Android 11+ user consent: enable Wireless debugging in Developer options and pair Ghost Mode with the device's pairing code. The connection and pairing ports must be taken from the same phone. The library is restricted to 127.0.0.1, shell UID 2000 and primary user 0. Private key material is encrypted by AndroidKeyStore in private, non-backed-up storage. Forget the paired device in Android's Wireless debugging settings to revoke access.

## Acceptance test on Samsung Android 13
1. Confirm basic mode still works without ADB and the initial setup is not mandatory.
2. Pair with the correct six-digit code; reject invalid code, wrong ports and unavailable wireless debugging.
3. Select camera, microphone and location. Record their original settings. Press Ghost ON; independently inspect the Android privacy tiles and location setting and attempt camera/mic use in a separate test app.
4. Press Ghost OFF; compare all original states. An already-blocked sensor must remain blocked. If the connection drops, retain snapshots and reconnect with the current port before attempting OFF again.
5. Confirm no ADB connection to other devices is possible from the UI, no pairing code stored, no background daemon, and unsupported dump formats report unknown without changing the state.
6. Wi-Fi/airplane mode are not automatically changed by this backend because they can sever the wireless-debugging channel needed for restoration. Other apps' permissions and radios require separate supported Android controls. Do not mark these as automatic.
7. Run the Java state parser regression tests, compile and verify signed APK. These checks do not replace actual pairing and sensor tests on a physical device.

Third-party source: https://github.com/MuntashirAkon/libadb-android/blob/3.1.1/LICENSES/Apache-2.0

# WADB · Wanda ADB

WADB is a tiny local ADB library for Android. It was designed for Thor’s Vision
work mode and can be embedded in any Android app that needs a user-authorized
shell on the same device. The **1.0.1 AAR is approximately 81 KiB**.
It uses Android’s TLS provider and Keystore. Its only declared runtime dependency
is the Kotlin standard library. The AAR size measures the download from Maven
Central; an app’s final APK contribution depends on R8 and the code it already
includes. [Download the release AAR](https://repo.maven.apache.org/maven2/com/trinadhthatakula/wadb/1.0.1/wadb-1.0.1.aar)

WADB discovers the local pairing and connection ports, pairs with Android’s
six-digit code, verifies the local debugging daemon, and supports both one-shot
commands with stdout, stderr and exit status, and an interactive terminal that
keeps its shell state. The demo shows the notification-based pairing flow.

**Wireless debugging through WADB requires Android 12 (API 31) or later.**
The AAR declares `minSdk 28` so apps supporting Android 9–11 can include it and
gate the feature with `Wadb.isSupported()`. Android 11 (API 30) has Wireless
debugging and TLS, but lacks the public TLS keying-material exporter required by
ADB pairing. Supporting it would require another TLS provider that exposes that
operation. The demo requires API 31.

## Install

Add Maven Central to the host project’s repositories and declare the library in
the Android module.

```kotlin
dependencies {
    implementation("com.trinadhthatakula:wadb:1.0.1")
}
```

## Pairing

While Android’s **Wireless debugging → Pair device with pairing code** dialog
is open, Android advertises its temporary port over mDNS. Call
`Wadb.discoverPairingPort(context, onPortChanged, onError)` on the main thread.
It reports the local device’s port and reports `null` when the service
disappears. Close the returned session on the main thread when finished.
In the local development build, both discovery methods retry a transient Android NSD resolve failure twice while the
same advertisement is present. The optional fourth callback, `onUnresolved`,
receives a `WadbDiscoveryException` with the Android error code and `isTransient`
when a candidate cannot be resolved. Other advertisements are still processed.
`onError` ends the watch. Losing a service or closing the watch cancels its pending retries.
Apps targeting API 37 or later must declare and request
`android.permission.ACCESS_LOCAL_NETWORK` on Android 17+ for automatic discovery.
After the user enters the six-digit code, call WADB from a worker thread.

```kotlin
if (Wadb.isSupported()) {
    val pairing = Wadb.pair(
        port = pairingPort,
        pairingCode = pairingCode,
        identityName = "thor",
        displayName = "Thor",
    )
    // Store pairing.deviceGuid in the host app's pairing state.
}
```

Each host app owns a separate non-exportable Android Keystore identity. Reuse the
same identity name when pairing that app again. To forget the pairing, remove
the local key with `Wadb.forgetIdentity` and guide the user to remove the
corresponding entry from Android's paired devices list.

Thor's **Vision Work Mode** offers **Wanda** for direct WADB access, where Thor
owns reconnect and recovery, and **Vision** for access managed by the separate
VADB app. Both routes serve the same Thor operations. The host app owns
the pairing UI and reboot policy.

## Shell connections

After pairing, discover the separate connection port with
`Wadb.discoverConnectionPort(context, onPortChanged, onError)` on the main
thread. Use the same identity name as pairing. Open the session and run commands
on a worker thread.

```kotlin
Wadb.connect(connectionPort, identityName = "thor").use { session ->
    val result = session.shell("id -u")
    // On a standard Android device: stdout is "2000\n" and exitCode is 0.
}
```

WADB connects to loopback, negotiates ADB over TLS 1.3 and presents the
installation’s Keystore identity. Before exposing the session, it asks adbd to
open an app-owned Unix socket and verifies the kernel-reported peer UID and a
random response returned over the TLS stream. The pairing server and the
connection server use separate certificates.

Each `session.shell(command)` call runs a fresh non-interactive shell on the same connection. The result
contains UTF-8 stdout, stderr and the exit code. Output above 1 MiB is drained
and marked truncated. Calls run sequentially and default to a 15-second timeout.
A timeout or transport failure closes the session. Closing the session from
another thread cancels active network I/O.

For a terminal, call `session.openTerminal()` once on a worker thread. It opens a
PTY and takes ownership of the connection. Continuously read `terminal.output`
on one worker and call `terminal.sendLine(command)` from another. The same shell
process handles each submitted line, so its working directory and variables
persist. The PTY echoes input and combines stdout and stderr. Use
`terminal.interrupt()` for Ctrl+C and `terminal.close()` to disconnect.

## Build and test

Use JDK 21 and Android SDK Platform 37 (SDK Manager package `platforms;android-37.0`).

```sh
./gradlew :wadb:testDebugUnitTest :wadb:lintRelease :wadb:assembleRelease
```

The tests exercise both sides of the pairing protocol over in-memory streams.
They cover matching secrets, rejection on a mismatched secret, malformed
packets, ADB RSA public-key encoding, TLS upgrade requirements, ADB stream IDs and
shell output framing. The demo exercises Android Keystore, TLS and the shell
against the device's own Wireless debugging service.

## Run the demo

Build the demo APK and install it on an Android 12+ device or emulator connected
to Wi-Fi. Replace `SERIAL` with the target from `adb devices`.

```sh
./gradlew :demo:assembleDebug
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
```

1. Open **WADB Demo**, tap **Start pairing**, and allow notifications and local network access when prompted. The demo starts discovery and opens Developer options.
2. Enable **Wireless debugging**, tap **Pair device with pairing code**, and keep the dialog open.
3. When WADB discovers the dialog, it posts a high-importance notification. Tap **Enter pairing code** and reply with the six digits. If Android silences banners, expand the notification in the shade. In split screen you can also enter the same code directly in the demo.
4. Return to the demo after pairing. It reconnects using the existing identity and shows a terminal once the device accepts the connection. Keep Wi-Fi and Wireless debugging on. Tap **Connect to shell** to retry.
5. Try `id -u`, `whoami`, or `getprop ro.build.version.sdk`. Tap **Run command** to send a line to the live shell. Try `cd /system` followed by `pwd` to check the working directory, or `false` followed by `echo $?` to inspect an exit status. **Ctrl+C** interrupts a foreground command. Typing `exit` ends the shell. The demo also disconnects when its activity stops.
6. To revoke the demo's authorization, open **Wireless debugging → Paired devices → WADB-Demo → Forget**.

The bundled SPAKE2 implementation comes from Tely's Apache-licensed
spake2-boringssl sources. Its license and notices are included in the AAR.

## Publishing

The release AAR, sources, Javadoc, and signed Maven metadata use the group
`com.trinadhthatakula`. The `wadb` entry in the Gradle version catalog sets the
release version. The catalog also holds the Android SDK levels, demo versions,
and dependency versions. [Version catalog](gradle/libs.versions.toml)

For a local preflight, run `./gradlew :wadb:publishToMavenLocal --no-configuration-cache`.
Pass `-PwadbLocalVersion=1.0.2-local.2` to give a local test build a distinct coordinate.
To publish from a configured workstation, run `./gradlew :wadb:publishToMavenCentral --no-configuration-cache`.
The Vanniktech plugin reads the Central Portal token and signing credentials from
user-level Gradle properties.

On GitHub, a version bump on `main` runs verification and publishes the library to
Maven Central. The workflow downloads that AAR, attaches it to the GitHub release,
and publishes the release with its changelog. Add `release-notes/v<version>.md` for
handwritten notes. With no notes file, GitHub generates the changelog from merged PRs.
The workflow also supports manual dispatch from `main` to finish a release.
It reads the `maven-central` environment secrets
`MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY` and
`SIGNING_KEY_PASSWORD`.

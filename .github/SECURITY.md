# Reporting a vulnerability

Send security reports privately to the maintainer through [GitHub private vulnerability reporting](https://github.com/trinadhthatakula/WADB/security/advisories/new).

Include the WADB version, Android version and the behavior you observed. Remove pairing codes and private keys from attachments.

## Wireless debugging peer authentication

Both transports connect to the numeric IPv4 loopback address. Android's ADB
services present self-issued certificates without a DNS identity for that address.
WADB authenticates each service before returning a pairing result or a shell.

- Pairing uses the six-digit code and key material exported from the current TLS
  session in the ADB SPAKE2 exchange. The authenticated peer-info packet must
  decrypt successfully before WADB accepts the device GUID. Android implements
  this exchange in its [pairing connection](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/pairing_connection/pairing_connection.cpp).
- Before opening a shell, WADB requests a connection to a fresh app-owned Unix
  socket. It releases a random 32-byte challenge only to a peer whose kernel
  credentials identify UID 2000 (shell) or 0 (root). The full response must match
  on the same ADB stream. This check runs on every connection, including reconnects.

The `java/unsafe-cert-trust` CodeQL query checks for HTTPS-style endpoint
identification on raw TLS sockets. For these two ADB call sites, review the
protocol checks above. The unit tests cover a different pairing code and a
different TLS exporter. The library's Android test verifies that a socket
opened by an ordinary app receives no challenge. On a device already paired
with the demo, use its current connection port to run both checks.

```sh
./gradlew :wadb:assembleDebugAndroidTest :demo:assembleDebug :demo:assembleDebugAndroidTest
adb -s SERIAL install -r wadb/build/outputs/apk/androidTest/debug/wadb-debug-androidTest.apk
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
adb -s SERIAL install -r demo/build/outputs/apk/androidTest/debug/demo-debug-androidTest.apk
adb -s SERIAL shell am instrument -w com.trinadhthatakula.wadb.test/androidx.test.runner.AndroidJUnitRunner
adb -s SERIAL shell am instrument -w -e connectionPort PORT \
  com.trinadhthatakula.wadb.demo.test/androidx.test.runner.AndroidJUnitRunner
```

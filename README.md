# NEXUS — Advanced ZTE ZXHN F670L Router Management

Native Android application (Kotlin + Jetpack Compose + Room + Android Keystore) for directly managing a **ZTE ZXHN F670L GPON ONT** over your local Wi-Fi network (`192.168.1.1`).

## Architecture

- **`:core:router`** — Pure Kotlin/JVM ZTE ZXHN F670L V9 ThinkLua HTTP/XML client (`ZteCrypto`, `ZteXmlParser`, `ZteSessionManager`, `ZteF670LClient`, `NetworkDiagnostics`). Zero UI dependencies, fully unit-tested with OkHttp `MockWebServer` against captured ZTE F670L XML fixtures.
- **`:core:data`** — Room database (`KnownDeviceEntity`, `ConnectionEventEntity`, `AuditLogEntity`), hardware-backed Android Keystore AES-256-GCM credential vault (`KeystoreVault`), `LocalNetworkInspector` (automatic gateway discovery & self-device IP/MAC identification), and `NexusRepository`.
- **`:core:designsystem`** — Dark-first Obsidian/Graphite/Phosphor Cyan visual design system with optional Light theme, tabular monospace telemetry typography, hairline architectural panels, live Canvas throughput waveform, RSSI signal meters, and GPON optical dBm gauge.
- **`:app`** — Jetpack Compose UI, `NexusViewModel`, `RouterMonitorWorker` (WorkManager Wi-Fi-only periodic monitoring & notifications), and `BiometricPrompt` app lock.

## Verified ZTE ZXHN F670L Protocol

1. **Authentication (`ThinkLua`)**: `GET /?_type=loginData&_tag=login_entry` → `GET /?_type=loginData&_tag=login_token` → `POST login_entry` with `SHA-256(password + login_token)` and `_sessionTOKEN`.
2. **CSRF & Integrity**: Every write primes `GET /?_type=menuView&_tag=<view>&Menu3Location=0` to decode the hex-escaped `_sessionTmpToken`, signs the exact form body + `&_sessionTOKEN=<token>` via `Check: Base64(RSA-PKCS1v1.5(SHA256_hex(body)))`, and encrypts sensitive fields (`KeyPassphrase`, `Password`, `NewPassword`) with AES-256-CBC + RSA `encode`.
3. **Capability Probing**: Probes every ZTE F670L endpoint after login and classifies each feature as `SUPPORTED`, `UNSUPPORTED`, `TEMPORARILY_UNAVAILABLE`, or `NOT_INVESTIGATED` so unavailable controls are clearly marked.
4. **MAC Filtering Safety**: Supports both **WLAN ACL** (`wlan_macfilteraclpolicy_lua.lua` + `wlan_macfilterrule_lua.lua`) and **Global Firewall MAC Filter** (`firewall_filterglobal_lua.lua` + `firewall_macfilterv3_lua.lua`), detects this phone's MAC address before enabling Allowlist mode, offers one-tap auto-inclusion, verifies persistence via router readback, and automatically rolls back if the router fails to confirm.

## Building Locally

```bash
./gradlew :core:router:test
./gradlew assembleRelease
```

The signed release APK is output to `app/build/outputs/apk/release/app-release.apk`.

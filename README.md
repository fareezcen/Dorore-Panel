# Dorore Panel

**Your phone. Your server.**

Native Android Linux server manager, development alpha. No account, advertisements, or bundled Linux distribution. This initial implementation provides a real PRoot-backed terminal and rootfs installer; it is not a finished VPS or VM.

## APKs

The [Android APK workflow](https://github.com/fareezcen/Dorore-Panel/actions/workflows/android.yml) assembles debug-signed APKs on main. Open the latest successful run and download its APK artifact (GitHub sign-in may be required).

| APK architecture | Intended device |
| --- | --- |
| armeabi-v7a | ARM 32-bit |
| arm64-v8a | ARM 64-bit |
| x86 | 32-bit Android emulator |
| x86_64 | 64-bit Android emulator |
| universal | All four (selects the device ABI; larger) |

Android 8.0+ is targeted. ABI packaging is checked by CI; actual device and emulator runtime compatibility requires testing. The debug APK is not a production-signed release. Do not install an APK from an untrusted source.

## Build locally

Linux build host: JDK 17, Gradle 8.10.2, Android SDK platform 35, NDK 27.2.12479018, Git, Python 3.9+, dpkg-deb and patchelf.

```sh
bash scripts/bootstrap.sh
gradle :app:testDebugUnitTest :app:assembleDebug
python3 scripts/check_apks.py
```

Open this directory in Android Studio after running bootstrap. APKs are in `app/build/outputs/apk/debug/`. The bootstrap fetches pinned Termux terminal sources and architecture-specific PRoot binaries from the Termux package repository. The initial APK includes runtime tools, not a guest distro.

## Usage

1. Launch and select **Instances → Create instance**.
2. Choose an instance name, target RAM and installation storage budget.
3. Download the official Alpine 3.22.0 minirootfs (SHA-256 checked against the upstream HTTPS checksum), or import a trusted matching-architecture tar, tar.gz or tar.xz rootfs.
4. Start the instance; interact with its Linux shell via a real native PTY. Example: `cat /etc/os-release`, `uname -m`, `apk update`.
5. A foreground notification supports stopping the runtime. Android may still terminate background processes.
6. Stop all sessions before deleting an instance.

No Windows, Docker, QEMU, or guaranteed 24/7 operation.

## Scope and limitations

Implemented in this alpha: native monochrome UI, original vector whale/adaptive icon, real available RAM/storage/battery/uptime, IPv4 display, Alpine and local import, checksum checking, safe extraction, separate persistent rootfs, cancel install, instance rename/delete, native multi-session terminal with ANSI/PTY from Termux, foreground lifetime, theme and font settings.

Not implemented yet: additional verified distro catalogs, resumable download, tar.zst, true RAM/CPU or disk caps, SSH key management, tunnels, service supervisor, backup/restore, root/chroot, auto-start, process/thermal policies and full terminal search. Some rootfs layouts are rejected by the strict extraction policy (e.g. writing through symlink parents). Installation only supports the current ABI; no cross-architecture QEMU.

The RAM value is an advisory target only; storage budget constrains downloaded archive and extracted regular-file bytes, not later writes. Device monitoring is OS-level, not per-guest. Linux guest programs share Android app privileges. Only run trusted workloads.

See [architecture and security](docs/ARCHITECTURE.md), [test plan](docs/TESTING.md), [branding](docs/whale.svg) and [third-party notices](docs/THIRD_PARTY.md).

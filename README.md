<div align="center">
  <img src="docs/whale.svg" alt="Dorore Panel logo" width="128" height="128"/>
  <h1>Dorore Panel</h1>
  <p><strong>Your phone. Your server.</strong></p>
  <p>Native Android · Linux terminal · No root required</p>
  <p><a href="https://github.com/fareezcen/Dorore-Panel/releases">Download APKs</a> · <a href="docs/ARCHITECTURE.md">Architecture</a> · <a href="docs/TESTING.md">Testing</a></p>
</div>

Native Android Linux server manager, development alpha. No account, advertisements, or bundled Linux distribution. Dorore provides a PRoot-based personal Linux server manager, not a VM or a multi-tenant security boundary. Version 0.2 introduces managed background services, SSH setup, port checks and rootfs export.

## APKs

Get individual APKs from [GitHub Releases](https://github.com/fareezcen/Dorore-Panel/releases). The [Android APK workflow](https://github.com/fareezcen/Dorore-Panel/actions/workflows/android.yml) assembles debug-signed APKs on main. Open the latest successful run and download its APK artifact (GitHub sign-in may be required).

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
2. Choose an instance name, target RAM and an installation storage budget such as 128 MB, 512 MB or 1.5 GB. The budget does not reserve storage.
3. Download a compatible catalog image (Alpine, Debian, Ubuntu, Fedora, Void or Arch; SHA-256 verified), or tap **Import rootfs file** to open the Android file picker before entering the budget. Import only a trusted matching-architecture tar, tar.gz or tar.xz rootfs.
4. Start the instance; interact with its Linux shell via a real native PTY. Example: `cat /etc/os-release`, `uname -m`, `apk update`.
5. A foreground notification supports stopping the runtime. Android may still terminate background processes.
6. Stop all sessions before deleting an instance.

No Windows, Docker, QEMU, or guaranteed 24/7 operation.

## Scope and limitations

Implemented in this alpha: background service configuration, real process states and bounded logs, restart (3 retries), SSH public-key setup, local TCP probe, opt-in boot and wake lock, battery guard, rootfs export/import, architecture-filtered catalog, native monochrome UI, original vector whale/adaptive icon, real available RAM/storage/battery/uptime, IPv4 display, Alpine and local import, checksum checking, safe extraction, separate persistent rootfs, cancel install, instance rename/delete, native multi-session terminal with ANSI/PTY from Termux, foreground lifetime, theme and font settings.

Not implemented yet: resumable download, tar.zst, hard RAM/CPU or disk caps, automatic Tailscale or Cloudflare Tunnel, root/chroot, multi-tenant isolation, production signing, full instance/service metadata backup, verified Kali catalog, live per-process resource accounting and full terminal search. Actual SSH authentication, package manager installations, Android boot behavior and background survival require device tests. Some rootfs layouts are rejected by the strict extraction policy (e.g. writing through symlink parents). Installation only supports the current ABI; no cross-architecture QEMU.

The RAM value is an advisory target only; storage budget accepts MB/GB input (binary units) and constrains downloaded archive and extracted regular-file bytes, not later writes. ZIP and tar.zst are not supported yet. Existing v0.1.0 metadata is converted from GiB to MiB on read. Device monitoring is OS-level, not per-guest. Linux guest programs share Android app privileges. Only run trusted workloads.

See [architecture and security](docs/ARCHITECTURE.md), [test plan](docs/TESTING.md), [branding](docs/whale.svg) and [third-party notices](docs/THIRD_PARTY.md).

## Personal server quick start

1. Install a matching Linux guest in **Instances**. Alpine is lightweight; Debian and Ubuntu need more space.
2. Open **Network & services → Background service**. Enter a foreground command, guest working directory and optional declared TCP port. For example, install Python within the guest first, then use `python3 -m http.server 8080 --bind 127.0.0.1` for a local HTTP service. Start/stop and view its actual process output.
3. For SSH, generate a key on a trusted client (`ssh-keygen -t ed25519`). Paste only its public `.pub` key under **SSH server**. Dorore attempts to install Dropbear in the guest using its package manager. Key-only login; localhost by default; enable LAN explicitly for another device. Check logs for the host-key fingerprint and try the displayed command. Existing authorized keys in the guest remain valid. SSH forwarding is disabled by default; no Internet forwarding is configured.
4. Enable per-service restart/boot options and global **Settings → Allow marked services to start after reboot** if desired. Wake lock is optional; a battery guard can stop managed workloads when the measured battery temperature reaches its configured default or charge is extremely low. These are best-effort; Android can still kill processes.
5. Stop the guest and all services, then **More → Export rootfs backup**. Choose a SAF destination. Restore by importing that tar.gz as a new rootfs. The backup contains guest files (including guest keys/secrets) but not Dorore's service configuration; handle it privately.

TCP port checks measure actual local connectivity but do not prove which process owns the port. The guest shares Android networking; NAT, CGNAT, router and VPN settings determine external reachability. A custom service can run user-configured software, but compatibility and security must be evaluated before public exposure.

Catalog SHA-256 for Debian/Ubuntu/Fedora/Void/Arch comes from the [Termux proot-distro v4.24.0 plugins](https://github.com/termux/proot-distro/tree/v4.24.0/distro-plugins). These are pinned historical rootfs snapshots, not a promise of current upstream package versions. Update packages in the guest after successful installation as appropriate.

<div align="center">
  <img src="docs/whale.svg" alt="Dorore Panel logo" width="128" height="128"/>
  <h1>Dorore Panel</h1>
  <p><strong>Your phone. Your server.</strong></p>
  <p>Native Android · Linux terminal · No root required</p>
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue.svg"/></a>
  <p><a href="https://github.com/fareezcen/Dorore-Panel/releases">Download APKs</a> · <a href="#basic-how-to">Basic how-to</a> · <a href="docs/ARCHITECTURE.md">Architecture</a> · <a href="docs/TESTING.md">Testing</a></p>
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

Linux build host: JDK 17, Gradle 8.10.2, Android SDK platform 35, NDK 27.2.12479018, Git, Python 3.9+, dpkg-deb.

```sh
bash scripts/bootstrap.sh
python3 scripts/test_elf_runtime.py
gradle :app:testDebugUnitTest :app:assembleDebug
python3 scripts/check_apks.py
```

Open this directory in Android Studio after running bootstrap. APKs are in `app/build/outputs/apk/debug/`. The bootstrap fetches pinned Termux terminal sources and architecture-specific PRoot binaries from the Termux package repository. The initial APK includes runtime tools, not a guest distro.

## Basic how-to

### 1. Install the app

- Open the [Releases](https://github.com/fareezcen/Dorore-Panel/releases) and download the APK for your CPU architecture. If you are not sure, use **universal**. For Android emulators with an x86 CPU image, use x86 or x86_64 as appropriate.
- Open the APK on Android 8.0 or newer. If Android asks, permit installation from the trusted app you used to download it. Android version, manufacturer restrictions and signing may affect installation.
- No account, root access, or bundled Linux image is required. Keep some free internal storage for packages and logs.

### 2. Create your first Linux server

1. Open **Instances → Create instance**.
2. Select a compatible distribution. **Alpine** is a lightweight first choice; Debian and Ubuntu are familiar alternatives.
3. Enter a name (e.g. `my-server`), choose a RAM target, and set a storage budget. Start with the suggested budget for your selected image; increase it if there is enough free storage and installation needs more. RAM is advisory; the storage budget is an installation limit, not a reserved disk.
4. Tap **Download Linux**, confirm and wait for installation.
5. On the instance card, tap **Start** to open the terminal.

To restore a backup or install a local rootfs instead, tap **Instances → Import rootfs file**, pick a trusted archive (`.tar`, `.tar.gz` or `.tar.xz`) for your device's ABI, enter the budget and confirm **Install**. APK, ISO, ZIP and tar.zst files are not rootfs imports supported by this version.

### 3. Learn a few terminal commands

| Command | What it does |
| --- | --- |
| `cat /etc/os-release` | Show the guest distribution |
| `uname -m` | Show the CPU architecture |
| `pwd` | Show the current folder |
| `ls -la` | List files, including hidden ones |
| `cd /root` | Change to the guest root home |
| `mkdir -p /root/my-project` | Create a project folder |
| `df -h` | Show filesystem usage |
| `exit` | Close the current shell |

Use package commands for the Linux distribution you installed:

**Alpine**

```sh
apk update
apk add python3 curl
```

**Debian / Ubuntu**

```sh
apt update
apt install -y python3 curl
```

The package downloads require Internet access and additional free storage. Other distros use different package managers.

### 4. Run your first background web server

In your guest terminal, prepare a sample page:

```sh
mkdir -p /root/web
echo 'Hello from Dorore Panel!' > /root/web/index.html
```

Install Python 3 first using the applicable command above. Then open **Network & services → + Background service**, select your instance, and fill the form:

| Field | Example |
| --- | --- |
| Service name | My web server |
| Linux command | `python3 -m http.server 8080 --bind 127.0.0.1` |
| Guest working directory | `/root/web` |
| Expected TCP port | `8080` |

Tap **Save → Start**. Open `http://127.0.0.1:8080` in the same phone's browser, or run `curl http://127.0.0.1:8080` in the terminal. Use **Logs** and **More → Check TCP port** to diagnose connectivity. Tap **Stop** when you no longer need the service.

This example is intentionally local-only. It does not publish your server on the Internet.

### 5. Connect over SSH from another device

1. Connect your Android device and trusted computer to the same Wi-Fi network.
2. On the computer, generate an SSH key if you do not have one:

   ```sh
   ssh-keygen -t ed25519
   cat ~/.ssh/id_ed25519.pub
   ```

3. In Dorore, choose **Network & services → + SSH server**, select the instance and paste the public key only. Never paste your private key.
4. Keep port `2222` or choose another unused port between 1024 and 65535. Enable **Allow access from the local network** only if you intend connections from the computer, then tap **Save and start**.
5. Check **Logs** to see whether the guest installed Dropbear and started SSH. Verify the server host key against trusted local output before accepting it on your client.
6. On the computer, use the actual **Local IPv4** displayed by Dorore, for example:

   ```sh
   ssh -p 2222 root@192.168.1.50
   ```

   Replace the example address with your own phone's address. The guest root account is not Android root. The connection requires network reachability; password login and automatic public Internet access are disabled.

### 6. Keep a service running and back up data

- Optionally enable **Restart after exit** on a service. To start marked services after Android reboots, also enable the matching global setting. Background operation is best-effort, not guaranteed.
- Review battery optimization under **Settings → Battery settings** if Android stops your processes. Wake lock trades battery life for a better chance of continuous execution.
- To back up an instance, stop all its sessions and services, tap **Instances → More → Export rootfs backup**, then choose a destination. Restore using **Import rootfs file** as a new instance. Backups contain guest files, including secrets, but not service settings. Keep backups private.

### 7. Basic troubleshooting

| Problem | First thing to try |
| --- | --- |
| APK cannot install | Try the matching ABI or universal; check Android restrictions and signing conflicts. Back up data before removing an existing app. |
| Import does not open | Use **Instances → Import rootfs file**; make sure your Android document picker is enabled. Cancel any ongoing installation or backup first. |
| Storage budget error | Use a positive budget such as `512 MB` or `2 GB`, or the image's suggested value; make sure free storage and budget are sufficient for the archive and extraction. |
| PRoot linker error (missing DT_HASH/DT_GNU_HASH) | Use v0.2.1-alpha or newer; older ARM32 APKs contained a malformed ELF mapping. Keep a backup before updating. |
| Command not found | Install the package for your guest distro first. |
| Service exits or port is closed | Open **Logs**, check the guest command, working directory and port; use a foreground command and an unused port. |
| SSH fails | Check that the service is running, the correct public key is installed, the port and IP are correct, and the client can reach the phone. |
| Server stops in background | Check battery settings and temperature/charge guard. Android can still stop the runtime. |

No Windows, Docker, QEMU, guaranteed 24/7 operation or automatic public IP. These examples document intended alpha behavior; physical phone/emulator runtime tests are still pending.

## Scope and limitations

Implemented in this alpha: background service configuration, real process states and bounded logs, restart (3 retries), SSH public-key setup, local TCP probe, opt-in boot and wake lock, battery guard, rootfs export/import, architecture-filtered catalog, native monochrome UI, original vector whale/adaptive icon, real available RAM/storage/battery/uptime, IPv4 display, Alpine and local import, checksum checking, safe extraction, separate persistent rootfs, cancel install, instance rename/delete, native multi-session terminal with ANSI/PTY from Termux, foreground lifetime, theme and font settings.

Not implemented yet: resumable download, tar.zst, hard RAM/CPU or disk caps, automatic Tailscale or Cloudflare Tunnel, root/chroot, multi-tenant isolation, production signing, full instance/service metadata backup, verified Kali catalog, live per-process resource accounting and full terminal search. Actual SSH authentication, package manager installations, Android boot behavior and background survival require device tests. Some rootfs layouts are rejected by the strict extraction policy (e.g. writing through symlink parents). Installation only supports the current ABI; no cross-architecture QEMU.

The RAM value is an advisory target only; storage budget accepts MB/GB input (binary units) and constrains downloaded archive and extracted regular-file bytes, not later writes. ZIP and tar.zst are not supported yet. Existing v0.1.0 metadata is converted from GiB to MiB on read. Device monitoring is OS-level, not per-guest. Linux guest programs share Android app privileges. Only run trusted workloads.

See [architecture and security](docs/ARCHITECTURE.md), [test plan](docs/TESTING.md), [branding](docs/whale.svg) and [third-party notices](docs/THIRD_PARTY.md).

## Networking and catalog details

TCP port checks measure actual local connectivity but do not prove which process owns the port. The guest shares Android networking; NAT, CGNAT, router and VPN settings determine external reachability. A custom service can run user-configured software, but compatibility and security must be evaluated before public exposure.

Catalog SHA-256 for Debian/Ubuntu/Fedora/Void/Arch comes from the [Termux proot-distro v4.24.0 plugins](https://github.com/termux/proot-distro/tree/v4.24.0/distro-plugins). These are pinned historical rootfs snapshots, not a promise of current upstream package versions. Update packages in the guest after successful installation as appropriate.

## License

Copyright (c) 2026 Dorore Panel contributors.

The original Dorore Panel project code is licensed under **GNU General Public License v3.0 only** (`GPL-3.0-only`). See [LICENSE](LICENSE) for the full text. You may use, study, modify and redistribute the code subject to the license terms, including the applicable source-distribution requirements. The software is provided without warranty as described in the license.

Third-party components retain their own copyright and license terms. See [third-party notices](docs/THIRD_PARTY.md). The project license and upstream links are not by themselves a complete corresponding-source bundle for distributed APKs.

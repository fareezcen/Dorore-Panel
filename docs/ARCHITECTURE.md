# Architecture & security

- MainActivity: native Android Views, five pages, resource display and wizard.
- Instances: metadata (atomic per-instance JSON), app-private rootfs, architecture selection, HTTPS/checksum, bounded archive extraction. No rootfs is shipped. Import is not signature verified; trust is required.
- Runtime: one PRoot process per PTY session, Termux terminal emulator/view and native JNI. PRoot runs under the normal Android application UID, not as a real VM or security sandbox. Root ID is emulated. Process argv is constructed without shell interpolation.
- RuntimeService: foreground notification, no automatic external exposure or wake lock.
- Build: fixed terminal commit, four ABI-specific runtime dependencies, five outputs (four splits and universal).

Legacy target SDK 28 is an intentional alpha compromise for executable guest files in app-private storage on Android 10+. This has security/platform limitations and does not meet current Play Store target requirements. Native runtime availability, SELinux/ptrace behavior and modern Android compatibility vary across builds. A production design needs further review and modern executable strategy.

Archive extraction rejects absolute/traversal member names and writes through symlink ancestors; it does not restore device nodes or setuid/setgid. Guest symlinks are preserved, deletion does not follow them. Download checks are TLS-backed SHA-256, not independently authenticated signatures. DNS fallback uses Cloudflare/Quad9 if no guest resolv.conf is present; change inside guest if desired. PRoot processes can access data available to the app; no privileged Android access is promised. Network endpoints are only opened by user-started guest services.

Roadmap: verify physical ARM32/64 and x86/64 emulators first; then improve installer recovery, modern runtime hardening, signed catalog, backup, supervision, SSH key integration, thermal limits. Only add other distributions after per-ABI validation.

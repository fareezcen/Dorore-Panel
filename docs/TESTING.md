# Test report / plan

Automated CI invokes Kotlin compilation, path-normalization unit tests and verifies APK architecture contents, ELF program headers and mapped hash tables, and byte-for-byte native runtime integrity against the bootstrap manifest. Regression tests mutate ARM32 ELF alignment and remove hash tags to confirm the gate rejects them. Passing builds are not proof of a working Linux guest. No device benchmark or on-device testing has been performed in the development environment.

Manual acceptance for each ABI and Android version:
- Install split and universal, launch, inspect device stats; check both themes.
- Confirm no rootfs download at startup. Create Alpine, verify real progress/checksum, cancel mid-download and retry.
- Open PTY, run uname -m, cat /etc/os-release, apk update, apk add nano, use nano with Ctrl keys.
- Open second session; switch, type, rotate, stop, verify sessions actually exit.
- Test screen-off, background notification stop, low storage, untrusted tar traversal and checksum failure.
- Confirm package manager networking and local HTTP service; stop service, then delete rootfs.
- Test on real ARM 32-bit, ARM 64-bit, emulator x86 and x86_64; report device/OS and measured APK size, memory, CPU, thermals separately.

SSH, reboot auto-start, backup, cgroup control, thermal shutdown, and tunnels are not implemented/testable in this alpha.

# Third-party notices

- Termux terminal-emulator and terminal-view, source pinned at [e61a5bec](https://github.com/termux/termux-app/tree/e61a5bec9cb0a4b69476c35d08381a3ab94c6c4d). Termux GPL-3.0-only, portions Apache-2.0 (Jack Palevich). See upstream LICENSE.md and module notices.
- PRoot from [Termux](https://github.com/termux/proot), GPL-2.0-or-later; [package build recipe](https://github.com/termux/termux-packages/tree/master/packages/proot).
- libtalloc (LGPL), libandroid-shmem (see upstream license): [Termux package sources and recipes](https://github.com/termux/termux-packages/tree/master/packages). The bootstrap logs the selected binary package version. APK redistribution needs corresponding sources for exact runtime package versions plus applicable license texts; this alpha CI artifact is for testing.
- Apache Commons Compress (Apache-2.0); XZ for Java (public domain/BSD variants; refer to upstream license).
- Alpine rootfs is downloaded independently from the official Alpine release server after consent; not included in the APK.

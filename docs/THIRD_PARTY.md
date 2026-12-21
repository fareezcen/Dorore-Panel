# Third-party notices

Dorore Panel's original code is licensed under [GPL-3.0-only](../LICENSE). Upstream components retain their existing licenses and copyright notices; this file does not relicense them.

- **Termux terminal-emulator and terminal-view:** [source pinned at e61a5bec](https://github.com/termux/termux-app/tree/e61a5bec9cb0a4b69476c35d08381a3ab94c6c4d). The Termux app repository is GPL-3.0-only with exceptions for Apache-2.0 terminal code derived from Jack Palevich's Android Terminal Emulator. See the [pinned upstream license and exceptions](https://github.com/termux/termux-app/blob/e61a5bec9cb0a4b69476c35d08381a3ab94c6c4d/LICENSE.md) and individual source notices. The upstream maintainers describe both terminal libraries as Apache-2.0.
- **PRoot:** [Termux fork](https://github.com/termux/proot), [Termux package recipe](https://github.com/termux/termux-packages/tree/master/packages/proot) declares GPL-2.0. Consult the license and notices in the exact version used; PRoot is a separate guest-launcher executable.
- **libtalloc:** [upstream Samba talloc](https://talloc.samba.org/) and [Termux package recipe](https://github.com/termux/termux-packages/tree/master/packages/libtalloc). Talloc sources contain LGPL terms; the current Termux recipe declares GPL-3.0 for its package. Verify the license of the actual packaged version and all source notices.
- **libandroid-shmem:** [upstream](https://github.com/termux/libandroid-shmem), BSD-3-Clause per [Termux recipe](https://github.com/termux/termux-packages/tree/master/packages/libandroid-shmem).
- **Apache Commons Compress 1.27.1:** [Apache-2.0](https://commons.apache.org/proper/commons-compress/).
- **XZ for Java 1.10:** [upstream](https://tukaani.org/xz/java.html); consult the release's license and individual notices.
- **Linux guest distributions:** downloaded independently after consent, not bundled in the APK. Individual distributions and installed packages retain their own licenses.

## APK distribution

The native packages are selected dynamically by `scripts/runtime.py` from the Termux package index, then existing versioned ELF dependency/SONAME strings are shortened in place (no segment rewriting). A runtime-manifest.json records exact package versions and upstream/package file SHA-256 hashes. The original project source and build scripts are in this repository, but the exact corresponding source, upstream build recipes/patches, license texts and version/hash manifest for each distributed native binary still need to be collected and made available with releases, as applicable. Repository links and a LICENSE file alone are not sufficient to establish compliance for APK redistribution. Existing alpha artifacts have not been audited for this requirement.

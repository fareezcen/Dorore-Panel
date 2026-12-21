import pathlib, zipfile
abis = ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"]
root = pathlib.Path("app/build/outputs/apk/debug")
for label in abis + ["universal"]:
    apk, = root.glob(f"*-{label}-debug.apk")
    with zipfile.ZipFile(apk) as z:
        names = set(z.namelist())
        for abi in (abis if label == "universal" else [label]):
            for lib in ["libproot.so", "libloader.so", "libtalloc.so", "libandroid-shmem.so", "libtermux.so"]:
                assert f"lib/{abi}/{lib}" in names, (apk, abi, lib)
    print(apk.name, apk.stat().st_size)

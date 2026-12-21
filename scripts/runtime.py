"""Fetch Termux packages over HTTPS, validate package SHA256, package executable/loader.
Requires dpkg-deb, patchelf and readelf. Metadata integrity relies on HTTPS; no APT signature validation yet."""
import gzip, hashlib, pathlib, subprocess, tempfile, urllib.request
BASE = "https://packages.termux.dev/apt/termux-main/"
ABIS = {"armeabi-v7a": "arm", "arm64-v8a": "aarch64", "x86": "i686", "x86_64": "x86_64"}
def get(url):
    with urllib.request.urlopen(url, timeout=90) as f:
        return f.read()
for abi, arch in ABIS.items():
    index = gzip.decompress(get(BASE + f"dists/stable/main/binary-{arch}/Packages.gz")).decode()
    records = {}
    for paragraph in index.split("\n\n"):
        fields = dict(line.split(": ", 1) for line in paragraph.splitlines() if ": " in line and not line.startswith(" "))
        if "Package" in fields: records[fields["Package"]] = fields
    dst = pathlib.Path("app/src/main/jniLibs") / abi
    dst.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as temp:
        tmp = pathlib.Path(temp)
        for pkg in ("proot", "libandroid-shmem", "libtalloc"):
            m = records[pkg]
            data = get(BASE + m["Filename"].removeprefix("./"))
            if hashlib.sha256(data).hexdigest() != m["SHA256"]: raise RuntimeError("Checksum mismatch: " + pkg)
            deb = tmp / (pkg + ".deb")
            deb.write_bytes(data)
            subprocess.run(["dpkg-deb", "-x", str(deb), str(tmp / "out")], check=True)
        prefix = tmp / "out/data/data/com.termux/files/usr"
        files = {"libproot.so": prefix / "bin/proot", "libloader.so": prefix / "libexec/proot/loader", "libandroid-shmem.so": prefix / "lib/libandroid-shmem.so", "libtalloc.so": prefix / "lib/libtalloc.so"}
        loader32 = prefix / "libexec/proot/loader32"
        if loader32.is_file(): files["libloader32.so"] = loader32
        for name, path in files.items():
            target = dst / name
            target.write_bytes(path.read_bytes())
            target.chmod(0o755)
        for name in ("libproot.so", "libandroid-shmem.so", "libtalloc.so"):
            path = dst / name
            needed = subprocess.check_output(["patchelf", "--print-needed", str(path)], text=True).splitlines()
            for dep in needed:
                if dep.startswith("libtalloc.so.") or dep.startswith("libandroid-shmem.so."):
                    subprocess.run(["patchelf", "--replace-needed", dep, dep.split(".so.")[0]+".so", str(path)], check=True)
            if name != "libproot.so":
                subprocess.run(["patchelf", "--set-soname", name, str(path)], check=True)
        print(abi, "PRoot", records["proot"]["Version"], flush=True)

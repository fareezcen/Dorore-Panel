"""Fail CI on missing/wrong ABI, invalid ELF or native bytes changed by packaging."""
import hashlib
import json
import pathlib
import zipfile
from elf_runtime import ABIS, RUNTIME, validate

root = pathlib.Path("app/build/outputs/apk/debug")
manifest = json.loads(pathlib.Path("runtime-manifest.json").read_text())
for label in [*ABIS, "universal"]:
    apk, = root.glob(f"*-{label}-debug.apk")
    expected = set(ABIS if label == "universal" else [label])
    with zipfile.ZipFile(apk) as z:
        native = {n for n in z.namelist() if n.startswith("lib/") and n.endswith(".so")}
        if {n.split("/")[1] for n in native} != expected:
            raise ValueError(f"{apk}: unexpected ABI set")
        for abi in sorted(expected):
            files = manifest[abi]["files"]
            for lib in [*RUNTIME, "libtermux.so", *(
                    ["libloader32.so"] if "libloader32.so" in files else [])]:
                name = f"lib/{abi}/{lib}"
                data = z.read(name)
                validate(data, abi, lib)
                if lib in files and hashlib.sha256(data).hexdigest() != files[lib]["packaged_sha256"]:
                    raise ValueError(f"{apk}: {name} changed during APK packaging")
                print(f"{apk.name}: {abi}/{lib} OK")
    print(apk.name, apk.stat().st_size)

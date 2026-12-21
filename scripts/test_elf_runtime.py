"""Exercise real downloaded binaries and negative linker regressions."""
import pathlib
import struct
import unittest
from elf_runtime import ABIS, RUNTIME, DT_HASH, DT_GNU_HASH, ELF, validate


class RuntimeTest(unittest.TestCase):
    def files(self):
        for abi in ABIS:
            for name in RUNTIME:
                f = pathlib.Path("app/src/main/jniLibs") / abi / name
                yield abi, name, f.read_bytes()

    def test_all_abis_and_idempotent_fix(self):
        for abi, name, data in self.files():
            with self.subTest(abi=abi, name=name):
                self.assertEqual(validate(data, abi, name).normalize(), data)

    def test_corrupt_load_alignment(self):
        data = bytearray(pathlib.Path(
            "app/src/main/jniLibs/armeabi-v7a/libandroid-shmem.so").read_bytes())
        phoff = struct.unpack_from("<I", data, 28)[0]
        phsize, phnum = struct.unpack_from("<HH", data, 42)
        for i in range(phnum):
            pos = phoff + i * phsize
            if struct.unpack_from("<I", data, pos)[0] == 1:
                off = struct.unpack_from("<I", data, pos + 4)[0]
                struct.pack_into("<I", data, pos + 4, off + 1)
                break
        with self.assertRaisesRegex(ValueError, "congruent"):
            validate(bytes(data), "armeabi-v7a", "libandroid-shmem.so")

    def test_missing_hash(self):
        data = bytearray(pathlib.Path(
            "app/src/main/jniLibs/armeabi-v7a/libandroid-shmem.so").read_bytes())
        phoff = struct.unpack_from("<I", data, 28)[0]
        phsize, phnum = struct.unpack_from("<HH", data, 42)
        for i in range(phnum):
            p = struct.unpack_from("<IIIIIIII", data, phoff + i * phsize)
            if p[0] == 2:
                for off in range(p[1], p[1] + p[4], 8):
                    if struct.unpack_from("<I", data, off)[0] in (DT_HASH, DT_GNU_HASH):
                        struct.pack_into("<I", data, off, 0x60000001)
        with self.assertRaisesRegex(ValueError, "missing DT_HASH"):
            validate(bytes(data), "armeabi-v7a", "libandroid-shmem.so")

    def test_wrong_architecture(self):
        data = pathlib.Path("app/src/main/jniLibs/armeabi-v7a/libproot.so").read_bytes()
        with self.assertRaisesRegex(ValueError, "wrong ELF"):
            ELF(data, "x86", "libproot.so")


if __name__ == "__main__":
    unittest.main()

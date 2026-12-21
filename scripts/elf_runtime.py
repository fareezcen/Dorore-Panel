"""Validate Android ELF program headers (not just section headers).

Only shorten existing dependency/SONAME strings in place. Never move segments:
Android's loader maps PT_LOAD, and does not use the section header table.
"""
import struct

ABIS = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183),
        "x86": (1, 3), "x86_64": (2, 62)}
RUNTIME = ("libproot.so", "libloader.so", "libandroid-shmem.so", "libtalloc.so")
SYSTEM = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so"}
DT_NEEDED, DT_HASH, DT_STRTAB, DT_SYMTAB, DT_STRSZ, DT_SONAME, DT_GNU_HASH = (
    1, 4, 5, 6, 10, 14, 0x6ffffef5)


def require(ok, message):
    if not ok:
        raise ValueError(message)


class ELF:
    def __init__(self, data, abi, name):
        self.data = data
        self.name = name
        require(len(data) >= 16 and data[:4] == b"\x7fELF", "not ELF")
        if name == "libloader32.so":
            abi = {"arm64-v8a": "armeabi-v7a", "x86_64": "x86"}.get(abi, abi)
        cls, machine = ABIS[abi]
        require(data[4:7] == bytes((cls, 1, 1)), f"wrong ELF class/endianness for {abi}")
        self.word = 4 if cls == 1 else 8
        fmt = "<HHIIIIIHHHHHH" if cls == 1 else "<HHIQQQIHHHHHH"
        kind, actual, version, entry, phoff, _, _, ehsize, phsize, phnum, *_ = self.unpack(fmt, 16)
        require(actual == machine and version == 1, f"wrong ELF machine for {abi}")
        loader = name.startswith("libloader")
        require(kind in (2, 3) if loader else kind == 3, "expected ELF executable/PIE/shared object")
        pfmt = "<IIIIIIII" if cls == 1 else "<IIQQQQQQ"
        require(ehsize == 16 + struct.calcsize(fmt) and phsize == struct.calcsize(pfmt)
                and phnum > 0 and phoff >= ehsize and phoff + phnum * phsize <= len(data),
                "invalid program header table")
        self.loads = []
        dynamics = []
        for i in range(phnum):
            p = self.unpack(pfmt, phoff + i * phsize)
            if cls == 1:
                tag, off, addr, _, size, mem, flags, align = p
            else:
                tag, flags, off, addr, _, size, mem, align = p
            if tag in (1, 2):
                require(size <= mem and off + size <= len(data), "truncated/invalid segment")
            if tag == 1:
                require(align <= 1 or (align & (align - 1) == 0 and off % align == addr % align),
                        "PT_LOAD offset/vaddr incongruent (broken Android mapping)")
                require(off % 4096 == addr % 4096, "PT_LOAD not page-congruent")
                self.loads.append((off, addr, size, mem, flags))
            elif tag == 2:
                dynamics.append((off, addr, size))
        require(bool(self.loads), "missing PT_LOAD")
        if name == "libproot.so" or loader:
            require(entry != 0 and any(a <= entry < a + m and f & 1 for _, a, _, m, f in self.loads),
                    "entry point is not executable")
        self.tags = {}
        if loader and not dynamics:
            return  # PRoot's static guest loader has no dynamic hash table.
        require(len(dynamics) == 1, "missing/duplicate PT_DYNAMIC")
        off, addr, size = dynamics[0]
        require(self.offset(addr, size) == off and size % (2 * self.word) == 0,
                "PT_DYNAMIC not mapped at its file offset")
        dfmt = "<II" if cls == 1 else "<QQ"
        for pos in range(off, off + size, 2 * self.word):
            tag, val = self.unpack(dfmt, pos)
            if tag == 0:
                break
            self.tags.setdefault(tag, []).append(val)
        else:
            raise ValueError("missing DT_NULL")
        self.strsize = self.one(DT_STRSZ)
        require(self.strsize > 0, "empty dynamic string table")
        self.stroff = self.offset(self.one(DT_STRTAB), self.strsize)
        self.offset(self.one(DT_SYMTAB), 16 if cls == 1 else 24)
        require(DT_HASH in self.tags or DT_GNU_HASH in self.tags, "missing DT_HASH/DT_GNU_HASH")
        if DT_HASH in self.tags:
            addr = self.one(DT_HASH)
            buckets, chains = self.unpack("<II", self.offset(addr, 8))
            require(buckets > 0 and chains > 0, "empty DT_HASH")
            self.offset(addr, 8 + 4 * (buckets + chains))
        if DT_GNU_HASH in self.tags:
            addr = self.one(DT_GNU_HASH)
            buckets, _, bloom, _ = self.unpack("<IIII", self.offset(addr, 16))
            require(buckets > 0 and bloom > 0 and bloom & (bloom - 1) == 0, "empty/invalid DT_GNU_HASH")
            self.offset(addr, 16 + self.word * bloom + 4 * buckets)
        for tag in (DT_NEEDED, DT_SONAME, 15, 29):
            for val in self.tags.get(tag, []):
                self.string(val)

    def unpack(self, fmt, pos):
        require(0 <= pos and pos + struct.calcsize(fmt) <= len(self.data), "truncated ELF")
        return struct.unpack_from(fmt, self.data, pos)

    def offset(self, addr, size):
        for off, start, length, _, _ in self.loads:
            if start <= addr and addr + size <= start + length:
                return off + addr - start
        raise ValueError(f"ELF address {addr:#x} not file-backed by PT_LOAD")

    def one(self, tag):
        values = self.tags.get(tag, [])
        require(len(values) == 1, f"missing/duplicate dynamic tag {tag:#x}")
        return values[0]

    def string(self, val):
        require(val < self.strsize, "dynamic string offset out of range")
        start = self.stroff + val
        end = self.data.find(b"\0", start, self.stroff + self.strsize)
        require(end >= start, "unterminated dynamic string")
        return self.data[start:end]

    @property
    def needed(self):
        return {self.string(v).decode("ascii") for v in self.tags.get(DT_NEEDED, [])}

    def normalize(self):
        if not self.tags:
            return self.data
        result = bytearray(self.data)
        for tag in (DT_NEEDED, DT_SONAME):
            for val in self.tags.get(tag, []):
                old = self.string(val)
                for base in (b"libtalloc.so", b"libandroid-shmem.so"):
                    if old.startswith(base + b"."):
                        require(all(part.isdigit() for part in old[len(base)+1:].split(b".")),
                                f"unexpected versioned dependency {old!r}")
                        start = self.stroff + val
                        result[start:start+len(old)] = base.ljust(len(old), b"\0")
        return bytes(result)


def validate(data, abi, name):
    try:
        elf = ELF(data, abi, name)
        require(elf.needed <= SYSTEM | set(RUNTIME) | {"libtermux.so"},
                f"unbundled dependencies: {elf.needed - SYSTEM - set(RUNTIME) - {'libtermux.so'}}")
        if name == "libproot.so":
            require({"libandroid-shmem.so", "libtalloc.so"} <= elf.needed,
                    "unexpected PRoot dependencies")
        return elf
    except (ValueError, struct.error) as exc:
        raise ValueError(f"{abi}/{name}: {exc}") from exc

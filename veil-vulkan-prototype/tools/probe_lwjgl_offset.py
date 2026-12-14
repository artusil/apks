#!/usr/bin/env python3
"""Name the native LWJGL function behind a `lwjgl_opengl.dll+0x...` crash address.

Why this exists
---------------
Every client crash since 0.4.x reports the same shape:

    Problematic frame:
    C  [lwjgl_opengl.dll+0xe5f5]

and no Java frame, so the offset is the only handle on the faulting call. This
project shipped iterations on guesses about which GL entry point that offset is
- plan section "the 0.4.4 log" even states that the `hs_err` naming
`nglGenTextures` was at `+0xc75d`, a *different* offset. Guessing here costs a
whole client run each time, so the offset gets named instead.

How it is named, without a disassembler
---------------------------------------
`lwjgl_opengl.dll` is a PE32+ image. Two tables in it are enough:

  * the **exception directory** (`.pdata`) holds one `RUNTIME_FUNCTION`
    {begin, end, unwind} per function, i.e. the exact address range of every
    function in the image;
  * the **export directory** names those functions. LWJGL's natives are JNI
    entry points, exported under their mangled names
    (`Java_org_lwjgl_opengl_GL11_nglGenTextures`), so the function containing an
    offset has a name.

So: find the `RUNTIME_FUNCTION` that contains the offset, then take the exported
name whose address equals that function's begin address. Leaf JNI stubs that
only marshal and tail-call carry no `RUNTIME_FUNCTION` record at all; for those
the tool falls back to the nearest preceding exported address and says so in
the answer. No disassembly, no native tooling, deterministic.

Usage:
    probe_lwjgl_offset.py <lwjgl_opengl.dll> <offset>[,<offset>...]

Prints one line per offset: `0xe5f5 = Java_org_lwjgl_opengl_GL11_nglGenTextures
(begin 0xe520, end 0xe600)`. Exits non-zero when an offset cannot be placed,
because an unplaceable offset means the assumption behind it is wrong.
"""

from __future__ import annotations

import struct
import sys


def u16(data, offset):
    return struct.unpack_from("<H", data, offset)[0]


def u32(data, offset):
    return struct.unpack_from("<I", data, offset)[0]


class Image:
    """The parts of a PE32+ image this tool needs: sections and two directories."""

    def __init__(self, data: bytes):
        self.data = data
        if data[:2] != b"MZ":
            raise SystemExit("::error::PROBE not a PE image (no MZ header)")
        pe = u32(data, 0x3C)
        if data[pe:pe + 4] != b"PE\0\0":
            raise SystemExit("::error::PROBE not a PE image (no PE signature)")
        coff = pe + 4
        self.sections_count = u16(data, coff + 2)
        optional_size = u16(data, coff + 16)
        optional = coff + 20
        if u16(data, optional) != 0x20B:
            raise SystemExit("::error::PROBE not PE32+ (a 64-bit DLL is expected)")
        # PE32+ keeps the data directories at optional-header offset 112.
        self.directories = []
        for index in range(16):
            at = optional + 112 + index * 8
            self.directories.append((u32(data, at), u32(data, at + 4)))
        section_table = optional + optional_size
        self.sections = []
        for index in range(self.sections_count):
            at = section_table + index * 40
            name = data[at:at + 8].rstrip(b"\0").decode("ascii", "replace")
            virtual_size = u32(data, at + 8)
            virtual_address = u32(data, at + 12)
            raw_size = u32(data, at + 16)
            raw_pointer = u32(data, at + 20)
            self.sections.append((name, virtual_address, max(virtual_size, raw_size),
                                  raw_pointer, raw_size))

    def offset(self, rva: int) -> int:
        for _name, va, size, raw_pointer, raw_size in self.sections:
            if va <= rva < va + size:
                delta = rva - va
                if delta >= raw_size:
                    raise SystemExit(f"::error::PROBE rva {rva:#x} is uninitialised data")
                return raw_pointer + delta
        raise SystemExit(f"::error::PROBE rva {rva:#x} is outside every section")

    def exports(self):
        """{rva: exported name}, from the export directory."""
        address, size = self.directories[0]
        if not address:
            raise SystemExit("::error::PROBE no export directory")
        base = self.offset(address)
        count_functions = u32(self.data, base + 20)
        count_names = u32(self.data, base + 24)
        functions = u32(self.data, base + 28)
        names = u32(self.data, base + 32)
        ordinals = u32(self.data, base + 36)
        function_table = self.offset(functions)
        name_table = self.offset(names)
        ordinal_table = self.offset(ordinals)
        out = {}
        for index in range(count_names):
            name_rva = u32(self.data, name_table + index * 4)
            ordinal = u16(self.data, ordinal_table + index * 2)
            if ordinal >= count_functions:
                continue
            function_rva = u32(self.data, function_table + ordinal * 4)
            if function_rva == 0:
                continue
            name_at = self.offset(name_rva)
            stop = self.data.index(b"\0", name_at)
            out.setdefault(function_rva, self.data[name_at:stop].decode("ascii", "replace"))
        return out

    def functions(self):
        """[(begin, end)] from the exception directory, i.e. every function's range."""
        address, size = self.directories[3]
        if not address or not size:
            raise SystemExit("::error::PROBE no exception directory (.pdata)")
        base = self.offset(address)
        out = []
        for index in range(size // 12):
            begin, end, _unwind = struct.unpack_from("<III", self.data, base + index * 12)
            if begin == 0 and end == 0:
                continue
            # Unwind-info entries with the chained flag are continuation records;
            # the first record already covers the whole function.
            out.append((begin, end))
        return sorted(out)

    def containing(self, rva: int):
        for begin, end in self.functions():
            if begin <= rva < end:
                return begin, end
        return None


def describe(image: Image, rva: int, exports: dict, functions) -> str:
    span = None
    for begin, end in functions:
        if begin <= rva < end:
            span = (begin, end)
            break
    if span is None:
        # Leaf JNI stubs carry no RUNTIME_FUNCTION record at all - they marshal
        # and tail-call, so the exception table cannot name them. The export
        # table still can: the stubs sit in contiguous blocks, so the nearest
        # exported entry at or below the offset is the containing stub in every
        # observed build. Reported as a heuristic, not as a range.
        before = [r for r in exports if r <= rva]
        if before:
            nearest = max(before)
            return (f"offset {rva:#x} = {exports.get(nearest)} "
                    f"<leaf stub: no .pdata range; nearest preceding export at {nearest:#x}, +{rva - nearest:#x}>")
        raise SystemExit(f"::error::PROBE offset {rva:#x} is in no function "
                         f"({len(functions)} function ranges read) and no export lies below it")
    begin, end = span
    name = exports.get(begin)
    if name is None:
        # The function is a thunk or a helper without its own export; name the
        # nearest export below it, which is still evidence even if it is not the
        # exact entry point.
        before = [r for r in exports if r <= rva]
        nearest = max(before) if before else None
        name = f"<no export at {begin:#x}; nearest below {nearest:#x} {exports.get(nearest)}>"
    return f"offset {rva:#x} = {name} (function {begin:#x}..{end:#x}, size {end - begin:#x})"


def self_test() -> int:
    """Build a tiny PE32+ image and prove the two tables are read correctly.

    The tool is the only thing in this project that reads a native binary, and it
    runs on a machine that may never have the DLL, so its parsing is checked
    against an image whose answer is known: two functions, one exported at
    0x1000 and one at 0x2000, and an offset inside the second.
    """
    data = bytearray(0x800)
    data[0:2] = b"MZ"
    struct.pack_into("<I", data, 0x3C, 0x40)
    data[0x40:0x44] = b"PE\0\0"
    coff = 0x44
    struct.pack_into("<HH", data, coff, 0x8664, 1)          # machine, sections
    optional_size, characteristics = 0xF0, 0
    struct.pack_into("<H", data, coff + 2, 0)                # sections count padded below
    struct.pack_into("<H", data, coff + 16, optional_size)
    optional = coff + 20
    struct.pack_into("<H", data, optional, 0x20B)            # PE32+ magic
    struct.pack_into("<I", data, optional + 108, 16)         # NumberOfRvaAndSizes
    # Section table: one section at RVA 0x1000, raw 0x200.
    section = optional + optional_size
    data[section:section + 6] = b".rdata"
    struct.pack_into("<IIII", data, section + 8, 0x600, 0x1000, 0x200, 0x200)
    # Exception directory (index 3) -> RVA 0x1000, two RUNTIME_FUNCTION records.
    struct.pack_into("<II", data, optional + 112 + 3 * 8, 0x1000, 2 * 12)
    for index, (begin, end) in enumerate(((0x1000, 0x1100), (0x1200, 0x1300))):
        struct.pack_into("<III", data, 0x200 + index * 12, begin, end, 0)
    # Export directory (index 0) lives inside the one section. RVA 0x1000 maps to
    # file offset 0x200, so RVA 0x1060 is file offset 0x260. The layout below is
    # written as one descriptor so the tables cannot overlap:
    #   0x1060 + 0  directory (40 bytes, ends at 0x1088)
    #   0x10A0 + 0  name pointer table   (4 bytes)
    #   0x10B0 + 0  ordinal table        (2 bytes)
    #   0x10C0 + 0  function RVA table   (4 bytes)
    #   0x10D0 + 0  the name itself
    # The tables must start after the directory: at 0x1080 the name pointer table
    # overlapped AddressOfNames and overwrote it with the name's own address.
    directory_rva, names_rva, ordinals_rva, functions_rva, strings_rva = (
        0x1060, 0x10A0, 0x10B0, 0x10C0, 0x10D0)
    struct.pack_into("<II", data, optional + 112, directory_rva, 0x200)
    base = 0x200 + (directory_rva - 0x1000)
    # An IMAGE_EXPORT_DIRECTORY is exactly 40 bytes; writing each field by offset
    # is the only way to be sure nothing shifts (a 44-byte format here quietly
    # moved both table addresses by four bytes and the image still looked fine).
    def put_u32(at, value):
        struct.pack_into("<I", data, base + at, value)

    put_u32(0, 0)                     # Characteristics
    put_u32(4, 0)                     # TimeDateStamp
    struct.pack_into("<H", data, base + 8, 0)    # MajorVersion
    struct.pack_into("<H", data, base + 10, 0)   # MinorVersion
    put_u32(12, 0)                    # Name (no module name in this image)
    put_u32(16, 0)                    # Base
    put_u32(20, 1)                    # NumberOfFunctions
    put_u32(24, 1)                    # NumberOfNames
    put_u32(28, functions_rva)        # AddressOfFunctions
    put_u32(32, names_rva)            # AddressOfNames
    put_u32(36, ordinals_rva)         # AddressOfNameOrdinals
    # The section table was written before the directory, so re-check what is on
    # disk: a stale optional-header field here produces an unreadable image that
    # looks fine in the source.
    struct.pack_into("<I", data, 0x200 + (names_rva - 0x1000), strings_rva)
    struct.pack_into("<H", data, 0x200 + (ordinals_rva - 0x1000), 0)
    struct.pack_into("<I", data, 0x200 + (functions_rva - 0x1000), 0x1200)
    name = b"Java_org_lwjgl_opengl_GL11_nglBindTexture\0"
    at = 0x200 + (strings_rva - 0x1000)
    data[at:at + len(name)] = name
    # Two sections are declared, the second one empty (name only).
    struct.pack_into("<H", data, coff + 2, 2)
    section2 = section + 40
    data[section2:section2 + 8] = b".pdata\0\0"
    # A section with no virtual size would straddle the previous one and swallow
    # every RVA in it, so the self-test image gives it its own address range.
    struct.pack_into("<IIII", data, section2 + 8, 0x400, 0x2000, 0x400, 0x400)
    image = Image(bytes(data))
    text = describe(image, 0x1204, image.exports(), image.functions())
    if "nglBindTexture" not in text:
        print(f"::error::PROBE self-test failed: {text}")
        return 1
    print(f"probe self-test ok: {text}")
    # Leaf stubs have no .pdata record: an offset past every range must still
    # be named by the nearest preceding export, not rejected.
    leaf = describe(image, 0x1400, image.exports(), image.functions())
    if "nglBindTexture" not in leaf or "leaf stub" not in leaf:
        print(f"::error::PROBE self-test failed (leaf fallback): {leaf}")
        return 1
    print(f"probe self-test ok: {leaf}")
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    with open(sys.argv[1], "rb") as handle:
        image = Image(handle.read())
    offsets = [int(text, 0) for text in sys.argv[2].split(",")]
    exports = image.exports()
    functions = image.functions()
    print(f"probe: {len(image.sections)} sections, {len(functions)} function ranges, "
          f"{len(exports)} named exports")
    failed = 0
    for rva in offsets:
        try:
            print("probe: " + describe(image, rva, exports, functions))
        except SystemExit as error:
            print(error)
            failed += 1
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())

"""M3 assessment only: the ELF PT_LOAD alignment of every native library in an APK or AAB (SDK36_VALIDATION.md §3)."""
import struct, sys, zipfile
for archive in sys.argv[1:]:
    with zipfile.ZipFile(archive) as z:
        for info in z.infolist():
            if not info.filename.endswith('.so'):
                continue
            data = z.read(info)
            if data[:4] != b'\x7fELF':
                print(f'{archive.split("/")[-1]}: {info.filename}: not ELF'); continue
            is64, little = data[4] == 2, data[5] == 1
            e = '<' if little else '>'
            if is64:
                phoff, = struct.unpack_from(e + 'Q', data, 0x20); phentsize, phnum = struct.unpack_from(e + 'HH', data, 0x36)
            else:
                phoff, = struct.unpack_from(e + 'I', data, 0x1C); phentsize, phnum = struct.unpack_from(e + 'HH', data, 0x2A)
            aligns = []
            for i in range(phnum):
                off = phoff + i * phentsize
                ptype, = struct.unpack_from(e + 'I', data, off)
                if ptype != 1:
                    continue
                align, = struct.unpack_from(e + 'Q', data, off + 0x30) if is64 else struct.unpack_from(e + 'I', data, off + 0x1C)
                aligns.append(align)
            stored = 'stored' if info.compress_type == zipfile.ZIP_STORED else 'compressed'
            print(f'{archive.split("/")[-1]}: {info.filename}: PT_LOAD min align {hex(min(aligns)) if aligns else "none"} ({stored}, offset {info.header_offset})')

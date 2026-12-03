#!/usr/bin/env python3
"""Post-processes the rendered PNG exports (standard library only).

* store / touch-icon masters are re-encoded as RGB (colour type 2): no alpha channel at all. The
  script first verifies every pixel was fully opaque, so nothing is lost.
* favicon.ico is assembled from favicon-16/32/48.png (PNG-compressed ICO entries).
"""
import json
import os
import struct
import sys
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
BRAND = os.path.normpath(os.path.join(HERE, "..", ".."))


def read_png(path):
    data = open(path, "rb").read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", path
    i, idat = 8, b""
    while i < len(data):
        n, t = struct.unpack(">I4s", data[i:i + 8])
        c = data[i + 8:i + 8 + n]
        if t == b"IHDR":
            w, h, bd, ct, _, _, il = struct.unpack(">IIBBBBB", c)
            assert bd == 8 and il == 0 and ct in (2, 6), "unsupported PNG layout in " + path
        elif t == b"IDAT":
            idat += c
        i += 12 + n
    raw = zlib.decompress(idat)
    bpp = 4 if ct == 6 else 3
    stride = w * bpp
    rows, prev, pos = [], bytearray(stride), 0
    for _ in range(h):
        ft = raw[pos]
        line = bytearray(raw[pos + 1:pos + 1 + stride])
        pos += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if ft == 1:
                line[x] = (line[x] + a) & 255
            elif ft == 2:
                line[x] = (line[x] + b) & 255
            elif ft == 3:
                line[x] = (line[x] + (a + b) // 2) & 255
            elif ft == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                line[x] = (line[x] + pr) & 255
        rows.append(line)
        prev = line
    return w, h, bpp, rows


def chunk(tag, payload):
    body = tag + payload
    return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)


def write_rgb(path, w, h, rows):
    raw = b"".join(b"\x00" + bytes(r) for r in rows)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    open(path, "wb").write(png)


def to_opaque_rgb(path):
    w, h, bpp, rows = read_png(path)
    if bpp == 3:
        return "already RGB"
    out = []
    for r in rows:
        if any(r[i] != 255 for i in range(3, len(r), 4)):
            raise SystemExit("%s has transparent pixels; refusing to drop alpha" % path)
        out.append(bytearray(b for k in range(0, len(r), 4) for b in r[k:k + 3]))
    write_rgb(path, w, h, out)
    return "alpha removed"


def build_ico(sizes, out):
    pngs = [open(os.path.join(BRAND, "assets", "favicon", "favicon-%d.png" % s), "rb").read() for s in sizes]
    head = struct.pack("<HHH", 0, 1, len(sizes))
    offset = 6 + 16 * len(sizes)
    entries = b""
    for s, p in zip(sizes, pngs):
        entries += struct.pack("<BBBBHHII", s if s < 256 else 0, s if s < 256 else 0, 0, 0, 1, 32, len(p), offset)
        offset += len(p)
    open(out, "wb").write(head + entries + b"".join(pngs))


if __name__ == "__main__":
    manifest = json.load(open(os.path.join(HERE, "export-manifest.json")))
    for it in manifest:
        if it["opaque"]:
            print(it["out"], to_opaque_rgb(os.path.join(BRAND, it["out"])))
    build_ico((16, 32, 48), os.path.join(BRAND, "assets", "favicon", "favicon.ico"))
    print("favicon.ico written")

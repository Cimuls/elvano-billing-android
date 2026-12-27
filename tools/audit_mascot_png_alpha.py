#!/usr/bin/env python3
"""Audit the actual RGBA alpha channel of the shipped standby mascot PNG."""
from pathlib import Path
import struct
import zlib

path = Path("tv-client/app/src/main/res/drawable-nodpi/mascot_elvan_ready.png")
data = path.read_bytes()
if data[:8] != b"\x89PNG\r\n\x1a\n":
    raise SystemExit("ERROR: mascot is not a PNG")

pos = 8
width = height = bit_depth = color_type = interlace = None
compressed = bytearray()
while pos < len(data):
    length = struct.unpack(">I", data[pos:pos + 4])[0]
    kind = data[pos + 4:pos + 8]
    chunk = data[pos + 8:pos + 8 + length]
    if kind == b"IHDR":
        width, height, bit_depth, color_type, compression, filtering, interlace = struct.unpack(">IIBBBBB", chunk)
    elif kind == b"IDAT":
        compressed.extend(chunk)
    elif kind == b"IEND":
        break
    pos += 12 + length

if (bit_depth, color_type, interlace) != (8, 6, 0):
    raise SystemExit(f"Unsupported PNG encoding: bit_depth={bit_depth}, color_type={color_type}, interlace={interlace}")

raw = zlib.decompress(compressed)
stride = width * 4
pixels = bytearray(height * stride)
offset = 0
for y in range(height):
    filt = raw[offset]
    offset += 1
    row = y * stride
    for x in range(stride):
        value = raw[offset]
        offset += 1
        left = pixels[row + x - 4] if x >= 4 else 0
        above = pixels[row - stride + x] if y else 0
        upper_left = pixels[row - stride + x - 4] if y and x >= 4 else 0
        if filt == 1:
            value = (value + left) & 255
        elif filt == 2:
            value = (value + above) & 255
        elif filt == 3:
            value = (value + ((left + above) // 2)) & 255
        elif filt == 4:
            p = left + above - upper_left
            pa, pb, pc = abs(p - left), abs(p - above), abs(p - upper_left)
            predictor = left if pa <= pb and pa <= pc else above if pb <= pc else upper_left
            value = (value + predictor) & 255
        elif filt != 0:
            raise SystemExit(f"Unsupported PNG filter: {filt}")
        pixels[row + x] = value

alphas = [pixels[i * 4 + 3] for i in range(width * height)]
opaque = sum(a == 255 for a in alphas)
semi = sum(0 < a < 255 for a in alphas)
transparent = sum(a == 0 for a in alphas)
nonzero = [i for i, a in enumerate(alphas) if a > 0]
xs = [i % width for i in nonzero]
ys = [i // width for i in nonzero]
left, right, top, bottom = min(xs), max(xs), min(ys), max(ys)
mx = max(1, int((right - left + 1) * 0.08))
my = max(1, int((bottom - top + 1) * 0.08))
interior = [
    alphas[y * width + x]
    for y in range(top + my, bottom - my + 1)
    for x in range(left + mx, right - mx + 1)
]
interior_opaque = sum(a == 255 for a in interior)
interior_semi = sum(0 < a < 255 for a in interior)
interior_mean = sum(interior) / len(interior) if interior else 0
print(f"MASCOT_ALPHA_AUDIT path={path} size={width}x{height} colorType=RGBA")
print(f"ALL_PIXELS opaque255={opaque} semiTransparent={semi} transparent0={transparent} mean={sum(alphas)/len(alphas):.3f}")
print(f"CHARACTER_INTERIOR opaque255={interior_opaque} semiTransparent={interior_semi} mean={interior_mean:.3f} samplePixels={len(interior)}")
print("CHARACTER_INTERIOR_RESULT=" + ("SOLID_255" if interior_semi == 0 and interior_opaque == len(interior) else "CONTAINS_ALPHA_BELOW_255"))

# Focused central torso/hoodie and forearm region, excluding the transparent outer canvas.
x1, x2 = int(width * 0.27), int(width * 0.82)
y1, y2 = int(height * 0.53), int(height * 0.92)
hoodie = [pixels[y * width * 4 + x * 4 + 3] for y in range(y1, y2) for x in range(x1, x2)]
hoodie_visible = [a for a in hoodie if a > 0]
hoodie_opaque = sum(a == 255 for a in hoodie_visible)
hoodie_semi = sum(0 < a < 255 for a in hoodie_visible)
hoodie_mean = sum(hoodie_visible) / len(hoodie_visible) if hoodie_visible else 0
print(f"HOODIE_ROI x={x1}:{x2} y={y1}:{y2} visible={len(hoodie_visible)} opaque255={hoodie_opaque} semiTransparent={hoodie_semi} meanVisibleAlpha={hoodie_mean:.3f}")
print("HOODIE_ROI_RESULT=" + ("SOLID_255" if hoodie_semi == 0 else "CONTAINS_ALPHA_BELOW_255"))

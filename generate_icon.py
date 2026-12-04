#!/usr/bin/env python3
"""Generate Better Companions' mod menu icon: a cow with a tamed wolf's red
collar round its neck, a bone dropped at its hoof and a heart over it.

A companion cow is still a cow, so it is the cow's own entity skin, laid out
as the game models it: side on, each cube showing the face box UV puts there,
the flank of the body cube turned to lie along it. Only its head is turned,
to look out of the picture the way a mob looks round at a player, so its face
shows. The pet is in the cues: the collar is vanilla's wolf_collar band,
tinted the red a tamed wolf's collar is until dyed; the bone is the wolf's
taming item; the heart is vanilla's heart particle. Sky and a strip of grass
blocks for a ground, as gold-golem's icon has. Source pixels are read straight
out of the vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow, the
same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/better-companions-justfatlard/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the sprite is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def scale(pixels, n):
    """Nearest neighbour only: these are pixel textures, never smooth them."""
    return [[px for px in row for _ in range(n)] for row in pixels for _ in range(n)]


def crop(pixels, left, top, width, height):
    return [row[left:left + width] for row in pixels[top:top + height]]


def canvas(width, height, colour=CLEAR):
    return [[colour] * width for _ in range(height)]


def paste(target, sprite, left, top):
    """Lay a sprite on the target, its transparent pixels left out."""
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3] and 0 <= top + y < len(target) and 0 <= left + x < len(target[0]):
                target[top + y][left + x] = px


def mirror(sprite):
    return [row[::-1] for row in sprite]


def darken(sprite, factor):
    """Shade a sprite, as a face turned away from the light would be."""
    return [[tuple(int(c * factor) for c in px[:3]) + (px[3],) if px[3] else px
             for px in row] for row in sprite]


def outline(sprite, colour):
    """A one pixel rim round everything opaque, so a shape holds its edge when
    the mod menu draws the icon at 32px."""
    h, w = len(sprite), len(sprite[0])
    out = [row[:] for row in sprite]
    for y in range(h):
        for x in range(w):
            if sprite[y][x][3]:
                continue
            if any(0 <= y + dy < h and 0 <= x + dx < w and sprite[y + dy][x + dx][3]
                   for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                out[y][x] = colour
    return out


SKY = (0x78, 0xA7, 0xFF, 0xFF)
RIM = (0x14, 0x0E, 0x06, 0xFF)
COLLAR_RED = (0xB0, 0x2E, 0x26)  # DyeColor.RED, a tamed wolf's collar until dyed


def collar(width):
    """The wolf collar's front, two rows: the far edge of its top face over
    the band itself, stretched to the given length by repeating the middle
    and keeping the darker ends where it turns away. Grey in the texture,
    tinted red the way the game tints it."""
    texture = vanilla("entity/wolf/wolf_collar.png")
    rows = []
    for v in (0, 7):
        grey = [texture[v][u][0] for u in range(28, 36)]
        grey = grey[:2] + [grey[3]] * (width - 4) + grey[-2:]
        rows.append([tuple(c * g // 255 for c in COLLAR_RED) + (255,) for g in grey])
    return rows


def turn(sprite):
    """Quarter turn clockwise: the body cube lies along the cow, so its flank
    stands on end in the sheet."""
    h = len(sprite)
    return [[sprite[h - 1 - y][x] for y in range(h)] for x in range(len(sprite[0]))]


def cow():
    """The cow as the game models it, side on and facing right, one pixel to
    a model unit: the body cube's flank, the near legs and, a step apart from
    them and in shadow, the far ones, as it walks. Its head is turned to look
    out of the picture the way a mob turns to look at a player, so it is the
    head's front face that shows."""
    skin = vanilla("entity/cow/cow_temperate.png")
    sprite = canvas(23, 25)
    near = crop(skin, 0, 20, 4, 12)                  # a leg's outer side
    far = darken(crop(skin, 8, 20, 4, 12), 0.7)
    paste(sprite, far, 3, 13)
    paste(sprite, far, 11, 13)
    paste(sprite, turn(crop(skin, 52, 1, 1, 6)), 0, 13)   # udder
    paste(sprite, turn(crop(skin, 18, 14, 10, 18)), 0, 3)  # flank
    paste(sprite, near, 1, 13)
    paste(sprite, near, 13, 13)
    # The collar round its neck, where the head meets the body: the band
    # stood on end at the shoulder, just behind the turned head.
    paste(sprite, turn(collar(10)), 12, 3)
    paste(sprite, crop(skin, 6, 6, 8, 8), 14, 1)     # face
    paste(sprite, crop(skin, 2, 34, 6, 3), 15, 6)    # muzzle
    horn = crop(skin, 23, 1, 1, 3)
    paste(sprite, horn, 13, 0)
    paste(sprite, horn, 22, 0)
    return sprite


def rimmed(sprite, n, left, top):
    """The sprite scaled n times onto a clear 128 square, rimmed."""
    layer = canvas(128, 128)
    paste(layer, scale(sprite, n), left, top)
    return outline(layer, RIM)


def build_icon():
    icon = canvas(128, 128, SKY)
    ground = canvas(128, 128)
    side = scale(vanilla("block/grass_block_side.png"), 2)
    for x in range(0, 128, 32):
        paste(ground, side, x, 116)
    paste(icon, outline(ground, RIM), 0, 0)
    # Four to a unit, its hooves two pixels into the grass.
    paste(icon, rimmed(cow(), 4, 14, 18), 0, 0)
    # A bone dropped at its front hoof, at the size a dropped item shows.
    bone = outline(scale(vanilla("item/bone.png"), 2), RIM)
    paste(icon, bone, 78, 84)
    heart = outline(scale(vanilla("particle/heart.png"), 2), RIM)
    paste(icon, heart, 104, 4)
    return icon


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)

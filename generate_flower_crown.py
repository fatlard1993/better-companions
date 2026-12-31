#!/usr/bin/env python3
"""Writes the flower crown: the ring Pandorical fits round a mob's head, and the button for it.

The ring is laid out as Pandorical's HeadRingApi says: 64 by 8, three rows lying on the head from its
edge inwards, then three hanging down its sides from the rim, repeating every sixteen. The colours are
the game's own golden dandelion and dandelion stem, read from the client jar; none of its art is copied.

Usage: python3 generate_flower_crown.py [path/to/minecraft.jar]
"""

import glob
import io
import os
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/better-companions-justfatlard/textures")

# A vine with blossoms at uneven steps along it, and a leaf or two loose: at even ones it reads as a ribbon.
OVER = ["dgdPLPgdgPLsgdgd",
        "...LHLdg.LHPd...",
        "...sPs.d.sPs...."]
HANG = [".PLP..DLs.g.PLPg",
        "gLHLgdPHPdgdLHLd",
        ".sPs.g.s.g..sPsg"]

BUTTON = ["..................",
          "..................",
          "..................",
          "..................",
          "....g..PLP..g.....",
          "..PLPdgLHLgdPLP...",
          ".gLHLg.sPs.gLHLg..",
          ".dsPs.......sPsd..",
          ".g............dg..",
          ".PL...........PLP.",
          "PLHP.dgPLPgd..LHLg",
          "gsPsgdgLHLgdPLsPsd",
          ".dg.PLPsPsdgLHPdg.",
          "...dLHLgdg.gsPs...",
          "....sPs.g...g.....",
          "..................",
          "..................",
          ".................."]


def find_jar():
    if len(sys.argv) > 1:
        return sys.argv[1]
    with open(os.path.join(HERE, "gradle.properties")) as f:
        version = next(line.split("=")[1].strip() for line in f if line.startswith("minecraft_version"))
    found = glob.glob(os.path.expanduser(f"~/.gradle/caches/**/minecraft-clientonly*{version}*.jar"), recursive=True)
    if not found:
        raise SystemExit(f"no Minecraft {version} client jar in the gradle cache: pass one")
    return found[0]


def colours(jar):
    def pixels(name):
        with zipfile.ZipFile(jar) as z:
            image = Image.open(io.BytesIO(z.read(f"assets/minecraft/textures/block/{name}.png"))).convert("RGBA")
        return {image.getpixel((x, y)) for x in range(image.width) for y in range(image.height) if image.getpixel((x, y))[3] > 0}
    gold = sorted(pixels("golden_dandelion"), key=lambda p: (sum(p[:3]), p))
    green = sorted((p for p in pixels("dandelion") if p[1] > p[0] and p[1] > p[2]), key=lambda p: (sum(p[:3]), p))
    return {"H": gold[-1], "L": gold[-3], "P": gold[-4], "s": gold[-5], "D": gold[-5], "g": green[len(green) * 2 // 3], "d": green[len(green) // 3]}


def draw(lines, ink, size, path):
    image = Image.new("RGBA", size, (0, 0, 0, 0))
    for y, line in enumerate(lines):
        for x in range(size[0]):
            letter = line[x % len(line)]
            if letter != ".":
                image.putpixel((x, y), ink[letter])
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path)
    print("wrote", os.path.relpath(path, HERE))


def main():
    ink = colours(find_jar())
    draw(OVER + HANG, ink, (64, 8), os.path.join(OUT, "entity/flower_crown.png"))
    draw(BUTTON, ink, (18, 18), os.path.join(OUT, "gui/sprites/flower_crown.png"))


if __name__ == "__main__":
    main()

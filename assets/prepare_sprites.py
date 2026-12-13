"""Unpack local packs and build a Vite-only image catalog. Run with Python and Pillow."""

import io
import hashlib
import json
import re
import subprocess
from pathlib import Path, PurePosixPath
from zipfile import ZipFile

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parent
PREVIEW = ASSETS.parent / "frontend" / "texture-preview"
AVATARS = ASSETS.parent / "frontend" / "public" / "avatars"
PACKS = {
    "Cozy Interior - 165+ Pixel art furniture assets demo": "cozy-demo",
    "Cozy Interior - 165+ Pixel art furniture assets": "cozy-interior",
    "Free Modern Pack ( Dev Essentials )": "dev-essentials",
    "FREE_SAMPLE_antarcticbees_interior_tileset": "antarcticbees",
    "modern-office-tileset-16x16-free-sample": "rubber-studio",
    "Office_Pixel_Art_Free_v1.0": "imersa-office",
}


def category(name):
    if re.search(r"sheet|atlas|tileset|preview|dev essentials", name):
        return "Sheets & previews"
    if re.search(r"chair|stool|seat", name):
        return "Chairs"
    if re.search(r"desk|table", name) and not re.search(r"lamp|mug|paper", name):
        return "Desks & tables"
    if "floor" in name:
        return "Floors"
    if "wall" in name and "clock" not in name:
        return "Walls"
    return "Other sprites"


def unpack(archive):
    if archive.suffix == ".zip":
        with ZipFile(archive) as zipped:
            for entry in zipped.infolist():
                if not entry.is_dir():
                    yield entry.filename, zipped.read(entry)
    else:
        listing = subprocess.check_output(["tar", "-tf", str(archive)], text=True)
        for name in listing.splitlines():
            if not name.endswith("/") and not name.startswith("-"):
                yield name, subprocess.check_output(["tar", "-xOf", str(archive), "--", name])


def export_avatars(sheet):
    AVATARS.mkdir(parents=True, exist_ok=True)
    base = sheet.convert("RGBA").crop((0, 0, 32, 32))
    colors = {"blue": (61, 114, 196), "mint": (42, 168, 126),
              "rose": (201, 78, 116), "amber": (212, 145, 46), "violet": (145, 94, 206)}
    for color, rgb in colors.items():
        tinted = base.copy()
        for y in range(32):
            for x in range(32):
                if base.getpixel((x, y)) == (61, 114, 196, 255):
                    tinted.putpixel((x, y), (*rgb, 255))
        for accessory in ("none", "glasses", "headphones"):
            avatar = tinted.copy()
            draw = ImageDraw.Draw(avatar)
            if accessory == "glasses":
                draw.rectangle((10, 13, 14, 16), outline="#312437")
                draw.rectangle((17, 13, 21, 16), outline="#312437")
                draw.line((14, 14, 17, 14), fill="#312437")
            elif accessory == "headphones":
                draw.line([(8, 12), (8, 6), (11, 3), (20, 3), (23, 6), (23, 12)], fill="#efbe63", width=2)
                draw.rectangle((7, 10, 9, 15), fill="#312437")
                draw.rectangle((22, 10, 24, 15), fill="#312437")
            avatar.save(AVATARS / f"{color}-{accessory}.webp", lossless=True, method=6)


catalog = []
for archive in sorted(ASSETS.iterdir()):
    if archive.stem not in PACKS or archive.suffix not in {".zip", ".rar"}:
        continue
    pack = PACKS[archive.stem]
    for name, data in unpack(archive):
        entry = PurePosixPath(name)
        if entry.is_absolute() or ".." in entry.parts or any(":" in p or "\\" in p for p in entry.parts):
            raise ValueError(f"Unsafe archive path: {name}")
        if entry.suffix.lower() not in {".png", ".gif", ".jpg", ".jpeg", ".webp"}:
            destination = ASSETS / "extracted" / pack / entry
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(data)
            continue
        label = entry.stem.replace("_", " ").replace("-", " ")
        group = category(label.lower())
        key = hashlib.sha256(f"{pack}/{name}".encode()).hexdigest()[:20]
        path = Path("optimized") / f"{key}.webp"
        destination = PREVIEW / path
        destination.parent.mkdir(parents=True, exist_ok=True)
        with Image.open(io.BytesIO(data)) as image:
            width, height = image.size
            if pack == "imersa-office" and entry.name == "office_worker.png":
                export_avatars(image)
            preview = image.convert("RGBA")
            if group not in {"Floors", "Walls", "Sheets & previews"} and preview.getbbox():
                preview = preview.crop(preview.getbbox())
            preview.thumbnail((128, 128), Image.Resampling.NEAREST)
            preview.save(destination, lossless=True, method=6)
        catalog.append({"path": path.as_posix(), "source": entry.as_posix(), "label": label, "pack": pack,
                        "width": width, "height": height, "category": group})

(PREVIEW / "catalog.json").write_text(json.dumps(catalog, indent=2) + "\n", encoding="utf-8")
print(f"Cataloged {len(catalog)} images from {len({item['pack'] for item in catalog})} packs.")

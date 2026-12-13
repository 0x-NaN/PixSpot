"""Copy selected optimized previews into the live-room asset set."""

import json
from pathlib import Path
from shutil import copyfile
from PIL import Image


frontend = Path(__file__).resolve().parents[1] / "frontend"
preview = frontend / "texture-preview"
output = frontend / "public" / "room-textures"
catalog = json.loads((preview / "catalog.json").read_text(encoding="utf-8"))
output.mkdir(parents=True, exist_ok=True)

textures = {
    "floor": ("rubber-studio", "floor wood"),
    "wall": ("rubber-studio", "wall lower"),
    "desk": ("rubber-studio", "desk"),
    "gaming_desk": ("rubber-studio", "desk monitor"),
    "office_chair": ("rubber-studio", "chair office down"),
    "bookshelf": ("rubber-studio", "bookshelf"),
    "sofa_2seat": ("rubber-studio", "sofa"),
    "whiteboard": ("rubber-studio", "whiteboard"),
    "bonsai_pot": ("rubber-studio", "plant small"),
    "monstera_plant": ("rubber-studio", "plant big"),
    "matcha_latte": ("rubber-studio", "mug"),
    "single_bed": ("cozy-interior", "bed1"),
    "candle": ("cozy-interior", "candle"),
    "speaker1": ("cozy-interior", "speaker1"),
    "speaker2": ("cozy-interior", "speaker2"),
    "desk_lamp": ("imersa-office", "desk lamp front"),
}
for key, (pack, label) in textures.items():
    sprite = next(item for item in catalog if item["pack"] == pack and item["label"] == label)
    copyfile(preview / sprite["path"], output / f"{key}.webp")

for key in ("bonsai_pot", "monstera_plant", "candle"):
    with Image.open(output / f"{key}.webp") as source:
        base = source.convert("RGBA")
    width, height = base.size
    sheet = Image.new("RGBA", ((width + 2) * 4, height))
    for frame, direction in enumerate((0, 1, 0, -1)):
        pose = Image.new("RGBA", (width + 2, height))
        for y in range(height):
            shift = direction if y < height * .55 and key != "candle" else 0
            pose.paste(base.crop((0, y, width, y + 1)), (1 + shift, y))
        if key == "candle" and direction:
            for y in range(max(1, height // 3)):
                for x in range(1, width + 1):
                    r, g, b, a = pose.getpixel((x, y))
                    if a and r > 150 and r > b + 30:
                        pose.putpixel((x, y), (min(255, r + direction * 18), max(0, min(255, g + direction * 27)), b, a))
        sheet.paste(pose, (frame * (width + 2), 0))
    sheet.save(output / f"{key}-animated.webp", lossless=True, method=6)

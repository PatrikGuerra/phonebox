"""Recreate the Android PanelIcon geometry as reference PNGs using Pillow."""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
from PIL import Image, ImageDraw, ImageFont

OUTPUT = Path(__file__).resolve().parent
SIZE = 256
SCALE = 4
UNIT = SIZE * SCALE / 24
ICONS = {
    "back": "Página anterior", "forward": "Próxima página",
    "clock": "Relógio", "media": "Mídia", "cpu": "CPU", "gpu": "GPU",
    "ram": "Memória RAM", "net": "Rede", "previous": "Faixa anterior",
    "next": "Próxima faixa", "play": "Reproduzir", "pause": "Pausar",
}
ACCENT = (84, 223, 189, 255)
CONTROL = (234, 244, 255, 255)


def render(name):
    image = Image.new("RGBA", (SIZE * SCALE, SIZE * SCALE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    color = ACCENT if name in {"clock", "media", "cpu", "gpu", "ram", "net"} else CONTROL
    width = round(1.6 * UNIT)

    def coords(values): return tuple(round(v * UNIT) for v in values)
    def circle(x, y, radius, fill=None):
        draw.ellipse(coords((x-radius, y-radius, x+radius, y+radius)), fill=fill, outline=None if fill else color, width=width)
    def line(x1, y1, x2, y2):
        draw.line(coords((x1, y1, x2, y2)), fill=color, width=width)
        for x, y in ((x1, y1), (x2, y2)):
            r = width / (2 * UNIT)
            circle(x, y, r, color)
    def rect(x1, y1, x2, y2, fill=False):
        draw.rectangle(coords((x1, y1, x2, y2)), fill=color if fill else None, outline=None if fill else color, width=width)

    if name in {"back", "forward"}:
        a, b = (15, 9) if name == "back" else (9, 15)
        line(a, 5, b, 12); line(b, 12, a, 19)
    elif name == "clock":
        circle(12, 12, 9); line(12, 6, 12, 12); line(12, 12, 16, 14)
    elif name == "media":
        line(10, 6, 10, 18); line(10, 6, 19, 4); line(19, 4, 19, 16)
        circle(7, 18, 2.5); circle(16, 16, 2.5)
    elif name in {"cpu", "gpu", "ram"}:
        rect(5, 6, 19, 18)
        if name == "ram":
            for x in (8, 12, 16): line(x, 9, x, 14)
        else:
            rect(9, 9, 15, 15)
            for p in (8, 12, 16):
                line(p, 3, p, 6); line(p, 18, p, 21); line(2, p, 5, p); line(19, p, 22, p)
    elif name == "net":
        for box in ((2, 3, 22, 23), (6, 7, 18, 19)):
            draw.arc(coords(box), 225, 315, fill=color, width=width)
        circle(12, 17, 1.5, color)
    elif name == "pause":
        rect(7, 5, 10, 19, True); rect(14, 5, 17, 19, True)
    else:
        a, b = (16, 7) if name == "previous" else (8, 17)
        draw.polygon([coords((a, 5)), coords((b, 12)), coords((a, 19))], fill=color)
        if name in {"previous", "next"}:
            rect(5 if name == "previous" else 18, 5, 7 if name == "previous" else 20, 19, True)
    return image.resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def main():
    for name in ICONS:
        render(name).save(OUTPUT / (name + ".png"))
    sheet = Image.new("RGB", (960, 720), "#0a1422")
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("segoeui.ttf", 18)
    except OSError:
        font = ImageFont.load_default()
    for i, (name, label) in enumerate(ICONS.items()):
        x, y = (i % 4) * 240, (i // 4) * 240
        draw.rounded_rectangle((x + 8, y + 8, x + 232, y + 232), radius=10, fill="#162438", outline="#34495d", width=2)
        icon = render(name).resize((112, 112), Image.Resampling.LANCZOS)
        sheet.paste(icon, (x + 64, y + 28), icon)
        draw.text((x + 120, y + 158), label, font=font, fill="#eaf4ff", anchor="mm")
        draw.text((x + 120, y + 190), name, font=font, fill="#91a8be", anchor="mm")
    sheet.save(OUTPUT / "catalogo.png")
    with ZipFile(OUTPUT / "icones.zip", "w", ZIP_DEFLATED) as archive:
        for name in ICONS:
            archive.write(OUTPUT / (name + ".png"), name + ".png")


if __name__ == "__main__":
    main()

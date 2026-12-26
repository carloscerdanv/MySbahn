"""Genera los iconos grandes de la notificacion: circulo con el color de la linea y su nombre.
Uso: python3 docs/tools/gen_line_icons.py  (necesita Pillow)."""
from PIL import Image, ImageDraw, ImageFont
import os

COLORS = {"s1": 0x16BAE7, "s2": 0x76B82A, "s3": 0x951B81, "s4": 0xE30613,
          "s6": 0x00A984, "s7": 0x943126, "s8": 0xFFCB00}
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
OUT = os.path.join(os.path.dirname(__file__), "../../app/src/main/res/drawable-nodpi")
SIZE, SS = 192, 4  # tamano final y supermuestreo

for name, rgb in COLORS.items():
    r, g, b = rgb >> 16, (rgb >> 8) & 255, rgb & 255
    lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255
    fg = (0, 0, 0) if lum > 0.5 else (255, 255, 255)
    big = SIZE * SS
    im = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse((0, 0, big - 1, big - 1), fill=(r, g, b, 255))
    font = ImageFont.truetype(FONT, int(big * 0.50))
    d.text((big / 2, big / 2), name.upper(), font=font, fill=fg + (255,), anchor="mm")
    im = im.resize((SIZE, SIZE), Image.LANCZOS)
    im.save(os.path.join(OUT, f"ic_line_{name}.png"), optimize=True)
    print("ok", name)

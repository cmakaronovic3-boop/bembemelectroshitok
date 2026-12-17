"""Точечная графика: цифры 5x7, любой текст (в т.ч. русский) и полоска прогресса.

Всё рисуется Pillow с четырёхкратным сглаживанием и отдаётся как RGBA-картинка.
"""
import functools
import io
import math
import pkgutil

from PIL import Image, ImageDraw, ImageFont

SS = 4  # во сколько раз рисуем крупнее, чтобы края точек были гладкими

GLYPHS = {
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00010", "00100", "01000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["00110", "01000", "10000", "11110", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00010", "01100"],
    ":": ["0", "0", "1", "0", "1", "0", "0"],
}

_SYSTEM_FONTS = [
    "/system/fonts/Roboto-Bold.ttf",
    "/system/fonts/Roboto-Regular.ttf",
    "/system/fonts/NotoSans-Bold.ttf",
    "/system/fonts/DroidSans-Bold.ttf",
]


@functools.lru_cache(maxsize=None)
def _font(size):
    """Шрифт лежит рядом с кодом (font.ttf). Если его нет, берём системный."""
    try:
        data = pkgutil.get_data(__name__, "font.ttf")
        if data:
            return ImageFont.truetype(io.BytesIO(data), size)
    except Exception:
        pass
    for path in _SYSTEM_FONTS:
        try:
            return ImageFont.truetype(path, size)
        except Exception:
            continue
    return ImageFont.load_default()


def _canvas(w, h):
    return Image.new("RGBA", (w * SS, h * SS), (255, 255, 255, 0))


def _done(img, w, h):
    return img.resize((w, h), Image.BOX)


def _dot(draw, cx, cy, r, alpha):
    draw.ellipse(
        [(cx - r) * SS, (cy - r) * SS, (cx + r) * SS, (cy + r) * SS],
        fill=(255, 255, 255, alpha),
    )


def digits(text, pitch, gap=False):
    """Крупные цифры 5x7: горящие точки белые, погашенные еле видны.
    Если gap, справа остаётся пустой столбец."""
    cols = sum((1 if ch == ":" else 5) + 1 for ch in text)
    if not gap:
        cols -= 1
    w = max(1, int(cols * pitch))
    h = max(1, int(7 * pitch))
    img = _canvas(w, h)
    dr = ImageDraw.Draw(img)
    r = pitch * 0.4
    x0 = 0
    for ch in text:
        g = GLYPHS.get(ch)
        if g is None:
            continue
        gw = 1 if ch == ":" else 5
        for row in range(7):
            for col in range(gw):
                lit = g[row][col] == "1"
                if not lit and ch == ":":
                    continue
                _dot(dr, (x0 + col + 0.5) * pitch, (row + 0.5) * pitch, r, 255 if lit else 48)
        x0 += gw + 1
    return _done(img, w, h)


def _grid(text, rows):
    """Текст системным шрифтом в крошечную сетку: каждый пиксель потом станет точкой."""
    size = rows / 0.71
    font = _font(size)
    spacing = 0.04 * size
    # запас сверху под «шапочки» (Й, Ё), снизу под хвостики (Д, Ц, Щ)
    top = round(rows * 0.42)
    bottom = round(rows * 0.30)
    width = max(2, math.ceil(sum(font.getlength(ch) + spacing for ch in text)) + 2)
    height = rows + top + bottom
    img = Image.new("L", (width, height), 0)
    dr = ImageDraw.Draw(img)
    x = 1.0
    for ch in text:
        dr.text((x, rows + top), ch, font=font, fill=255, anchor="ls")
        x += font.getlength(ch) + spacing
    px = img.load()
    return [[px[c, r] > 110 for c in range(width)] for r in range(height)]


def _render(grid, pitch, alpha):
    w = max(1, int(len(grid[0]) * pitch))
    h = max(1, int(len(grid) * pitch))
    img = _canvas(w, h)
    dr = ImageDraw.Draw(img)
    r = pitch * 0.42
    for row, line in enumerate(grid):
        for col, on in enumerate(line):
            if on:
                _dot(dr, (col + 0.5) * pitch, (row + 0.5) * pitch, r, alpha)
    return _done(img, w, h)


def text(s, rows, pitch, alpha, max_px):
    """Точечная строка. Не влезает в max_px: сначала мельчим точки (до 60%), потом режем с «…»."""
    t = s.upper()
    g = _grid(t, rows)
    p = pitch
    if len(g[0]) * p > max_px:
        p = max(pitch * 0.6, max_px / len(g[0]))
    while len(g[0]) * p > max_px + 0.5 and len(t) > 1:  # 0.5 px запаса от ошибок округления
        t = t[:-2].rstrip() + "…"
        g = _grid(t, rows)
    return _render(g, p, alpha)


def progress(frac, pitch, n=28):
    """Полоска из точек: сколько урока уже прошло."""
    w = max(1, int(n * pitch))
    h = max(1, int(pitch))
    img = _canvas(w, h)
    dr = ImageDraw.Draw(img)
    lit = round(n * min(1.0, max(0.0, frac)))
    for i in range(n):
        _dot(dr, (i + 0.5) * pitch, pitch / 2.0, pitch * 0.32, 255 if i < lit else 48)
    return _done(img, w, h)

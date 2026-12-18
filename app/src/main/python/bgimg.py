"""Свой фон виджета: обрезка под размер, размытие, затемнение, чёрно-белый, скруглённые углы."""
import io
import json
import os

_cache = {}


def _fx(fx_json):
    try:
        d = json.loads(fx_json) if fx_json else {}
    except ValueError:
        d = {}
    def num(k, default, lo, hi):
        try:
            return max(lo, min(hi, float(d.get(k, default))))
        except (TypeError, ValueError):
            return default
    return num("dim", 45, 0, 90) / 100.0, num("blur", 0, 0, 20), bool(d.get("mono", False))


def make(path, fx_json, w_px, h_px, density):
    """PNG-байты фона или None (нет файла / не открылся): тогда виджет остаётся чёрным."""
    try:
        if not path or not os.path.exists(path):
            return None
        dim, blur, mono = _fx(fx_json)
        key = (path, os.path.getmtime(path), dim, blur, mono, int(w_px), int(h_px), round(density, 2))
        if key in _cache:
            return _cache[key]
        from PIL import Image, ImageDraw, ImageFilter

        k = min(1.0, 800.0 / max(1.0, w_px))  # больше не нужно: фон всё равно растягивается
        W, H = max(16, int(w_px * k)), max(16, int(h_px * k))
        im = Image.open(path).convert("RGB")
        r = max(W / im.width, H / im.height)
        im = im.resize((max(W, round(im.width * r)), max(H, round(im.height * r))), Image.BILINEAR)
        left, top = (im.width - W) // 2, (im.height - H) // 2
        im = im.crop((left, top, left + W, top + H))
        if blur > 0:
            im = im.filter(ImageFilter.GaussianBlur(blur * density * k * 0.6))
        if mono:
            im = im.convert("L").convert("RGB")
        if dim > 0:
            im = Image.blend(im, Image.new("RGB", im.size, (0, 0, 0)), dim)
        ss = 3  # маска со сглаживанием
        mask = Image.new("L", (W * ss, H * ss), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, W * ss - 1, H * ss - 1], 22 * density * k * ss, fill=255)
        im.putalpha(mask.resize((W, H), Image.LANCZOS))
        buf = io.BytesIO()
        im.save(buf, "PNG", compress_level=1)
        _cache.clear()
        _cache[key] = buf.getvalue()
        return _cache[key]
    except Exception:
        return None

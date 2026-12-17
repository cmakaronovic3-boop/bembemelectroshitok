"""Проверка на компьютере: рисует виджет из ответа design.render() в PNG (без телефона)."""
import io, json, sys
import os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "python"))
from PIL import Image
import design

def compose(res, w_dp, h_dp, d, tick=0):
    meta = json.loads(res["meta"]); P = [Image.open(io.BytesIO(b)).convert("RGBA") for b in res["png"]]
    W, H = int(w_dp * d), int(h_dp * d)
    im = Image.new("RGBA", (W, H), (0, 0, 0, 255)); pad = int(20 * d); top = int(16 * d)
    I = meta["images"]; F = meta["frames"]
    def put(img, x, y): im.alpha_composite(img, (int(x), int(y)))
    put(P[I["w_label"]], pad, top)
    if "w_pill" in I: p = P[I["w_pill"]]; put(p, W - pad - p.width, top)
    y = top + int(16 * d)
    # цифры
    base = H * 0.30
    if "w_cd_colon" in I:
        x = pad
        for k in ("w_cd_m1", "w_cd_m2"): img = P[F[k][tick]]; put(img, x, base); x += img.width
        c = P[I["w_cd_colon"]]; put(c, x, base); x += c.width
        for k in ("w_cd_s1", "w_cd_s2"): img = P[F[k][tick]]; put(img, x, base); x += img.width
    clk = P[I["w_clock_img"]]; s1 = P[F["w_ck_s1"][tick]]; s2 = P[F["w_ck_s2"][tick]]
    x = W - pad - clk.width - s1.width - s2.width; yy = base + int(40*d)*0 + (P[I["w_cd_colon"]].height - clk.height if "w_cd_colon" in I else 0)
    for img in (clk, s1, s2): put(img, x, yy); x += img.width
    ny = H * 0.55
    put(P[I["w_name"]], pad, ny)
    if "w_meta" in I: put(P[I["w_meta"]], pad, ny + P[I["w_name"]].height)
    put(P[I["w_prog"]], pad, H - top - int(52 * d))
    by = H - top - int(36 * d)
    put(P[I["w_prev_h"]], pad, by); put(P[I["w_prev_b"]], pad, by + P[I["w_prev_h"]].height)
    n = P[I["w_next_h"]]; put(n, W - pad - n.width, by); n2 = P[I["w_next_b"]]; put(n2, W - pad - n2.width, by + n.height)
    return im

if __name__ == "__main__":
    import time
    week = {"week": {"4": {"startTime": 480, "lessons": [
        {"name": "Английский язык", "room": "12", "duration": 40}, {"name": "Алгебра и начала математического анализа", "room": "305", "duration": 40},
        {"name": "Физкультура", "room": "", "duration": 45}], "breaks": [{"duration": 10}, {"duration": 20}]}}}
    raw = json.dumps(week)
    # 17.12.2026 — четверг (dow=3)
    base = 1797465600000  # 2026-12-17 00:00 UTC
    cases = {"lesson": 8*60+17, "break": 8*60+43, "before": 7*60+40, "after": 20*60}
    outs = []
    for name, minute in cases.items():
        t0 = time.time()
        res = design.render(raw, base + minute*60000 + 12345, 0, 330, 230, 2.75)
        dt = time.time() - t0
        meta = json.loads(res["meta"])
        print(name, "png:", len(res["png"]), "bytes:", sum(map(len, res["png"])), "time %.2fs" % dt, "next_ms", meta["next_ms"])
        outs.append(compose(res, 330, 230, 2.75, tick=0))
    W, H = outs[0].size
    sheet = Image.new("RGBA", (W * 2 + 30, H * 2 + 30), (40, 40, 40, 255))
    for i, o in enumerate(outs): sheet.alpha_composite(o, (10 + (i % 2) * (W + 10), 10 + (i // 2) * (H + 10)))
    sheet.save("preview.png")

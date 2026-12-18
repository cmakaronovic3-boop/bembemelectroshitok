"""Весь дизайн виджета «Дневник»: тексты, размеры, цвета, точки, кадры секунд.

Kotlin только вызывает render() и раскладывает готовые картинки по View виджета.
Имена в ответе совпадают с id во views widget_schedule.xml.
"""
import io
import json
import math

import bgimg
import dots
import week

LAG = 300  # мс: примерная задержка доставки виджета лаунчеру
FRAMES = 60  # ViewFlipper листает кадры раз в секунду, на минуту хватает 60

OPTIONAL = ["w_pill", "w_meta", "w_cd_box"]  # эти View то видны, то скрыты


class _Pngs:
    """Складывает картинки в список; одинаковые (по ключу) отдаёт один раз."""

    def __init__(self):
        self.data = []
        self._by_key = {}

    def add(self, img, key=None):
        if key is not None and key in self._by_key:
            return self._by_key[key]
        buf = io.BytesIO()
        img.save(buf, "PNG", compress_level=1)
        self.data.append(buf.getvalue())
        idx = len(self.data) - 1
        if key is not None:
            self._by_key[key] = idx
        return idx


def _prev_text(p, first):
    if p is not None:
        return "БЫЛО · %s–%s" % (week.hm(p.a), week.hm(p.b)), p.name
    return "БЫЛО", ("это первый урок" if first else "пока ничего")


def _next_text(n, when):
    if n is not None:
        return "ДАЛЬШЕ · " + when, n.name
    return "ДАЛЬШЕ", "это последний урок"


def _situation(seg, ms, tomorrow, when="завтра"):
    """Что сейчас происходит и какие подписи показать."""
    s = dict(label="", pill="", name="", meta="", rem=-1, prog=0.0, until=30 * 60000)
    ci = next((i for i, x in enumerate(seg) if x.a * 60000 <= ms < x.b * 60000), -1)
    if ci >= 0:
        x = seg[ci]
        s["rem"] = s["until"] = x.b * 60000 - ms
        s["prog"] = (ms - x.a * 60000) / ((x.b - x.a) * 60000)
        s["name"] = x.name
        if x.lesson:
            s["label"] = "СЕЙЧАС · ДО " + week.hm(x.b)
            s["pill"] = "%d урок" % x.num
            s["meta"] = ("каб. %s · " % x.room if x.room.strip() else "") + "%d мин" % (x.b - x.a)
        else:
            s["label"] = "ПЕРЕМЕНА · ДО " + week.hm(x.b)
            s["pill"] = "перемена"
            s["meta"] = "%d мин" % (x.b - x.a)
        pv = next((y for y in reversed(seg[:ci]) if y.lesson), None)
        nx = next((y for y in seg[ci + 1:] if y.lesson), None)
        s["prev"] = _prev_text(pv, True)
        s["next"] = _next_text(nx, "в " + week.hm(nx.a) if nx else "")
    elif seg and ms < seg[0].a * 60000:
        s["rem"] = s["until"] = seg[0].a * 60000 - ms
        s["label"] = "УРОКИ НАЧНУТСЯ В " + week.hm(seg[0].a)
        s["name"] = seg[0].name
        s["meta"] = ("каб. " + seg[0].room) if seg[0].room.strip() else "первый урок"
        s["prev"] = _prev_text(None, False)
        s["next"] = _next_text(seg[0], "в " + week.hm(seg[0].a))
    else:
        coming = [y for y in tomorrow if y.lesson]
        first = coming[0] if coming else None
        last = next((y for y in reversed(seg) if y.lesson), None)
        if not seg:
            # на сегодня в расписании ничего нет
            s["prev"] = _prev_text(None, False)
            if first:
                s["label"] = "СЕГОДНЯ УРОКОВ НЕТ"
                s["name"] = "Уроков нет!"
                s["next"] = _next_text(first, when + " в " + week.hm(first.a))
            else:
                s["label"] = "РАСПИСАНИЕ ПУСТО"
                s["name"] = "Добавь уроки"
                s["meta"] = "в приложении"
                s["next"] = ("ДАЛЬШЕ", "пока ничего")
        else:
            # уроки кончились: показываем расписание следующего дня
            s["prog"] = 1.0
            s["label"] = "УРОКИ ЗАКОНЧИЛИСЬ"
            s["name"] = "Уроки закончились!"
            s["prev"] = _prev_text(last, False)
            s["next"] = _next_text(first, when + " в " + week.hm(first.a)) if first else ("ДАЛЬШЕ", when + " уроков нет")
    return s


def render(raw, now_ms, offset_ms, w_dp, h_dp, density, bg_path="", fx_json=""):
    """raw: сохранённое расписание (JSON или None); now_ms: Unix-время в мс;
    offset_ms: смещение часового пояса; w_dp/h_dp: размер виджета; density: плотность экрана.

    Возвращает {"meta": JSON-строка, "png": [байты PNG, ...]}.
    В meta: images {view: номер png}, frames {view: [номера png × 60]},
    show/hide (списки view), next_ms (через сколько мс обновить виджет)."""
    now_ms = int(now_ms)
    dow, ms = week.local_parts(now_ms, int(offset_ms))
    # суббота и воскресенье пропускаем: «завтра» после пятницы — это понедельник
    seg = week.segments(week.day_schedule(raw, dow)) if week.is_school(dow) else []
    nd, gap = week.next_school_day(dow)
    when = "завтра" if gap == 1 else week.DAYS[nd]
    s = _situation(seg, ms, week.segments(week.day_schedule(raw, nd)), when)

    d = float(density)
    inner = float(w_dp) - 40.0
    sc = min(1.15, max(0.55, (float(h_dp) - 34.0) / 200.0))

    png = _Pngs()
    images, frames = {}, {}
    show, hide = [], []

    # свой фон виджета (если выбран)
    bg = bgimg.make(bg_path, fx_json, float(w_dp) * d, float(h_dp) * d, d)
    if bg is not None:
        images["w_bg"] = len(png.data)
        png.data.append(bg)
        show += ["w_bg", "w_border"]
    else:
        hide += ["w_bg", "w_border"]

    images["w_label"] = png.add(dots.text(s["label"], 7, 1.9 * sc * d, 140, (inner - 85.0) * d))
    if s["pill"]:
        show.append("w_pill")
        images["w_pill"] = png.add(dots.text(s["pill"], 7, 1.9 * sc * d, 255, 80.0 * d))
    else:
        hide.append("w_pill")
    images["w_name"] = png.add(dots.text(s["name"], 9, 2.7 * sc * d, 255, inner * d))
    if s["meta"]:
        show.append("w_meta")
        images["w_meta"] = png.add(dots.text(s["meta"], 7, 2.0 * sc * d, 190, inner * d))
    else:
        hide.append("w_meta")

    half = (inner / 2.0 - 8.0) * d
    for key, (head, body) in (("prev", s["prev"]), ("next", s["next"])):
        images["w_%s_h" % key] = png.add(dots.text(head, 7, 1.7 * sc * d, 140, half))
        images["w_%s_b" % key] = png.add(dots.text(body, 7, 2.1 * sc * d, 255, half))
    images["w_prog"] = png.add(dots.progress(s["prog"], min(8.0 * sc, inner / 28.0) * d))

    # крупные цифры: отсчёт до звонка и часы, оба идут в реальном времени
    pc = min(5.2 * sc, (inner - 12.0) / 49.0) * d
    pk = pc * 0.62

    def dig(ch, pitch, gap):
        return png.add(dots.digits(ch, pitch, gap), ("d", ch, round(pitch, 3), gap))

    if s["rem"] >= 0:
        show.append("w_cd_box")
        d0 = math.ceil(max(0, s["rem"] - LAG) / 1000.0)
        cols = {"w_cd_m1": [], "w_cd_m2": [], "w_cd_s1": [], "w_cd_s2": []}
        for i in range(FRAMES):
            v = max(0, d0 - i)
            mm, ss = min(99, v // 60), v % 60
            cols["w_cd_m1"].append(dig(str(mm // 10), pc, True))
            cols["w_cd_m2"].append(dig(str(mm % 10), pc, True))
            cols["w_cd_s1"].append(dig(str(ss // 10), pc, True))
            cols["w_cd_s2"].append(dig(str(ss % 10), pc, False))
        frames.update(cols)
        images["w_cd_colon"] = dig(":", pc, True)
    else:
        hide.append("w_cd_box")

    t = now_ms + LAG + int(offset_ms)
    sec_of_day = (t // 1000) % 86400
    hh, mi, ss0 = sec_of_day // 3600, sec_of_day // 60 % 60, sec_of_day % 60
    images["w_clock_img"] = png.add(dots.digits("%02d:%02d:" % (hh, mi), pk, True))
    frames["w_ck_s1"] = [dig(str((ss0 + i) % 60 // 10), pk, True) for i in range(FRAMES)]
    frames["w_ck_s2"] = [dig(str((ss0 + i) % 60 % 10), pk, False) for i in range(FRAMES)]

    next_ms = max(min(s["until"], 60000 - ms % 60000), 1000) + 150
    meta = dict(images=images, frames=frames, show=show, hide=hide, next_ms=int(next_ms))
    return {"meta": json.dumps(meta), "png": png.data}

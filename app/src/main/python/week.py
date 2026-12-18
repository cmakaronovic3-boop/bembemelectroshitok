"""Расписание: какой сегодня день, какие уроки и перемены, где мы сейчас."""
import json
from collections import namedtuple

Seg = namedtuple("Seg", "lesson name room a b num")  # a, b: минуты от полуночи

DEFAULT_LESSONS = []  # по умолчанию расписание пустое
DEFAULT_BREAKS = []


DAYS = ["вс", "пн", "вт", "ср", "чт", "пт", "сб"]  # как в JS: 0 = воскресенье


def is_school(dow):
    """Суббота и воскресенье не учебные."""
    return dow not in (0, 6)


def next_school_day(dow):
    """(день недели, через сколько дней) ближайшего учебного дня после dow."""
    for k in range(1, 8):
        nd = (dow + k) % 7
        if is_school(nd):
            return nd, k
    return (dow + 1) % 7, 1


def hm(m):
    return "%d:%02d" % (m // 60 % 24, m % 60)


def local_parts(now_ms, offset_ms):
    """(день недели как в JS: 0 = воскресенье, миллисекунды с полуночи) по местному времени."""
    local = now_ms + offset_ms
    day, ms = divmod(local, 86400000)
    return (day + 4) % 7, ms  # 1 января 1970 был четвергом


def _num(v, default):
    try:
        return int(float(v))
    except (TypeError, ValueError):
        return default


def day_schedule(raw, dow):
    """Расписание на день. Новый формат {"week": {...}} или старый (сразу день)."""
    if not raw:
        return None
    try:
        data = json.loads(raw)
    except ValueError:
        return None
    if isinstance(data, dict) and "week" in data:
        data = data["week"].get(str(dow))
    return data if isinstance(data, dict) else None


def segments(day):
    start = 480
    lessons = DEFAULT_LESSONS
    breaks = DEFAULT_BREAKS
    if day:
        try:
            start = _num(day.get("startTime"), 480)
            la = day.get("lessons")
            if isinstance(la, list) and la:
                lessons = [
                    (
                        str(l.get("name") or "").strip() or "Урок",
                        str(l.get("room") or ""),
                        max(1, _num(l.get("duration"), 40)),
                    )
                    for l in la
                ]
            ba = day.get("breaks")
            if isinstance(ba, list):
                breaks = [
                    (str(b.get("name") or "").strip() or "Перемена", max(0, _num(b.get("duration"), 0)))
                    for b in ba
                ]
        except Exception:
            start, lessons, breaks = 480, DEFAULT_LESSONS, DEFAULT_BREAKS
    out = []
    t = start
    for i, (name, room, d) in enumerate(lessons):
        out.append(Seg(True, name, room, t, t + d, i + 1))
        t += d
        if i < len(breaks) and i < len(lessons) - 1 and breaks[i][1] > 0:
            out.append(Seg(False, breaks[i][0], "", t, t + breaks[i][1], 0))
            t += breaks[i][1]
    return out

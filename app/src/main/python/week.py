"""Расписание: какой сегодня день, какие уроки и перемены, где мы сейчас."""
import json
from collections import namedtuple

Seg = namedtuple("Seg", "lesson name room a b num")  # a, b: минуты от полуночи

DEFAULT_LESSONS = [("Английский язык", "", 40), ("Труд", "", 40), ("Труд", "", 40), ("Математика", "", 40)]
DEFAULT_BREAKS = [("Перемена", 5), ("Перемена", 5), ("Перемена", 10)]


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

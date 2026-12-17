import json, math, random, datetime as dt
F = dict(zip("0123456789:", """eh j l n ph|4c4444e|eh124 8v|v242 1he|26aiv22|vgu11he|68guhhe|v124888|ehhehhe|ehhf12c|0cc0cc0""".replace(" ", "").split("|")))
F["0"] = "ehjlphe"
V = "0123456789abcdefghijklmnopqrstuv"
# расписание и домашка: меняйте здесь
LESSONS = [("Алгебра","08:30","09:15","каб. 21"),("Русский","09:25","10:10","каб. 14"),("Физика","10:30","11:15","каб. 32"),("История","11:25","12:10","каб. 8"),("Английский","12:20","13:05","каб. 17")]
HOMEWORK = [("Алгебра",0,"№ 412-418, повторить формулы"),("Физика",1,"Параграф 23, задачи 1-3"),("История",3,"Конспект про реформы"),("Русский",6,"Упражнение 210"),("Английский",-1,"Выучить слова unit 5")]

def points(text):
    out, x = [], 0
    for ch in text:
        for y, c in enumerate(F[ch]):
            out += [(x+i, y) for i in range(5) if V.index(c) >> (4-i) & 1]
        x += 6
    return out

def morph(old, text):
    old, res, used = json.loads(old), [], set()
    for t in points(text):
        free = [i for i in range(len(old)) if i not in used]
        if free:
            i = min(free, key=lambda i: math.dist(old[i], t)); used.add(i); res.append([i, *old[i], *t, 1])
        else:
            s = min(old, key=lambda p: math.dist(p, t)) if old else t
            res.append([-1, *s, *t, 1])
    res += [[i, *p, *p, 0] for i, p in enumerate(old) if i not in used]
    return json.dumps(res)

def appear(text, mode):
    r = random.Random(3 if mode == 0 else 11); out = []
    for x, y in points(text):
        if mode == 0: out.append([r.uniform(-4,32), r.uniform(-6,13), x, y, 0])
        elif mode == 1: out.append([x, y+r.uniform(1,3), x, y, (x+y)*0.025])
        else: out.append([x, y, x, y, 0])
    return json.dumps(out)

def state():
    n = dt.datetime.now(); m = n.hour*60+n.minute+n.second/60
    mins = lambda s: int(s[:2])*60+int(s[3:])
    cur = next((l for l in LESSONS if m < mins(l[2])), None)
    p = 0 if not cur else max(0, min(1, (m-mins(cur[1]))/(mins(cur[2])-mins(cur[1]))))
    return json.dumps({"time": n.strftime("%H:%M"), "progress": p, "next": f"{cur[0]} {cur[1]}" if cur else "Уроки закончились",
        "lessons": LESSONS, "homework": sorted(HOMEWORK, key=lambda h: h[1])}, ensure_ascii=False)

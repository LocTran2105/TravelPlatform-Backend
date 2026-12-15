"""So sánh hai vòng thực nghiệm TC2.7, in bảng Markdown để dán vào báo cáo.

    python nfr/sus/tc2.7/compare_rounds.py              # đọc nfr/sus/tc2.7/data
    python nfr/sus/tc2.7/compare_rounds.py -o ket-qua.md

Chỉ có vòng 1 thì in riêng vòng 1. Dữ liệu sai quy ước (01-ke-hoach.md mục 4) thì báo lỗi và dừng.
"""
import argparse
import csv
import sys

sys.dont_write_bytecode = True
from pathlib import Path
from statistics import mean, median, stdev

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from sus_score import sus  # noqa: E402

# Giới hạn (phút) phải khớp bảng tác vụ trong 01-ke-hoach.md
LIMITS = {"T1": 6, "T2": 5, "T3": 3, "T4": 3, "T5": 3, "T6": 3, "T7": 3, "T8": 3}
MIN_PEOPLE, MIN_RATE, MIN_SUS = 10, 90, 80


class DataError(Exception):
    pass


def read(path):
    """Đọc CSV do Excel/Sheets lưu (có thể kèm BOM hoặc dùng dấu ;), bỏ dòng trống."""
    text = path.read_text(encoding="utf-8-sig")
    header = text.split("\n", 1)[0]
    rows = csv.DictReader(text.splitlines(), delimiter=";" if ";" in header else ",")
    return [r for r in rows if any((v or "").strip() for v in r.values() if isinstance(v, str))]


def whole(row, col, where):
    try:
        value = int((row.get(col) or "").strip())
    except ValueError:
        raise DataError(f"{where}: cột {col} = '{row.get(col)}' không phải số nguyên") from None
    if value < 0:
        raise DataError(f"{where}: cột {col} là số âm")
    return value


def load_tasks(path):
    out = {}
    for n, r in enumerate(read(path), 2):
        who, task = (r["ma"] or "").strip(), (r["tac_vu"] or "").strip()
        where = f"tasks.csv dòng {n} ({who} {task})"
        if task not in LIMITS:
            raise DataError(f"{where}: tác vụ phải là T1..T8")
        t = {"round": whole(r, "vong", where), "done": whole(r, "hoan_thanh", where),
             "time": whole(r, "thoi_gian_giay", where), "errors": whole(r, "so_loi", where),
             "assists": whole(r, "so_tro_giup", where)}
        if t["round"] not in (1, 2) or t["done"] not in (0, 1):
            raise DataError(f"{where}: vong phải là 1/2, hoan_thanh phải là 0/1")
        if t["done"] and t["assists"]:
            raise DataError(f"{where}: có trợ giúp thì không được tính hoàn thành")
        if t["done"] and t["time"] > LIMITS[task] * 60:
            raise DataError(f"{where}: quá giới hạn {LIMITS[task]} phút thì không được tính hoàn thành")
        if (who, task) in out:
            raise DataError(f"{where}: bị nhập trùng")
        out[who, task] = t
    return out


def load_sus(path):
    out = {}
    for n, r in enumerate(read(path), 2):
        who = (r["participant"] or "").strip()
        where = f"sus.csv dòng {n} ({who})"
        if who in out:
            raise DataError(f"{where}: bị nhập trùng")
        for i in range(1, 11):
            whole(r, f"Q{i}", where)
        try:
            out[who] = (whole(r, "vong", where), sus(r))
        except ValueError as e:
            raise DataError(f"{where}: {e}") from None
    return out


def check(tasks, scores):
    rounds = {}
    for (who, _), t in tasks.items():
        if rounds.setdefault(who, t["round"]) != t["round"]:
            raise DataError(f"{who} có mặt ở cả hai vòng trong tasks.csv")
    for who, rnd in rounds.items():
        missing = [k for k in LIMITS if (who, k) not in tasks]
        if missing:
            raise DataError(f"{who}: thiếu kết quả {', '.join(missing)} trong tasks.csv")
        if who not in scores:
            raise DataError(f"{who}: chưa có câu trả lời trong sus.csv")
        if scores[who][0] != rnd:
            raise DataError(f"{who}: vòng trong sus.csv khác tasks.csv")
    extra = set(scores) - set(rounds)
    if extra:
        raise DataError(f"Có trong sus.csv nhưng không có trong tasks.csv: {', '.join(sorted(extra))}")


def summary(tasks, scores, rnd):
    ts = [t for t in tasks.values() if t["round"] == rnd]
    ss = [s for r, s in scores.values() if r == rnd]
    times = [t["time"] for t in ts if t["done"]]
    return {"n": len(ss), "done": sum(t["done"] for t in ts), "total": len(ts),
            "rate": 100 * mean(t["done"] for t in ts), "sus": mean(ss),
            "sd": stdev(ss) if len(ss) > 1 else None, "lo": min(ss), "hi": max(ss),
            "time": median(times) if times else None,
            "errors": mean(t["errors"] for t in ts), "assists": mean(t["assists"] for t in ts)}


def num(x, d=1):
    return "–" if x is None else f"{x:.{d}f}".replace(".", ",")


def diff(a, b, d=1, unit=""):
    if a is None or b is None:
        return "–"
    v = round(b - a, d)
    return f"{'+' if v > 0 else '−' if v < 0 else ''}{num(abs(v), d)}{unit}"


def report(tasks, scores):
    present = sorted({t["round"] for t in tasks.values()})
    s = {r: summary(tasks, scores, r) for r in present}
    both = present == [1, 2]
    rows = [
        ("Số người tham gia", lambda x: str(x["n"]), None),
        ("Tỉ lệ hoàn thành tác vụ", lambda x: f"{num(x['rate'])}% ({x['done']}/{x['total']})", ("rate", 1, " điểm %")),
        ("Điểm SUS trung bình", lambda x: num(x["sus"]), ("sus", 1, "")),
        ("SUS: độ lệch chuẩn", lambda x: num(x["sd"]), None),
        ("SUS: thấp nhất – cao nhất", lambda x: f"{num(x['lo'])} – {num(x['hi'])}", None),
        ("Thời gian mỗi tác vụ, trung vị (giây)", lambda x: num(x["time"], 0), ("time", 0, "")),
        ("Số lỗi trung bình mỗi lượt", lambda x: num(x["errors"], 2), ("errors", 2, "")),
        ("Số lần trợ giúp trung bình mỗi lượt", lambda x: num(x["assists"], 2), ("assists", 2, "")),
    ]
    head = "".join(f" Vòng {r} |" for r in present) + (" Chênh lệch |" if both else "")
    rule = "---|" * (1 + len(present) + both)
    out = ["## Kết quả chung", "", f"| Chỉ số |{head}", f"|{rule}"]
    for label, show, d in rows:
        line = f"| {label} |" + "".join(f" {show(s[r])} |" for r in present)
        if both:
            line += f" {diff(s[1][d[0]], s[2][d[0]], d[1], d[2]) if d else ''} |"
        out.append(line)

    for title, key in (("Tỉ lệ hoàn thành theo tác vụ", "rate"),
                       ("Thời gian trung vị theo tác vụ (giây, chỉ tính lượt hoàn thành)", "time")):
        out += ["", f"## {title}", "", f"| Tác vụ |{head}", f"|{rule}"]
        for k in LIMITS:
            part = {r: summary({w: t for w, t in tasks.items() if w[1] == k}, scores, r) for r in present}
            pct = key == "rate"
            line = f"| {k} |" + "".join(f" {num(part[r][key], 0)}{'%' if pct else ''} |" for r in present)
            if both:
                line += f" {diff(part[1][key], part[2][key], 0, ' điểm %' if pct else '')} |"
            out.append(line)

    last = s[present[-1]]
    out += ["", f"## Đối chiếu ngưỡng mức 5 (vòng {present[-1]})", "", "| Điều kiện | Đo được | Kết quả |", "|---|---|---|"]
    for label, value, shown, need in (
            (f"≥ {MIN_PEOPLE} người tham gia", last["n"], str(last["n"]), MIN_PEOPLE),
            (f"Tỉ lệ hoàn thành ≥ {MIN_RATE}%", last["rate"], f"{num(last['rate'])}%", MIN_RATE),
            (f"Điểm SUS ≥ {MIN_SUS}", last["sus"], num(last["sus"]), MIN_SUS)):
        out.append(f"| {label} | {shown} | {'Đạt' if value >= need else 'Chưa đạt'} |")
    return "\n".join(out) + "\n"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    ap = argparse.ArgumentParser(description="So sánh hai vòng thực nghiệm TC2.7")
    ap.add_argument("data", nargs="?", type=Path, default=HERE / "data")
    ap.add_argument("-o", "--output", type=Path, help="ghi thêm ra file Markdown")
    args = ap.parse_args()
    try:
        tasks, scores = load_tasks(args.data / "tasks.csv"), load_sus(args.data / "sus.csv")
        if not tasks and not scores:
            print("Chưa có dữ liệu trong", args.data)
            return 1
        check(tasks, scores)
    except DataError as e:
        print("Lỗi dữ liệu:", e, file=sys.stderr)
        return 2
    text = report(tasks, scores)
    print(text)
    if args.output:
        args.output.write_text(text, encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())

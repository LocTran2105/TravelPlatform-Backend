"""Tóm tắt kết quả JMeter (.jtl CSV): số mẫu, lỗi, trung bình, p95, p99, throughput theo từng API và tổng.
Đánh giá: TC-NFR-001 p95 mỗi API < 500 ms (perf.jtl); TC-NFR-002 tỉ lệ lỗi < 1% (load.jtl)."""
import csv
import sys
from collections import defaultdict


def pct(values, p):
    values = sorted(values)
    if not values:
        return 0
    k = max(0, min(len(values) - 1, int(round(p / 100 * len(values) + 0.5)) - 1))
    return values[k]


def summarize(path):
    groups = defaultdict(list)
    with open(path, encoding="utf-8") as f:
        for row in csv.DictReader(f):
            if row["label"].startswith("Chuẩn bị"):
                continue
            groups[row["label"]].append(row)
            groups["TỔNG"].append(row)
    out = []
    for label, rows in groups.items():
        times = [int(r["elapsed"]) for r in rows]
        errors = sum(1 for r in rows if r["success"] != "true")
        start = min(int(r["timeStamp"]) for r in rows)
        end = max(int(r["timeStamp"]) + int(r["elapsed"]) for r in rows)
        tput = len(rows) / max(1, (end - start) / 1000)
        out.append((label, len(rows), errors, sum(times) / len(times), pct(times, 95), pct(times, 99), max(times), tput))
    return out


def main():
    criteria = {0: ("TC-NFR-001", "p95 mỗi API < 500 ms"), 1: ("TC-NFR-002", "tỉ lệ lỗi < 1%")}
    for i, path in enumerate(sys.argv[1:]):
        tc, rule = criteria.get(i, ("", ""))
        rows = summarize(path)
        print(f"\n### {tc} – {path.replace(chr(92), '/').split('/')[-1]} (tiêu chí: {rule})\n")
        print("| API | Mẫu | Lỗi | Lỗi % | TB (ms) | p95 (ms) | p99 (ms) | Max (ms) | Throughput (req/s) |")
        print("|---|---:|---:|---:|---:|---:|---:|---:|---:|")
        ok = True
        for label, n, err, avg, p95, p99, mx, tput in sorted(rows, key=lambda r: r[0] == "TỔNG"):
            print(f"| {label} | {n} | {err} | {err / n * 100:.2f} | {avg:.0f} | {p95} | {p99} | {mx} | {tput:.1f} |")
            if i == 0 and label != "TỔNG" and p95 >= 500:
                ok = False
            if i == 1 and label == "TỔNG" and err / n >= 0.01:
                ok = False
        print(f"\nKết luận {tc}: {'ĐẠT' if ok else 'KHÔNG ĐẠT'}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()

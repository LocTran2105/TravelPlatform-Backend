"""Tính điểm SUS từ responses.csv (cột participant, Q1..Q10, giá trị 1..5). Tiêu chí TC-NFR-009: trung bình ≥ 68."""
import csv
import sys


def sus(row):
    total = 0
    for i in range(1, 11):
        v = int(row[f"Q{i}"])
        if not 1 <= v <= 5:
            raise ValueError(f"{row['participant']}: Q{i} = {v} ngoài khoảng 1..5")
        total += (v - 1) if i % 2 == 1 else (5 - v)
    return total * 2.5


def main(path):
    sys.stdout.reconfigure(encoding="utf-8")
    with open(path, encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    if not rows:
        print("Chưa có câu trả lời nào trong", path)
        return 1
    scores = [(r["participant"], sus(r)) for r in rows]
    for p, s in scores:
        print(f"{p}: {s:.1f}")
    avg = sum(s for _, s in scores) / len(scores)
    print(f"Trung bình ({len(scores)} người): {avg:.1f} → {'ĐẠT' if avg >= 68 else 'KHÔNG ĐẠT'} (ngưỡng 68)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "nfr/sus/responses.csv"))

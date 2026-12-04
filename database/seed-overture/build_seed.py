"""
Dựng dữ liệu địa điểm cho 10 điểm đến từ Overture Maps Places (CDLA-Permissive-2.0).

- Lưu trú / ăn uống / cà phê: lấy tự động theo khung tọa độ, lọc theo độ tin cậy và tên rác, gộp trùng.
- Điểm tham quan: chỉ lấy danh sách chọn tay trong curated-attractions.json
  (tìm trên OpenStreetMap qua Photon trước vì danh thắng lớn được vẽ chuẩn hơn, không thấy mới lấy Overture).

Kết quả:
  out/places-<diem-den>.sql   INSERT ... ON DUPLICATE KEY UPDATE vào bảng places (không ghi đè dòng đã gắn đối tác)
  out/places-all.sql          gộp cả 10 file trên (chỉ khi chạy không chỉ định điểm đến)
  out/curated-report.md       điểm tham quan đã chọn + link Google Maps để kiểm tra tay

Chạy:  pip install duckdb   rồi   python build_seed.py [--refresh] [diem-den ...]
Không cần MySQL. Dữ liệu Overture tải về được cache trong .cache/ (không commit).
"""
import json
import math
import os
import re
import sys
import time
import unicodedata
import urllib.parse
import urllib.request

import duckdb

RELEASE = "2026-11-18.0"
RELEASE_DATE = "2026-11-18 00:00:00"
S3 = f"s3://overturemaps-us-west-2/release/{RELEASE}/theme=places/type=place/*"
HERE = os.path.dirname(os.path.abspath(__file__))
CACHE = os.path.join(HERE, ".cache")
OUT = os.path.join(HERE, "out")
SEED_PARTNERS = os.path.join(HERE, "..", "seed-partners")

# key: (tên điểm đến lưu vào places.destination, khung tự động [x0, x1, y0, y1], khung rộng cho điểm tham quan)
AREAS = {
    "sapa":     ("Sa Pa",       (103.75, 103.92, 22.27, 22.40), (103.70, 104.00, 22.20, 22.45)),
    "hanoi":    ("Hà Nội",      (105.76, 105.89, 20.97, 21.08), (105.70, 106.00, 20.90, 21.20)),
    "halong":   ("Hạ Long",     (106.95, 107.15, 20.88, 21.00), (106.90, 107.40, 20.75, 21.05)),
    "hue":      ("Huế",         (107.52, 107.66, 16.39, 16.52), (107.45, 107.75, 16.30, 16.62)),
    "hoian":    ("Hội An",      (108.28, 108.37, 15.85, 15.92), (108.10, 108.55, 15.72, 15.98)),
    "danang":   ("Đà Nẵng",     (108.15, 108.30, 15.95, 16.13), (107.95, 108.35, 15.90, 16.25)),
    "nhatrang": ("Nha Trang",   (109.13, 109.24, 12.18, 12.32), (109.10, 109.32, 12.10, 12.40)),
    "dalat":    ("Đà Lạt",      (108.36, 108.52, 11.86, 12.02), (108.30, 108.60, 11.80, 12.10)),
    "phuquoc":  ("Phú Quốc",    (103.84, 104.10,  9.95, 10.45), (103.80, 104.15,  9.95, 10.50)),
    "hcm":      ("Hồ Chí Minh", (106.62, 106.77, 10.74, 10.83), (106.40, 106.85, 10.65, 11.20)),
}
# Thành phố lớn: quán ăn / cà phê rất nhiều nên lấy ngưỡng tin cậy cao hơn
BIG_CITIES = {"hanoi", "hcm", "danang"}

CATEGORY_MAP = {
    "ACCOMMODATION": {"hotel", "lodging", "private_lodging", "resort", "bed_and_breakfast", "campground",
                      "hostel", "guest_house", "motel", "inn"},
    "RESTAURANT": {"restaurant", "casual_eatery", "fast_food_restaurant", "food_truck_stand", "food_court",
                   "bakery", "dessert_shop"},
    "CAFE": {"coffee_shop", "cafe", "non_alcoholic_beverage_venue", "smoothie_juice_bar", "tea_room"},
}

# Tên chứa các cụm này gần như chắc chắn không phải nơi ăn / ở (dữ liệu Meta hay xếp nhầm loại)
JUNK_COMMON = ["bat dong san", "bds", "nha dat", "ban dat", "du an", "shophouse", "can ho mau",
               "xay dung", "vat lieu", "noi that", "tu lanh", "dien may", "dien thoai", "may tinh",
               "be tong", "cong ty", "tnhh", "co ltd", "jsc", "logistics", "tuyen dung", "showroom",
               "gara", "rua xe", "quang cao", "in an", "dai ly", "phong kham", "nha thuoc", "tranh gia re",
               "thoi trang", "my pham", "ban si", "order hang", "van phong", "viec lam", "tim viec",
               "tuyen nhan vien", "giai phap", "phan mem", "thiet bi", "cung cap", "dong phuc", "khoa the",
               "khoa khach san", "dao tao", "do gia dung", "chan ga goi"]  # không dùng "chan ga": trùng "chân gà" khi bỏ dấu
JUNK_FOOD = ["spa", "massage", "karaoke", "nail", "salon", "studio", "cho thue xe", "thue xe", "tour"]

TAKEN_ATTRACTION_TYPES = {"cultural_and_historic", "arts_and_entertainment", "geographic_entities",
                          "sports_and_recreation", "travel_and_transportation", "community_and_government",
                          "attractions_and_activities", None}


def norm(text):
    text = unicodedata.normalize("NFD", text or "").replace("đ", "d").replace("Đ", "D")
    text = "".join(ch for ch in text if unicodedata.category(ch) != "Mn").lower()
    return " ".join(re.sub(r"[^a-z0-9]+", " ", text).split())


def has_phrase(normalized, phrase):
    return f" {phrase} " in f" {normalized} "


def distance_m(lat1, lon1, lat2, lon2):
    p = math.radians
    a = math.sin(p(lat2 - lat1) / 2) ** 2 + math.cos(p(lat1)) * math.cos(p(lat2)) * math.sin(p(lon2 - lon1) / 2) ** 2
    return 2 * 6_371_000 * math.asin(math.sqrt(a))


def connect():
    os.makedirs(CACHE, exist_ok=True)
    con = duckdb.connect(os.path.join(CACHE, f"overture-{RELEASE}.duckdb"))
    con.execute("INSTALL httpfs; LOAD httpfs; SET s3_region='us-west-2';")
    return con


COLUMNS = """id, names.primary AS name, basic_category, taxonomy.hierarchy AS hier, confidence,
    addresses[1].freeform AS addr, (bbox.xmin + bbox.xmax) / 2 AS lon, (bbox.ymin + bbox.ymax) / 2 AS lat"""


def load_area(con, key, refresh):
    """Cache: <key>_auto (khung tự động, 3 loại) và <key>_wide (khung rộng, mọi loại, để tìm điểm tham quan)."""
    _, (x0, x1, y0, y1), (wx0, wx1, wy0, wy1) = AREAS[key]
    tables = {r[0] for r in con.execute("SELECT table_name FROM information_schema.tables").fetchall()}
    cats = sorted(set().union(*CATEGORY_MAP.values()))
    cat_list = ",".join(f"'{c}'" for c in cats)
    if refresh or f"{key}_auto" not in tables:
        started = time.time()
        con.execute(f"""CREATE OR REPLACE TABLE {key}_auto AS SELECT {COLUMNS} FROM read_parquet('{S3}')
            WHERE bbox.xmin BETWEEN {x0} AND {x1} AND bbox.ymin BETWEEN {y0} AND {y1}
              AND basic_category IN ({cat_list}) AND names.primary IS NOT NULL""")
        print(f"  tải {key}_auto: {time.time() - started:.0f}s", flush=True)
    if refresh or f"{key}_wide" not in tables:
        started = time.time()
        con.execute(f"""CREATE OR REPLACE TABLE {key}_wide AS SELECT {COLUMNS} FROM read_parquet('{S3}')
            WHERE bbox.xmin BETWEEN {wx0} AND {wx1} AND bbox.ymin BETWEEN {wy0} AND {wy1}
              AND names.primary IS NOT NULL""")
        print(f"  tải {key}_wide: {time.time() - started:.0f}s", flush=True)


def partner_seed_points():
    """Địa điểm đã seed làm đối tác (Đà Lạt): bỏ bản Overture trùng để không hiện 2 lần."""
    points = []
    if not os.path.isdir(SEED_PARTNERS):
        return points
    for file in os.listdir(SEED_PARTNERS):
        if not file.endswith(".json") or file.startswith("osm-cache"):
            continue
        try:
            data = json.load(open(os.path.join(SEED_PARTNERS, file), encoding="utf-8"))
        except (OSError, ValueError):
            continue
        items = data if isinstance(data, list) else next((v for v in data.values() if isinstance(v, list)), [])
        for item in items:
            if isinstance(item, dict) and item.get("latitude") and item.get("name"):
                points.append((norm(item["name"]), float(item["latitude"]), float(item["longitude"])))
    return points


def similar_names(a, b):
    if not a or not b:
        return False
    if a == b:
        return True
    short, long_ = (a, b) if len(a) <= len(b) else (b, a)
    return len(short) >= 5 and has_phrase(long_, short)


def build_auto(con, key, seed_points):
    label = AREAS[key][0]
    rows = con.execute(f"SELECT id, name, basic_category, confidence, addr, lat, lon FROM {key}_auto").fetchall()
    picked = []
    dropped = {"confidence": 0, "junk": 0, "duplicate": 0, "partner": 0}
    for pid, name, basic, conf, addr, lat, lon in rows:
        place_type = next(t for t, s in CATEGORY_MAP.items() if basic in s)
        threshold = 0.8 if key in BIG_CITIES and place_type != "ACCOMMODATION" else 0.6
        if conf is None or conf < threshold:
            dropped["confidence"] += 1
            continue
        name = " ".join(name.split())
        n = norm(name)
        junk = JUNK_COMMON + (JUNK_FOOD if place_type != "ACCOMMODATION" else [])
        if len(name) > 120 or len(n) < 2 or any(has_phrase(n, j) for j in junk):
            dropped["junk"] += 1
            continue
        if any(similar_names(n, sn) and distance_m(lat, lon, slat, slon) < 300 for sn, slat, slon in seed_points):
            dropped["partner"] += 1
            continue
        picked.append({"id": pid, "name": name, "norm": n, "type": place_type, "basic": basic,
                       "conf": conf, "addr": addr, "lat": lat, "lon": lon})

    # Gộp trùng -> giữ bản tin cậy cao nhất: cùng tên chuẩn hóa và (cách < 150 m, hoặc cùng địa chỉ và cách < 500 m;
    # nguồn hay có 2 trang cho một cơ sở, tọa độ lệch nhau vài trăm mét)
    picked.sort(key=lambda p: -p["conf"])
    kept, grid = [], {}
    for p in picked:
        p["addr_norm"] = norm(p["addr"])
        cell = (round(p["lat"] * 200), round(p["lon"] * 200))  # ô ~550 m
        near = [q for dx in (-1, 0, 1) for dy in (-1, 0, 1) for q in grid.get((cell[0] + dx, cell[1] + dy), [])]
        if any(q["norm"] == p["norm"] and (
                distance_m(p["lat"], p["lon"], q["lat"], q["lon"]) < 150
                or (p["addr_norm"] and p["addr_norm"] == q["addr_norm"]
                    and distance_m(p["lat"], p["lon"], q["lat"], q["lon"]) < 500)) for q in near):
            dropped["duplicate"] += 1
            continue
        grid.setdefault(cell, []).append(p)
        kept.append(p)
    for p in kept:
        p["address"] = full_address(p["addr"], label)
        p["categories"] = ["source=overture", f"overture={p['basic']}", f"confidence={p['conf']:.2f}"]
        p["provider"] = "OVERTURE"
    return kept, dropped


def full_address(addr, label):
    addr = " ".join((addr or "").replace("\\n", " ").split()).strip(" ,")
    if not addr:
        return label
    return addr if norm(label) in norm(addr) else f"{addr}, {label}"


def find_curated(con, key, item):
    """Ứng viên Overture cho một điểm tham quan chọn tay: tên chứa từ khóa, đúng nhóm loại, gần tọa độ gợi ý."""
    near_lat, near_lon = item["near"]
    # Lọc thô trong DuckDB (bỏ dấu, chữ thường) rồi mới so cụm từ chính xác ở Python
    folded = "strip_accents(lower(replace(replace(name, 'đ', 'd'), 'Đ', 'D')))"
    likes = " OR ".join(f"{folded} LIKE ?" for _ in item["kw"])
    rows = con.execute(f"SELECT id, name, basic_category, hier, confidence, addr, lat, lon FROM {key}_wide "
                       f"WHERE {likes}", [f"%{kw}%" for kw in item["kw"]]).fetchall()
    best = None
    for pid, name, basic, hier, conf, addr, lat, lon in rows:
        n = norm(name)
        hit = next((kw for kw in item["kw"] if has_phrase(n, kw)), None)
        if not hit:
            continue
        root = hier[0] if hier else None
        if root not in TAKEN_ATTRACTION_TYPES:
            continue
        dist = distance_m(near_lat, near_lon, lat, lon)
        if dist > item.get("max_m", 4000):
            continue
        # Ưu tiên: từ khóa đầu danh sách (chính xác nhất), tên ngắn gọn (ít khả năng là quán ăn "gần ..."), tin cậy, gần
        score = (2.0 - item["kw"].index(hit) * 0.3) + (conf or 0) - dist / 4000 - max(0, len(n) - 3 * len(hit)) / 60
        if best is None or score > best[0]:
            best = (score, {"id": pid, "name": name, "basic": basic, "conf": conf or 0, "addr": addr,
                            "lat": lat, "lon": lon, "dist": dist})
    return best[1] if best else None


PHOTON_CACHE = os.path.join(CACHE, "photon-cache.json")
_photon_cache = None
# Loại OSM không phải điểm tham quan (cửa hàng, văn phòng, nơi ăn ở...)
PHOTON_SKIP_KEYS = {"shop", "office", "craft", "healthcare", "emergency", "highway"}
PHOTON_SKIP_VALUES = {"restaurant", "cafe", "fast_food", "bar", "pub", "hotel", "guest_house", "hostel", "motel",
                      "apartment", "bus_stop", "parking", "fuel", "bank", "atm", "pharmacy", "school", "travel_agency"}


def photon_query(query, wide, near):
    global _photon_cache
    if _photon_cache is None:
        _photon_cache = json.load(open(PHOTON_CACHE, encoding="utf-8")) if os.path.exists(PHOTON_CACHE) else {}
    wx0, wx1, wy0, wy1 = wide
    params = urllib.parse.urlencode({"q": query, "limit": 8, "bbox": f"{wx0},{wy0},{wx1},{wy1}",
                                     "lat": near[0], "lon": near[1]})
    if params in _photon_cache:
        return _photon_cache[params]
    req = urllib.request.Request(f"https://photon.komoot.io/api/?{params}",
                                 headers={"User-Agent": "TravelPlatform-seed/1.0"})
    try:
        data = json.load(urllib.request.urlopen(req, timeout=20))
    except Exception as ex:  # mạng lỗi: coi như không tìm thấy, lần chạy sau thử lại
        print(f"    Photon lỗi '{query}': {ex}")
        return {"features": []}
    finally:
        time.sleep(1.1)  # lịch sự với máy chủ công cộng
    _photon_cache[params] = data
    json.dump(_photon_cache, open(PHOTON_CACHE, "w", encoding="utf-8"), ensure_ascii=False)
    return data


def photon_lookup(item, wide):
    """Điểm tham quan trên OpenStreetMap (qua Photon): danh thắng lớn thường được vẽ chuẩn hơn dữ liệu Overture."""
    near_lat, near_lon = item["near"]
    for query in [item["name"]] + item["kw"][:2]:
        for feature in photon_query(query, wide, item["near"]).get("features", []):
            props = feature.get("properties", {})
            lon, lat = feature["geometry"]["coordinates"]
            dist = distance_m(near_lat, near_lon, lat, lon)
            name = props.get("name")
            if (not name or dist > item.get("max_m", 4000) or props.get("osm_key") in PHOTON_SKIP_KEYS
                    or props.get("osm_value") in PHOTON_SKIP_VALUES
                    or not any(has_phrase(norm(name), kw) for kw in item["kw"])):
                continue
            osm_type = {"N": "node", "W": "way", "R": "relation"}.get(props.get("osm_type"), "node")
            return {"id": f"{osm_type}/{props.get('osm_id')}", "name": name,
                    "basic": f"{props.get('osm_key')}={props.get('osm_value')}",
                    "conf": None, "addr": props.get("street"), "lat": lat, "lon": lon, "dist": dist}
    return None


def build_curated(con, key, items):
    label, _, wide = AREAS[key]
    result, report = [], []
    for item in items:
        match = photon_lookup(item, wide)
        source = "OSM (Photon)"
        if match is None:
            match = find_curated(con, key, item)
            source = "Overture"
        if match is None:
            report.append(f"| {item['name']} | **KHÔNG TÌM THẤY** | | | |")
            continue
        provider = "OVERTURE" if source == "Overture" else "OSM"
        result.append({"id": match["id"], "provider": provider, "name": item["name"], "type": "ATTRACTION",
                       "lat": match["lat"], "lon": match["lon"],
                       "address": full_address(match.get("addr"), label),
                       "categories": ["source=" + provider.lower(), "curated=true",
                                      match.get("basic") if provider == "OSM" else f"overture={match.get('basic')}"]})
        link = f"https://www.google.com/maps?q={match['lat']:.6f},{match['lon']:.6f}"
        conf = "-" if match["conf"] is None else f"{match['conf']:.2f}"
        flag = " ⚠" if match["dist"] > min(1500, item.get("max_m", 1500)) else ""
        report.append(f"| {item['name']} | {source}: {match['name'][:50]} | {match['dist']:.0f} m{flag} "
                      f"| {conf} | [xem]({link}) |")
    return result, report


def sql_str(value, limit):
    if value is None:
        return "NULL"
    value = str(value)[:limit]
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def write_sql(key, rows):
    label = AREAS[key][0]
    path = os.path.join(OUT, f"places-{key}.sql")
    # Cú pháp alias (MySQL 8.0.19+) thay cho VALUES(col) đã lỗi thời: MySQL 9 báo warning cho mỗi lệnh nếu dùng VALUES()
    keep_if_linked = lambda col: f"{col} = IF(places.partner_business_id IS NULL, new.{col}, places.{col})"
    update = ", ".join(keep_if_linked(c) for c in
                       ["name", "address", "destination", "place_type", "latitude", "longitude", "categories", "fetched_at"])
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"-- Địa điểm {label}: Overture Maps Places {RELEASE} (CDLA-Permissive-2.0, © Overture Maps Foundation)\n")
        f.write("-- và điểm tham quan chọn tay. Sinh bởi database/seed-overture/build_seed.py, chạy lại được nhiều lần.\n")
        f.write("SET NAMES utf8mb4;\n")
        for start in range(0, len(rows), 400):
            chunk = rows[start:start + 400]
            f.write("INSERT INTO places (provider, provider_place_id, name, address, destination, place_type, "
                    "latitude, longitude, categories, currency, fetched_at) VALUES\n")
            values = []
            for r in chunk:
                values.append("(" + ", ".join([
                    sql_str(r["provider"], 30), sql_str(r["id"], 255), sql_str(r["name"], 255),
                    sql_str(r["address"], 500), sql_str(label, 100), sql_str(r["type"], 40),
                    f"{r['lat']:.7f}", f"{r['lon']:.7f}",
                    sql_str(json.dumps(r["categories"], ensure_ascii=False), 2000),
                    "'VND'", f"'{RELEASE_DATE}'"]) + ")")
            f.write(",\n".join(values))
            f.write(f"\nAS new ON DUPLICATE KEY UPDATE {update};\n")
    return path


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    refresh = "--refresh" in sys.argv
    keys = args or list(AREAS)
    curated_all = json.load(open(os.path.join(HERE, "curated-attractions.json"), encoding="utf-8"))
    os.makedirs(OUT, exist_ok=True)
    con = connect()
    seed_points = partner_seed_points()
    report = [f"# Điểm tham quan chọn tay (Overture {RELEASE})", "",
              "Kiểm tra nhanh: bấm [xem] để mở Google Maps tại tọa độ đã chọn. ⚠ = lệch hơn 1,5 km so với vị trí gợi ý, nên xem kỹ.", ""]
    summary = []
    for key in keys:
        label = AREAS[key][0]
        print(f"== {label}", flush=True)
        load_area(con, key, refresh)
        auto, dropped = build_auto(con, key, seed_points)
        curated, lines = build_curated(con, key, curated_all.get(key, []))
        # Điểm tham quan chọn tay trùng id với dòng tự động (hiếm) -> giữ bản chọn tay
        curated_ids = {(c["provider"], c["id"]) for c in curated}
        rows = curated + [r for r in auto if (r["provider"], r["id"]) not in curated_ids]
        write_sql(key, rows)
        counts = {t: sum(1 for r in auto if r["type"] == t) for t in CATEGORY_MAP}
        summary.append(f"| {label} | {counts['ACCOMMODATION']} | {counts['RESTAURANT']} | {counts['CAFE']} "
                       f"| {len(curated)}/{len(curated_all.get(key, []))} | {len(rows)} |")
        print(f"   {counts} tham quan {len(curated)}/{len(curated_all.get(key, []))}, bỏ {dropped}", flush=True)
        report += [f"## {label}", "", "| Điểm | Khớp với | Lệch so với vị trí gợi ý | Tin cậy | Bản đồ |",
                   "|---|---|---|---|---|"] + lines + [""]
    if not args:  # chạy đủ 10 điểm đến: gộp thành một file để import một lần
        with open(os.path.join(OUT, "places-all.sql"), "w", encoding="utf-8", newline="\n") as f:
            for key in AREAS:
                f.write(open(os.path.join(OUT, f"places-{key}.sql"), encoding="utf-8").read())
    header = ["| Điểm đến | Lưu trú | Ăn uống | Cà phê | Tham quan | Tổng dòng |", "|---|---|---|---|---|---|"]
    with open(os.path.join(OUT, "curated-report.md"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(report[:4] + header + summary + [""] + report[4:]) + "\n")
    print("\n".join(header + summary))


if __name__ == "__main__":
    main()

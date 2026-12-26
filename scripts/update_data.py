#!/usr/bin/env python3
import argparse
import csv
import datetime
import hashlib
import io
import json
import math
import re
import struct
import sys
import time
import urllib.error
import urllib.request
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CURATED = ROOT / "data" / "curated"
ATLAS = ROOT / "data" / "atlas"
CENSUS = "https://www2.census.gov"
POPEST = CENSUS + "/programs-surveys/popest/datasets/2020-{year}"
GAZETTEER = CENSUS + "/geo/docs/maps-data/data/gazetteer/{year}_Gazetteer/{year}_Gaz_{kind}_national.zip"
SHAPES = CENSUS + "/geo/tiger/GENZ{year}/shp/cb_{year}_us_state_5m.zip"
OLDEST_VINTAGE = 2025
SQ_METERS_PER_SQ_MILE = 2_589_988.110336
OUTLINE_SIZE = 1000
OUTLINE_TOLERANCE = 2.2
SMALLEST_RING_SHARE = 0.0015

JURISDICTION_COLUMNS = [
    "code", "name", "kind", "nickname", "region", "division", "electoral_votes", "admission_order", "admission_date",
    "population", "population_2020", "land_sqmi", "water_sqmi", "lat", "lon", "capital_id", "largest_city_id", "city_count",
]
CITY_COLUMNS = ["id", "state", "name", "population", "population_2020", "land_sqmi", "water_sqmi", "lat", "lon"]

ATLAS_FILES = ["jurisdictions.csv", "cities.csv", "outlines.json", "sources.json"]

NAME_OVERRIDES = {
    "Anaconda-Deer Lodge County": "Anaconda",
    "Athens-Clarke County": "Athens",
    "Augusta-Richmond County": "Augusta",
    "Boise City": "Boise",
    "Butte-Silver Bow": "Butte",
    "El Paso de Robles (Paso Robles)": "Paso Robles",
    "Hartsville/Trousdale County": "Hartsville",
    "Islamorada, Village of Islands": "Islamorada",
    "Lexington-Fayette": "Lexington",
    "Louisville/Jefferson County": "Louisville",
    "Lynchburg, Moore County": "Lynchburg",
    "Macon-Bibb County": "Macon",
    "Nashville-Davidson": "Nashville",
    "San Buenaventura (Ventura)": "Ventura",
    "Urban Honolulu": "Honolulu",
}
TYPE_SUFFIX = re.compile(
    r" (city and borough|metropolitan government|metro government|consolidated government|unified government|urban county"
    r"|municipality|borough|village|town|city|corporation|CDP)$"
)


class DataError(Exception):
    pass


class Source:
    def __init__(self, name, url, vintage, content):
        self.name = name
        self.url = url
        self.vintage = str(vintage)
        self.content = content

    def record(self):
        return {
            "name": self.name,
            "url": self.url,
            "vintage": self.vintage,
            "sha256": hashlib.sha256(self.content).hexdigest() if self.content else None,
        }


def download(url):
    request = urllib.request.Request(url, headers={"User-Agent": "state-quiz-data-updater"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=120) as response:
                content = response.read()
                return None if content.lstrip()[:5].lower() in (b"<html", b"<!doc") else content
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return None
            failure = error
        except (urllib.error.URLError, TimeoutError, ConnectionError) as error:
            failure = error
        time.sleep(2 ** attempt * 3)
    raise DataError(f"Could not download {url}: {failure}")


def newest(name, template):
    for year in range(datetime.date.today().year, OLDEST_VINTAGE - 1, -1):
        url = template.replace("{year}", str(year))
        content = download(url)
        if content is not None:
            print(f"{name}: {url}")
            return Source(name, url, year, content)
    raise DataError(f"No published vintage found for {name}")


def decode(content):
    try:
        return content.decode("utf-8-sig")
    except UnicodeDecodeError:
        return content.decode("latin-1")


def gazetteer_rows(content):
    with zipfile.ZipFile(io.BytesIO(content)) as archive:
        name = next(n for n in archive.namelist() if n.lower().endswith(".txt"))
        text = decode(archive.read(name))
    delimiter = "|" if "|" in text.split("\n", 1)[0] else "\t"
    for row in csv.DictReader(io.StringIO(text), delimiter=delimiter):
        yield {key.strip(): value.strip() for key, value in row.items() if key and value is not None}


def gazetteer(source):
    return {
        row["GEOID"]: {
            "land_sqmi": float(row["ALAND_SQMI"]),
            "water_sqmi": float(row["AWATER_SQMI"]),
            "lat": float(row["INTPTLAT"]),
            "lon": float(row["INTPTLONG"]),
        }
        for row in gazetteer_rows(source.content)
    }


def split_name(full_name):
    base = full_name.replace(" (balance)", "").strip()
    match = TYPE_SUFFIX.search(base)
    kind = match.group(1) if match else ""
    name = base[: match.start()] if match else base
    return NAME_OVERRIDES.get(name, name), kind


def estimate_columns(row):
    latest = max(key for key in row if re.fullmatch(r"POPESTIMATE\d{4}", key))
    return latest, "ESTIMATESBASE2020"


def state_populations(source):
    result = {}
    for row in csv.DictReader(io.StringIO(decode(source.content))):
        if row["SUMLEV"] == "040":
            latest, base = estimate_columns(row)
            result[row["STATE"].zfill(2)] = (int(row[latest]), int(row[base]))
    return result


def city_records(source, places, states):
    records = []
    missing = 0
    for row in csv.DictReader(io.StringIO(decode(source.content))):
        if row["SUMLEV"] != "162":
            continue
        latest, base = estimate_columns(row)
        population = int(row[latest])
        geoid = row["STATE"].zfill(2) + row["PLACE"].zfill(5)
        location = places.get(geoid)
        if population <= 0:
            continue
        if location is None or location["land_sqmi"] <= 0:
            missing += 1
            continue
        name, kind = split_name(row["NAME"])
        if row["STATE"].zfill(2) == "25":
            name = name.removesuffix(" Town")
        records.append({
            "id": geoid,
            "state": states[geoid[:2]]["code"],
            "name": name,
            "kind": kind,
            "population": population,
            "population_2020": int(row[base]),
            **location,
        })
    if missing > len(records) * 0.01:
        raise DataError(f"{missing} cities have no gazetteer entry")
    return records


def municipio_records(source, counties):
    history = defaultdict(dict)
    names = {}
    for row in csv.DictReader(io.StringIO(decode(source.content))):
        geoid = "72" + row["MUNICIPIO"].zfill(3)
        names[geoid] = row["NAME"].removesuffix(" Municipio")
        history[geoid][int(row["YEAR"])] = int(row["POPESTIMATE"])
    return [
        {
            "id": geoid,
            "state": "PR",
            "name": names[geoid],
            "kind": "",
            "population": years[max(years)],
            "population_2020": years[min(years)],
            **counties[geoid],
        }
        for geoid, years in history.items()
    ]


def curated_rows(name):
    with open(CURATED / name, encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file))


def island_records():
    for row in curated_rows("island_areas.csv"):
        yield {
            "id": row["id"],
            "state": row["state"],
            "name": row["name"],
            "kind": "",
            "population": int(row["population"]),
            "population_2020": "",
            "land_sqmi": int(row["land_sqm"]) / SQ_METERS_PER_SQ_MILE,
            "water_sqmi": int(row["water_sqm"]) / SQ_METERS_PER_SQ_MILE,
            "lat": float(row["lat"]),
            "lon": float(row["lon"]),
        }


def separate_namesakes(cities):
    counts = Counter((city["state"], city["name"]) for city in cities)
    for city in cities:
        if counts[(city["state"], city["name"])] > 1 and city["kind"]:
            city["name"] = f"{city['name']} {city['kind']}"


def build_jurisdictions(curated, populations, areas, islands, cities):
    by_state = defaultdict(list)
    for city in cities:
        by_state[city["state"]].append(city)
    result = []
    for row in curated:
        fips, code = row["fips"], row["code"]
        own = by_state[code]
        capital = [city for city in own if city["name"] == row["capital"]]
        if len(capital) != 1:
            raise DataError(f"Expected one city named {row['capital']} in {code}, found {len(capital)}")
        record = {column: row.get(column, "") for column in JURISDICTION_COLUMNS}
        if fips in populations:
            record["population"], record["population_2020"] = populations[fips]
            record.update(areas[fips])
        else:
            island = islands[fips]
            record.update({key: island[key] for key in ("population", "population_2020", "land_sqmi", "water_sqmi", "lat", "lon")})
        record["capital_id"] = capital[0]["id"]
        if row["kind"] == "State":
            record["largest_city_id"] = max(own, key=lambda city: city["population"])["id"]
            record["city_count"] = sum(1 for city in own if city["kind"] != "CDP")
        result.append(record)
    return result


def parse_dbf(content):
    count, header, size = struct.unpack("<IHH", content[4:12])
    fields = []
    offset = 32
    while content[offset] != 0x0D:
        name = content[offset:offset + 11].split(b"\0")[0].decode("ascii")
        fields.append((name, content[offset + 16]))
        offset += 32
    for index in range(count):
        position = header + index * size + 1
        record = {}
        for name, length in fields:
            record[name] = content[position:position + length].decode("utf-8", "replace").strip()
            position += length
        yield record


def parse_shp(content):
    offset = 100
    while offset < len(content):
        length = struct.unpack(">i", content[offset + 4:offset + 8])[0] * 2
        body = content[offset + 8:offset + 8 + length]
        offset += 8 + length
        parts, points = struct.unpack("<ii", body[36:44])
        starts = list(struct.unpack(f"<{parts}i", body[44:44 + 4 * parts])) + [points]
        values = struct.unpack(f"<{points * 2}d", body[44 + 4 * parts:44 + 4 * parts + 16 * points])
        pairs = list(zip(values[::2], values[1::2]))
        yield [pairs[a:b] for a, b in zip(starts, starts[1:])]


def ring_area(ring):
    return sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(ring, ring[1:])) / 2


def simplify(points, tolerance):
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        first, last = stack.pop()
        ax, ay = points[first]
        bx, by = points[last]
        length = math.hypot(bx - ax, by - ay)
        farthest, distance = None, tolerance
        for index in range(first + 1, last):
            px, py = points[index]
            gap = abs((bx - ax) * (ay - py) - (ax - px) * (by - ay)) / length if length else math.hypot(px - ax, py - ay)
            if gap > distance:
                farthest, distance = index, gap
        if farthest is not None:
            keep[farthest] = True
            stack += [(first, farthest), (farthest, last)]
    return [point for point, kept in zip(points, keep) if kept]


def build_outline(rings):
    crosses = any(x < -90 for ring in rings for x, _ in ring) and any(x > 90 for ring in rings for x, _ in ring)
    if crosses:
        rings = [[(x - 360 if x > 0 else x, y) for x, y in ring] for ring in rings]
    largest = max(abs(ring_area(ring)) for ring in rings)
    rings = [ring for ring in rings if abs(ring_area(ring)) >= largest * SMALLEST_RING_SHARE]
    west = min(x for ring in rings for x, _ in ring)
    east = max(x for ring in rings for x, _ in ring)
    south = min(y for ring in rings for _, y in ring)
    north = max(y for ring in rings for _, y in ring)
    squeeze = math.cos(math.radians((north + south) / 2))
    scale = OUTLINE_SIZE / max((east - west) * squeeze, north - south)
    lon_scale = scale * squeeze
    result = []
    for ring in rings:
        projected = [((x - west) * lon_scale, (north - y) * scale) for x, y in ring]
        rounded = [(round(x), round(y)) for x, y in simplify(projected, OUTLINE_TOLERANCE)[:-1]]
        if len(set(rounded)) < 3:
            continue
        flat, previous = [], (0, 0)
        for point in rounded:
            flat += [point[0] - previous[0], point[1] - previous[1]]
            previous = point
        result.append(flat)
    return {
        "width": round((east - west) * lon_scale),
        "height": round((north - south) * scale),
        "west": round(west, 5),
        "north": round(north, 5),
        "lonScale": round(lon_scale, 5),
        "latScale": round(scale, 5),
        "rings": result,
    }


def build_outlines(source, codes):
    with zipfile.ZipFile(io.BytesIO(source.content)) as archive:
        members = {Path(name).suffix: archive.read(name) for name in archive.namelist() if Path(name).suffix in (".shp", ".dbf")}
    shapes = zip(parse_dbf(members[".dbf"]), parse_shp(members[".shp"]))
    return {record["STUSPS"]: build_outline(rings) for record, rings in sorted(shapes, key=lambda item: item[0]["STUSPS"]) if record["STUSPS"] in codes}


def tidy(record):
    result = dict(record)
    for key in ("land_sqmi", "water_sqmi"):
        result[key] = f"{result[key]:.3f}"
    for key in ("lat", "lon"):
        result[key] = f"{result[key]:.5f}"
    return result


def csv_text(columns, records):
    out = io.StringIO()
    writer = csv.DictWriter(out, columns, extrasaction="ignore", lineterminator="\n")
    writer.writeheader()
    writer.writerows(records)
    return out.getvalue()


def json_text(value):
    return json.dumps(value, ensure_ascii=False, indent=2) + "\n"


def outlines_text(outlines):
    lines = [f'"{code}": {json.dumps(outline, separators=(",", ":"))}' for code, outline in outlines.items()]
    return "{\n" + ",\n".join(lines) + "\n}\n"


def require(condition, message):
    if not condition:
        raise DataError(message)


def validate(files, previous=None):
    def rows(name, columns):
        lines = files[name].splitlines()
        require(lines[0].split(",") == columns, f"{name} has unexpected columns")
        require('"' not in files[name], f"{name} has a value that needs quoting")
        parsed = [dict(zip(columns, line.split(","))) for line in lines[1:]]
        require(all(line.count(",") == len(columns) - 1 for line in lines), f"{name} has a malformed row")
        return parsed

    jurisdictions = rows("jurisdictions.csv", JURISDICTION_COLUMNS)
    cities = rows("cities.csv", CITY_COLUMNS)
    by_id = {city["id"]: city for city in cities}
    codes = {row["code"] for row in jurisdictions}
    kinds = Counter(row["kind"] for row in jurisdictions)

    require(kinds == {"State": 50, "District": 1, "Territory": 5}, f"Unexpected jurisdictions: {dict(kinds)}")
    require(len(codes) == 56 and len(by_id) == len(cities), "Ids are not unique")
    require(18_000 <= len(cities) <= 22_000, f"Unexpected number of cities: {len(cities)}")
    require(sum(int(row["electoral_votes"] or 0) for row in jurisdictions) == 538, "Electoral votes do not add up to 538")
    orders = sorted(int(row["admission_order"]) for row in jurisdictions if row["admission_order"])
    require(orders == list(range(1, 51)), "Admission order is incomplete")
    total = sum(int(row["population"]) for row in jurisdictions if row["kind"] != "Territory")
    require(300_000_000 < total < 420_000_000, f"Implausible national population: {total}")

    for row in jurisdictions + cities:
        where = f"{row['name']} ({row.get('state') or row['code']})"
        require(int(row["population"]) > 0 and float(row["land_sqmi"]) >= 0 <= float(row["water_sqmi"]), f"Bad number for {where}")
        require(-15 < float(row["lat"]) < 72 and -180 <= float(row["lon"]) <= 180, f"Bad location for {where}")
    for city in cities:
        require(city["state"] in codes and city["name"], f"Bad city {city['id']}")
    for row in jurisdictions:
        require(by_id.get(row["capital_id"], {}).get("state") == row["code"], f"{row['code']} has no capital")
        largest = row["largest_city_id"]
        require(bool(largest) == (row["kind"] == "State") and (not largest or by_id[largest]["state"] == row["code"]), f"{row['code']} has a bad largest city")

    outlines = json.loads(files["outlines.json"])
    require(set(outlines) == codes, f"Outlines missing for {sorted(codes - set(outlines))}")
    require(all(outline["rings"] for outline in outlines.values()), "An outline is empty")
    require(len(json.loads(files["sources.json"])["sources"]) >= 8, "Sources are incomplete")

    if previous:
        vintages = {source["name"]: source["vintage"] for source in json.loads(previous["sources.json"])["sources"]}
        for source in json.loads(files["sources.json"])["sources"]:
            require(source["vintage"] >= vintages.get(source["name"], ""), f"{source['name']} went back to {source['vintage']}")
        before = {row["code"]: int(row["population"]) for row in csv.DictReader(io.StringIO(previous["jurisdictions.csv"]))}
        for row in jurisdictions:
            change = abs(int(row["population"]) - before[row["code"]]) / before[row["code"]]
            require(change < 0.10, f"Population of {row['code']} moved by {change:.0%}")


def build():
    curated = curated_rows("jurisdictions.csv")
    by_fips = {row["fips"]: row for row in curated}
    state_source = newest("State population estimates", POPEST + "/state/totals/NST-EST{year}-ALLDATA.csv")
    city_source = newest("City and town population estimates", POPEST + "/cities/totals/sub-est{year}.csv")
    state_areas = newest("State areas and coordinates", GAZETTEER.replace("{kind}", "state"))
    place_areas = newest("Place areas and coordinates", GAZETTEER.replace("{kind}", "place"))
    municipio_source = newest("Puerto Rico municipio estimates", POPEST + "/puerto-rico/asrh/cc-est{year}-agesex-72.csv")
    county_areas = newest("Municipio areas and coordinates", GAZETTEER.replace("{kind}", "counties"))
    shape_source = newest("Cartographic boundaries", SHAPES)

    islands = list(island_records())
    cities = city_records(city_source, gazetteer(place_areas), by_fips)
    cities += municipio_records(municipio_source, gazetteer(county_areas))
    cities += [row for row in islands if row["name"]]
    separate_namesakes(cities)
    cities.sort(key=lambda city: (-city["population"], city["id"]))
    jurisdictions = build_jurisdictions(
        curated, state_populations(state_source), gazetteer(state_areas),
        {row["id"]: row for row in islands if not row["name"]}, cities,
    )
    island_source = Source(
        "2020 Island Areas Censuses",
        "https://tigerweb.geo.census.gov/tigerwebmain/Files/acs25/tigerweb_acs25_state_2020_tab20_us.html",
        2020,
        None,
    )
    sources = [state_source, city_source, state_areas, place_areas, municipio_source, county_areas, shape_source, island_source]
    return {
        "jurisdictions.csv": csv_text(JURISDICTION_COLUMNS, map(tidy, jurisdictions)),
        "cities.csv": csv_text(CITY_COLUMNS, map(tidy, cities)),
        "outlines.json": outlines_text(build_outlines(shape_source, {row["code"] for row in curated})),
        "sources.json": json_text({
            "checked": datetime.datetime.now(datetime.timezone.utc).date().isoformat(),
            "sources": [source.record() for source in sources],
        }),
    }


def read_atlas():
    return {name: (ATLAS / name).read_text(encoding="utf-8") for name in ATLAS_FILES}


def same_data(files, before):
    def content(atlas):
        return {**atlas, "sources.json": json.loads(atlas["sources.json"])["sources"]}

    return before is not None and content(files) == content(before)


def main():
    parser = argparse.ArgumentParser(description="Refresh data/atlas from U.S. Census Bureau bulk files.")
    parser.add_argument("--check", action="store_true", help="validate the files in data/atlas without downloading anything")
    arguments = parser.parse_args()
    try:
        if arguments.check:
            validate(read_atlas())
        else:
            files = build()
            before = read_atlas() if ATLAS.exists() else None
            validate(files, before)
            if same_data(files, before):
                print("data/atlas is already up to date")
                return 0
            ATLAS.mkdir(parents=True, exist_ok=True)
            for name, text in files.items():
                (ATLAS / name).write_text(text, encoding="utf-8")
    except DataError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    print("data/atlas is valid")
    return 0


if __name__ == "__main__":
    sys.exit(main())

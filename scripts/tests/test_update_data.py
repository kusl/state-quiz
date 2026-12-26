import json
import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import update_data


class NamesTest(unittest.TestCase):
    def test_strips_legal_types_but_keeps_names(self):
        cases = {
            "New York city": "New York",
            "Oklahoma City city": "Oklahoma City",
            "Carson City": "Carson City",
            "Princeton": "Princeton",
            "Juneau city and borough": "Juneau",
            "Indianapolis city (balance)": "Indianapolis",
            "Nashville-Davidson metropolitan government (balance)": "Nashville",
            "Louisville/Jefferson County metro government (balance)": "Louisville",
            "Lynchburg, Moore County metropolitan government": "Lynchburg",
            "Urban Honolulu CDP": "Honolulu",
        }
        for full, short in cases.items():
            self.assertEqual(short, update_data.split_name(full)[0])

    def test_separates_namesakes_in_one_state(self):
        cities = [
            {"state": "PA", "name": "Liberty", "kind": "borough"},
            {"state": "PA", "name": "Liberty", "kind": "township"},
            {"state": "TX", "name": "Liberty", "kind": "city"},
        ]
        update_data.separate_namesakes(cities)
        self.assertEqual(["Liberty borough", "Liberty township", "Liberty"], [city["name"] for city in cities])


class OutlineTest(unittest.TestCase):
    def test_crossing_the_date_line_stays_in_one_piece(self):
        west = [(-179.0, 51.0), (-170.0, 51.0), (-170.0, 60.0), (-179.0, 60.0), (-179.0, 51.0)]
        east = [(175.0, 51.0), (179.0, 51.0), (179.0, 55.0), (175.0, 55.0), (175.0, 51.0)]
        outline = update_data.build_outline([west, east])
        self.assertEqual(-185.0, outline["west"])
        self.assertEqual(2, len(outline["rings"]))

    def test_simplify_drops_points_on_a_line(self):
        self.assertEqual([(0, 0), (10, 0)], update_data.simplify([(0, 0), (4, 0.1), (10, 0)], 1))


class DownloadTest(unittest.TestCase):
    def test_falls_back_to_the_newest_published_vintage(self):
        def download(url):
            return b"data" if "2025" in url else None

        with mock.patch.object(update_data, "download", download), mock.patch("builtins.print"):
            source = update_data.newest("Test", "https://example.org/{year}.csv")
        self.assertEqual("2025", source.vintage)

    def test_an_html_page_is_not_a_data_file(self):
        response = mock.MagicMock()
        response.__enter__.return_value.read.return_value = b"<html><head><title>Request Rejected</title>"
        with mock.patch("urllib.request.urlopen", return_value=response):
            self.assertIsNone(update_data.download("https://example.org/missing.csv"))


class ValidateTest(unittest.TestCase):
    def setUp(self):
        self.files = update_data.read_atlas()

    def test_accepts_the_shipped_data(self):
        update_data.validate(self.files, self.files)

    def rejects(self, previous=None, **changes):
        files = {**self.files, **{name.replace("_", "."): text for name, text in changes.items()}}
        with self.assertRaises(update_data.DataError):
            update_data.validate(files, previous)

    def test_rejects_missing_cities(self):
        self.rejects(cities_csv="\n".join(self.files["cities.csv"].splitlines()[:100]) + "\n")

    def test_rejects_a_missing_state(self):
        lines = self.files["jurisdictions.csv"].splitlines()
        self.rejects(jurisdictions_csv="\n".join(lines[:5] + lines[6:]) + "\n")

    def test_rejects_an_older_vintage(self):
        sources = json.loads(self.files["sources.json"])
        sources["sources"][0]["vintage"] = "2020"
        self.rejects(previous=self.files, sources_json=json.dumps(sources))

    def test_a_new_check_date_alone_is_not_new_data(self):
        sources = json.loads(self.files["sources.json"])
        checked_later = {**self.files, "sources.json": json.dumps({**sources, "checked": "2099-01-01"})}
        self.assertTrue(update_data.same_data(checked_later, self.files))
        sources["sources"][0]["sha256"] = "changed"
        self.assertFalse(update_data.same_data({**self.files, "sources.json": json.dumps(sources)}, self.files))
        self.assertFalse(update_data.same_data(self.files, None))


if __name__ == "__main__":
    unittest.main()

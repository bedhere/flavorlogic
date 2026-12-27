"""Build the read-only SR Legacy reference from USDA's official bulk download.

Usage: py scripts/data/build-food-catalog.py [path/to/archive.zip]
USDA Agricultural Research Service, FoodData Central, SR Legacy (April 2018).
https://fdc.nal.usda.gov/download-datasets/ · CC0 1.0
"""
import csv
import hashlib
import io
import sys
import urllib.request
import zipfile
from decimal import Decimal
from pathlib import Path

URL = 'https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip'
SHA256 = 'b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0'
FIELDS = {'1008':'kcal', '1003':'proteinG', '1004':'fatG', '1005':'carbsG',
          '2000':'sugarsG', '1079':'fiberG', '1093':'sodiumMg'}
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'backend/src/main/resources/food/sr-legacy.tsv'

def build(raw):
    if hashlib.sha256(raw).hexdigest() != SHA256:
        raise ValueError("USDA archive changed. Review its version, units and field mapping before replacing.")
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        def records(table):
            info = next(n for n in archive.namelist() if n.endswith('/'+table+'.csv'))
            with archive.open(info) as handle:
                yield from csv.DictReader(io.TextIOWrapper(handle, encoding='utf-8-sig'))
        units = {r['id']:r['unit_name'] for r in records('nutrient')}
        assert {i:units[i] for i in FIELDS} == {i:{'1008':'KCAL','1093':'MG'}.get(i,'G') for i in FIELDS}
        rows = {r['fdc_id']:{'name':' '.join(r['description'].split())} for r in records('food')}
        for r in records('food_nutrient'):
            key = FIELDS.get(r['nutrient_id'])
            if not key or not r['amount']:
                continue
            row = rows[r['fdc_id']]
            value = Decimal(r['amount'])
            if key in row or not value.is_finite() or value < 0:
                raise ValueError(r['fdc_id'] + ': unexpected value for ' + key)
            row[key] = r['amount']
    assert len(rows) == 7793 and rows['169655']['name'] == 'Sugars, granulated'
    output = ['\t'.join(['fdcId','name',*FIELDS.values()])]
    for fdc, row in sorted(rows.items()):
        output.append('\t'.join([fdc,row['name'],*(row.get(k,'-') for k in FIELDS.values())]))
    OUT.parent.mkdir(exist_ok=True,parents=True)
    OUT.write_bytes(('\n'.join(output)+'\n').encode('utf-8'))
    print('USDA SR Legacy', len(rows), 'foods.', {k:sum(k in r for r in rows.values()) for k in FIELDS.values()})

if __name__ == '__main__':
    if len(sys.argv)>1:
        build(Path(sys.argv[1]).read_bytes())
    else:
        with urllib.request.urlopen(URL,timeout=90) as remote:
            build(remote.read(10_000_000))

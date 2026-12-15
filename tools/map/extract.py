"""Convert an OSM PBF to a stream of selected vector features. No OSM user metadata."""
import collections
import os
import pickle
import sys
import time
import osmium as osm

pbf, out = sys.argv[1:]
stats = collections.Counter()
start = time.monotonic()
factory = osm.geom.WKBFactory()
roads = dict(motorway=9, trunk=9, primary=8, secondary=7, tertiary=6,
             residential=5, living_street=5, unclassified=5, pedestrian=5,
             footway=4, path=4, cycleway=4, steps=4, service=4)
where = {'city': 20, 'town': 20, 'suburb': 21, 'village': 21, 'neighbourhood': 22,
         'quarter': 22, 'hamlet': 22, 'locality': 22, 'island': 22}
def store(layer, geometry, label='', address=''):
    if not geometry:
        return
    stats[layer] += 1
    pickle.dump((layer, geometry, label or '', address or ''), stream, protocol=4)

def district(t):
    return t.get('addr:street') or t.get('addr:place')

def building(t):
    return t.get('building') not in (None, 'no')

class Extract(osm.SimpleHandler):
    def node(self, n):
        if not n.tags:
            return
        t=n.tags
        name=t.get('name:ru') or t.get('name')
        layer = where.get(t.get('place'))
        if t.get('railway') == 'station' and (t.get('station') == 'subway' or t.get('subway') == 'yes'):
            layer=23
        elif t.get('historic') in ('monument', 'memorial') and name and len(name) < 52:
            layer=24
        if layer and name:
            store(layer, (n.location.lon,n.location.lat), name)
        number = t.get('addr:housenumber')
        if number and district(t):
            store(25, (n.location.lon,n.location.lat), number, district(t))

    def way(self,w):
        t=w.tags
        if not t or len(w.nodes)<2:
            return
        if t.get('natural') == 'coastline':
            layer=11
        elif t.get('waterway') in ('stream','canal','river') and not t.get('tunnel'):
            layer=10
        else:
            h=t.get('highway')
            if h is None or t.get('area')=='yes' or t.get('tunnel')=='yes':
                return
            layer=roads.get(h.replace('_link',''))
            if layer is None:
                return
            if layer==4 and (t.get('footway') in ('sidewalk','crossing') or t.get('service') in ('parking_aisle','driveway') or t.get('access')=='private'):
                return
            if h.endswith('_link'):
                layer=6
        try:
            geom=bytes.fromhex(factory.create_linestring(w))
        except (RuntimeError,osm.InvalidLocationError):
            return
        store(layer,geom,t.get('name:ru') or t.get('name'))

    def area(self,a):
        t=a.tags
        num=street=''
        if building(t):
            layer=3
            num=t.get('addr:housenumber')
            if num:
                street=district(t)
        elif t.get('natural') in ('water','bay') or t.get('waterway')=='riverbank' or t.get('landuse') in ('reservoir','basin'):
            layer=1
        elif t.get('leisure') in ('garden','park','nature_reserve') or t.get('landuse') in ('forest','grass','meadow','recreation_ground','cemetery') or t.get('natural') in ('wood','grassland','scrub'):
            layer=0
        elif t.get('landuse') in ('residential','industrial','commercial','retail'):
            layer=2
        else:
            return
        try:
            geom=bytes.fromhex(factory.create_multipolygon(a))
        except (RuntimeError,osm.InvalidLocationError):
            return
        store(layer,geom,num if layer==3 else t.get('name'),street)
        if layer==3 and stats[3]%50000==0:
            print(round(time.monotonic()-start),stats,flush=True)

with open(out, 'wb') as stream:
    Extract().apply_file(pbf,locations=True,idx='sparse_mem_array')
print(round(time.monotonic()-start),stats,os.path.getsize(out))

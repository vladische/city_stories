"""Pack features produced by extract.py into a seekable three-level offline map."""
import collections
import gzip
import itertools
import math
import pickle
import re
import struct
import sys
import time
from pathlib import Path
import numpy as np
import shapely as sh
from shapely.ops import polygonize, linemerge
from shapely.geometry import LineString, Point, Polygon

S = 400/.01962
N = math.asinh(math.tan(math.radians(59.94143)))
SIDES = (4096,1024,256)
t0 = time.monotonic()

def xy(coord):
    lon,lat = coord
    return (lon-30.29931)*S, math.degrees(N-math.asinh(math.tan(math.radians(lat))))*S

def project(coords):
    coords[:,0]=(coords[:,0]-30.29931)*S
    coords[:,1]=np.degrees(N-np.arcsinh(np.tan(np.radians(coords[:,1]))))*S
    return coords

def read(path):
    with open(path,'rb') as f:
        while True:
            try: yield pickle.load(f)
            except EOFError: return

def put(buf, v):
    while v>=128:
        buf.append((v&127)|128)
        v >>= 7
    buf.append(v)

def delta(buf,v):
    put(buf,(v<<1) ^ (v>>31))

tiles=collections.defaultdict(bytearray)
coast=[]
best={}
labels=set()

def tile(level,x,y):
    side=SIDES[level]
    return (level,math.floor(x/side),math.floor(y/side))

def anchor(level,layer,x,y,name,angle=0):
    if not name or len(name)>46:
        return
    if layer in range(5,11):
        name=re.sub(r'^улица (.+)$',r'ул. \1',name)
        name=name.replace(' проспект',' пр.').replace('набережная','наб.').replace(' переулок',' пер.')
    key=tile(level,x,y)
    side=SIDES[level]
    if layer < 20:
        unique=(level,name,round(x*2/side),round(y*2/side))
        if unique in labels:
            return
        labels.add(unique)
    data=tiles[key]
    data.append(layer+32)
    data.extend(struct.pack('>HHb',round((x-key[1]*side)*8),round((y-key[2]*side)*8),round(angle)))
    b=name.encode()
    put(data,len(b))
    data.extend(b)

def remember(name,kind,x,y,weight,number=''):
    name=name.strip()
    if not name or len(name)>80 or len(number)>22:
        return
    key=(name,kind,number,round(x/600),round(y/600)) if number else (name,kind) 
    if key not in best or weight > best[key][0]:
        best[key]=(weight,round(x*8),round(y*8))

def parts(g):
    if g.is_empty:
        return
    if g.geom_type=='Polygon':
        yield g.exterior
        yield from g.interiors
    elif g.geom_type in ('LineString','LinearRing'):
        yield g
    elif g.geom_type.startswith('Multi') or g.geom_type=='GeometryCollection':
        for item in g.geoms:
            yield from parts(item)

def emit(key,layer,shape):
    data=tiles[key]
    side=SIDES[key[0]]
    scale=(1,3,8)[key[0]]
    ox=side*key[1]
    oy=side*key[2]
    for ring in parts(shape):
        points=[]
        for x,y in ring.coords:
            p=(round((x-ox)*scale),round((y-oy)*scale))
            if not points or p!=points[-1]:
                points.append(p)
        if layer<=3 and len(points)>1 and points[0]==points[-1]:
            points.pop()
        if len(points)<(3 if layer<=3 else 2):
            continue
        data.append(layer)
        put(data,len(points))
        px=py=0
        for x,y in points:
            delta(data,x-px)
            delta(data,y-py)
            px,py=x,y

def draw(level,layer,geom):
    side=SIDES[level]
    x0,y0,x1,y1=geom.bounds
    a,b,c,d=[math.floor(i/side) for i in (x0,y0,x1,y1)]
    # Most features lie in one tile. Copy small crossing features, clip wide ones.
    if a==c and b==d:
        emit((level,a,b),layer,geom)
        return
    for i in range(a,c+1):
        for j in range(b,d+1):
            box=(i*side-.4,j*side-.4,(i+1)*side+.4,(j+1)*side+.4)
            piece=sh.clip_by_rect(geom,*box)
            if not piece.is_empty:
                emit((level,i,j),layer,piece)

def vector(layer,geom,name='',address=''):
    if layer==11:
        coast.append(geom)
        return
    area=layer<=3
    length=geom.length
    size=geom.area if area else 0
    if area and geom.is_empty:
        return
    if layer==3:
        if name:
            x,y=geom.centroid.coords[0]
            if address:
                remember(address,25,x,y,size,name)
            if len(name)<=10:
                anchor(2,25,x,y,name)
        if size<4:
            return
    elif layer==0 and name and size>2000:
        x,y=geom.centroid.coords[0]
        remember(name,26,x,y,size)
        for level in (1,2):
            if size > (80000 if level==1 else 6000):
                anchor(level,26,x,y,name)
    elif not area and name and 5<=layer<=9:
        p=geom.interpolate(.5, normalized=True)
        x,y=p.coords[0]
        remember(name,27,x,y,length)
        for level,span in ((1,160),(2,40)):
            if length<span*.35 or (level==1 and layer<6):
                continue
            count=max(1,int(length/(span*4)))
            for step in range(count):
                pos=(step+.5)*length/count
                x,y=geom.interpolate(pos).coords[0]
                ax,ay=geom.interpolate(max(0,pos-span/2)).coords[0]
                bx,by=geom.interpolate(min(length,pos+span/2)).coords[0]
                angle=(math.degrees(math.atan2(by-ay,bx-ax))+90)%180-90
                anchor(level,layer,x,y,name,angle)
    for level in (0,1,2):
        if area:
            if layer==3 and level!=2: continue
            if layer==2 and level==2: continue
            if size<((1800 if layer==1 else 9000),110,1)[level]: continue
        elif layer<(7,5,4)[level] or (layer==4 and length<10):
            continue
        if layer==10 and level==0: continue
        simplified=sh.simplify(geom,(9,1.8,.35)[level],preserve_topology=False)
        if not simplified.is_empty:
            draw(level,layer,simplified)

def point(layer,xy_pair,name,address):
    x,y=xy(xy_pair)
    if not (-19000<x<11000 and -15000<y<15000): return
    if layer==25:
        remember(address,25,x,y,1,name)
    else:
        remember(name,layer,x,y,1)
    for level in (0,1,2):
        if level==0 and layer not in (20,21): continue
        if level==1 and layer in (24,25): continue
        anchor(level,layer,x,y,name)

def process(path):
    records=read(path)
    count=0
    while True:
        batch=list(itertools.islice(records,12000))
        if not batch: break
        shapes=[]
        tags=[]
        for layer,raw,name,address in batch:
            if layer>=20:
                point(layer,raw,name,address)
            else:
                shapes.append(raw)
                tags.append((layer,name,address))
        if shapes:
            geoms=sh.transform(sh.from_wkb(shapes),project)
            bounds=sh.bounds(geoms)
            for ((layer,name,address),geom,(left,top,right,bottom)) in zip(tags,geoms,bounds):
                if left < -24000 or top < -20000 or right > 18000 or bottom > 20000: continue
                if right < -19000 or left > 11000 or bottom < -15000 or top > 15000: continue
                vector(layer,geom,name,address)
        count+=len(batch)
        if count%60000==0:
            print(round(time.monotonic()-t0),count,len(best),len(tiles),flush=True)
    print("features",count,"coastlines",len(coast),flush=True)

def gulf():
    # The Gulf of Finland is west of the open mainland coastline. Islands are holes.
    curves=list(linemerge(coast).geoms)
    mainland=max((l for l in curves if not l.is_ring),key=lambda l:l.length)
    pts=list(mainland.coords)
    if pts[0][1] > pts[-1][1]:
        pts.reverse()
    pts.extend([(-19000, pts[-1][1]), (-19000, pts[0][1])])
    sea=Polygon(pts).buffer(0)
    islands=[Polygon(l).buffer(0) for l in curves if l.is_ring]
    sea=sea.difference(sh.union_all(islands))
    vector(1,sea)

def write(directory):
    offset=0
    index=[]
    blocks=[]
    for (level,x,y),buf in sorted(tiles.items()):
        if not buf: continue
        data=gzip.compress(buf,compresslevel=6,mtime=0)
        index.append(struct.pack(">BhhII",level,x,y,offset,len(data)))
        offset+=len(data)
        blocks.append(data)
    with (directory/"spb.city").open("wb") as target:
        target.write(b"SPB1"+struct.pack(">I",len(index)))
        target.writelines(index)
        target.writelines(blocks)
    with gzip.open(directory/"places.idx","wt",encoding="utf-8") as file:
        for key,(weight,x,y) in sorted(best.items()):
            name,kind=key[:2]
            suffix=key[2] if kind==25 else ''
            display=(name+' '+suffix).strip().replace('\t',' ').replace('\n',' ')
            if kind==27 and weight<3: continue
            print(kind,x,y,display,sep='\t',file=file)
    print("tiles",len(index),"bytes",offset,"places",len(best),"seconds",round(time.monotonic()-t0))
    print(sorted(k[0] for k in best if k[1]==20))

if __name__=="__main__":
    process(sys.argv[1])
    gulf()
    write(Path(sys.argv[2]))

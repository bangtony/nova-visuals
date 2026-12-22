"""One-time bake: python tools/pack_knives.py <kerambit_karambit_csgo.glb>.
Requires NumPy. The resulting assets ship with the mod, no runtime file paths.
"""
import json
import struct
import sys
from math import cos, sin, tau
from pathlib import Path

import numpy as np

out = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/nova_visuals/knives'
out.mkdir(parents=True, exist_ok=True)


def save(name, parts):
    vertices, indices = [], []
    offset = 0
    for v, i in parts:
        assert v.shape[1] == 13 and np.isfinite(v).all() and i.max() < len(v)
        vertices.append(v)
        indices.append(i.flatten() + offset)
        offset += len(v)
    v = np.concatenate(vertices).astype('<f4')
    i = np.concatenate(indices).astype('<u4')
    with (out / (name + '.mesh')).open('wb') as file:
        file.write(struct.pack('<II', len(v), len(i)))
        v.tofile(file)
        i.tofile(file)
    print(name, len(v), 'vertices,', len(i)//3, 'triangles')


def karambit(path):
    src = Path(path).read_bytes()
    magic, version, size, length, kind = struct.unpack_from('<4sIII4s', src)
    assert (magic, version, size, kind) == (b'glTF', 2, len(src), b'JSON')
    doc = json.loads(src[20:20+length])
    data = memoryview(src)[28+length:]

    def view(n):
        v = doc['bufferViews'][n]
        start = v.get('byteOffset', 0)
        return data[start:start+v['byteLength']]

    def read(n):
        a = doc['accessors'][n]
        dim = dict(SCALAR=1, VEC2=2, VEC3=3, VEC4=4)[a['type']]
        dtype = {5125: '<u4', 5126: '<f4'}[a['componentType']]
        return np.frombuffer(view(a['bufferView']), dtype, a['count']*dim,
                             a.get('byteOffset', 0)).reshape(-1, dim)

    # The two root transforms cancel. Convert X,Z,-Y into the preview's
    # right/up/front basis, preserving the source tangents and handedness.
    parts = []
    for mesh in doc['meshes']:
        p, = mesh['primitives']
        a = p['attributes']
        def rotate(key):
            return read(a[key])[:, [0, 2, 1]] * [1, 1, -1]
        v = np.column_stack((rotate('POSITION'), rotate('NORMAL'), rotate('TANGENT'),
                             read(a['TANGENT'])[:, 3], read(a['TEXCOORD_0']),
                             np.full(len(read(a['POSITION'])), p['material'])))
        parts.append((v, read(p['indices'])))
    save('karambit', parts)
    for i, image in enumerate(doc['images']):
        suffix = 'jpg' if image['mimeType'] == 'image/jpeg' else 'png'
        (out / f'map{i}.{suffix}').write_bytes(view(image['bufferView']))
    info = doc['asset']['extras']
    (out / 'CREDITS.txt').write_text('\n'.join(info[k] for k in ('title', 'author', 'source', 'license'))
        + '\nAdapted for Nova Visuals with a new coordinate basis, material shader and animation.\n',
        encoding='utf-8')


# Two original faceted meshes. Rings run along X, all dimensions in mm.
def knife(name, tanto):
    vertices, indices = [], []

    def face(points, mat):
        xyz = np.asarray(points, float) * .001
        n = np.cross(xyz[1]-xyz[0], xyz[2]-xyz[0])
        if np.linalg.norm(n) < 1e-12:
            return
        n /= np.linalg.norm(n)
        t = xyz[1]-xyz[0]
        t /= np.linalg.norm(t)
        idx = len(vertices)
        for p in xyz:
            vertices.append([*p, *n, *t, 1., p[0], p[1], mat])
        for j in range(1, len(points)-1):
            indices.extend([idx, idx+j, idx+j+1])

    def join(rings, materials):
        for a, b in zip(rings, rings[1:]):
            for j in range(len(a)):
                k = (j+1) % len(a)
                face([a[j], a[k], b[k], b[j]], materials[j % len(materials)])

    def turned(profile, mat, sides=28):
        rings = [[(x, h*cos(tau*i/sides), r*sin(tau*i/sides))
                  for i in range(sides)] for x, h, r in profile]
        join(rings, [mat])
        face(rings[0][::-1], mat)
        face(rings[-1], mat)

    if tanto:
        cross = [(0, 0), (.055, -1.1), (.64, -2.4), (.96, -2.1), (1, 0),
                 (.96, 2.1), (.64, 2.4), (.055, 1.1)]
        rings = [[(x, y+t*h, z*r) for t, z in cross] for x, y, h, r in
                 [(-173, 17, .12, .01), (-141, -10, 26, .92), (-95, -13, 28, 1), (-46, -14, 28, 1)]]
        join(rings, [6, 5, 5, 3, 3, 5, 5, 6])
        turned([(-54, 15, 4), (-52, 15, 6), (-48, 15, 7)], 3, 12)
        turned([(-48, 19, 9), (-46, 22, 12), (-43, 22, 12), (-41, 18, 9)], 5)
    else:
        rings = [[(x, y*h, z*r) for y, z in [(0,-1), (1,0), (0,1), (-1,0)]]
                 for x, h, r in [(-186, .06, .03), (-151, 9, 3.4), (-61, 12, 4), (-48, 9, 5)]]
        join(rings, [2, 2, 6, 6])
        for s in [-1, 1]:
            face([(-165,0,2.15*s), (-64,1.25,3.81*s), (-52,0,5.1*s), (-64,-1.25,3.81*s)], 2)
        turned([(-52, 10, 5), (-47, 28, 6), (-43, 29, 8), (-40, 11, 9)], 6, 8)

    metal = 3 if tanto else 2
    turned([(-42, 13, 9), (-36, 12, 8), (44, 12, 8), (54, 10, 8)], 4)
    for i in range(13):
        x = -37 + i*6.5
        turned([(x, 12, 8), (x+1, 13.2, 9), (x+5, 13.2, 9), (x+6, 12, 8)],
               metal if i in (0, 12) else 4)
    turned([(45, 12, 9), (49, 14, 10), (56, 13, 9), (61, 6, 6)], metal, 12)
    save(name, [(np.asarray(vertices), np.asarray(indices))])


if __name__ == '__main__':
    karambit(sys.argv[1])
    knife('tanto', True)
    knife('stiletto', False)

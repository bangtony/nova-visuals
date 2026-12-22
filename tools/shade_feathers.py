"""Adds soft shadows and the direction of the feathers to wings/feathers.png.

python tools/shade_feathers.py

Red stays as it is: the four painted tones. Green becomes the light that reaches a pixel in the pose of rest: grooves between the
feathers and the shadow of the layers above are darker. Blue becomes the direction of the feather, half a turn from 0 to 255.
The places of the sheets are read from shaders/core/wings.vsh.
"""
import pathlib, re
import numpy as np
from PIL import Image

ASSETS = pathlib.Path(__file__).parent.parent / "src/main/resources/assets/nova_visuals"
FILE = ASSETS / "wings/feathers.png"
shader = (ASSETS / "shaders/core/wings.vsh").read_text(encoding="utf-8")
def table(name):
    body = re.search(name + r"\[6\]=\w+\[\]\((.*?)\);", shader, re.S)[1]
    values = [float(v) for v in re.findall(r"-?\d*\.?\d+", re.sub(r"vec\d", "", body))]
    return np.array(values).reshape(6, -1)
CORNER, RIGHT, UP, RECT, UNDER = (table(n) for n in ("CORNER", "RIGHT", "UP", "RECT", "UNDER"))

def blur(a, sigma):
    n = int(np.ceil(sigma * 3))
    k = np.exp(-.5 * (np.arange(-n, n + 1) / sigma) ** 2)
    k /= k.sum()
    for axis in (0, 1):
        a = np.apply_along_axis(lambda row: np.convolve(np.pad(row, n), k, "valid"), axis, a)
    return a

image = np.array(Image.open(FILE).convert("RGBA"))
tone, solid = image[..., 0] / 255., image[..., 3] > 127
light, way = np.ones(tone.shape), np.zeros(tone.shape)

# ---- All sheets on one wall, as seen from behind: which of them is in front, and how far.
STEP = .15
X, Y = np.meshgrid(np.arange(-4, 28, STEP), np.arange(0, 42, STEP))
layers = []
for i in range(6):
    x, y, w, h = RECT[i].astype(int)
    flat = np.array([RIGHT[i][:2], UP[i][:2]]).T
    st = np.linalg.solve(flat, np.stack([X.ravel() - CORNER[i][0], Y.ravel() - CORNER[i][1]]))
    s, t = st.reshape(2, *X.shape)
    inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
    px = np.clip((x + s * w).astype(int), x, x + w - 1)
    py = np.clip((y + (1 - t) * h).astype(int), y, y + h - 1)
    layers.append((inside & solid[py, px], CORNER[i][2] + RIGHT[i][2] * s + UP[i][2] * t - UNDER[i]))

for i in range(6):
    x, y, w, h = RECT[i].astype(int)
    part = np.s_[y:y + h, x:x + w]
    m = solid[part].astype(float)
    a = tone[part] * m
    # The grooves are the dark tones next to bright ones.
    around = blur(a, 1.6) / np.maximum(blur(m, 1.6), 1e-6)
    groove = np.clip(.62 - around, 0, 1) / .62
    # The light comes from above and from outside, so a layer darkens what lies under its lower edge.
    cover = np.zeros(X.shape)
    for j in range(6):
        if j == i: continue
        mask, depth = layers[j]
        for lift, strength in ((.6, .5), (1.5, .5)):
            rows, columns = int(lift / STEP), int(.4 * lift / STEP)
            shifted = np.roll(np.roll(mask & (depth > layers[i][1] + .15), -rows, 0), -columns, 1)
            cover = np.maximum(cover, 0) + strength * blur(shifted.astype(float), .55 / STEP) / 1.
    s, t = np.meshgrid((np.arange(w) + .5) / w, 1 - (np.arange(h) + .5) / h)
    place = CORNER[i] + s[..., None] * RIGHT[i] + t[..., None] * UP[i]
    row = np.clip((place[..., 1] / STEP).astype(int), 0, X.shape[0] - 1)
    column = np.clip(((place[..., 0] + 4) / STEP).astype(int), 0, X.shape[1] - 1)
    shadow = np.clip(cover[row, column], 0, 1)
    light[part] = (1 - .62 * groove) * (1 - .60 * shadow)
    # Feathers run along the direction in which the tones change least.
    gx, gy = np.gradient(np.where(m > 0, a, around))[::-1]
    gy = -gy
    keep = m * blur(m, 1) ** 2
    xx, yy, xy = (blur(v * keep, 2.6) for v in (gx * gx, gy * gy, gx * gy))
    along = .5 * np.arctan2(2 * xy, xx - yy) + np.pi / 2
    way[part] = np.mod(along, np.pi) / np.pi

image[..., 1] = np.where(solid, np.clip(np.round(light * 255), 0, 255), 0)
image[..., 2] = np.where(solid, np.clip(np.round(way * 255), 0, 255), 0)
Image.fromarray(image).save(FILE, optimize=True)
print("light", light[solid].min().round(2), light[solid].mean().round(2), light[solid].max().round(2))

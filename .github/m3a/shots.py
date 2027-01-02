"""VERIFICATION ONLY (never merged). Compares two screenshot folders pixel by pixel and prints, for review where artifacts
cannot be downloaded: a summary, contact sheets of the second folder, and every differing pair with its difference.
usage: python3 shots.py <A dir> <B dir> <label>"""
import base64, io, os, sys
from PIL import Image, ImageChops

a_dir, b_dir, label = sys.argv[1:4]
names = sorted(set(os.listdir(a_dir)) | set(os.listdir(b_dir)))
same, content, status_only, missing = [], [], [], []
for n in names:
    pa, pb = os.path.join(a_dir, n), os.path.join(b_dir, n)
    if not (os.path.exists(pa) and os.path.exists(pb)):
        missing.append(n); continue
    ia, ib = Image.open(pa).convert('RGB'), Image.open(pb).convert('RGB')
    if ia.size != ib.size:
        content.append((n, f'size {ia.size} vs {ib.size}')); continue
    diff = ImageChops.difference(ia, ib).convert('L')
    box = diff.getbbox()
    if box is None: same.append(n); continue
    # Rows with any differing pixel: the status bar (top 150 px) and the gesture handle (bottom 48 px) are System UI,
    # which demo mode does not fully freeze; anything else is the app's content.
    w, h = diff.size
    px = diff.load()
    rows = {y for y in range(box[1], box[3]) if any(px[x, y] for x in range(box[0], box[2]))}
    if all(y < 150 or y >= h - 48 for y in rows): status_only.append((n, box))
    else:
        inner = diff.crop((0, 150, w, h - 48))
        hist = inner.histogram()
        changed = sum(hist[1:]); peak = max(i for i, c in enumerate(hist) if c)
        mean = sum(i * c for i, c in enumerate(hist)) / max(1, inner.width * inner.height)
        content.append((n, f'{box}; outside the system bars: {changed} px differ, largest difference {peak}/255, mean {mean:.3f}'))
print(f'SHOTS {label}: {len(names)} files; identical {len(same)}; system bars only {len(status_only)}; content differs {len(content)}; missing {missing}')
for n, box in status_only: print(f'SHOTS {label} system-bars-only {n} {box}')
for n, box in content: print(f'SHOTS {label} CONTENT-DIFFERS {n} {box}')

def emit(tag, img, quality=80):
    buf = io.BytesIO(); img.save(buf, 'JPEG', quality=quality)
    print(f'BEGIN-IMAGE {tag}'); print(base64.b64encode(buf.getvalue()).decode()); print('END-IMAGE')

# Contact sheets of B: 10 per sheet (5 x 2), each at 1/5 scale, with its name.
from PIL import ImageDraw
files = [n for n in names if os.path.exists(os.path.join(b_dir, n))]
for s in range(0, len(files), 10):
    chunk = files[s:s + 10]
    thumbs = [Image.open(os.path.join(b_dir, n)).convert('RGB') for n in chunk]
    w, h = 216, 480
    sheet = Image.new('RGB', (5 * w, 2 * (h + 18)), 'white'); d = ImageDraw.Draw(sheet)
    for i, (n, t) in enumerate(zip(chunk, thumbs)):
        t.thumbnail((w, h)); x, y = (i % 5) * w, (i // 5) * (h + 18)
        sheet.paste(t, (x, y + 18)); d.text((x + 2, y + 2), n[:34], fill='black')
    emit(f'{label}-sheet-{s // 10 + 1:02d}.jpg', sheet, 70)
for n, box in content[:40]:
    ia, ib = Image.open(os.path.join(a_dir, n)).convert('RGB'), Image.open(os.path.join(b_dir, n)).convert('RGB')
    if ia.size != ib.size: continue
    diff = ImageChops.difference(ia, ib).point(lambda v: 255 if v else 0)
    trio = Image.new('RGB', (ia.width * 3 // 2, ia.height // 2), 'white')
    for i, im in enumerate((ia, ib, diff)): trio.paste(im.resize((ia.width // 2, ia.height // 2)), (i * ia.width // 2, 0))
    emit(f'{label}-diff-{n}.jpg', trio, 75)

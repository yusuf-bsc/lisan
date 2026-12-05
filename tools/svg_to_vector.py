"""design/assets SVG (paths only) -> Android vector drawables in shared composeResources/drawable.

Handles the exports' subset: <path d fill stroke stroke-width stroke-linecap/linejoin transform=matrix(...)>,
where matrix is translate + rotation. Gradient ("dengan-halo") variants are skipped; halos are drawn in Compose.
    tools/.venv/Scripts/python tools/svg_to_vector.py
"""
import glob, math, os, re
from xml.sax.saxutils import quoteattr

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'design', 'assets')
OUT = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'drawable')


def color(c):
    if c in (None, 'none'):
        return None
    if c == 'currentColor':
        return '#FFFFFFFF'  # tinted at use site
    return '#FF' + c[1:].upper() if len(c) == 7 else c


def convert(path):
    s = open(path, encoding='utf-8').read()
    s = re.sub(r'<metadata>.*?</metadata>', '', s, flags=re.S)
    if '<radialGradient' in s or '<clipPath' in s:
        return None
    w, h = re.search(r'viewBox="0 0 ([\d.]+) ([\d.]+)"', s).groups()
    out = [f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{w}dp" '
           f'android:height="{h}dp" android:viewportWidth="{w}" android:viewportHeight="{h}">']
    for el in re.findall(r'<path\b[^>]*/?>', s):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', el))
        attrs = [f'android:pathData={quoteattr(a["d"])}']
        if color(a.get('fill')):
            attrs.append(f'android:fillColor="{color(a["fill"])}"')
        if color(a.get('stroke')):
            attrs += [f'android:strokeColor="{color(a["stroke"])}"', f'android:strokeWidth="{a.get("stroke-width", "1")}"',
                      f'android:strokeLineCap="{a.get("stroke-linecap", "butt")}"',
                      f'android:strokeLineJoin="{a.get("stroke-linejoin", "miter")}"']
        p = '<path ' + ' '.join(attrs) + '/>'
        m = re.match(r'matrix\(([^)]*)\)', a.get('transform', ''))
        if m:
            ma, mb, mc, md, me, mf = map(float, m.group(1).split())
            assert abs(ma - md) < 1e-4 and abs(mb + mc) < 1e-4, f'{path}: only rotation+translate supported'
            rot = math.degrees(math.atan2(mb, ma))
            p = f'<group android:rotation="{rot:.4f}" android:translateX="{me}" android:translateY="{mf}">{p}</group>'
        out.append('  ' + p)
    out.append('</vector>')
    return '\n'.join(out) + '\n'


os.makedirs(OUT, exist_ok=True)
for f in sorted(glob.glob(os.path.join(SRC, '*', '*.svg'))):
    name = os.path.basename(f)[:-4].replace('-', '_')
    xml = convert(f)
    if xml:
        open(os.path.join(OUT, name + '.xml'), 'w', encoding='utf-8').write(xml)
        print('ok', name)

"""design/assets SVG (paths only) -> Android vector drawables in shared composeResources/drawable.

Handles the exports' subset: <path d fill stroke stroke-width stroke-linecap/linejoin transform=matrix(...)>,
where matrix is translate + rotation. Gradient ("dengan-halo") variants are skipped; halos are drawn in Compose.
The app icon layers (assets/ikon/ic_launcher_*.svg: <g translate scale>, <path fill-rule=evenodd>, <circle>, <rect>)
go to androidApp res/drawable as 108 dp adaptive-icon layers, keeping fill-rule evenodd as fillType="evenOdd"
(design/HANDOFF.md "Ikon aplikasi": otherwise the window arch under the dome fills in).
    tools/.venv/Scripts/python tools/svg_to_vector.py
"""
import glob, math, os, re
from xml.sax.saxutils import quoteattr

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'design', 'assets')
OUT = os.path.join(ROOT, 'shared', 'src', 'commonMain', 'composeResources', 'drawable')
RES = os.path.join(ROOT, 'androidApp', 'src', 'main', 'res', 'drawable')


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


def launcher(path):
    """An adaptive-icon layer: 108 dp over the SVG's 432 viewport."""
    s = re.sub(r'<metadata>.*?</metadata>', '', open(path, encoding='utf-8').read(), flags=re.S)
    w, h = re.search(r'viewBox="0 0 ([\d.]+) ([\d.]+)"', s).groups()
    out = [f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" '
           f'android:height="108dp" android:viewportWidth="{w}" android:viewportHeight="{h}">']
    g = re.search(r'<g transform="translate\(([-\d.]+) ([-\d.]+)\) scale\(([\d.]+)\)">', s)
    if g:
        out.append(f'  <group android:translateX="{g.group(1)}" android:translateY="{g.group(2)}" '
                   f'android:scaleX="{g.group(3)}" android:scaleY="{g.group(3)}">')
    for el in re.findall(r'<(?:path|circle|rect)\s[^>]*>', s):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', el))
        if el.startswith('<circle'):
            cx, cy, r = (float(a[k]) for k in ('cx', 'cy', 'r'))
            d = f'M{cx - r},{cy}a{r},{r} 0 1,0 {2 * r},0a{r},{r} 0 1,0 {-2 * r},0Z'
        elif el.startswith('<rect'):
            d = f'M0,0h{a["width"]}v{a["height"]}h-{a["width"]}Z'
        else:
            d = a['d']
        attrs = [f'android:pathData={quoteattr(d)}', f'android:fillColor="{color(a["fill"])}"']
        if a.get('fill-rule') == 'evenodd':
            attrs.append('android:fillType="evenOdd"')
        out.append(('    ' if g else '  ') + '<path ' + ' '.join(attrs) + '/>')
    if g:
        out.append('  </group>')
    out.append('</vector>')
    return '\n'.join(out) + '\n'


os.makedirs(OUT, exist_ok=True)
os.makedirs(RES, exist_ok=True)
for f in sorted(glob.glob(os.path.join(SRC, 'ikon', 'ic_launcher_*.svg'))):
    name = os.path.basename(f)[:-4]
    open(os.path.join(RES, name + '.xml'), 'w', encoding='utf-8').write(launcher(f))
    print('ok', name, '(launcher)')
for f in sorted(glob.glob(os.path.join(SRC, '*', '*.svg'))):
    name = os.path.basename(f)[:-4].replace('-', '_')
    if name.startswith('ic_launcher') or os.path.basename(os.path.dirname(f)) in ('masjid', 'langit'):
        continue  # app icon layers above; the old sky/mosque art is no longer used (design/HANDOFF.md)
    xml = convert(f)
    if xml:
        open(os.path.join(OUT, name + '.xml'), 'w', encoding='utf-8').write(xml)
        print('ok', name)

#!/usr/bin/env python3
"""Draws the UML class diagrams in docs/diagrams/classes from the compiled backend, so they cannot disagree with the code.
Needs: ./scripts/test.sh static (or any Maven build), javap and Graphviz.   Usage: python3 scripts/class-diagrams.py"""
import html, json, re, subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'docs/diagrams/classes'
MODULES = ['common', 'gateway', 'identity', 'account', 'submission', 'intelligence', 'trust', 'protection']
HEAD = {'class': ('#0a5bd3', '#ffffff'), 'record': ('#e0edfd', '#0c1c36'), 'interface': ('#ffc247', '#0c1c36'), 'enum': ('#d9f1e7', '#0c1c36'), 'abstract': ('#0a3f8f', '#ffffff'), 'annotation': ('#ffedc8', '#0c1c36')}
RECORD_NOISE = {'toString', 'hashCode', 'equals'}


def simple(name):
    return re.sub(r'(?:[a-z_][\w]*\.)+', '', name).replace('$', '.')


def short(type_):
    s = re.sub(r'(?:[\w$]+\.)*([\w$]+)', lambda m: m.group(1).split('$')[-1], type_)
    return s.replace(', ', ',').replace(',', ', ')


def split(args):
    out, depth, cur = [], 0, ''
    for c in args:
        depth += c == '<'
        depth -= c == '>'
        if c == ',' and not depth:
            out.append(cur.strip())
            cur = ''
        else:
            cur += c
    return [a for a in out + [cur.strip()] if a]


def load(module):
    # scripts/test.sh compiles a copy, which is always as recent as the last test run.
    copy = ROOT / '.test-work/backend' / module / 'target/classes'
    base = copy if copy.exists() else ROOT / 'backend' / module / 'target/classes'
    files = sorted(str(f) for f in base.rglob('*.class') if not re.search(r'\$\d', f.name) and 'module-info' not in f.name)
    text = subprocess.run(['javap', '-p', *files], capture_output=True, text=True, check=True).stdout
    types = []
    for block in re.findall(r'^Compiled from.*?^}', text, re.S | re.M):
        lines = block.split('\n')[1:-1]
        m = re.match(r'(.*?)(@?interface|class) ([\w.$]+)(?:<.*?>(?= |$))?(.*) \{$', lines[0])
        mods, word, name, rest = m.groups()
        parents = re.search(r'extends (.*?)(?: implements|$)', rest)
        impl = re.search(r'implements (.*)$', rest)
        ext = split(parents.group(1)) if parents else []
        kind = 'interface' if word == 'interface' else 'record' if 'java.lang.Record' in ext else 'enum' if any(e.startswith('java.lang.Enum') for e in ext) else 'abstract' if 'abstract' in mods else 'class'
        if kind == 'interface' and any('Annotation' in e for e in ext):
            kind = 'annotation'
        t = dict(module=module, name=name, kind=kind, ext=[e for e in ext if e.startswith('ma.fiq') or kind not in ('record', 'enum', 'annotation')], impl=split(impl.group(1)) if impl else [], fields=[], methods=[], uses=set(), values=[])
        for line in lines[1:]:
            line = line.strip().rstrip(';')
            if not line or line.startswith('static {') or 'lambda$' in line or '$VALUES' in line or '$SwitchMap' in line or 'access$' in line:
                continue
            static, vis = ' static ' in f' {line} ', '+' if line.startswith('public') else '-' if line.startswith('private') else '#' if line.startswith('protected') else '~'
            body = re.sub(r'\b(public|private|protected|static|final|abstract|transient|volatile|synchronized|native|default)\b ?', '', re.sub(r' throws .*$', '', line)).strip()
            if '(' in body:
                head, args = body[:body.index('(')], body[body.index('(') + 1:body.rindex(')')]
                head = re.sub(r'^<.*?> (?=\S+ )', '', head)
                parts = head.rsplit(' ', 1)
                method = parts[-1]
                if len(parts) == 1:
                    t['uses'].update(re.findall(r'ma\.fiq[\w.$]+', args))
                    continue
                if vis == '-' or (kind == 'enum' and method in ('values', 'valueOf', '$values')) or (kind == 'record' and method in RECORD_NOISE) or method.startswith('$'):
                    continue
                t['uses'].update(re.findall(r'ma\.fiq[\w.$]+', body))
                if kind == 'record' and not args and any(f[1] == method for f in t['fields']):
                    continue
                t['methods'].append((vis, method, [short(a) for a in split(args)], short(parts[0]), static))
            else:
                type_, field = body.rsplit(' ', 1)
                if field.startswith(('this$', '$')):
                    continue
                if kind == 'enum' and type_ == name:
                    t['values'].append(field)
                else:
                    t['fields'].append((vis, field, type_, static))
        types.append(t)
    return types


def label(t):
    bg, ink = HEAD[t['kind']]
    e = html.escape
    stereo = {'class': '', 'abstract': '«abstract»'}.get(t['kind'], f"«{t['kind']}»")
    title = f'<FONT COLOR="{ink}"><B>{e(simple(t["name"]).split(".")[-1])}</B></FONT>'
    head = (f'<FONT COLOR="{ink}" POINT-SIZE="9">{stereo}</FONT><BR/>' if stereo else '') + title
    rows = [f'<TR><TD BGCOLOR="{bg}" CELLPADDING="6">{head}</TD></TR>']

    def cell(lines):
        return '<TR><TD ALIGN="LEFT" BALIGN="LEFT" CELLPADDING="5">' + '<BR/>'.join(lines) + '<BR/></TD></TR>'
    if t['values']:
        groups = [', '.join(t['values'][i:i + 3]) for i in range(0, len(t['values']), 3)]
        rows.append(cell([e(g) for g in groups]))
    fields = [f for f in t['fields']]
    if fields:
        rows.append(cell([('<U>%s</U>' if s else '%s') % e(f'{v} {n}: {short(ty)}') for v, n, ty, s in fields]))
    if t['methods']:
        out = []
        for v, n, a, r, s in t['methods']:
            args = ', '.join(a)
            if len(args) > 58:
                args = args[:55].rsplit(',', 1)[0] + ', …'
            out.append(('<U>%s</U>' if s else '%s') % e(f'{v} {n}({args}): {r}'))
        rows.append(cell(out))
    return '<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" COLOR="#9fb2cc" BGCOLOR="#ffffff">' + ''.join(rows) + '</TABLE>>'


def relations(types, known):
    """(from, to, kind, multiplicity); the strongest relation between two types wins."""
    edges = {}
    rank = ['uses', 'has', 'part', 'nested', 'implements', 'extends']

    def add(a, b, kind, many=''):
        if a == b or b not in known:
            return
        old = edges.get((a, b))
        if not old or rank.index(kind) > rank.index(old[0]):
            edges[a, b] = (kind, many)
    for t in types:
        n = t['name']
        for p in t['ext']:
            add(n, re.sub(r'<.*', '', p), 'extends')
        for p in t['impl']:
            add(n, re.sub(r'<.*', '', p), 'implements')
        if '$' in n:
            add(n.rsplit('$', 1)[0], n, 'nested')
        for _, _, ty, _ in t['fields']:
            for ref in re.findall(r'ma\.fiq[\w.$]+', ty):
                add(n, ref, 'part' if t['kind'] == 'record' else 'has', '*' if re.match(r'java\.util\.(List|Set|Map|Collection)', ty) else '0..1' if 'Optional' in ty else '1')
        for ref in t['uses']:
            add(n, ref, 'uses')
    return edges


STYLE = {
    'extends': 'arrowhead=empty,color="#0c1c36",penwidth=1.4',
    'implements': 'arrowhead=empty,style=dashed,color="#0c1c36",penwidth=1.3',
    'nested': 'arrowtail=odot,arrowhead=none,dir=both,color="#9fb2cc"',
    'part': 'arrowtail=diamond,arrowhead=none,dir=both,color="#0a5bd3",penwidth=1.2',
    'has': 'arrowhead=vee,color="#0a5bd3",penwidth=1.2',
    'uses': 'arrowhead=vee,style=dashed,color="#9fb2cc"',
}


def sheet(module, everything):
    types = [t for t in everything.values() if t['module'] == module]
    own = {t['name'] for t in types}
    edges = relations(types, everything)
    containers = {n for n in own if any('$' in o and o.rsplit('$', 1)[0] == n for o in own) and n.split('.')[-1] == 'Dto'}
    edges = {k: v for k, v in edges.items() if not (k[0] in containers or k[1] in containers)}
    # What a class merely mentions is drawn only between services' own working classes; every record mentioned would hide them.
    edges = {k: v for k, v in edges.items() if v[0] != 'uses' or (k[1] in own and everything[k[1]]['kind'] not in ('record', 'enum'))}
    edges = {k: v for k, v in edges.items() if k[1] in own or v[0] != 'uses'}
    linked = {n for e in edges for n in e}
    ident = lambda n: '"' + n + '"'
    g = ['digraph G { graph [rankdir=LR,nodesep=0.28,ranksep=0.9,bgcolor="transparent",fontname="Helvetica",newrank=true,splines=spline] node [shape=plain,fontname="Helvetica",fontsize=10.5] edge [fontname="Helvetica",fontsize=10,fontcolor="#485a77",arrowsize=0.75]']
    packages = {}
    for t in types:
        if t['name'] in containers:
            continue
        packages.setdefault(t['name'].rsplit('.', 1)[0], []).append(t)
        if t['name'] in linked:
            g.append(f'{ident(t["name"])} [label={label(t)}]')
    for n in sorted(linked - own):
        g.append(f'{ident(n)} [shape=box,style="filled,dashed",fillcolor="#ebf1f8",color="#9fb2cc",fontcolor="#485a77",label="{everything[n]["module"]}::{simple(n)}"]')
    for (a, b), (kind, many) in edges.items():
        extra = f',headlabel="{many}"' if many else ''
        g.append(f'{ident(a)} -> {ident(b)} [{STYLE[kind]}{extra}]')
    alone = [t for t in types if t['name'] not in linked and t['name'] not in containers]
    alone.sort(key=lambda t: -(len(t['fields']) + len(t['methods'])))
    g.append('}')
    alone_graph = ['graph G { graph [bgcolor="transparent",pack=14,packmode="array_t6"] node [shape=plain,fontname="Helvetica",fontsize=10.5]'] + [f'{ident(t["name"])} [label={label(t)}]' for t in alone] + ['}']
    return draw('dot', g), draw('osage', alone_graph) if alone else '', len(types), edges


def draw(tool, graph):
    svg = subprocess.run([tool, '-Tsvg'], input='\n'.join(graph), capture_output=True, text=True)
    if svg.returncode:
        raise SystemExit(svg.stderr[:2000])
    out = svg.stdout[svg.stdout.index('<svg'):]
    out = re.sub(r'<title>(.*?)</title>', '', out)
    # Two drawings end up on one page, so their ids must not repeat.
    return re.sub(r' id="[^"]*"', '', out)


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    everything = {t['name']: t for m in MODULES for t in load(m)}
    sheets = []
    for m in MODULES:
        linked, alone, n, edges = sheet(m, everything)
        w1, h1 = map(int, re.search(r'width="(\d+)pt"\s+height="(\d+)pt"', linked).groups())
        w2, h2 = map(int, re.search(r'width="(\d+)pt"\s+height="(\d+)pt"', alone).groups()) if alone else (0, 0)
        place = lambda svg, y: re.sub(r'<svg[^>]*?width="(\d+)pt"\s+height="(\d+)pt"', lambda k: f'<svg x="0" y="{y}" width="{k[1]}" height="{k[2]}"', svg, count=1)
        title = f'<text x="8" y="{h1 + 44}" font-family="Helvetica,Arial,sans-serif" font-size="17" font-weight="700" fill="#0c1c36">Types sans relation directe (requêtes, réponses, démarrage)</text>' if alone else ''
        w, h = max(w1, w2), h1 + (h2 + 70 if alone else 0)
        svg = f'<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 {w} {h}" width="{w}" height="{h}"><rect width="{w}" height="{h}" fill="#f6f9fc"/>{place(linked, 0)}{title}{place(alone, h1 + 60) if alone else ""}</svg>'
        (OUT / f'{m}.svg').write_text(svg)
        kinds = {k: sum(t['kind'] == k for t in everything.values() if t['module'] == m) for k in HEAD}
        sheets.append((m, n, len(edges), kinds, svg))
        print(f'{m:13} {n:3} types {len(edges):3} relations  {w}x{h}')
    viewer = (ROOT / 'scripts/class-diagrams.html').read_text()
    data = json.dumps({m: dict(types=n, relations=e, kinds=k) for m, n, e, k, _ in sheets}, ensure_ascii=False)
    body = '\n'.join(f'<div class="sheet" data-name="{m}" hidden>{svg}</div>' for m, _, _, _, svg in sheets)
    (OUT.parent / 'class-diagram.html').write_text(viewer.replace('/*DATA*/', data).replace('<!--SHEETS-->', body).replace('{{total}}', str(len(everything))))
    print(len(everything), 'types')

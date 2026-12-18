# Usage: python tools/gen_themes.py prototypes/telefoon.html core-theme/src/main/assets/brumi-themes
"""Builds theme packages (themes/*.json, variants/*.json) from the theme data in prototypes/telefoon.html."""
import colorsys
import json
import os
import re
import sys

proto_path, out_dir = sys.argv[1], sys.argv[2]
src = open(proto_path, encoding="utf-8").read()


def obj(s):
    s = s.strip()[1:-1]
    out = {}
    for m in re.finditer(r"""(\w+):(?:'([^']*)'|"([^"]*)"|([\w.#-]+))""", s):
        out[m.group(1)] = next(g for g in m.groups()[1:] if g is not None)
    return out


themes = {}
for m in re.finditer(r"\n (\w+):mk\('([^']+)',(\{[^}]*\}),(\{[^}]*\}),(\{[^}]*\})\)", src):
    themes[m.group(1)] = dict(name=m.group(2), opts=obj(m.group(3)), map=obj(m.group(4)), ui=obj(m.group(5)))
# Three themes only have their map in TH and their panels in CSS classes.
for key, name in [("bord", "Bordspel"), ("bouw", "Bouwsteentjes"), ("strip", "Stripboek")]:
    mm = re.search(r"\n " + key + r":\{n:'[^']+',(?:\w+:\d,)?m:(\{[^}]*\})\}", src)
    css = re.search(r"\.t-" + key + r"\{([^}]*)\}", src).group(1)
    ui = {}
    for v in css.split(";"):
        if v.startswith("--") and ":" in v:
            k, val = v[2:].split(":", 1)
            ui[k] = val
    themes[key] = dict(name=name, opts={}, map=obj(mm.group(1)), ui=ui)

GROUPS = {}
for g, keys in re.findall(r"\['([^']+)',\[([^\]]*)\]\]", src.split("const GROUPS=")[1].split(";")[0]):
    for k in re.findall(r"'(\w+)'", keys):
        GROUPS[k] = g

# "neon" (Neonbuizen) was replaced by the hand-made Retro-pc theme.
SKIP = {"licht", "donker", "nacht", "rpg", "arcade", "cyber", "steam", "neon"}
IDS = {
    "schat": "schatkaart", "mars": "marsrover", "winter": "winterwonderland", "potlood": "potloodschets",
    "krijt": "krijtbord", "borduur": "borduurgaren", "solar": "solarpunk", "bauhaus": "bauhaus", "eink": "e-ink",
    "brutal": "brutalisme", "deco": "art-deco", "noir": "film-noir", "snoep": "snoep", "origami": "origami",
    "klei": "klei", "denim": "denim", "memphis": "memphis", "graffiti": "graffiti", "nouveau": "art-nouveau",
    "kalli": "kalligrafie", "neon": "neonbuizen", "golden": "golden-hour", "spoor": "modelspoorbaan",
    "tattoo": "tattoo", "stoep": "stoepkrijt", "pinball": "pinball", "scrap": "scrapbook", "kerst": "kerst",
    "halloween": "halloween", "lente": "lente", "zomer": "zomer", "herfst": "herfst", "oudnieuw": "oud-en-nieuw",
    "bord": "bordspel", "bouw": "bouwsteentjes", "strip": "stripboek",
}
FONTS = {
    "Inter": "inter", "Bitter": "bitter", "Bungee": "bungee", "Caveat": "caveat", "Chewy": "chewy",
    "Cinzel": "cinzel", "Creepster": "creepster", "DotGothic16": "dotgothic", "Fraunces": "fraunces",
    "Fredoka": "fredoka", "Italiana": "italiana", "Jost": "jost", "Kalam": "kalam", "Limelight": "limelight",
    "Literata": "literata", "Lobster": "lobster", "Nunito": "nunito", "Oswald": "oswald", "Outfit": "outfit",
    "Pacifico": "pacifico", "Quicksand": "quicksand", "Righteous": "righteous", "Rubik": "rubik",
    "Sancreek": "sancreek", "Sniglet": "sniglet", "Luckiest Guy": "luckiest-guy", "Lilita One": "lilita-one",
    "Comic Neue": "comic-neue", "Bangers": "bangers", "Archivo Black": "archivo-black", "Baloo 2": "baloo",
    "Cabin Sketch": "cabin-sketch", "Cormorant Garamond": "cormorant", "Courier Prime": "courier-prime",
    "DM Sans": "dm-sans", "DM Serif Display": "dm-serif", "Gochi Hand": "gochi-hand",
    "IM Fell English": "im-fell", "IM Fell English SC": "im-fell-sc", "Josefin Sans": "josefin",
    "Patrick Hand": "patrick-hand", "Permanent Marker": "permanent-marker", "Playfair Display": "playfair",
    "Roboto Slab": "roboto-slab", "Space Grotesk": "space-grotesk", "Space Mono": "space-mono",
    "Special Elite": "special-elite",
}


def font(css):
    if not css:
        return "inter"
    name = css.split(",")[0].strip().strip("'\"")
    if name not in FONTS:
        raise SystemExit(f"unknown font {name}")
    return FONTS[name]


# ---------------- colours ----------------
def rgb(h):
    h = h.strip().lstrip("#")
    if len(h) == 3:
        h = "".join(c * 2 for c in h)
    return tuple(int(h[i : i + 2], 16) / 255 for i in (0, 2, 4))


def hexc(c):
    return "#" + "".join(f"{round(max(0, min(1, v)) * 255):02X}" for v in c)


def lum(h):
    def ch(v):
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4

    r, g, b = rgb(h)
    return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)


def contrast(a, b):
    la, lb = lum(a), lum(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)


def hls(h):
    return colorsys.rgb_to_hls(*rgb(h))


def from_hls(h, l, s):
    return hexc(colorsys.hls_to_rgb(h, l, s))


def with_l(h, l, smul=1.0):
    hh, _, s = hls(h)
    return from_hls(hh, l, min(1, s * smul))


def mix(a, b, t):
    ra, rb_ = rgb(a), rgb(b)
    return hexc(tuple(x + (y - x) * t for x, y in zip(ra, rb_)))


def ensure(fg, bg, ratio):
    """Moves fg's lightness away from bg until the contrast is reached."""
    if contrast(fg, bg) >= ratio:
        return fg
    hh, l, s = hls(fg)
    up = lum(bg) < 0.3
    for i in range(1, 101):
        nl = min(1, l + i / 100) if up else max(0, l - i / 100)
        c = from_hls(hh, nl, s)
        if contrast(c, bg) >= ratio:
            return c
    return "#FFFFFF" if up else "#000000"


def ink_on(bg):
    return "#FFFFFF" if contrast("#FFFFFF", bg) >= contrast("#111111", bg) else "#111111"


def parse_color(v, default):
    if not v:
        return default
    v = v.strip()
    if v in ("#fff", "#FFF"):
        return "#FFFFFF"
    if v.startswith("#"):
        return hexc(rgb(v))
    m = re.match(r"rgba?\(([\d.]+),([\d.]+),([\d.]+)(?:,([\d.]+))?\)", v.replace(" ", ""))
    if m:
        return hexc(tuple(float(m.group(i)) / 255 for i in (1, 2, 3)))
    return default


def argb(h, alpha):
    return "#" + f"{round(alpha * 255):02X}" + h.lstrip("#")


def px(v, default=0.0):
    if v is None:
        return default
    m = re.match(r"([\d.]+)", str(v))
    return float(m.group(1)) if m else default


# ---------------- surface effects and textures ----------------
def effect(sh):
    if not sh or sh.strip() == "none":
        return {"type": "none"}
    sh = sh.strip()
    if sh.startswith("inset"):
        col = re.findall(r"#[0-9A-Fa-f]{3,6}", sh)
        return {"type": "inset", "color": parse_color(col[0] if col else "#000", "#000000"), "size": 2}
    first = re.split(r",(?![^(]*\))", sh)[0]
    col_m = re.search(r"(#[0-9A-Fa-f]{3,6}|rgba?\([^)]*\))", first)
    col = col_m.group(1) if col_m else "#000000"
    parts = re.sub(r"(#[0-9A-Fa-f]{3,6}|rgba?\([^)]*\))", "", first).split()
    vals = [px(p) if p != "0" else 0.0 for p in parts]
    while len(vals) < 3:
        vals.append(0.0)
    dx, dy, blur = vals[0], vals[1], vals[2]
    alpha = 1.0
    am = re.search(r"rgba\([^)]*,([\d.]+)\)", col)
    if am:
        alpha = float(am.group(1))
    c = parse_color(col, "#000000")
    if blur == 0 and (dx or dy):
        return {"type": "hard", "color": argb(c, alpha), "dx": dx, "dy": dy}
    if dx == 0 and dy == 0 and blur > 0:
        return {"type": "glow", "color": argb(c, max(alpha, 0.5)), "size": min(blur, 12)}
    if dx == 0 and dy == 0 and blur == 0:
        # A ring (art deco): an inset line in the ring's colour.
        cols = re.findall(r"#[0-9A-Fa-f]{3,6}", sh)
        return {"type": "inset", "color": parse_color(cols[-1], "#000000"), "size": 2}
    return {"type": "shadow", "color": argb(c, max(alpha, 0.25)), "size": min(max(blur / 2, 4), 10)}


TEXTURES = {
    "lijn": ("scanlines", "#DCE6F0", 14),
    "aida": ("dots", "#D6CAB2", 8),
    "twill": ("scanlines", "#3A5E95", 6),
    "steen": ("scanlines", "#000000", 10),
    "flock": ("dots", "#82A955", 6),
    "asfalt": ("dots", "#6C6D73", 9),
    "kraft": ("dots", "#B8915F", 10),
    "beton": ("dots", "#A5A59E", 14),
    "dith": ("checker", "#B5B5B0", 2),
    "memphis": ("dots", "#1A1A1A", 20),
}
def texture(tx):
    """A pattern from the prototype ("PAT.aida") as a subtle texture on the panels."""
    if not tx or not tx.startswith("PAT."):
        return None
    kind, col, size = TEXTURES[tx[4:]]
    return {"type": kind, "color": argb(col, 0.18), "size": size}


def shape(r):
    r = px(r)
    return {"type": "straight"} if r == 0 else {"type": "rounded", "size": r}


# ---------------- variants ----------------
REPORT = {
    "flitser": "#D7261E", "file": "#E8590C", "ongeluk": "#7B2CBF", "werk": "#FF7A00", "politie": "#1A4FB5",
    "gevaar": "#F2B705", "traject": "#1A6DE0", "stil": "#0E7C86", "wegdek": "#8B5A2B", "dicht": "#C8102E",
    "pech": "#5A6B7B",
}
MATRIX = {"background": "#0B0B0C", "cell": "#000000", "red": "#E5322B", "white": "#F2F2F2", "frame": "#0B0B0C"}


def day_variant(vid, t):
    m, u = t["map"], t["ui"]
    pn = parse_color(u.get("pn"), "#FFFFFF")
    pn2 = parse_color(u.get("pn2"), mix(pn, "#000000", 0.05))
    ink = parse_color(u.get("pnInk"), ink_on(pn))
    acc = parse_color(u.get("acc"), "#1A6DE0")
    dan = parse_color(u.get("dan"), "#D7261E")
    ok = parse_color(u.get("ok"), "#137A3A")
    warn = parse_color(u.get("warn"), "#FFF4E0")
    land = m["land"]
    colors = {
        "background": land,
        "panel": pn,
        "panelAlt": pn2,
        "onPanel": ink,
        "border": parse_color(u.get("pnB"), mix(ink, pn, 0.8)),
        "accent": acc,
        "onAccent": parse_color(u.get("accInk"), ink_on(acc)),
        "danger": dan,
        "onDanger": ink_on(dan),
        "positive": ok,
        "positiveText": parse_color(u.get("okInk"), ok),
        "warning": warn,
        "onWarning": parse_color(u.get("warnInk"), ink_on(warn)),
        "scrim": "#59000000",
        "onPanelMuted": mix(ink, pn, 0.3),
        "accentDeep": mix(acc, "#000000", 0.18),
        "onAccentMuted": mix(parse_color(u.get("accInk"), ink_on(acc)), acc, 0.15),
        "control": pn,
        "controlBorder": parse_color(u.get("pnB"), mix(ink, pn, 0.8)),
        "warningBorder": mix(parse_color(u.get("warnInk"), ink_on(warn)), warn, 0.5),
        "reportIcon": dan,
        "locateIcon": acc,
        "speedNumber": ink,
    }
    mp = {
        "land": land, "field": m["field"], "park": m["park"], "water": m["water"], "block": m["block"],
        "minorRoad": m["minor"], "majorRoad": m["major"], "motorway": m["mw"], "motorwayEdge": m["mwE"],
        "laneMarking": m["lane"], "median": m["med"], "route": m["route"], "routeAlternative": mix(m["route"], land, 0.5),
        "busy": "#F29A2E", "jam": m["jam"], "vehicle": m["car"], "vehicleInner": m["carIn"], "label": m["label"],
        "tree": m["tree"], "gantry": m["gantry"], "hazard": dan,
    }
    return finish(vid, colors, mp, dark=lum(pn) < 0.2)


def night_variant(vid, day):
    """A dark version of a light theme: surfaces dark, ink light, colours kept but bright enough."""
    c, m = day["colors"], day["map"]

    def dark(h, l=0.1):
        hh, _, s = hls(h)
        return from_hls(hh, l, min(s, 0.45))

    def bright(h, lo=0.55, hi=0.7):
        hh, l, s = hls(h)
        return from_hls(hh, max(lo, min(hi, l)), s)

    def light(h, l=0.86):
        hh, _, s = hls(h)
        return from_hls(hh, l, min(s, 0.35))

    panel = dark(c["panel"], 0.11)
    colors = dict(c)
    colors.update(
        background=dark(c["background"], 0.08),
        panel=panel,
        panelAlt=dark(c["panelAlt"], 0.15),
        onPanel=light(c["onPanel"], 0.9),
        border=dark(c["border"], 0.3) if lum(c["border"]) > 0.05 else "#3A3A40",
        accent=bright(c["accent"]),
        danger=bright(c["danger"], 0.45, 0.6),
        positive=bright(c["positive"]),
        positiveText=bright(c["positiveText"], 0.6, 0.75),
        warning=dark(c["warning"], 0.16),
        onWarning=light(c["onWarning"], 0.82),
        scrim="#99000000",
        onPanelMuted=light(c["onPanelMuted"], 0.72),
        control=dark(c["control"], 0.13),
        controlBorder=dark(c["controlBorder"], 0.3),
        warningBorder=bright(c["warningBorder"], 0.35, 0.45),
        reportIcon=bright(c["reportIcon"]),
        locateIcon=bright(c["locateIcon"], 0.6, 0.75),
        speedNumber=light(c["speedNumber"], 0.9),
    )
    colors["accentDeep"] = mix(colors["accent"], "#000000", 0.25)
    colors["onAccent"] = ink_on(colors["accent"])
    colors["onAccentMuted"] = mix(colors["onAccent"], colors["accent"], 0.15)
    colors["onDanger"] = ink_on(colors["danger"])
    mp = dict(m)
    mp.update(
        land=dark(m["land"], 0.08), field=dark(m["field"], 0.1), park=dark(m["park"], 0.12),
        water=dark(m["water"], 0.14), block=dark(m["block"], 0.13), median=dark(m["median"], 0.12),
        tree=dark(m["tree"], 0.18), minorRoad=dark(m["minorRoad"], 0.22), majorRoad=dark(m["majorRoad"], 0.3),
        motorway=dark(m["motorway"], 0.34), motorwayEdge=dark(m["motorwayEdge"], 0.2),
        laneMarking=light(m["laneMarking"], 0.7), route=bright(m["route"], 0.58, 0.72),
        jam=bright(m["jam"], 0.5, 0.62), vehicle=bright(m["vehicle"], 0.6, 0.8), label=light(m["label"], 0.78),
        gantry=light(m["gantry"], 0.6), hazard=bright(m["hazard"], 0.5, 0.62),
    )
    mp["routeAlternative"] = mix(mp["route"], mp["land"], 0.5)
    mp["vehicleInner"] = ink_on(mp["vehicle"])
    return finish(vid, colors, mp, dark=True)


def finish(vid, c, m, dark):
    # The contrast the app requires (same checks as ThemePackageTest).
    c["onPanel"] = ensure(c["onPanel"], c["panelAlt"], 4.5)
    c["onPanel"] = ensure(c["onPanel"], c["panel"], 4.5)
    c["onPanel"] = ensure(c["onPanel"], c["control"], 4.5)
    c["onPanelMuted"] = ensure(c["onPanelMuted"], c["panel"], 3.2)
    c["speedNumber"] = ensure(c["speedNumber"], c["control"], 3.2)
    c["onAccent"] = ensure(c["onAccent"], c["accent"], 3.2)
    c["onAccentMuted"] = ensure(c["onAccentMuted"], c["accentDeep"], 3.2)
    c["onDanger"] = ensure(c["onDanger"], c["danger"], 3.2)
    c["positiveText"] = ensure(c["positiveText"], c["panel"], 3.2)
    c["onWarning"] = ensure(c["onWarning"], c["warning"], 4.6)
    for k in ("route", "vehicle", "jam", "hazard", "label"):
        m[k] = ensure(m[k], m["land"], 3.2)
    return {
        "id": vid,
        "dark": dark,
        "colors": c,
        "map": m,
        "reportColors": REPORT,
        "badge": {"shape": "circle", "fill": "@report", "stroke": c["panel"], "strokeWidth": 2.5, "glyph": "@contrast",
                  "glyphScale": 0.6},
        "reportTile": {"background": "@report", "content": "@contrast", "border": "@report"},
        "speedSign": {"fill": "#FFFFFF", "ring": "#D7261E", "text": "#1B1F24"} if not dark else
        {"fill": "#F4F4F4", "ring": "#D7261E", "text": "#1B1F24"},
        "matrix": MATRIX,
    }


written = []
for key, t in themes.items():
    if key in SKIP or key not in IDS:
        continue
    tid = IDS[key]
    u = t["ui"]
    day = day_variant(f"{tid}-dag", t)
    if day["dark"] and lum(day["map"]["land"]) < 0.06:
        # Already a dark theme: the same look day and night.
        night_id = day["id"]
    else:
        night = night_variant(f"{tid}-nacht", day)
        night_id = night["id"]
        json.dump(night, open(os.path.join(out_dir, "variants", f"{night_id}.json"), "w", encoding="utf-8", newline="\n"),
                  indent=2, ensure_ascii=False)
    json.dump(day, open(os.path.join(out_dir, "variants", f"{day['id']}.json"), "w", encoding="utf-8", newline="\n"),
              indent=2, ensure_ascii=False)
    r = u.get("r", "16px")
    rb = u.get("rb", r)
    theme = {
        "id": tid,
        "name": t["name"],
        "group": GROUPS.get(key, "Overig"),
        "day": day["id"],
        "night": night_id,
        "fonts": {"display": font(u.get("fn")), "body": font(u.get("fu")), "displayWeight": 800},
        "shapes": {
            "panel": shape(r),
            "control": shape(rb),
            "badge": shape(min(px(rb), 8)),
            "chip": {"type": "pill"} if px(r) >= 14 else shape(rb),
        },
        "borderWidth": px(u.get("bw"), 1),
        "effect": effect(u.get("sh")),
        "mapDecor": "classic",
    }
    if t["opts"].get("glow"):
        # Glowing themes: the neon banner, warning tag, vehicle and marker, in the theme's own colours.
        theme["slots"] = {k: "neon" for k in ("instructionBanner", "hazardNotice", "vehicle", "mapMarker")}
    tx = texture(t["opts"].get("tx"))
    if tx:
        theme["texture"] = tx
    json.dump(theme, open(os.path.join(out_dir, "themes", f"{tid}.json"), "w", encoding="utf-8", newline="\n"),
              indent=2, ensure_ascii=False)
    written.append((GROUPS.get(key, "Overig"), tid))

order = ["Klassiek", "Games en speels", "Kunst en stijl", "Materiaal en sfeer", "Wereld en licht", "Seizoenen en feestdagen"]
print(len(written))
json.dump(sorted(written, key=lambda x: (order.index(x[0]) if x[0] in order else 99)), sys.stdout)

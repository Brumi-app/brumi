import sys, os
from fontTools import subset
from fontTools.ttLib import TTFont
src, dst = sys.argv[1], sys.argv[2]
UNI = "U+0020-007E,U+00A0-017F,U+0192,U+01A0-01B0,U+0218-021B,U+02BC,U+02C6-02DD,U+0300-0308,U+030A-030C,U+0327-0328,U+1E9E,U+2000-206F,U+20AC,U+20B9-20BA,U+2116,U+2122,U+2190-21FF,U+2212,U+2215,U+2219,U+221E,U+2248,U+2260-2265,U+25A0-25FF,U+2600-26FF,U+2713-2717,U+FB01-FB02"
total_before = total_after = 0
for name in sorted(os.listdir(src)):
    p = os.path.join(src, name)
    opts = subset.Options()
    opts.layout_features = ["*"]
    opts.name_IDs = ["*"]
    opts.name_languages = ["*"]
    opts.notdef_outline = True
    opts.glyph_names = False
    opts.hinting = False
    opts.desubroutinize = False
    font = subset.load_font(p, opts)
    s = subset.Subsetter(opts)
    s.populate(unicodes=subset.parse_unicodes(UNI))
    s.subset(font)
    out = os.path.join(dst, name)
    subset.save_font(font, out, opts)
    a, b = os.path.getsize(p), os.path.getsize(out)
    total_before += a; total_after += b
    print(f"{name:32s} {a:>8d} -> {b:>8d}")
print("TOTAL", total_before, "->", total_after)

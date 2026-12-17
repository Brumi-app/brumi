import json, sys, statistics as st, collections
# Folder with bench-auto.jsonl and bench-truck.jsonl.
S = sys.argv[1]
for veh in ("auto", "truck"):
    rows = [json.loads(l) for l in open(f"{S}/bench-{veh}.jsonl")]
    base = {r["trip"]: r for r in rows if r["pref"] == "FASTEST" and r["cfg"] == "mp5"}
    shortest = {r["trip"]: r for r in rows if r["cfg"] == "shortest"}
    def score(p, r):
        b = base[r["trip"]]
        t, d, f = r["min"] / b["min"], r["km"] / b["km"], r["fuel"] / b["fuel"]
        s10 = r["stops"] / r["km"] * 10
        if p == "FASTEST": return t
        if p == "SHORTEST": return 0.5 * d + 0.25 * t + 0.25 * f
        if p == "ECO": return 0.7 * f + 0.3 * t
        if p == "TOURIST": return 0.45 * r["mw"] + 0.3 * t + 0.15 * s10 / 10 + 0.1 * r["res"] * 3
    by = collections.defaultdict(list)
    for r in rows:
        by[(r["pref"], r["cfg"])].append(r)
    print(f"\n===== {veh} =====")
    for p in ("FASTEST", "SHORTEST", "ECO", "TOURIST"):
        res = []
        for (pp, cfg), rs in by.items():
            if pp != p: continue
            sc = st.mean(score(p, r) for r in rs)
            tr = st.mean(r["min"] / base[r["trip"]]["min"] for r in rs)
            dr = st.mean(r["km"] / base[r["trip"]]["km"] for r in rs)
            fr = st.mean(r["fuel"] / base[r["trip"]]["fuel"] for r in rs)
            worst_t = max(r["min"] / base[r["trip"]]["min"] for r in rs)
            stops = st.mean(r["stops"] / r["km"] * 10 for r in rs)
            mw = st.mean(r["mw"] for r in rs)
            res.append((sc, cfg, tr, dr, fr, worst_t, stops, mw))
        res.sort()
        print(f"-- {p}: score | tijd | afstand | brandstof | slechtste tijd | stops/10km | snelweg%  (t.o.v. snelste mp5)")
        for x in res[:6] + ([res[-1]] if len(res) > 6 else []):
            print(f"  {x[0]:.3f} {x[1]:<24} t{x[2]:.2f} d{x[3]:.2f} f{x[4]:.2f} wt{x[5]:.2f} s{x[6]:.1f} mw{x[7]*100:.0f}%")
        for cfg in ("shortest", "hw0.05 mp5 (app nu)", "ud0.4 hw1.0 mp5"):
            for x in res:
                if x[1] == cfg and x not in res[:6]:
                    print(f"  {x[0]:.3f} {x[1]:<24} t{x[2]:.2f} d{x[3]:.2f} f{x[4]:.2f} wt{x[5]:.2f} s{x[6]:.1f} mw{x[7]*100:.0f}%  [ref]")

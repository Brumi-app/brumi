"""Route parameter bench (python3 bench.py auto|truck > results.jsonl; then analyse.py): plans the four basic routes with candidate Valhalla options over a set of trips and scores
them on distance, time with stops, stops, turns and estimated fuel. Run on the server next to Valhalla."""
import json, sys, urllib.request, math, itertools
from concurrent.futures import ThreadPoolExecutor

import os

# The Valhalla server, e.g. its container address on the Brumi server.
URL = os.environ.get("VALHALLA_URL", "http://localhost:8002/")

TRIPS = {
    "Utrecht centrum-Overvecht": ((52.0907, 5.1214), (52.1170, 5.1100)),
    "Utrecht-Amersfoort": ((52.0907, 5.1214), (52.1561, 5.3878)),
    "Hoogeveen-Groningen": ((52.7135, 6.4938), (53.2064, 6.5740)),
    "Zwolle-Assen": ((52.5047, 6.0919), (52.9928, 6.5642)),
    "Den Bosch-Eindhoven": ((51.6905, 5.2932), (51.4416, 5.4697)),
    "Amsterdam-Haarlem": ((52.3676, 4.9041), (52.3874, 4.6462)),
    "Rotterdam-Den Haag": ((51.9225, 4.4792), (52.0705, 4.3007)),
    "Arnhem-Nijmegen": ((51.9851, 5.8987), (51.8426, 5.8528)),
    "Enschede-Apeldoorn": ((52.2215, 6.8937), (52.2112, 5.9699)),
    "Leeuwarden-Sneek": ((53.2012, 5.7999), (53.0326, 5.6589)),
    "Maastricht-Heerlen": ((50.8514, 5.6910), (50.8882, 5.9795)),
    "Antwerpen-Gent": ((51.2194, 4.4025), (51.0543, 3.7174)),
    "Brussel-Leuven": ((50.8467, 4.3525), (50.8798, 4.7005)),
    "Luxemburg-Ettelbruck": ((49.6116, 6.1319), (49.8475, 6.1042)),
    "Aachen-Koeln": ((50.7753, 6.0839), (50.9375, 6.9603)),
    "Muenster-Osnabrueck": ((51.9607, 7.6261), (52.2799, 8.0472)),
}

TRUCK = {"height": 4.0, "width": 2.55, "length": 16.5, "weight": 40.0, "axle_load": 11.5, "hazmat": False}

# Candidate costing options per preference; the base is what the app sends now (without top_speed).
def candidates(truck):
    base = {"use_tolls": 0.5, "use_ferry": 0.5}
    lc = [{}] if not truck else [{}, {"low_class_penalty": 60}, {"low_class_penalty": 120}]
    out = {"FASTEST": {}, "SHORTEST": {}, "ECO": {}, "TOURIST": {}}
    for mp in (5, 15, 30, 60):
        for l in lc:
            out["FASTEST"][f"mp{mp}" + "".join(f" lcp{v}" for v in l.values())] = {**base, "use_highways": 1.0, "maneuver_penalty": mp, **l}
    out["SHORTEST"]["shortest"] = {**base, "shortest": True}
    for ud in (0.5, 0.7, 0.8, 0.9):
        for mp in (5, 30, 60):
            for l in lc:
                out["SHORTEST"][f"ud{ud} mp{mp}" + "".join(f" lcp{v}" for v in l.values())] = {**base, "use_highways": 1.0, "use_distance": ud, "maneuver_penalty": mp, "use_living_streets": 0.1, **l}
    for ud in (0.2, 0.4, 0.6):
        for hw in (1.0, 0.5):
            for mp in (5, 30, 60):
                out["ECO"][f"ud{ud} hw{hw} mp{mp}"] = {**base, "use_highways": hw, "use_distance": ud, "maneuver_penalty": mp, "use_living_streets": 0.1}
    for hw in (0.05, 0.2, 0.35):
        for mp in (5, 30, 60):
            out["TOURIST"][f"hw{hw} mp{mp}"] = {**base, "use_highways": hw, "maneuver_penalty": mp, "use_tracks": 0.0, "use_living_streets": 0.0}
    out["TOURIST"]["hw0.05 mp5 (app nu)"] = {**base, "use_highways": 0.05, "use_tracks": 0.0, "use_living_streets": 0.0}
    return out


def post(path, q):
    req = urllib.request.Request(URL + path, json.dumps(q).encode(), {"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.load(r)


RANK = {"motorway": 0, "trunk": 1, "primary": 2, "secondary": 3, "tertiary": 4, "unclassified": 5, "residential": 6, "service_other": 7}


def fuel_per_km(v, truck):
    # Steady driving, litres per km: lowest around 70 (car) / 75 (lorry) km/h, more in town and at high speed.
    if truck:
        return (22 + 0.002 * (v - 75) ** 2 + max(0, 40 - v) * 0.15) / 100
    return (4.2 + 0.0007 * (v - 70) ** 2 + max(0, 40 - v) * 0.03) / 100


def stop_fuel(v_from, v_to, truck):
    # Kinetic energy lost and won back by the engine: 1/2 m (v1^2 - v2^2) / (efficiency * energy per litre).
    m, eff, e = (40000, 0.35, 35.9e6) if truck else (1400, 0.25, 34.2e6)
    a, b = v_from / 3.6, v_to / 3.6
    return max(0.0, 0.5 * m * (a * a - b * b)) / (eff * e)


def measure(shape, costing, truck):
    t = post("trace_attributes", {"encoded_polyline": shape, "costing": costing, "shape_match": "edge_walk",
                                  "costing_options": {costing: TRUCK} if truck else {}})
    edges = t["edges"]
    cap = 80 if truck else 200
    time_s = fuel = 0.0
    km = mw_km = res_km = 0.0
    signals = yields = turns = rbt = 0
    delay = 0.0
    for i, e in enumerate(edges):
        L = e.get("length", 0.0)
        v = min(e.get("speed", 50) or 50, cap)
        km += L
        time_s += L / max(v, 5) * 3600
        fuel += L * fuel_per_km(v, truck)
        rc = e.get("road_class", "residential")
        if rc in ("motorway", "trunk"):
            mw_km += L
        if rc in ("residential", "service_other") or e.get("use") in ("living_street", "service_road"):
            res_km += L
        n = e.get("end_node", {})
        if i + 1 >= len(edges):
            break
        nxt = edges[i + 1]
        v2 = min(nxt.get("speed", 50) or 50, cap)
        if n.get("traffic_signal") or e.get("traffic_signal"):
            signals += 1
            # Half of the signals stop you; the rest you drive through.
            fuel += 0.5 * stop_fuel(v, 0, truck)
            delay += 0.5 * 30 + 3
            continue
        if nxt.get("roundabout") and not e.get("roundabout"):
            rbt += 1
            fuel += stop_fuel(v, 20, truck)
            delay += 6
            continue
        dh = abs(((nxt.get("begin_heading", 0) - e.get("end_heading", 0)) + 180) % 360 - 180)
        if dh > 50 and n.get("type") == "street_intersection" and not e.get("roundabout"):
            turns += 1
            fuel += stop_fuel(v, 15, truck)
            delay += 7
            continue
        # Joining or crossing a bigger road without lights: often a stop to give way.
        if n.get("type") == "street_intersection" and rc not in ("motorway", "trunk"):
            mine = RANK.get(rc, 7)
            bigger = [x for x in n.get("intersecting_edges", []) if x.get("driveability") in ("both", "forward", "backward")
                      and RANK.get(x.get("road_class"), 7) < mine]
            if bigger:
                yields += 1
                fuel += 0.5 * stop_fuel(v, 0, truck)
                delay += 0.5 * 10
    return {"km": km, "min": (time_s + delay) / 60, "fuel": fuel, "stops": signals + yields + turns + rbt,
            "signals": signals, "yields": yields, "turns": turns, "rbt": rbt, "mw": mw_km / max(km, 0.01),
            "res": res_km / max(km, 0.01)}


def plan(trip, opts, truck):
    (a, b) = TRIPS[trip]
    costing = "truck" if truck else "auto"
    o = {**opts, **(TRUCK if truck else {})}
    r = post("route", {"locations": [{"lat": a[0], "lon": a[1]}, {"lat": b[0], "lon": b[1]}], "costing": costing,
                       "costing_options": {costing: o}, "directions_options": {"units": "km"}})
    leg = r["trip"]["legs"][0]
    m = measure(leg["shape"], costing, truck)
    m["vmin"] = r["trip"]["summary"]["time"] / 60
    m["maneuvers"] = len(leg["maneuvers"])
    return m


def main():
    vehicle = sys.argv[1]
    truck = vehicle == "truck"
    cands = candidates(truck)
    jobs = [(p, name, trip) for p, cs in cands.items() for name in cs for trip in TRIPS]
    def run(job):
        p, name, trip = job
        try:
            return job, plan(trip, cands[p][name], truck)
        except Exception as ex:
            return job, {"error": str(ex)[:200]}
    with ThreadPoolExecutor(6) as ex:
        for job, res in ex.map(run, jobs):
            print(json.dumps({"vehicle": vehicle, "pref": job[0], "cfg": job[1], "trip": job[2], **res}), flush=True)


main()

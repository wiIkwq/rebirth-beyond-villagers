"""Check the disposable LauncherTest matrix. Raw precision WALK_GATE is authoritative."""
import collections
import csv
import math
import statistics
import sys


def angle(x):
    return (x+180) % 360-180


def replay(rows, partials):
    # Same sub-tick phases on both detached controls, starting from the initial pose.
    previous = [0, 0, 0, 39.375]
    passed = 0
    assert len(rows) == 13
    for t, (row, partial) in enumerate(zip(rows, partials), 6):
        assert int(row[1]) == t
        current = list(map(float, row[2:]))
        render = [a+partial*angle(b-a) for a, b in zip(previous, current)]
        passed += all(abs(angle(v+180)) < 8 for v in render[:3]) and abs(render[3]) < 8
        previous = current
    return passed


def straight(data):
    # Reconstruct yaw/pitch before the first pitched work target. Only the last
    # movement packet before a client tick supplies its three-step lerp target.
    packets = {}
    for _, tick, rotated, dx, dz, y, x, *_ in data["WIRE"]:
        if rotated == "true" and int(x):
            end = int(tick)
            break
        packets[int(tick)] = (int(y)*360/256, int(x)*360/256) if rotated == "true" else None
    else:
        raise ValueError("missing aim transition")
    samples = {int(r[1]): r for r in data["CLIENT"] if r[0] == "1" and int(r[1]) <= end}
    assert samples and min(samples) > min(packets)
    errors = []
    for reset in (True, False):
        current = target = [0, 39.375]
        left = 0
        delta = []
        for t in range(min(packets), end):
            if t in packets:
                if packets[t] is not None:
                    target = packets[t]
                elif reset:
                    target = current
                left = 3
            previous = current
            if left:
                current = [a+angle(b-a)/left for a, b in zip(previous, target)]
                left -= 1
            if t+1 in samples:
                row = samples[t+1]
                partial = float(row[2])
                for a, b, actual in zip(previous, current, (row[4], row[7])):
                    delta.append(abs(angle(a+partial*angle(b-a)-float(actual))))
        assert len(delta) == 2*len(samples)
        errors.append(round(max(delta), 4))
    assert errors[0] < .01 and errors[1] > errors[0], "recheck interpolation hypothesis"
    last = samples[max(samples)]
    print("straight samples", len(samples), "lastPos", sum(v is None for v in packets.values()),
          "maxYawPitchError actual/retainTarget", *errors, "last yaw/body/head/pitch", *last[4:])


def analyze(key, data):
    scenario, fps, delay = key
    legs, clocks = data["CLIENT_LEG"], data["CLOCK"]
    assert [int(row[0]) for row in legs] == [1, 2, 3, 4]
    assert [int(row[0]) for row in clocks] == [1, 2, 3, 4]
    assert all(row[1] == delay for row in clocks)
    hz = sum(int(x[2]) for x in clocks)*1e9/sum(int(x[3]) for x in clocks)
    latency = sorted(int(x[2])/1e6 for x in data["DELAY"])
    if int(delay):
        assert latency and min(latency) >= int(delay)-1
        assert all(x[0] == delay for x in data["DELAY"])
    else:
        assert not latency
    previous = None
    moving = stationary_pitch = 0
    error = []
    for _, tick, x, z, yaw, head, pitch in data["SERVER"]:
        p = (int(tick), float(x), float(z))
        if previous:
            assert previous[0]+1 == p[0]
            dx, dz = p[1]-previous[1], p[2]-previous[2]
            if math.hypot(dx, dz) >= .01:
                moving += 1
                heading = math.degrees(math.atan2(-dx, dz))
                error.append(max(abs(angle(float(v)-heading)) for v in (yaw, head)))
            elif abs(float(pitch)) >= 8:
                stationary_pitch += 1
        previous = p
    assert moving and data["WIRE"]
    delay_summary = (round(statistics.median(latency), 2), round(latency[math.ceil(.95*len(latency))-1], 2)) if latency else None
    print(scenario, fps, delay, "fps", round(hz, 2), "injected p50/p95 ms", delay_summary,
          "moving/serverMaxError", moving, round(max(error), 3), "stationaryPitch server/client", stationary_pitch,
          sum(abs(float(s[2])) >= 8 for s in data["STILL"]))
    passed = True
    for leg, count, good, *_ in legs:
        samples = [s for s in data["CLIENT"] if s[0] == leg]
        gates = [s for s in data["GATE"] if s[0] == leg]
        assert [s[:2] for s in gates] == [s[:2] for s in samples]
        assert all(s[2] in ("true", "false") for s in gates)
        assert len(samples) == int(count) and sum(s[2] == "true" for s in gates) == int(good)
        ok = int(count) >= 5 and int(good) >= 3
        passed &= ok
        start = int(samples[0][1])
        transition = [g for g in gates if int(g[1])-start < 3]
        print("leg", leg, good+"/"+count, "PASS" if ok else "FAIL", "first3",
              str(sum(g[2] == "true" for g in transition))+"/"+str(len(transition)),
              "movingPitch", sum(abs(float(s[-1])) >= 8 for s in samples))
    if stride:
        hints = data["HINT"]
        assert hints and all(18 <= int(row[1]) <= 22 for row in hints)
        actor = data["SERVER"][0][0]
        primary = [int(size) for entity, size in hints if entity == actor]
        assert primary
        print("primary hints / payload bytes / old PosRot estimate", len(primary), sum(primary),
              moving*(primary[0]-8), "all hints / bytes", len(hints), sum(int(row[1]) for row in hints))
        if scenario == "crowd":
            assert len({s[0] for s in data["SHORT"]}) == 2
            for entity, count, good in data["SHORT"]:
                assert entity != actor and any(h[0] == entity for h in hints)
                print("short", entity, good+"/"+count)
                passed &= int(count) >= 5 and int(good) >= 3
    elif scenario == "walking":
        straight(data)
    phases = [.5]*13
    print("detached interrupted/continuous of 13",
          *(replay([s for s in data["REPLAY"] if s[0] == flag], phases) for flag in ("true", "false")))
    return passed


if __name__ == "__main__":
    if not __debug__:
        sys.exit("Assertions required")
    runs = collections.defaultdict(lambda: collections.defaultdict(list))
    with open(sys.argv[1], newline="") as source:
        for scenario, fps, delay, event, *row in csv.reader(source):
            data = runs[scenario, fps, delay]
            # Server logging continues after /rebirth off. Do not bill vanilla AI to MotorControl.
            if event == "WALK_SERVER" and len(data["CLOCK"]) == 4:
                data["AFTER_OFF"].append(row)
            else:
                data[event.removeprefix("WALK_")].append(row)
    stride = sys.argv[2:] == ["--stride"]
    assert set(runs) == ({("crowd","90","100")} if stride else set()) | {("walking", f, d) for f in ("30", "90") for d in ("0", "100")} | {
        ("angles", "30", "100"), ("angles", "90", "0")}
    results = [analyze(key, rows) for key, rows in runs.items()]
    sys.exit(0 if all(results) else 1)

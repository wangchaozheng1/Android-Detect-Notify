"""Summarize unplugged PowerTrial logs. BatteryManager reports uA and mV.
Use --invert only if vendor telemetry has a verified inverted discharge sign.
"""
import argparse
import csv
from collections import defaultdict
from pathlib import Path
from statistics import mean

p = argparse.ArgumentParser()
p.add_argument("csv", type=Path)
p.add_argument("--invert", action="store_true")
args = p.parse_args()
blocks = defaultdict(list)
modes = defaultdict(list)
with args.csv.open(encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
        blocks[int(row["block"])].append(row)

def summarize(k, rows):
    mode = rows[0]['mode']
    expected = {'ecoGPU':'GPU','ecoCPU':'CPU','eco15':'GPU','balanced':'GPU','quality':'GPU32'}
    if len(rows) != 37 or any(r["mode"] != mode or r['provider'] != expected[mode] for r in rows):
        raise ValueError(f"Block {k}: incomplete data or unexpected provider")
    seconds = (int(rows[-1]['ms'])-int(rows[0]['ms']))/1000
    def diff(key):
        return int(rows[-1][key])-int(rows[0][key])
    if not 35 <= seconds <= 39 or diff('completed') <= 0:
        raise ValueError(f"Block {k}: bad duration or no frames")
    times = [int(r['ms']) for r in rows]
    currents = [int(r['currentUa'])*(1 if args.invert else -1) for r in rows]
    volts = [int(r['voltageMv']) for r in rows]
    if min(volts) < 2500 or max(volts) > 10000 or max(map(abs,currents)) > 20000000 or mean(currents) < 10000:
        raise ValueError(f"Block {k}: inspect battery units, current sign or unsupported sensor")
    def integrate(values):
        result = 0
        for a,b,x,y in zip(times,times[1:],values,values[1:]):
            if b <= a or b-a > 2500:
                raise ValueError(f"Block {k}: sample gap")
            result += (b-a)*(x+y)/2000
        return result
    joules = integrate([a*v/1e9 for a,v in zip(currents,volts)])
    return dict(seconds=seconds, mA=integrate(currents)/seconds/1000, W=joules/seconds,
                mWh=joules/3.6, preview=mean(float(r['previewFps']) for r in rows),
                inputFPS=diff("received")/seconds, detectFPS=diff("completed")/seconds,
                mJperFrame=joules*1000/diff('completed'), tempC=int(rows[-1]['tempDeciC'])/10)

def show(label, results):
    print(label, " ".join(f"{key}={value:.3f}" for key,value in results.items()))

for k,rows in blocks.items():
    data = summarize(k,rows)
    mode = rows[0]['mode']
    show(f"{k} {mode}",data)
    modes[mode].append(data)
if len(blocks) != 10 or len(modes)!=5 or any(len(v)!=2 for v in modes.values()):
    raise ValueError("Incomplete paired trial")
for mode,pair in modes.items():
    show(mode,{key:mean(r[key] for r in pair) for key in pair[0]})

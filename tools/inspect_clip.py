#!/usr/bin/env python3
"""Read actual per-frame PTS values from a saved clip, without decoding into images."""
import argparse
import json
import math
import statistics
import subprocess
from pathlib import Path

def inspect(path, fps):
    result = subprocess.run([
        "ffprobe", "-v", "error", "-select_streams", "v:0",
        "-show_entries", "stream=width,height,codec_name,avg_frame_rate:stream_side_data=rotation:frame=best_effort_timestamp_time",
        "-of", "json", str(path.resolve())
    ], check=True, capture_output=True, text=True)
    data = json.loads(result.stdout)
    times = [float(f["best_effort_timestamp_time"]) for f in data.get("frames", [])
             if "best_effort_timestamp_time" in f]
    if len(times) < 2:
        raise ValueError("Tidak cukup frame dengan PTS")
    deltas = [1000*(b-a) for a,b in zip(times,times[1:])]
    step = 1000/fps
    return {
        "video": data["streams"][0],
        "target_fps": fps, "frames": len(times),
        "measured_fps": round(1000/statistics.mean(deltas), 3),
        "median_ms": round(statistics.median(deltas), 3),
        "p95_ms": round(sorted(deltas)[math.ceil(.95*len(deltas))-1], 3),
        "max_ms": round(max(deltas), 3),
        "non_increasing": sum(x<=0 for x in deltas),
        "gaps_1.5x": sum(x>step*1.5 for x in deltas),
        "gap_examples_s": [round(t, 3) for t,dt in zip(times,deltas) if dt>step*1.5][:20],
    }

if __name__=="__main__":
    parser = argparse.ArgumentParser(description="Periksa timestamp video Leica-ish dengan ffprobe.")
    parser.add_argument("path", type=Path)
    parser.add_argument("--fps", type=int, choices=(24,30,60), required=True)
    args = parser.parse_args()
    print(json.dumps(inspect(args.path,args.fps),ensure_ascii=False,indent=2))

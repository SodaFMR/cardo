"""The clips that passed the check, for the training: <work folder>/train_raw.jsonl and valid_raw.jsonl.

    uv run --with pyyaml python training/manifest.py <work folder> <model config, yaml>
"""
import json
import random
import sys
from pathlib import Path

import yaml

work = Path(sys.argv[1]).resolve()
replace = yaml.safe_load(Path(sys.argv[2]).read_text())["replace_characters"]
texts = (work / "texts.txt").read_text(encoding="utf-8").splitlines()
good, bad = [], 0
for check in sorted(work.glob("speech/*/check-*.jsonl")):
    for r in map(json.loads, check.read_text(encoding="utf-8").splitlines()):
        text, z = texts[int(Path(r["file"]).stem)], r["z"]
        n, pace = sum(z.values()), len(text) / r["seconds"]
        if r["wer"] > 8 or z.get("s", 0) > 0.1 * max(n, 1) or z.get("θ", 0) < 0.6 * n or not 9 < pace < 22 or r["seconds"] < 3:
            bad += 1
            continue
        for a, b in replace.items():
            text = text.replace(a, b)
        good.append({"path": str(check.parent / r["file"]), "duration": round(r["seconds"], 3), "transcript": text})
random.Random(1).shuffle(good)
cut = min(170, len(good) // 4)
for name, rows in (("valid", good[:cut]), ("train", good[cut:])):
    (work / f"{name}_raw.jsonl").write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")
print(len(good), "clips,", round(sum(r["duration"] for r in good) / 3600, 2), "h,", bad, "left out")

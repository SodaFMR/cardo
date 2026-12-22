"""Checks generated speech: words that a recogniser gets wrong and, in Spanish, how each "z" sounds. Appends one line per clip to <folder>/check.jsonl.

    uv run python training/check.py en <folder of wav> <texts> [0/2]
    uv run --with transformers python training/check.py es <folder of wav> <texts> [0/2] <phoneme recogniser of bench_accent.py>
"""
import json
import sys
from pathlib import Path

import soundfile as sf
from scipy.signal import resample_poly

sys.path.insert(0, str(Path(__file__).parents[1]))
from cardo_voice.bench_asr import Recogniser, score  # noqa: E402
from cardo_voice.bench_tts import JUDGES  # noqa: E402

lang, folder, texts = sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3]).read_text(encoding="utf-8").splitlines()
part, parts = map(int, (sys.argv[4] if len(sys.argv) > 4 else "0/1").split("/"))
recogniser = Recogniser(JUDGES[lang][0], lang, 2)
if lang == "es":
    import torch

    from cardo_voice.bench_accent import listener, zetas

    hear = listener(Path(sys.argv[5]), "cuda" if torch.cuda.is_available() else "cpu")
rows, out = [], folder / f"check-{part}.jsonl"
seen = {json.loads(x)["file"] for x in out.read_text().splitlines()} if out.exists() else set()
with out.open("a", encoding="utf-8") as f:
    for wav in sorted(folder.glob("*.wav"))[part::parts]:
        if wav.name in seen:
            continue
        x, rate = sf.read(wav, dtype="float32")
        x, text = resample_poly(x, 2, 3).astype("float32"), texts[int(wav.stem)]
        heard = recogniser.text(x)[0]
        z = zetas(text, hear(x)) if lang == "es" else {}
        f.write(json.dumps({"file": wav.name, "seconds": len(x) / 16000, "wer": score([text], [heard], lang)["wer"], "z": z, "heard": heard}, ensure_ascii=False) + "\n")
rows = [json.loads(x) for x in out.read_text(encoding="utf-8").splitlines()]
total = sum(sum(r["z"].values()) for r in rows)
print(folder, len(rows), "clips,", f"{sum(r['seconds'] for r in rows) / 3600:.2f} h, WER {sum(r['wer'] for r in rows) / len(rows):.1f},",
      f"over 8: {sum(r['wer'] > 8 for r in rows)}" + (f", z {sum(r['z'].get('θ', 0) for r in rows) / total:.0%}, s {sum(r['z'].get('s', 0) for r in rows) / total:.0%}" if total else ""))

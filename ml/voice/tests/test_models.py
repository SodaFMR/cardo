import hashlib
import io
import json
import re
import tarfile
import zipfile
from pathlib import Path

import pytest

from cardo_voice import models

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data"
KINDS = {"kws", "vad", "asr", "tts", "speaker"}
TTS_LICENSES = {"CC0-1.0", "CC-BY-3.0", "CC-BY-4.0", "MIT", "Apache-2.0", "Public-Domain"}


def lines(path: Path) -> list[str]:
    return [ln.strip() for ln in path.read_text(encoding="utf-8").splitlines() if ln.strip()]


# --- candidates.json -------------------------------------------------------

@pytest.fixture(scope="module")
def candidates() -> list[dict]:
    return models.load_candidates()


def test_every_candidate_is_well_formed(candidates):
    assert candidates
    names = [c["name"] for c in candidates]
    assert len(names) == len(set(names)), "duplicate candidate names"
    for c in candidates:
        assert c["kind"] in KINDS, c["name"]
        assert re.fullmatch(r"[0-9a-f]{64}", c["sha256"]), c["name"]
        assert c["license"].strip(), c["name"]
        assert c["url"].startswith("https://"), c["name"]
        assert c["langs"] and set(c["langs"]) <= {"en", "es", "zh"}, c["name"]
        assert isinstance(c["size_bytes"], int) and c["size_bytes"] > 0, c["name"]
        assert re.fullmatch(r"[A-Za-z0-9._+-]+", c["name"]), c["name"]


def test_tts_licences_are_eligible(candidates):
    for c in candidates:
        if c["kind"] == "tts":
            assert c["license"] in TTS_LICENSES, f'{c["name"]}: {c["license"]}'


def test_required_candidates_present(candidates):
    by_kind = {k: [c for c in candidates if c["kind"] == k] for k in KINDS}
    assert all(by_kind.values()), "every kind needs at least one candidate"
    names = {c["name"] for c in candidates}
    assert "vits-piper-en_US-libritts_r-medium" in names
    assert any(n.startswith("kokoro-multi-lang") for n in names)
    assert any("kws-zipformer-gigaspeech-3.3M" in n for n in names)
    assert any("kws-zipformer-zh-en-3M" in n for n in names)
    assert any(n.startswith("silero_vad") for n in names)
    for n in ("sherpa-onnx-whisper-tiny", "sherpa-onnx-whisper-base", "sherpa-onnx-whisper-small"):
        assert n in names
    assert any("canary-180m-flash" in n for n in names)
    assert any("parakeet-tdt-0.6b-v3" in n for n in names)
    assert any(n.startswith("vosk-model-small-en") for n in names)
    assert any(n.startswith("vosk-model-small-es") for n in names)


def test_asr_covers_both_languages(candidates):
    both = [c for c in candidates if c["kind"] == "asr" and {"en", "es"} <= set(c["langs"])]
    assert len(both) >= 5


def test_tts_has_many_spanish_voices(candidates):
    es = [c for c in candidates if c["kind"] == "tts" and "es" in c["langs"]]
    assert len(es) >= 3


# --- text corpora ----------------------------------------------------------

@pytest.mark.parametrize("lang", ["en", "es"])
def test_command_scripts(lang):
    cmds = lines(DATA / "commands" / f"{lang}.txt")
    assert len(cmds) >= 300
    assert len(set(cmds)) == len(cmds), "duplicate commands"
    assert len({c.lower() for c in cmds}) == len(cmds), "case-only duplicates"
    for c in cmds:
        assert not re.match(r"(?i)^(hey |oye )?(ri)?cardo\b", c), c
        assert "cardo" not in c.lower(), c


def test_spanish_commands_use_proper_punctuation():
    cmds = lines(DATA / "commands" / "es.txt")
    questions = [c for c in cmds if c.endswith("?")]
    assert questions
    assert all(c.startswith("¿") for c in questions), [c for c in questions if not c.startswith("¿")]
    assert all(c.startswith("¡") for c in cmds if c.endswith("!"))
    assert sum(any(ch in c for ch in "áéíóúñ") for c in cmds) >= 100


def test_hard_negatives():
    neg = lines(DATA / "hard_negatives.txt")
    assert len(set(neg)) == len(neg)
    spec = ["Ricardo", "cardio", "car door", "cardado", "guardo", "Leonardo", "card", "cuadro", "cardinal"]
    for s in spec:
        assert s in neg
    assert len(neg) >= len(spec) + 40
    assert sum(any(ch in n for ch in "áéíóúñ¿¡") for n in neg) >= 15, "needs Spanish near-misses"
    assert not any(re.match(r"(?i)^(hey |oye )?cardo\b", n) for n in neg), "a hard negative must not be a wake phrase"


# --- models.fetch ----------------------------------------------------------

def _sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _entry(path: Path, name="tiny", kind="asr") -> dict:
    return {"name": name, "kind": kind, "url": path.as_uri(), "sha256": _sha(path),
            "license": "MIT", "langs": ["en"], "size_bytes": path.stat().st_size}


def _targz(path: Path, files: dict[str, bytes]) -> None:
    with tarfile.open(path, "w:bz2") as tf:
        for name, data in files.items():
            info = tarfile.TarInfo(name)
            info.size = len(data)
            tf.addfile(info, io.BytesIO(data))


def test_fetch_extracts_archive_and_strips_top_dir(tmp_path):
    arc = tmp_path / "src" / "pkg.tar.bz2"
    arc.parent.mkdir()
    _targz(arc, {"pkg/model.onnx": b"onnx", "pkg/tokens.txt": b"a 0"})
    out = models.fetch("tiny", candidates=[_entry(arc)], root=tmp_path / "out")
    assert out == tmp_path / "out" / "models" / "tiny"
    assert (out / "model.onnx").read_bytes() == b"onnx"
    assert (out / "tokens.txt").exists()


def test_fetch_is_idempotent(tmp_path):
    arc = tmp_path / "pkg.tar.bz2"
    _targz(arc, {"pkg/model.onnx": b"onnx"})
    entry = _entry(arc)
    root = tmp_path / "out"
    first = models.fetch("tiny", candidates=[entry], root=root)
    (first / "sentinel").write_text("keep")
    arc.unlink()  # a second fetch must not need the source again
    second = models.fetch("tiny", candidates=[entry], root=root)
    assert second == first and (second / "sentinel").read_text() == "keep"


def test_fetch_rejects_wrong_sha256_and_leaves_nothing(tmp_path):
    arc = tmp_path / "pkg.tar.bz2"
    _targz(arc, {"pkg/model.onnx": b"onnx"})
    entry = _entry(arc) | {"sha256": "0" * 64}
    root = tmp_path / "out"
    with pytest.raises(ValueError, match="sha256"):
        models.fetch("tiny", candidates=[entry], root=root)
    assert not (root / "models" / "tiny").exists()
    assert not list((root / "downloads").glob("*")) if (root / "downloads").exists() else True


def test_fetch_plain_file_and_zip(tmp_path):
    f = tmp_path / "silero_vad.onnx"
    f.write_bytes(b"vad")
    out = models.fetch("v", candidates=[_entry(f, "v", "vad")], root=tmp_path / "out")
    assert (out / "silero_vad.onnx").read_bytes() == b"vad"

    z = tmp_path / "vosk.zip"
    with zipfile.ZipFile(z, "w") as zf:
        zf.writestr("vosk-model/am/final.mdl", "m")
    out = models.fetch("z", candidates=[_entry(z, "z")], root=tmp_path / "out")
    assert (out / "am" / "final.mdl").read_text() == "m"


def test_fetch_rejects_path_traversal(tmp_path):
    z = tmp_path / "evil.zip"
    with zipfile.ZipFile(z, "w") as zf:
        zf.writestr("../escape.txt", "x")
    with pytest.raises(ValueError, match="unsafe"):
        models.fetch("e", candidates=[_entry(z, "e")], root=tmp_path / "out")
    assert not (tmp_path / "escape.txt").exists()


def test_fetch_unknown_name(tmp_path):
    with pytest.raises(KeyError):
        models.fetch("nope", candidates=[], root=tmp_path)


def test_candidates_file_is_valid_json():
    json.loads((ROOT / "cardo_voice" / "candidates.json").read_text(encoding="utf-8"))

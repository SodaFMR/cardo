"""Pure-logic tests for bench_wake.py (no models, no audio)."""
import math

import pytest

from cardo_voice import bench_wake as W


def test_config_id_round_trips() -> None:
    for c in (W.Config("giga-int8", "K2", 1.5, 0.25), W.Config("zhen-int8", "S:CARDO_DH", 2.0, 0.05)):
        assert W.Config.parse(c.id) == c
    assert W.Config("giga-int8", "K2", 1.0, 0.3).id == "giga-int8__K2__b1__t0.3"
    assert W.Config("giga-int8", "K2", 1.0, 0.3).family == "giga-int8__K2__b1"


def test_keyword_sets() -> None:
    assert W.kwset_members("giga-int8", "K1") == ("CARDO",)
    assert W.kwset_members("zhen-int8", "K2") == ("CARDO", "HEY_CARDO", "OYE_CARDO")
    assert W.kwset_members("giga-int8", "S:KARDO") == ("KARDO",)
    k3 = W.kwset_members("zhen-int8", "K3")
    assert k3[:3] == W.BASE_SETS["K2"] and len(k3) > 3
    for m in W.KWS_MODELS:
        assert set(W.kwset_members(m, "K3")) <= set(W.spellings_for(m))


def _pos(i: int, start: float, end: float, snr=None) -> dict:
    sfx = "" if snr is None else f"-snr{snr}"
    return {"id": f"pos-es-{i:05d}{sfx}", "base_id": f"pos-es-{i:05d}", "wake_start_s": start, "wake_end_s": end, "snr": snr}


def test_split_positives_drops_short_wake_segments() -> None:
    rows = [_pos(0, 1.0, 1.6), _pos(1, 1.0, 1.2), _pos(2, 1.0, 1.25)]
    kept, excluded = W.split_positives(rows)
    assert [r["id"] for r in kept] == ["pos-es-00000", "pos-es-00002"]
    assert [r["id"] for r in excluded] == ["pos-es-00001"]


def test_quarter_keeps_all_snr_copies_of_every_fourth_clip() -> None:
    rows = [_pos(i, 1, 2, snr) for i in range(8) for snr in (None, 20, 10, 5)]
    q = W.quarter(rows)
    assert {r["base_id"] for r in q} == {"pos-es-00000", "pos-es-00004"}
    assert len(q) == 8


def test_detecting_hit_window() -> None:
    hits = [[0.3, "CARDO"], [2.5, "CARDO"], [2.9, "HEY_CARDO"]]
    assert W.detecting_hit(hits, wake_start=1.0, wake_end=2.0) == 2.5  # early hit ignored, first in window wins
    assert W.detecting_hit(hits, 1.0, 2.0, max_latency=0.4) is None
    assert W.detecting_hit([[2.0, "CARDO"]], 1.0, 2.0) == 2.0
    assert W.detecting_hit([], 1.0, 2.0) is None


def test_asr_window() -> None:
    assert W.asr_window(2.5, 4.0, "positive") == (24000, 64000)
    assert W.asr_window(0.4, 4.0, "hard_negative") == (0, 64000)  # clipped at the clip start
    assert W.asr_window(5.0, 20.0, "corpus") == (64000, 144000)
    assert W.asr_window(18.0, 20.0, "corpus") == (272000, 320000)


def test_per_hour() -> None:
    assert W.per_hour(3, 20.0) == 0.15
    assert math.isnan(W.per_hour(0, 0.0))


def test_pick_normal_prefers_recall_then_fewer_first_stage_fas() -> None:
    pts = [
        {"t": 0.1, "recall": 0.97, "fa_h_after": 0.3, "fa_h_before": 40},   # too many FAs
        {"t": 0.2, "recall": 0.96, "fa_h_after": 0.05, "fa_h_before": 9},
        {"t": 0.25, "recall": 0.96, "fa_h_after": 0.0, "fa_h_before": 5},
        {"t": 0.4, "recall": 0.90, "fa_h_after": 0.0, "fa_h_before": 1},    # too little recall
    ]
    assert W.pick_normal(pts, 0.95, 0.1)["t"] == 0.25
    assert W.pick_normal(pts, 0.99, 0.1) is None


def test_combo_hits_are_the_union_of_both_spotters(tmp_path, monkeypatch) -> None:
    import json

    monkeypatch.setattr(W, "OUT", tmp_path)
    a, b = "giga-int8__K2__b1__t0.1", "es-int8__K2__b1__t0.1"
    for cid, hits in ((a, {"x": [[2.0, "CARDO"]]}), (b, {"x": [[1.5, "OYE_CARDO"]], "y": [[3.0, "CARDO"]]})):
        p = W.hits_path("posq", cid)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps({"hits": hits}))
    assert W.load_hits("posq", f"{a}+{b}") == {"x": [[1.5, "OYE_CARDO"], [2.0, "CARDO"]], "y": [[3.0, "CARDO"]]}
    assert W.has_hits("posq", f"{a}+{b}") and not W.has_hits("posq", f"{a}+zhen-int8__K2__b1__t0.1")
    assert W.load_hits("posq", f"{a}+zhen-int8__K2__b1__t0.1") is None
    assert W.family_configs("giga-int8__K2__b1+es-int8__K2__b1", "posq") == [f"{a}+{b}"]

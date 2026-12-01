"""Model versions on disk.

model/versions/v<N>/model.pkl     {"model": RandomForestClassifier, "columns": [...]}
model/versions/v<N>/metrics.json  evaluation metrics (same fields as the training script writes)
model/versions/v<N>/info.json     {version, created_at, created_by, source, real_records}
model/active.json                 {"version": N}  -- the version used for predictions

Version 1 is the model trained by model/train_priority_model.py (the one in the project report).
"""
import json
import os
import shutil
import threading
from datetime import datetime, timezone
from pathlib import Path

import joblib

HOME = Path(os.environ.get("RESQNET_MODEL_HOME", Path(__file__).parent / "model"))
VERSIONS = HOME / "versions"
ACTIVE = HOME / "active.json"
_lock = threading.Lock()


def _now():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def _write(path, data):
    path.write_text(json.dumps(data, indent=2, default=float))


def init():
    """Creates version 1 from the trained model the first time the service starts."""
    if (VERSIONS / "v1").exists():
        return
    src_model, src_metrics = HOME / "priority_model.pkl", HOME / "metrics.json"
    if not src_model.exists():
        raise SystemExit("No trained model found. Run: python model/train_priority_model.py")
    v1 = VERSIONS / "v1"
    v1.mkdir(parents=True)
    shutil.copy(src_model, v1 / "model.pkl")
    shutil.copy(src_metrics, v1 / "metrics.json")
    created = datetime.fromtimestamp(src_model.stat().st_mtime, timezone.utc).isoformat(timespec="seconds")
    _write(v1 / "info.json", {"version": 1, "created_at": created, "created_by": "training script",
                              "source": "Synthetic dataset (report section 4.6.1)", "real_records": 0})
    if not ACTIVE.exists():
        _write(ACTIVE, {"version": 1})


def versions():
    out = []
    for d in sorted(VERSIONS.glob("v*"), key=lambda p: int(p.name[1:])):
        info = json.loads((d / "info.json").read_text())
        m = json.loads((d / "metrics.json").read_text())
        out.append({**info, "accuracy": round(m["accuracy"], 4), "cv_mean": round(m["cv_mean"], 4),
                    "cv_std": round(m["cv_std"], 4), "p1_recall": round(m["per_class"]["P1"]["recall"], 3),
                    "records": m["records"]})
    return out


def active_version():
    return json.loads(ACTIVE.read_text())["version"]


def load(version):
    d = VERSIONS / f"v{version}"
    if not d.exists():
        raise KeyError(version)
    bundle = joblib.load(d / "model.pkl")
    return bundle["model"], bundle["columns"], json.loads((d / "metrics.json").read_text()), json.loads((d / "info.json").read_text())


def save_new(model, columns, metrics, created_by, real_records):
    with _lock:
        n = max((int(p.name[1:]) for p in VERSIONS.glob("v*")), default=0) + 1
        d = VERSIONS / f"v{n}"
        d.mkdir(parents=True)
        joblib.dump({"model": model, "columns": columns}, d / "model.pkl")
        _write(d / "metrics.json", metrics)
        _write(d / "info.json", {"version": n, "created_at": _now(), "created_by": created_by,
                                 "source": f"Synthetic dataset + {real_records} verified incident(s)",
                                 "real_records": real_records})
        return n


def activate(version):
    load(version)  # raises KeyError if it does not exist
    _write(ACTIVE, {"version": version})

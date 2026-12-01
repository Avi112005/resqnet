"""ResQNet AI service (Flask).

POST /predict                        priority (Random Forest) and recommended resources for one incident
GET  /model-info                     the active model version, its details and evaluation metrics
GET  /model-versions                 all model versions with their metrics
POST /retrain                        trains a new version with verified incidents and makes it active
POST /model-versions/<n>/activate    switches predictions to another version (rollback)
GET  /health                         liveness check

Run:  python app.py      (listens on http://localhost:5000; PORT env variable to change)
Train the first model with:  python model/train_priority_model.py
"""
import hmac
import json
import math
import os
import threading
from pathlib import Path

import pandas as pd
from flask import Flask, jsonify, request

import registry
import training

HERE = Path(__file__).parent
CONFIG = json.loads((HERE / "config.json").read_text())
SEVERITY = training.SEVERITY  # ordinal encoding used in training
MIN_RETRAIN_RECORDS = 3

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 1 * 1024 * 1024  # 1 MB per request is plenty (retraining included)
_state_lock = threading.Lock()

# Only the backend may use this service: every request except /health must carry the shared secret.
SERVICE_TOKEN = os.environ.get("AI_SERVICE_TOKEN", "")
if os.environ.get("REQUIRE_SECURE_CONFIG", "").lower() == "true" and len(SERVICE_TOKEN) < 16:
    raise SystemExit("AI_SERVICE_TOKEN must be set (at least 16 characters) when REQUIRE_SECURE_CONFIG=true")


@app.before_request
def require_service_token():
    if request.path == "/health" or not SERVICE_TOKEN:
        return None  # no token configured: local development only
    sent = request.headers.get("X-Service-Token", "")
    if not hmac.compare_digest(sent.encode(), SERVICE_TOKEN.encode()):
        return jsonify({"message": "Unauthorized."}), 401
    return None


@app.after_request
def security_headers(resp):
    resp.headers["X-Content-Type-Options"] = "nosniff"
    resp.headers["Content-Security-Policy"] = "default-src 'none'; frame-ancestors 'none'"
    resp.headers["Referrer-Policy"] = "no-referrer"
    return resp


@app.errorhandler(413)
def too_large(_):
    return jsonify({"message": "Request is too large."}), 413
STATE = {}


def use_version(version):
    model, columns, metrics, info = registry.load(version)
    with _state_lock:
        STATE.update(model=model, columns=columns, metrics=metrics, info=info,
                     types=[c.removeprefix("disaster_type_") for c in columns if c.startswith("disaster_type_")],
                     name=f"Random Forest · {model.n_estimators} trees · v{version}")


registry.init()
use_version(registry.active_version())


# ---------------------------------------------------------------- validation
def is_int(v, lo, hi):
    return isinstance(v, int) and not isinstance(v, bool) and lo <= v <= hi


def is_num(v, lo, hi):
    return isinstance(v, (int, float)) and not isinstance(v, bool) and lo <= v <= hi


def feature_errors(body, prefix=""):
    errors = []
    if body.get("disaster_type") not in STATE["types"]:
        errors.append(f"{prefix}disaster_type must be one of {STATE['types']}")
    if body.get("severity") not in SEVERITY:
        errors.append(f"{prefix}severity must be Low, Medium or High")
    if not is_int(body.get("people_affected"), 1, 1_000_000):
        errors.append(f"{prefix}people_affected must be a whole number from 1 to 1,000,000")
    if not is_int(body.get("location_risk_score"), 1, 5):
        errors.append(f"{prefix}location_risk_score must be a whole number from 1 to 5")
    return errors


def validate(body):
    errors = feature_errors(body)
    if "severity_multiplier" in body and not is_num(body["severity_multiplier"], 0.1, 10):
        errors.append("severity_multiplier must be a number from 0.1 to 10")
    rates = body.get("resource_rates")
    if rates is not None:
        if not isinstance(rates, dict) or not rates:
            errors.append("resource_rates must be an object of {name: {rate, min}}")
        else:
            for name, r in rates.items():
                if not isinstance(r, dict) or not is_num(r.get("rate"), 0, 100) or not is_int(r.get("min", 0), 0, 100_000):
                    errors.append(f"resource_rates.{name} needs rate (0-100) and min (whole number)")
    return errors


def recommend(people, multiplier, rates):
    """Suggested quantity = ceil(people x rate x severity multiplier), at least the minimum (report Table 4.2)."""
    return {name: max(int(r.get("min", 0)), math.ceil(people * r["rate"] * multiplier - 1e-9)) for name, r in rates.items()}


# ---------------------------------------------------------------- prediction
@app.post("/predict")
def predict():
    body = request.get_json(silent=True) or {}
    errors = validate(body)
    if errors:
        return jsonify({"message": "; ".join(errors)}), 400

    with _state_lock:
        model, columns, name = STATE["model"], STATE["columns"], STATE["name"]
    row = {col: 0 for col in columns}
    row["severity"] = SEVERITY[body["severity"]]
    row["people_affected"] = body["people_affected"]
    row["location_risk_score"] = body["location_risk_score"]
    row[f"disaster_type_{body['disaster_type']}"] = 1
    X = pd.DataFrame([row], columns=columns)

    probs = dict(zip(model.classes_, model.predict_proba(X)[0]))
    priority = max(probs, key=probs.get)
    multiplier = body.get("severity_multiplier", CONFIG["severity_multiplier"][body["severity"]])
    rates = body.get("resource_rates", CONFIG["resource_rates"])
    return jsonify({
        "priority_level": priority,
        "probabilities": {k: round(float(probs.get(k, 0.0)), 2) for k in training.LABELS},
        "recommended_resources": recommend(body["people_affected"], multiplier, rates),
        "model": name,
    })


# ---------------------------------------------------------------- model information and versions
@app.get("/model-info")
def model_info():
    with _state_lock:
        m, info, model, columns, types, name = (STATE["metrics"], STATE["info"], STATE["model"], STATE["columns"],
                                                STATE["types"], STATE["name"])
    return jsonify({
        "model": name,
        "version": info["version"],
        "created_at": info["created_at"],
        "source": info["source"],
        "features": columns,
        "disaster_types": types,
        "max_depth": model.max_depth,
        "trained_on_records": m["records"],
        "real_records": m.get("real_records", 0),
        "accuracy": round(m["accuracy"], 4),
        "cv_mean": round(m["cv_mean"], 4),
        "cv_std": round(m["cv_std"], 4),
        "p1_recall": round(m["per_class"]["P1"]["recall"], 3),
        "weighted_f1": round(m["weighted"]["f1"], 3),
        "feature_importance": {k: round(v, 3) for k, v in m["feature_importance"].items()},
    })


@app.get("/model-versions")
def model_versions():
    return jsonify({"active": registry.active_version(), "versions": registry.versions()})


@app.post("/retrain")
def retrain():
    """Body: {"records": [{disaster_type, severity, people_affected, location_risk_score, priority_level}], "trained_by": "..."}"""
    body = request.get_json(silent=True) or {}
    records = body.get("records")
    if isinstance(records, list) and len(records) > 10_000:
        return jsonify({"message": "At most 10,000 records per retraining."}), 400
    if not isinstance(records, list) or len(records) < MIN_RETRAIN_RECORDS:
        return jsonify({"message": f"At least {MIN_RETRAIN_RECORDS} verified incidents are needed to retrain."}), 400
    errors = []
    for i, r in enumerate(records):
        if not isinstance(r, dict):
            errors.append(f"records[{i}] must be an object")
            continue
        errors += feature_errors(r, f"records[{i}].")
        if r.get("priority_level") not in training.LABELS:
            errors.append(f"records[{i}].priority_level must be P1, P2 or P3")
    if errors:
        return jsonify({"message": "; ".join(errors[:5])}), 400

    with _state_lock:
        columns, params = STATE["columns"], STATE["metrics"].get("best_params") or {"n_estimators": 300, "max_depth": 6}
    clean = [{k: r[k] for k in (*training.FEATURES, "priority_level")} for r in records]
    model, metrics = training.retrain(clean, registry.HOME / "disaster_records.csv", columns, params)
    trained_by = str(body.get("trained_by") or "unknown")[:50]
    version = registry.save_new(model, columns, metrics, trained_by, len(clean))
    registry.activate(version)
    use_version(version)
    return jsonify({"active": version, "versions": registry.versions()}), 201


@app.post("/model-versions/<int:version>/activate")
def activate(version):
    try:
        registry.activate(version)
    except KeyError:
        return jsonify({"message": f"Model version {version} does not exist."}), 404
    use_version(version)
    return jsonify({"active": version, "versions": registry.versions()})


@app.get("/health")
def health():
    return jsonify({"status": "UP", "model": STATE["name"]})


if __name__ == "__main__":
    app.run(host="127.0.0.1", port=int(os.environ.get("PORT", 5000)))

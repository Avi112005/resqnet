"""ResQNet - priority model: synthetic dataset generation, training and evaluation.

1. Generates a labelled synthetic dataset of disaster incidents (disaster_records.csv).
   The label follows an urgency rule (severity, people affected, disaster type, location risk)
   with random noise added, so the classes overlap as real reports would.
2. Trains a Random Forest (hyperparameters tuned with 5-fold cross-validation).
3. Evaluates on a stratified 20% test set and writes metrics.json + priority_model.pkl.

Run:  python train_priority_model.py
"""
import json
from pathlib import Path

import joblib
import numpy as np
import pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix, precision_recall_fscore_support
from sklearn.model_selection import GridSearchCV, StratifiedKFold, cross_val_score, train_test_split

HERE = Path(__file__).parent
SEED = 42
N_RECORDS = 800
rng = np.random.default_rng(SEED)

# ---------------------------------------------------------------- 1. synthetic dataset
TYPES = {  # disaster type -> (sampling probability, urgency weight)
    "Flood": (0.30, 1.0), "Cyclone": (0.15, 1.1), "Earthquake": (0.15, 1.3),
    "Landslide": (0.12, 0.9), "Fire": (0.13, 0.8), "Drought": (0.15, 0.4),
}
SEVERITY = {"Low": 1, "Medium": 2, "High": 3}

types = rng.choice(list(TYPES), size=N_RECORDS, p=[v[0] for v in TYPES.values()])
severity = rng.choice(list(SEVERITY), size=N_RECORDS, p=[0.35, 0.40, 0.25])
people = np.clip(np.round(rng.lognormal(mean=5.5, sigma=1.4, size=N_RECORDS)), 10, 50000).astype(int)
risk = rng.integers(1, 6, size=N_RECORDS)  # location risk score 1 (low) .. 5 (very high)

urgency = (
    1.6 * np.array([SEVERITY[s] for s in severity])
    + 1.1 * np.log10(people)
    + 1.2 * np.array([TYPES[t][1] for t in types])
    + 0.45 * risk
    + rng.normal(0, 0.75, size=N_RECORDS)  # noise: reports are inconsistent in practice
)
lo, hi = np.quantile(urgency, [0.35, 0.72])
priority = np.where(urgency >= hi, "P1", np.where(urgency >= lo, "P2", "P3"))

df = pd.DataFrame({"disaster_type": types, "severity": severity, "people_affected": people,
                   "location_risk_score": risk, "priority_level": priority})
df.to_csv(HERE / "disaster_records.csv", index=False)

# ---------------------------------------------------------------- 2. preprocessing + training
X = df[["disaster_type", "severity", "people_affected", "location_risk_score"]].copy()
X["severity"] = X["severity"].map(SEVERITY)
X = pd.get_dummies(X, columns=["disaster_type"], dtype=int)
y = df["priority_level"]

X_train, X_test, y_train, y_test = train_test_split(X, y, test_size=0.2, stratify=y, random_state=SEED)
cv = StratifiedKFold(n_splits=5, shuffle=True, random_state=SEED)
search = GridSearchCV(RandomForestClassifier(random_state=SEED),
                      {"n_estimators": [100, 200, 300], "max_depth": [None, 6, 10]}, cv=cv, n_jobs=-1)
search.fit(X_train, y_train)
model = search.best_estimator_
cv_scores = cross_val_score(model, X_train, y_train, cv=cv)

# ---------------------------------------------------------------- 3. evaluation
y_pred = model.predict(X_test)
labels = ["P1", "P2", "P3"]
p, r, f, s = precision_recall_fscore_support(y_test, y_pred, labels=labels)
pw, rw, fw, _ = precision_recall_fscore_support(y_test, y_pred, average="weighted")
imp = pd.Series(model.feature_importances_, index=X.columns)
importance = {
    "severity": imp["severity"], "people_affected": imp["people_affected"],
    "location_risk_score": imp["location_risk_score"],
    "disaster_type": imp[[c for c in X.columns if c.startswith("disaster_type_")]].sum(),
}
metrics = {
    "records": len(df), "train": len(X_train), "test": len(X_test),
    "class_counts": df["priority_level"].value_counts().sort_index().to_dict(),
    "best_params": search.best_params_,
    "accuracy": accuracy_score(y_test, y_pred),
    "weighted": {"precision": pw, "recall": rw, "f1": fw},
    "cv_mean": cv_scores.mean(), "cv_std": cv_scores.std(),
    "per_class": {l: {"precision": p[i], "recall": r[i], "f1": f[i], "support": int(s[i])} for i, l in enumerate(labels)},
    "confusion_matrix": confusion_matrix(y_test, y_pred, labels=labels).tolist(),
    "feature_importance": dict(sorted(importance.items(), key=lambda kv: -kv[1])),
}
(HERE / "metrics.json").write_text(json.dumps(metrics, indent=2, default=float))
joblib.dump({"model": model, "columns": list(X.columns)}, HERE / "priority_model.pkl")
print(classification_report(y_test, y_pred, labels=labels, digits=3))
print(json.dumps(metrics, indent=2, default=float))

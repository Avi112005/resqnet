"""Retraining the priority model with incidents whose priority an administrator has verified.

The training data is the original synthetic dataset (report §4.6.1) plus the verified real incidents.
Real incidents get a higher sample weight because they are confirmed by a person. The test set is always
the same held-out 20% of the synthetic data, so the accuracy of every model version is comparable.
"""
import numpy as np
import pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, confusion_matrix, precision_recall_fscore_support
from sklearn.model_selection import StratifiedKFold, cross_val_score, train_test_split

SEED = 42
LABELS = ["P1", "P2", "P3"]
SEVERITY = {"Low": 1, "Medium": 2, "High": 3}
FEATURES = ["disaster_type", "severity", "people_affected", "location_risk_score"]
REAL_WEIGHT = 3.0


def to_features(df, columns=None):
    """Same preprocessing as the training script: ordinal severity, one-hot disaster type."""
    X = df[FEATURES].copy()
    X["severity"] = X["severity"].map(SEVERITY)
    X = pd.get_dummies(X, columns=["disaster_type"], dtype=int)
    if columns is not None:
        X = X.reindex(columns=columns, fill_value=0)
    return X


def retrain(records, base_csv, columns, params):
    """records: [{disaster_type, severity, people_affected, location_risk_score, priority_level}].
    Returns (model, metrics) with the same metric fields as model/metrics.json."""
    base = pd.read_csv(base_csv)
    X = to_features(base, columns)
    y = base["priority_level"]
    X_train, X_test, y_train, y_test = train_test_split(X, y, test_size=0.2, stratify=y, random_state=SEED)

    real = pd.DataFrame(records)
    X_real, y_real = to_features(real, columns), real["priority_level"]
    X_all = pd.concat([X_train, X_real], ignore_index=True)
    y_all = pd.concat([y_train, y_real], ignore_index=True)
    weights = np.r_[np.ones(len(X_train)), np.full(len(X_real), REAL_WEIGHT)]

    model = RandomForestClassifier(random_state=SEED, n_jobs=-1, **params)
    model.fit(X_all, y_all, sample_weight=weights)
    cv = StratifiedKFold(n_splits=5, shuffle=True, random_state=SEED)
    cv_scores = cross_val_score(RandomForestClassifier(random_state=SEED, n_jobs=-1, **params), X_all, y_all, cv=cv)

    y_pred = model.predict(X_test)
    p, r, f, s = precision_recall_fscore_support(y_test, y_pred, labels=LABELS, zero_division=0)
    pw, rw, fw, _ = precision_recall_fscore_support(y_test, y_pred, average="weighted", zero_division=0)
    imp = pd.Series(model.feature_importances_, index=X.columns)
    importance = {
        "severity": float(imp["severity"]), "people_affected": float(imp["people_affected"]),
        "location_risk_score": float(imp["location_risk_score"]),
        "disaster_type": float(imp[[c for c in X.columns if c.startswith("disaster_type_")]].sum()),
    }
    metrics = {
        "records": int(len(base) + len(real)), "train": int(len(X_all)), "test": int(len(X_test)),
        "real_records": int(len(real)),
        "best_params": params,
        "accuracy": float(accuracy_score(y_test, y_pred)),
        "weighted": {"precision": float(pw), "recall": float(rw), "f1": float(fw)},
        "cv_mean": float(cv_scores.mean()), "cv_std": float(cv_scores.std()),
        "per_class": {l: {"precision": float(p[i]), "recall": float(r[i]), "f1": float(f[i]), "support": int(s[i])}
                      for i, l in enumerate(LABELS)},
        "confusion_matrix": confusion_matrix(y_test, y_pred, labels=LABELS).tolist(),
        "feature_importance": dict(sorted(importance.items(), key=lambda kv: -kv[1])),
    }
    return model, metrics

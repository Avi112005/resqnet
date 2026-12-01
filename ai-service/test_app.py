"""Tests for the Flask AI service.  Run:  python -m unittest test_app.py  (from the ai-service folder)

The tests work on a temporary copy of the model folder, so they never change the real model versions.
"""
import os
import shutil
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).parent
_tmp = Path(tempfile.mkdtemp(prefix="resqnet-model-"))
for name in ("priority_model.pkl", "metrics.json", "disaster_records.csv"):
    shutil.copy(HERE / "model" / name, _tmp / name)
os.environ["RESQNET_MODEL_HOME"] = str(_tmp)
os.environ["AI_SERVICE_TOKEN"] = TOKEN = "test-service-token-1234567890"

from app import app  # noqa: E402  (must be imported after RESQNET_MODEL_HOME is set)

VERIFIED = [
    {"disaster_type": "Flood", "severity": "Medium", "people_affected": 800, "location_risk_score": 3, "priority_level": "P1"},
    {"disaster_type": "Fire", "severity": "Low", "people_affected": 60, "location_risk_score": 2, "priority_level": "P3"},
    {"disaster_type": "Landslide", "severity": "Medium", "people_affected": 150, "location_risk_score": 3, "priority_level": "P2"},
]


class PredictTest(unittest.TestCase):
    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(_tmp, ignore_errors=True)

    def setUp(self):
        self.client = app.test_client()
        self.client.environ_base["HTTP_X_SERVICE_TOKEN"] = TOKEN  # every request is sent with the token
        self.client.post("/model-versions/1/activate")

    def post(self, body):
        return self.client.post("/predict", json=body)

    def test_appendix_b_example(self):
        res = self.post({"disaster_type": "Flood", "severity": "High", "people_affected": 1200, "location_risk_score": 4})
        self.assertEqual(res.status_code, 200)
        data = res.get_json()
        self.assertEqual(data["priority_level"], "P1")
        self.assertAlmostEqual(sum(data["probabilities"].values()), 1.0, delta=0.02)
        self.assertEqual(data["recommended_resources"],
                         {"food_packets": 2400, "water_cans": 480, "medical_kits": 48, "rescue_personnel": 24})
        self.assertTrue(data["model"].endswith("v1"))

    def test_rates_sent_by_the_backend_are_used(self):
        res = self.post({"disaster_type": "Flood", "severity": "Low", "people_affected": 300, "location_risk_score": 3,
                         "severity_multiplier": 1.0,
                         "resource_rates": {"Blankets": {"rate": 0.5, "min": 0}, "Rescue personnel": {"rate": 0.01, "min": 2}}})
        self.assertEqual(res.get_json()["recommended_resources"], {"Blankets": 150, "Rescue personnel": 3})

    def test_minimum_applies(self):
        res = self.post({"disaster_type": "Fire", "severity": "Low", "people_affected": 10, "location_risk_score": 2})
        self.assertEqual(res.get_json()["recommended_resources"]["rescue_personnel"], 2)

    def test_invalid_input_is_rejected(self):
        for bad in [{}, {"disaster_type": "Tsunami", "severity": "High", "people_affected": 10, "location_risk_score": 3},
                    {"disaster_type": "Flood", "severity": "High", "people_affected": 0, "location_risk_score": 3},
                    {"disaster_type": "Flood", "severity": "High", "people_affected": 10, "location_risk_score": 9},
                    {"disaster_type": "Flood", "severity": "High", "people_affected": True, "location_risk_score": 3}]:
            self.assertEqual(self.post(bad).status_code, 400, bad)

    def test_model_info(self):
        info = self.client.get("/model-info").get_json()
        self.assertIn("Random Forest", info["model"])
        self.assertEqual(info["version"], 1)
        self.assertEqual(len(info["disaster_types"]), 6)
        self.assertGreater(info["accuracy"], 0.5)

    def test_retrain_creates_an_active_version_and_rollback_works(self):
        res = self.client.post("/retrain", json={"records": VERIFIED, "trained_by": "admin.test"})
        self.assertEqual(res.status_code, 201, res.get_json())
        new = res.get_json()["active"]
        self.assertGreater(new, 1)
        info = self.client.get("/model-info").get_json()
        self.assertEqual(info["version"], new)
        self.assertEqual(info["real_records"], 3)
        self.assertEqual(info["trained_on_records"], 803)
        latest = res.get_json()["versions"][-1]
        self.assertEqual(latest["created_by"], "admin.test")
        self.assertGreater(latest["accuracy"], 0.5)   # still evaluated on the same synthetic test set
        # predictions now come from the new version
        p = self.post({"disaster_type": "Flood", "severity": "High", "people_affected": 1200, "location_risk_score": 4}).get_json()
        self.assertTrue(p["model"].endswith(f"v{new}"))
        # rollback
        self.assertEqual(self.client.post("/model-versions/1/activate").status_code, 200)
        self.assertEqual(self.client.get("/model-info").get_json()["version"], 1)
        self.assertEqual(self.client.post("/model-versions/999/activate").status_code, 404)

    def test_retrain_needs_enough_valid_records(self):
        self.assertEqual(self.client.post("/retrain", json={"records": VERIFIED[:2]}).status_code, 400)
        bad = VERIFIED + [{**VERIFIED[0], "priority_level": "P9"}]
        self.assertEqual(self.client.post("/retrain", json={"records": bad}).status_code, 400)


class ServiceTokenTest(unittest.TestCase):
    def test_requests_without_the_token_are_refused(self):
        c = app.test_client()
        body = {"disaster_type": "Flood", "severity": "High", "people_affected": 10, "location_risk_score": 3}
        self.assertEqual(c.post("/predict", json=body).status_code, 401)
        self.assertEqual(c.post("/predict", json=body, headers={"X-Service-Token": "wrong"}).status_code, 401)
        self.assertEqual(c.post("/retrain", json={"records": VERIFIED}).status_code, 401)
        self.assertEqual(c.post("/model-versions/1/activate").status_code, 401)
        self.assertEqual(c.get("/health").status_code, 200)  # health check stays open for the host

    def test_large_requests_are_refused(self):
        c = app.test_client()
        big = "x" * (2 * 1024 * 1024)
        res = c.post("/predict", data=big, content_type="application/json", headers={"X-Service-Token": TOKEN})
        self.assertEqual(res.status_code, 413)

    def test_security_headers(self):
        res = app.test_client().get("/health")
        self.assertEqual(res.headers["X-Content-Type-Options"], "nosniff")
        self.assertIn("default-src 'none'", res.headers["Content-Security-Policy"])


if __name__ == "__main__":
    unittest.main()

package com.resqnet.ai;

import com.resqnet.domain.Resource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rules shared by the backend. The disaster types and severity levels are the features the Random Forest
 * model was trained on, so they cannot change without retraining the model.
 */
public final class Rules {
    private Rules() {
    }

    public static final List<String> DISASTER_TYPES = List.of("Flood", "Cyclone", "Earthquake", "Landslide", "Fire", "Drought");
    public static final List<String> SEVERITIES = List.of("Low", "Medium", "High");

    /** Suggested quantity per resource = ceil(people x rate x severity multiplier), at least the minimum. */
    public static Map<String, Integer> recommend(int people, double severityMultiplier, List<Resource> resources) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Resource r : resources) {
            out.put(r.resourceType, (int) Math.max(r.minQuantity, Math.ceil(people * r.ratePerPerson * severityMultiplier - 1e-9)));
        }
        return out;
    }

    // ---- fallback predictor, used only while the Flask AI service cannot be reached ----
    private static final Map<String, Double> TYPE_WEIGHT = Map.of("Flood", 1.0, "Cyclone", 1.1, "Earthquake", 1.3,
            "Landslide", 0.9, "Fire", 0.8, "Drought", 0.4);
    private static final Map<String, Integer> SEV_LEVEL = Map.of("Low", 1, "Medium", 2, "High", 3);
    private static final double LO = 7.429, HI = 9.247, SPREAD = 1.5; // class thresholds of the training data

    /** The urgency rule the training data was labelled with; returns [P1, P2, P3] probabilities. */
    public static double[] fallbackProbabilities(String type, String severity, int people, int risk) {
        double u = 1.6 * SEV_LEVEL.getOrDefault(severity, 2) + 1.1 * Math.log10(Math.max(10, people))
                + 1.2 * TYPE_WEIGHT.getOrDefault(type, 1.0) + 0.45 * risk;
        double p1 = 1 - phi((HI - u) / SPREAD), p3 = phi((LO - u) / SPREAD);
        return new double[] {p1, 1 - p1 - p3, p3};
    }

    private static double phi(double x) { // standard normal CDF (Abramowitz-Stegun)
        double t = 1 / (1 + 0.3275911 * Math.abs(x) / Math.sqrt(2));
        double y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592)
                * t * Math.exp(-(x * x) / 2);
        return 0.5 * (1 + Math.signum(x) * y);
    }
}

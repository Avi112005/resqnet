package com.resqnet.ai;

import com.resqnet.domain.Resource;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Calls the Python Flask AI service. POST /predict returns the priority (Random Forest) and the recommended
 * resources, computed with the rates and severity multiplier the backend sends from its database.
 * If the service cannot be reached, the incident is still saved using the fallback rule and is labelled so.
 */
@Component
public class AiClient {
    private static final Logger log = LoggerFactory.getLogger(AiClient.class);
    public static final String FALLBACK_SOURCE = "Fallback rule · AI service offline";

    public record Prediction(String priority, double p1, double p2, double p3, String source,
                             Map<String, Integer> recommended) {
    }

    private final RestClient http;
    private final RestClient longHttp; // retraining takes longer than a prediction

    /** Sent as X-Service-Token so that only this backend can use the AI service (set AI_SERVICE_TOKEN on both). */
    public AiClient(@Value("${app.ai.url}") String baseUrl, @Value("${app.ai.token:}") String token) {
        this.http = client(baseUrl, Duration.ofSeconds(5), token);
        this.longHttp = client(baseUrl, Duration.ofSeconds(180), token);
    }

    private static RestClient client(String baseUrl, Duration readTimeout, String token) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(readTimeout);
        RestClient.Builder b = RestClient.builder().baseUrl(baseUrl).requestFactory(factory);
        if (token != null && !token.isBlank()) b.defaultHeader("X-Service-Token", token);
        return b.build();
    }

    @SuppressWarnings("unchecked")
    public Prediction predict(String disasterType, String severity, int people, int locationRisk,
                              double severityMultiplier, List<Resource> resources) {
        Map<String, Object> rates = new LinkedHashMap<>();
        resources.forEach(r -> rates.put(r.resourceType, Map.of("rate", r.ratePerPerson, "min", r.minQuantity)));
        try {
            Map<String, Object> res = http.post().uri("/predict").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("disaster_type", disasterType, "severity", severity, "people_affected", people,
                            "location_risk_score", locationRisk, "severity_multiplier", severityMultiplier,
                            "resource_rates", rates))
                    .retrieve().body(Map.class);
            Map<String, Number> probs = (Map<String, Number>) res.get("probabilities");
            Map<String, Number> rec = (Map<String, Number>) res.get("recommended_resources");
            Map<String, Integer> recommended = new LinkedHashMap<>();
            resources.forEach(r -> recommended.put(r.resourceType, rec.get(r.resourceType).intValue()));
            return new Prediction((String) res.get("priority_level"), probs.get("P1").doubleValue(),
                    probs.get("P2").doubleValue(), probs.get("P3").doubleValue(), (String) res.get("model"), recommended);
        } catch (Exception e) {
            log.warn("AI service unavailable ({}); using the fallback rule", e.getMessage());
            double[] p = Rules.fallbackProbabilities(disasterType, severity, people, locationRisk);
            String best = p[0] >= p[1] && p[0] >= p[2] ? "P1" : p[1] >= p[2] ? "P2" : "P3";
            return new Prediction(best, round(p[0]), round(p[1]), round(p[2]), FALLBACK_SOURCE,
                    Rules.recommend(people, severityMultiplier, resources));
        }
    }

    /** GET /model-versions: {active, versions:[...]}. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> versions() {
        return call(() -> http.get().uri("/model-versions").retrieve().body(Map.class));
    }

    /** POST /retrain with verified incidents; the AI service trains a new version and makes it active. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> retrain(List<Map<String, Object>> records, String by) {
        return call(() -> longHttp.post().uri("/retrain").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("records", records, "trained_by", by)).retrieve().body(Map.class));
    }

    /** POST /model-versions/{n}/activate (rollback or switch). */
    @SuppressWarnings("unchecked")
    public Map<String, Object> activate(int version) {
        return call(() -> http.post().uri("/model-versions/{v}/activate", version).retrieve().body(Map.class));
    }

    /** Runs a call to the AI service and turns failures into messages the frontend can show. */
    private <T> T call(java.util.function.Supplier<T> fn) {
        try {
            return fn.get();
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            Map<?, ?> body = e.getResponseBodyAs(Map.class);
            String msg = body != null && body.get("message") != null ? body.get("message").toString() : e.getStatusText();
            throw new com.resqnet.web.ApiException(org.springframework.http.HttpStatus.valueOf(e.getStatusCode().value()), msg);
        } catch (Exception e) {
            throw new com.resqnet.web.ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "The AI service is not reachable. Start it and try again.");
        }
    }

    /** Model details and evaluation metrics from GET /model-info, or null if the service is offline. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> modelInfo() {
        try {
            return http.get().uri("/model-info").retrieve().body(Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}

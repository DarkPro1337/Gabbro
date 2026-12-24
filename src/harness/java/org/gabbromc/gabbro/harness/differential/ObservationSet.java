package org.gabbromc.gabbro.harness.differential;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The observations one attempt actually produced. Canonical text is sorted and hashed.
 * Exclusions are recorded beside that text and are not part of the hash.
 */
public final class ObservationSet {
    private final Map<String, Observation> observations;
    private final String canonical;
    private final String sha256;

    private ObservationSet(Map<String, Observation> observations) {
        this.observations = Collections.unmodifiableMap(observations);
        this.canonical = canonical(observations);
        this.sha256 = sha256(canonical);
    }

    public static ObservationSet of(List<Observation> observations) {
        if (observations == null) {
            throw new IllegalArgumentException("observations are required");
        }
        Map<String, Observation> ordered = new LinkedHashMap<>();
        List<Observation> sorted = new ArrayList<>(observations);
        sorted.sort((left, right) -> left.id().compareTo(right.id()));
        for (Observation observation : sorted) {
            if (observation == null) {
                throw new IllegalArgumentException("observation is missing");
            }
            if (ordered.put(observation.id(), observation) != null) {
                throw new IllegalArgumentException("duplicate observation " + observation.id());
            }
        }
        return new ObservationSet(ordered);
    }

    public Observation get(String id) {
        return observations.get(id);
    }

    public List<Observation> observations() {
        return List.copyOf(observations.values());
    }

    public String canonical() {
        return canonical;
    }

    public String sha256() {
        return sha256;
    }

    private static String canonical(Map<String, Observation> observations) {
        StringBuilder text = new StringBuilder();
        for (Observation observation : observations.values()) {
            text.append(observation.canonical()).append('\n');
        }
        return text.toString();
    }

    static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }
}

package com.resqnet.server.application;

import com.resqnet.common.dto.NewIncidentRequest;
import com.resqnet.common.dto.NewTeamRequest;
import com.resqnet.common.error.ValidationException;
import com.resqnet.common.model.GeoPoint;
import java.util.regex.Pattern;

/** Server-side input validation: every remote input is validated, whatever the client checked. */
public final class Validation {

    private static final Pattern TEAM_CODE = Pattern.compile("[A-Z]{2,5}-[0-9]{2,3}");
    private static final Pattern INCIDENT_CODE = Pattern.compile("INC-[0-9]{4}-[0-9]{4,6}");
    /** Operational area served by the platform (Tunisia), rejects obviously wrong coordinates. */
    private static final double MIN_LAT = 30.0;
    private static final double MAX_LAT = 37.6;
    private static final double MIN_LON = 7.4;
    private static final double MAX_LON = 11.7;

    private Validation() {
    }

    public static void incident(NewIncidentRequest r) throws ValidationException {
        if (r == null) {
            throw new ValidationException("The emergency report is empty");
        }
        String title = requiredText(r.title(), 3, 140, "Title");
        if (title.isBlank()) {
            throw new ValidationException("Title is required");
        }
        if (r.category() == null) {
            throw new ValidationException("Category is required");
        }
        if (r.severity() == null) {
            throw new ValidationException("Severity is required");
        }
        optionalText(r.description(), 2000, "Description");
        optionalText(r.address(), 200, "Address");
        location(r.location());
        if (r.estimatedVictims() < 0 || r.estimatedVictims() > 10_000) {
            throw new ValidationException("Estimated victims must be between 0 and 10000");
        }
    }

    public static void team(NewTeamRequest r) throws ValidationException {
        if (r == null) {
            throw new ValidationException("The team registration is empty");
        }
        teamCode(r.code());
        requiredText(r.name(), 3, 80, "Name");
        if (r.type() == null) {
            throw new ValidationException("Team type is required");
        }
        if (!r.code().startsWith(r.type().codePrefix() + "-")) {
            throw new ValidationException("A " + r.type().label() + " code must start with " + r.type().codePrefix() + "-");
        }
        if (r.crewSize() < 1 || r.crewSize() > 20) {
            throw new ValidationException("Crew size must be between 1 and 20");
        }
        location(r.base());
    }

    public static void location(GeoPoint p) throws ValidationException {
        if (p == null) {
            throw new ValidationException("Location is required");
        }
        if (p.latitude() < MIN_LAT || p.latitude() > MAX_LAT || p.longitude() < MIN_LON || p.longitude() > MAX_LON) {
            throw new ValidationException("Location " + p + " is outside the operational area");
        }
    }

    public static String teamCode(String code) throws ValidationException {
        if (code == null || !TEAM_CODE.matcher(code).matches()) {
            throw new ValidationException("Invalid team code (expected e.g. FIR-01)");
        }
        return code;
    }

    public static String incidentCode(String code) throws ValidationException {
        if (code == null || !INCIDENT_CODE.matcher(code).matches()) {
            throw new ValidationException("Invalid incident code (expected e.g. INC-2026-0107)");
        }
        return code;
    }

    public static String requiredText(String value, int min, int max, String field) throws ValidationException {
        if (value == null || value.strip().length() < min) {
            throw new ValidationException(field + " must contain at least " + min + " characters");
        }
        if (value.strip().length() > max) {
            throw new ValidationException(field + " must not exceed " + max + " characters");
        }
        return value.strip();
    }

    public static String optionalText(String value, int max, String field) throws ValidationException {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.strip().length() > max) {
            throw new ValidationException(field + " must not exceed " + max + " characters");
        }
        return value.strip();
    }
}

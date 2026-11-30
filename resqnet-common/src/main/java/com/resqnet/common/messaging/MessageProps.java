package com.resqnet.common.messaging;

/** JMS message properties set by producers so that consumers can filter with message selectors. */
public final class MessageProps {

    public static final String EVENT_TYPE = "eventType";
    public static final String CENTER_CODE = "centerCode";
    public static final String LEVEL = "level";
    /** Dispatch queue: the field unit a dispatch order is addressed to. */
    public static final String TEAM_CODE = "teamCode";
    /** Coordination topic: the center a mutual-aid message is addressed to. */
    public static final String TARGET_CENTER = "targetCenter";
    /** Coordination topic: the center that issued the mutual-aid request. */
    public static final String REQUESTING_CENTER = "requestingCenter";

    private MessageProps() {
    }

    /** Selector used by a field unit to receive only its own orders from the shared dispatch queue. */
    public static String teamSelector(String teamCode) {
        return TEAM_CODE + " = '" + sanitize(teamCode) + "'";
    }

    /** Selector used by a console to receive only the mutual-aid traffic of its own center. */
    public static String centerCoordinationSelector(String centerCode) {
        String c = sanitize(centerCode);
        return TARGET_CENTER + " = '" + c + "' OR " + REQUESTING_CENTER + " = '" + c + "'";
    }

    /** Codes are alphanumeric identifiers; reject anything that could alter a selector expression. */
    private static String sanitize(String code) {
        if (code == null || !code.matches("[A-Za-z0-9_-]{1,20}")) {
            throw new IllegalArgumentException("Invalid code for a JMS selector: " + code);
        }
        return code;
    }
}

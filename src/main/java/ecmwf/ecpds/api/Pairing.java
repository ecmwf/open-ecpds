/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.api;

import java.io.Serializable;
import java.util.Map;

/** Transport objects of the pairing of a mobile application with a web user. */
public final class Pairing {
    private Pairing() {
    }

    /** A new request: what the application shows to the user and how often it may poll, in seconds. */
    public record Started(String requestId, String userCode, int expiresIn, int interval) implements Serializable {
    }

    /**
     * What an application gets when it asks for the result of its request: {@code pending}, {@code denied} or
     * {@code approved} with the token sealed to its public key.
     */
    public record Outcome(String state, Map<String, Object> sealed, String tokenId, String expiresAt, String name)
            implements Serializable {
    }

    /** What the user sees before approving. {@code createdAt} is in milliseconds since the epoch. */
    public record Description(String deviceName, String platform, String appVersion, String address, long createdAt,
            int secondsLeft, int days) implements Serializable {
    }
}

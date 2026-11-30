/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.function.BiConsumer;
import java.util.function.Function;

import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;

/** Shared processing for the Live Earth origin location form. */
public final class OriginLocationService {
    private OriginLocationService() {
    }

    public interface Resolver {
        String host() throws Exception;

        double[] location() throws Exception;
    }

    public static void process(final DataBaseInterface db, final boolean post, final Function<String, String> parameter,
            final BiConsumer<String, Object> attribute) {
        process(db, post, parameter, attribute, new Resolver() {
            public String host() throws Exception {
                return MasterManager.getMI().getLiveTransferOriginHost();
            }

            public double[] location() throws Exception {
                return MasterManager.getMI().getAutomaticLiveTransferOrigin();
            }
        });
    }

    public static void process(final DataBaseInterface db, final boolean post, final Function<String, String> parameter,
            final BiConsumer<String, Object> attribute, final Resolver resolver) {
        if (db != null && post) {
            final var automatic = "on".equalsIgnoreCase(parameter.apply("automaticLocation"))
                    || "true".equalsIgnoreCase(parameter.apply("automaticLocation"));
            if (automatic) {
                try {
                    db.clearOriginLocationOverride();
                    attribute.accept("olSuccess", "Origin Location reverted to automatic (GeoIP) resolution.");
                } catch (final Exception e) {
                    attribute.accept("olError", "Failed to store the setting: " + e.getMessage());
                }
            } else {
                final var latitude = parseCoordinate(parameter.apply("latitude"));
                final var longitude = parseCoordinate(parameter.apply("longitude"));
                if (latitude == null || longitude == null) {
                    attribute.accept("olError", "Please provide a valid latitude and longitude.");
                } else if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
                    attribute.accept("olError",
                            "Latitude must be between -90 and 90, and longitude between -180 and 180.");
                } else {
                    try {
                        db.setOriginLocationOverride(latitude, longitude);
                        attribute.accept("olSuccess", "Origin Location saved successfully.");
                    } catch (final Exception e) {
                        attribute.accept("olError", "Failed to store the setting: " + e.getMessage());
                    }
                }
            }
        }

        var automatic = true;
        double[] override = null;
        if (db != null) {
            try {
                automatic = db.isOriginLocationAutomatic();
                override = db.getOriginLocationOverride();
            } catch (final Exception e) {
                // Preserve the defaults or any successfully read state.
            }
        }
        attribute.accept("automaticLocation", automatic);
        attribute.accept("overrideLatitude", override != null ? override[0] : null);
        attribute.accept("overrideLongitude", override != null ? override[1] : null);
        String host = null;
        double[] location = null;
        try {
            host = resolver.host();
            location = resolver.location();
        } catch (final Exception e) {
            // The form displays unresolved values.
        }
        attribute.accept("resolvedHost", host);
        attribute.accept("resolvedLatitude", location != null ? location[0] : null);
        attribute.accept("resolvedLongitude", location != null ? location[1] : null);
    }

    private static Double parseCoordinate(final String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(text.trim());
        } catch (final NumberFormatException e) {
            return null;
        }
    }
}

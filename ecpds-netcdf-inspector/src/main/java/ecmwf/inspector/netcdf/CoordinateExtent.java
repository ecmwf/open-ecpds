// SPDX-License-Identifier: Apache-2.0
package ecmwf.inspector.netcdf;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Copy of ecmwf.ecpds.mover.service.CoordinateExtent (the worker has no access to the Mover classes): keep both in step.
 *
 * The geographic extent of a dataset computed from its latitude and longitude coordinate variables (NetCDF, Zarr),
 * for the map viewer. Pure computation on values handed over by a scanner; the scanner bounds what it reads.
 */
final class CoordinateExtent {
    /** The largest coordinate variable (number of values) a scanner may read. */
    static final int MAX_VALUES = 1_000_000;

    private static final Set<String> LATITUDE_UNITS = Set.of("degrees_north", "degree_north", "degrees_n", "degree_n",
            "degreesn", "degreen");
    private static final Set<String> LONGITUDE_UNITS = Set.of("degrees_east", "degree_east", "degrees_e", "degree_e",
            "degreese", "degreee");
    private static final Set<String> LATITUDE_NAMES = Set.of("lat", "latitude", "latitudes", "nav_lat");
    private static final Set<String> LONGITUDE_NAMES = Set.of("lon", "long", "longitude", "longitudes", "nav_lon");

    private CoordinateExtent() {
    }

    enum Role {
        LATITUDE, LONGITUDE
    }

    /**
     * Tells whether a variable is a latitude or a longitude.
     *
     * @param name
     *            the short name of the variable
     * @param units
     *            the units attribute, or null
     * @param standardName
     *            the standard_name attribute, or null
     *
     * @return the role, or null if the variable is neither
     */
    static Role role(final String name, final String units, final String standardName) {
        final var unit = units == null ? "" : units.trim().toLowerCase(Locale.ROOT);
        final var standard = standardName == null ? "" : standardName.trim().toLowerCase(Locale.ROOT);
        if (LATITUDE_UNITS.contains(unit) || "latitude".equals(standard)) {
            return Role.LATITUDE;
        }
        if (LONGITUDE_UNITS.contains(unit) || "longitude".equals(standard)) {
            return Role.LONGITUDE;
        }
        // Without units the name decides; with other units (metres, radians...) the variable is not in degrees.
        if (!unit.isEmpty() && !unit.startsWith("degree")) {
            return null;
        }
        final var lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (LATITUDE_NAMES.contains(lower)) {
            return Role.LATITUDE;
        }
        return LONGITUDE_NAMES.contains(lower) ? Role.LONGITUDE : null;
    }

    /** The values of one coordinate variable: range, and whether they form a regular, monotonic axis. */
    static final class Axis {
        private final String name;
        private double min = Double.POSITIVE_INFINITY;
        private double max = Double.NEGATIVE_INFINITY;
        private long count;
        private double previous = Double.NaN;
        private double step = Double.NaN;
        private boolean regular = true;

        Axis(final String name) {
            this.name = name;
        }

        /** Adds a value; NaN and infinite values (fill values) are ignored. */
        void add(final double value) {
            if (!Double.isFinite(value)) {
                regular = false;
                return;
            }
            min = Math.min(min, value);
            max = Math.max(max, value);
            count++;
            if (!Double.isNaN(previous)) {
                final var difference = value - previous;
                if (Double.isNaN(step)) {
                    step = difference;
                    regular &= difference != 0;
                } else if (Math.abs(difference - step) > 1e-3 * Math.abs(step) + 1e-9) {
                    regular = false;
                }
            }
            previous = value;
        }

        long count() {
            return count;
        }
    }

    private static String degrees(final double value) {
        return String.format(Locale.ROOT, "%.6f", value).replaceAll("0+$", "").replaceAll("\\.$", ".0");
    }

    /**
     * Combines a latitude and a longitude into an extent.
     *
     * @param latitude
     *            the latitude values
     * @param longitude
     *            the longitude values
     *
     * @return {@code extent} ("west,south,east,north" in degrees, east possibly above 180), {@code basis} ("cell edges"
     *         for a regular grid, "values" otherwise) and the variable names, or null if the values are not
     *         geographic coordinates
     */
    static Map<String, Object> result(final Axis latitude, final Axis longitude) {
        if (latitude == null || longitude == null || latitude.count == 0 || longitude.count == 0) {
            return null;
        }
        if (latitude.min < -90.0001 || latitude.max > 90.0001 || longitude.min < -360 || longitude.max > 360.0001) {
            return null;
        }
        var south = latitude.min;
        var north = latitude.max;
        var west = longitude.min;
        var east = longitude.max;
        final var cells = latitude.count >= 2 && longitude.count >= 2 && latitude.regular && longitude.regular;
        if (cells) {
            final var halfLatitude = Math.abs(latitude.step) / 2;
            final var halfLongitude = Math.abs(longitude.step) / 2;
            south = Math.max(-90, south - halfLatitude);
            north = Math.min(90, north + halfLatitude);
            west -= halfLongitude;
            east += halfLongitude;
            if (east - west >= 360 - 1e-6) {
                // A global grid: the whole circle, in the convention of the file.
                west = longitude.min < -90 ? -180 : 0;
                east = west + 360;
            } else if (west < -180) {
                west = -180;
            }
        }
        final var result = new LinkedHashMap<String, Object>();
        result.put("extent", degrees(west) + "," + degrees(south) + "," + degrees(east) + "," + degrees(north));
        result.put("basis", cells ? "cell edges" : "values");
        result.put("latitude", latitude.name);
        result.put("longitude", longitude.name);
        return result;
    }
}

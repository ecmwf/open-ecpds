// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.service.SqliteReader.Budget;
import ecmwf.ecpds.mover.service.SqliteReader.SchemaObject;
import ecmwf.ecpds.mover.service.SqliteReader.TableDef;

/** OGC GeoPackage: layers, extents, coordinate reference systems, geometry types and tile matrices. */
final class GeopackageInspectionScanner implements InspectionScanner {
    private static final int MAX_LEVELS_PER_TABLE = 64;
    private static final int MAX_TEXT_BYTES = 2048;

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var limits = SqliteReader.Limits.of("geopackage");
        final int maxRows = Math.max(1, Cnf.at("Inspection", "geopackageMaxRows", 5000));
        final int maxSrs = Math.max(1, Cnf.at("Inspection", "geopackageMaxSrs", 500));
        final int maxLayers = Math.max(1, Cnf.at("Inspection", "geopackageMaxLayers", 2000));
        final var reader = SqliteReader.open(input, limits);
        final var objects = new ArrayList<SchemaObject>();
        final var schemaBudget = new Budget(limits.maxPages());
        final var rowBudget = new Budget(limits.maxPages());
        final var countBudget = new Budget(limits.maxPages());
        boolean partial = !reader.schema(objects, schemaBudget);
        final Map<String, SchemaObject> byName = new HashMap<>();
        for (final SchemaObject object : objects) {
            if ("table".equalsIgnoreCase(object.type())) {
                byName.putIfAbsent(object.name().toLowerCase(Locale.ROOT), object);
            }
        }
        final boolean identified = reader.applicationId == 0x47504B47 || reader.applicationId == 0x47503130
                || reader.applicationId == 0x47503131;
        if (!identified && !byName.containsKey("gpkg_contents")) {
            throw new UnsupportedFormat("Not a GeoPackage (no GeoPackage application id or gpkg_contents table)");
        }
        final boolean[] complete = { true };
        final var contents = reader.rows(byName.get("gpkg_contents"), Math.min(maxRows, maxLayers), MAX_TEXT_BYTES,
                rowBudget, complete);
        final var geometry = group(
                reader.rows(byName.get("gpkg_geometry_columns"), maxRows, MAX_TEXT_BYTES, rowBudget, complete),
                "table_name");
        final var srsRows = reader.rows(byName.get("gpkg_spatial_ref_sys"), maxSrs, MAX_TEXT_BYTES, rowBudget,
                complete);
        final var matrixSets = group(
                reader.rows(byName.get("gpkg_tile_matrix_set"), maxRows, MAX_TEXT_BYTES, rowBudget, complete),
                "table_name");
        final var matrices = group(
                reader.rows(byName.get("gpkg_tile_matrix"), maxRows, MAX_TEXT_BYTES, rowBudget, complete),
                "table_name");
        final var extensionRows = reader.rows(byName.get("gpkg_extensions"), maxRows, MAX_TEXT_BYTES, rowBudget,
                complete);
        partial |= !complete[0] || contents.size() >= Math.min(maxRows, maxLayers);
        final Map<Long, Map<String, Object>> srsById = new HashMap<>();
        final var srsOut = new ArrayList<Map<String, Object>>();
        for (final var row : srsRows) {
            final Map<String, Object> srs = new LinkedHashMap<>();
            srs.put("srsId", row.get("srs_id"));
            srs.put("name", cut(row.get("srs_name"), 200));
            srs.put("organization", cut(row.get("organization"), 100));
            srs.put("organizationCoordsysId", row.get("organization_coordsys_id"));
            srs.put("definition", cut(row.get("definition"), 300));
            srsOut.add(srs);
            if (row.get("srs_id") instanceof Long id) {
                srsById.put(id, srs);
            }
        }
        final var extensionsOut = new ArrayList<Map<String, Object>>();
        final Map<String, List<String>> extensionsByTable = new HashMap<>();
        for (final var row : extensionRows) {
            final Map<String, Object> e = new LinkedHashMap<>();
            e.put("table", cut(row.get("table_name"), 200));
            e.put("column", cut(row.get("column_name"), 200));
            e.put("extension", cut(row.get("extension_name"), 200));
            e.put("scope", cut(row.get("scope"), 50));
            extensionsOut.add(e);
            if (row.get("table_name") instanceof String t && row.get("extension_name") instanceof String x) {
                final var list = extensionsByTable.computeIfAbsent(t.toLowerCase(Locale.ROOT), k -> new ArrayList<>());
                if (list.size() < 32) {
                    list.add(cut(x, 200));
                }
            }
        }
        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        int index = 0;
        for (final var row : contents) {
            final String table = row.get("table_name") instanceof String s ? s : null;
            if (table == null) {
                continue;
            }
            final String key = table.toLowerCase(Locale.ROOT);
            final String type = row.get("data_type") instanceof String s ? cut(s, 100) : null;
            final Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tableName", table);
            meta.put("dataType", type);
            meta.put("identifier", cut(row.get("identifier"), 200));
            meta.put("description", cut(row.get("description"), 500));
            meta.put("lastChange", cut(row.get("last_change"), 50));
            final Map<String, Object> extent = new LinkedHashMap<>();
            extent.put("minX", number(row.get("min_x")));
            extent.put("minY", number(row.get("min_y")));
            extent.put("maxX", number(row.get("max_x")));
            extent.put("maxY", number(row.get("max_y")));
            meta.put("extent", extent);
            Object srsId = row.get("srs_id");
            final var geo = first(geometry.get(key));
            final var set = first(matrixSets.get(key));
            if (srsId == null && geo != null) {
                srsId = geo.get("srs_id");
            }
            if (srsId == null && set != null) {
                srsId = set.get("srs_id");
            }
            meta.put("srsId", srsId);
            if (srsId instanceof Long id && srsById.get(id) != null) {
                final var srs = srsById.get(id);
                final Map<String, Object> crs = new LinkedHashMap<>();
                crs.put("name", srs.get("name"));
                crs.put("organization", srs.get("organization"));
                crs.put("code", srs.get("organizationCoordsysId"));
                final Object org = srs.get("organization");
                crs.put("label", org instanceof String o && srs.get("organizationCoordsysId") != null
                        ? o.toUpperCase(Locale.ROOT) + ":" + srs.get("organizationCoordsysId") : null);
                meta.put("crs", crs);
            }
            String geometryType = null;
            if (geo != null) {
                geometryType = cut(geo.get("geometry_type_name"), 50);
                meta.put("geometryColumn", cut(geo.get("column_name"), 200));
                meta.put("geometryType", geometryType);
                meta.put("hasZ", geo.get("z"));
                meta.put("hasM", geo.get("m"));
            }
            if (set != null) {
                final Map<String, Object> s = new LinkedHashMap<>();
                s.put("minX", number(set.get("min_x")));
                s.put("minY", number(set.get("min_y")));
                s.put("maxX", number(set.get("max_x")));
                s.put("maxY", number(set.get("max_y")));
                meta.put("tileMatrixSet", s);
            }
            final var levels = matrices.get(key);
            if (levels != null) {
                final var out = new ArrayList<Map<String, Object>>();
                long min = Long.MAX_VALUE;
                long max = Long.MIN_VALUE;
                for (final var level : levels) {
                    if (level.get("zoom_level") instanceof Long z) {
                        min = Math.min(min, z);
                        max = Math.max(max, z);
                    }
                    if (out.size() < MAX_LEVELS_PER_TABLE) {
                        final Map<String, Object> l = new LinkedHashMap<>();
                        l.put("zoom", level.get("zoom_level"));
                        l.put("matrixWidth", level.get("matrix_width"));
                        l.put("matrixHeight", level.get("matrix_height"));
                        l.put("tileWidth", level.get("tile_width"));
                        l.put("tileHeight", level.get("tile_height"));
                        out.add(l);
                    }
                }
                if (min <= max) {
                    meta.put("zoomMin", min);
                    meta.put("zoomMax", max);
                }
                meta.put("tileMatrices", out);
                meta.put("tileMatrixCount", levels.size());
            }
            meta.put("rtreeIndex", hasRtree(objects, key));
            final var ext = extensionsByTable.get(key);
            if (ext != null) {
                meta.put("extensions", ext);
            }
            long rows = -1;
            final SchemaObject object = byName.get(key);
            if (object == null) {
                meta.put("rowsNote", "table is missing");
            } else {
                final TableDef def = reader.parseCreate(object.sql());
                if (def.virtual() || def.withoutRowid() || object.rootPage() <= 0) {
                    meta.put("rowsNote", "not counted");
                } else {
                    rows = reader.countRows(object.rootPage(), countBudget);
                }
            }
            meta.put("rows", rows < 0 ? null : rows);
            if (rows < 0 && !meta.containsKey("rowsNote")) {
                meta.put("rowsNote", "not counted");
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", ++index);
            field.put("metadata", meta);
            fields.add(field);
            final Map<String, String> identity = new LinkedHashMap<>();
            identity.put("format", "geopackage");
            identity.put("kind", type == null ? "unknown" : type);
            if (geometryType != null) {
                identity.put("geometryType", geometryType);
            }
            observations.add(new Observation(identity, type == null ? "unknown" : "supported"));
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "GeoPackage");
        SqliteInspectionScanner.header(reader, metadata);
        final long version = reader.userVersion;
        metadata.put("geopackageVersion",
                version >= 10000 ? version / 10000 + "." + version / 100 % 100 + "." + version % 100 : null);
        metadata.put("layerCount", fields.size());
        metadata.put("tables", byName.size());
        metadata.put("spatialRefSystems", srsOut);
        metadata.put("extensions", extensionsOut);
        metadata.put("pagesRead", schemaBudget.used() + rowBudget.used() + countBudget.used() + 1);
        metadata.put("fetchedBytes", reader.fetched());
        metadata.put("scope", reader.random()
                ? "GeoPackage metadata tables only; feature rows, tiles and geometries are not read (counts only for small tables)"
                : "header and first page only; the stream does not support random access");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "geopackage", "kind", "database"), "supported"));
        }
        if (partial || reader.truncated) {
            observations.replaceAll(item -> new Observation(item.identity(), "unknown"));
        }
        consumer.accept(record, observations);
        if (partial) {
            throw new Partial("GeoPackage metadata exceeds inspection limits or needs random access");
        }
    }

    private static boolean hasRtree(final List<SchemaObject> objects, final String key) {
        final String prefix = "rtree_" + key + "_";
        for (final SchemaObject object : objects) {
            if (object.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, List<Map<String, Object>>> group(final List<Map<String, Object>> rows,
            final String column) {
        final Map<String, List<Map<String, Object>>> result = new HashMap<>();
        for (final var row : rows) {
            if (row.get(column) instanceof String name) {
                result.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(row);
            }
        }
        return result;
    }

    private static Map<String, Object> first(final List<Map<String, Object>> list) {
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    private static Object number(final Object value) {
        if (value instanceof Double d && (d.isNaN() || d.isInfinite())) {
            return null;
        }
        return value instanceof Long || value instanceof Double ? value : null;
    }

    private static String cut(final Object value, final int max) {
        return value instanceof String s ? SqliteInspectionScanner.cut(s, max) : null;
    }
}

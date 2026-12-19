// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ecmwf.ecpds.mover.service.SqliteReader.Budget;
import ecmwf.ecpds.mover.service.SqliteReader.Column;
import ecmwf.ecpds.mover.service.SqliteReader.SchemaObject;
import ecmwf.ecpds.mover.service.SqliteReader.TableDef;

/** SQLite 3 database structure: header, tables, indexes, views and triggers. Table data are never scanned. */
final class SqliteInspectionScanner implements InspectionScanner {
    static final int SQL_CHARS = 500;

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var limits = SqliteReader.Limits.of("sqlite");
        final var reader = SqliteReader.open(input, limits);
        final var objects = new ArrayList<SchemaObject>();
        final var schemaBudget = new Budget(limits.maxPages());
        final var countBudget = new Budget(limits.maxPages());
        final boolean complete = reader.schema(objects, schemaBudget);
        final var columnBudget = new int[] { limits.maxColumns() };
        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        final int[] counts = new int[4];
        boolean gpkg = false;
        boolean partial = !complete;
        int index = 0;
        for (final SchemaObject object : objects) {
            final String kind = object.type().toLowerCase(Locale.ROOT);
            final int slot = switch (kind) {
            case "table" -> 0;
            case "index" -> 1;
            case "view" -> 2;
            case "trigger" -> 3;
            default -> -1;
            };
            if (slot < 0) {
                continue;
            }
            counts[slot]++;
            gpkg |= object.name().equalsIgnoreCase("gpkg_contents");
            final var meta = describe(reader, object, kind, columnBudget, countBudget);
            partial |= meta.remove("#partial") != null;
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", ++index);
            field.put("metadata", meta);
            fields.add(field);
            observations.add(new Observation(Map.of("format", "sqlite", "kind", kind), "supported"));
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "SQLite 3");
        header(reader, metadata);
        metadata.put("tables", counts[0]);
        metadata.put("indexes", counts[1]);
        metadata.put("views", counts[2]);
        metadata.put("triggers", counts[3]);
        final boolean gpkgId = reader.applicationId == 0x47504B47 || reader.applicationId == 0x47503130
                || reader.applicationId == 0x47503131;
        if (gpkgId || gpkg) {
            metadata.put("hint", "GeoPackage (inspect it with the GeoPackage inspector)");
        }
        metadata.put("pagesRead", schemaBudget.used() + countBudget.used() + 1);
        metadata.put("fetchedBytes", reader.fetched());
        if (!reader.random()) {
            metadata.put("scope", "header and first page only; the stream does not support random access");
        } else {
            metadata.put("scope", "schema only; table rows are not read (counts only for small tables)");
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "sqlite", "kind", "database"), "supported"));
        }
        if (partial || reader.truncated) {
            observations.replaceAll(item -> new Observation(item.identity(), "unknown"));
        }
        consumer.accept(record, observations);
        if (partial) {
            throw new Partial("SQLite schema exceeds inspection limits or needs random access");
        }
    }

    static void header(final SqliteReader reader, final Map<String, Object> metadata) {
        metadata.put("pageSize", reader.pageSize);
        metadata.put("pageCount", reader.pageCount);
        metadata.put("declaredPageCount", reader.sizeFromHeader ? reader.headerPages : null);
        if (reader.fileLength > 0) {
            metadata.put("fileBytes", reader.fileLength);
        }
        metadata.put("truncatedFile", reader.truncated);
        metadata.put("textEncoding", reader.encodingName());
        metadata.put("fileFormatWrite", reader.writeVersion == 1 ? "legacy"
                : reader.writeVersion == 2 ? "WAL" : "unknown (" + reader.writeVersion + ")");
        metadata.put("fileFormatRead", reader.readVersion == 1 ? "legacy"
                : reader.readVersion == 2 ? "WAL" : "unknown (" + reader.readVersion + ")");
        metadata.put("walMode", reader.writeVersion == 2 || reader.readVersion == 2);
        metadata.put("reservedBytesPerPage", reader.reserved);
        metadata.put("freelistPages", reader.freelistPages);
        metadata.put("schemaCookie", reader.schemaCookie);
        metadata.put("schemaFormat", reader.schemaFormat);
        metadata.put("userVersion", reader.userVersion);
        metadata.put("applicationId", reader.applicationId == 0 ? null : reader.applicationName());
        metadata.put("autoVacuum",
                reader.largestRoot == 0 ? "none" : reader.incrementalVacuum != 0 ? "incremental" : "full");
        metadata.put("versionValidFor", reader.versionValidFor);
        metadata.put("sqliteVersion", reader.versionText());
    }

    static String cut(final String text, final int max) {
        return text == null ? null : text.length() <= max ? text : text.substring(0, max);
    }

    /** Describes one schema object; the key "#partial" is set when a cap was hit. */
    private static Map<String, Object> describe(final SqliteReader reader, final SchemaObject object, final String kind,
            final int[] columnBudget, final Budget countBudget) throws IOException {
        final Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", kind);
        meta.put("name", object.name());
        meta.put("tableName", object.table());
        meta.put("rootPage", object.rootPage());
        meta.put("internal", object.name().toLowerCase(Locale.ROOT).startsWith("sqlite_"));
        if (object.sql() != null) {
            meta.put("sql", cut(object.sql(), SQL_CHARS));
            meta.put("sqlTruncated", object.sql().length() > SQL_CHARS || object.sqlTruncated());
        }
        if (!"table".equals(kind)) {
            return meta;
        }
        final TableDef def = reader.parseCreate(object.sql());
        meta.put("virtual", def.virtual());
        if (def.virtual()) {
            meta.put("module", def.module());
        }
        meta.put("withoutRowid", def.withoutRowid());
        final var columns = new ArrayList<Map<String, Object>>();
        for (final Column column : def.columns()) {
            if (columnBudget[0] <= 0) {
                meta.put("columnsOmitted", true);
                meta.put("#partial", true);
                break;
            }
            columnBudget[0]--;
            final Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", column.name());
            c.put("type", column.type());
            c.put("primaryKey", column.primaryKey());
            c.put("notNull", column.notNull());
            columns.add(c);
        }
        meta.put("columns", columns);
        meta.put("columnCount", def.columns().size());
        if (def.columnsTruncated()) {
            meta.put("columnsTruncated", true);
        }
        long rows = -1;
        String note = "not counted";
        if (def.virtual() || object.rootPage() <= 0) {
            note = "virtual table";
        } else if (def.withoutRowid()) {
            note = "WITHOUT ROWID table, not counted";
        } else if (reader.random() || object.rootPage() == 1) {
            rows = reader.countRows(object.rootPage(), countBudget);
        }
        meta.put("rows", rows < 0 ? null : rows);
        if (rows < 0) {
            meta.put("rowsNote", note);
        }
        return meta;
    }
}

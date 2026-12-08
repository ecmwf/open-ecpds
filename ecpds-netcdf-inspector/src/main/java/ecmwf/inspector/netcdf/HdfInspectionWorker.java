// SPDX-License-Identifier: Apache-2.0
package ecmwf.inspector.netcdf;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.channels.WritableByteChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.ObjectMapper;

import ucar.ma2.DataType;
import ucar.nc2.Attribute;
import ucar.nc2.Dimension;
import ucar.nc2.Group;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.Variable;
import ucar.nc2.internal.iosp.hdf5.H5iospNew;
import ucar.unidata.io.RandomAccessFile;

/** One inspection per process; the parent must enforce process resource limits and a deadline. */
public final class HdfInspectionWorker {
    private static final int RANGE_SIZE = 64 * 1024;
    private static final int MAX_RESULT_BYTES = 1024 * 1024;
    private static final int MAX_ELEMENTS = 4096;
    private static final int MAX_TEXT = 4096;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_ATTRIBUTE_VALUES = 1024;
    private static final String LOCATION = "inspection-synthetic";
    private static final String SCOPE = "CDM-exposed structural metadata only; not full HDF5 validation. "
            + "HDF-EOS enhancement is disabled. Library opening may read metadata stored in datasets.";

    private HdfInspectionWorker() {
    }

    public static void main(final String[] args) {
        Thread.ofPlatform().daemon().name("hdf-worker-deadline").start(() -> {
            try {
                Thread.sleep(30_000);
                Runtime.getRuntime().halt(124);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        final int status = execute();
        System.exit(status);
    }

    private static int execute() {
        try {
            final var output = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out)));
            // Third-party diagnostics must neither corrupt framing nor disclose file metadata.
            final var discard = new PrintStream(OutputStream.nullOutputStream());
            System.setOut(discard);
            System.setErr(discard);
            final var input = new DataInputStream(new BufferedInputStream(System.in));
            final long size = input.readLong();
            if (size < 0) {
                throw failure();
            }
            final var capture = new Capture();
            final Map<String, Object> result;
            try (var raf = new RangeFile(input, output, size)) {
                H5iospNew.useHdfEos(false);
                if (!new H5iospNew().isValidFile(raf)) {
                    throw failure();
                }
                raf.checkFailure();
                try (var file = NetcdfFiles.open(raf, LOCATION, null, null)) {
                    raf.checkFailure();
                    if (!(file.getIosp() instanceof H5iospNew)) {
                        throw failure();
                    }
                    result = capture.result(file.getRootGroup(), file.getFileTypeId());
                }
                // IOSP probing and metadata handling can swallow I/O exceptions.
                raf.checkFailure();
            }
            final var json = new ObjectMapper();
            byte[] bytes;
            final var bounded = new ResultBuffer();
            try {
                json.writeValue(bounded, result);
                bytes = bounded.bytes();
            } catch (final IOException tooLarge) {
                if (!bounded.exceeded) {
                    throw tooLarge;
                }
                bytes = json.writeValueAsBytes(capture.overflowResult());
            }
            if (bytes.length > MAX_RESULT_BYTES) {
                throw failure();
            }
            output.writeByte(2);
            output.writeInt(bytes.length);
            output.write(bytes);
            output.flush();
            return 0;
        } catch (final Throwable failure) {
            // No exception text or stack trace: either may contain untrusted metadata.
            return 1;
        }
    }

    private static IOException failure() {
        return new IOException("Inspection failed");
    }

    private static final class RangeFile extends RandomAccessFile {
        private final DataInputStream input;
        private final DataOutputStream output;
        private final long size;
        private boolean failed;

        RangeFile(final DataInputStream input, final DataOutputStream output, final long size) {
            super(RANGE_SIZE);
            this.input = input;
            this.output = output;
            this.size = size;
            location = LOCATION;
        }

        void checkFailure() throws IOException {
            if (failed) {
                throw failure();
            }
        }

        @Override
        public long length() {
            return size;
        }

        @Override
        public long getLastModified() {
            return 0;
        }

        @Override
        protected int read_(final long position, final byte[] target, final int offset, final int length)
                throws IOException {
            checkFailure();
            try {
                Objects.checkFromIndexSize(offset, length, target.length);
                if (position < 0) {
                    throw failure();
                }
                if (length == 0) {
                    return 0;
                }
                if (position >= size) {
                    return -1;
                }
                final int wanted = (int) Math.min(length, size - position);
                int received = 0;
                while (received < wanted) {
                    final int request = Math.min(RANGE_SIZE, wanted - received);
                    output.writeByte(1);
                    output.writeLong(position + received);
                    output.writeInt(request);
                    output.flush();
                    final int count = input.readInt();
                    // EOF before the announced source size is a truncated source, not a clean EOF.
                    if (count <= 0 || count > request) {
                        throw failure();
                    }
                    input.readFully(target, offset + received, count);
                    received += count;
                }
                return received;
            } catch (final IOException | RuntimeException error) {
                failed = true;
                throw failure();
            }
        }

        @Override
        public long readToByteChannel(final WritableByteChannel destination, final long offset, final long count)
                throws IOException {
            // The superclass bypasses read_ and accesses a local file channel.
            failed = true;
            throw failure();
        }
    }

    private static final class Capture {
        private int elements;
        private boolean partial;
        private String format = "HDF5";
        private final List<Map<String, Object>> fields = new ArrayList<>();
        private final List<Map<String, Object>> identities = new ArrayList<>();
        private final List<Map<String, Object>> groups = new ArrayList<>();

        private boolean take() {
            if (elements == MAX_ELEMENTS) {
                partial = true;
                return false;
            }
            elements++;
            return true;
        }

        private String text(final String value) {
            if (value == null) {
                partial = true;
                return null;
            }
            final int end = textEnd(value);
            if (end == value.length()) {
                return value;
            }
            partial = true;
            return value.substring(0, end);
        }

        private static int textEnd(final String value) {
            int bytes = 0;
            int end = 0;
            while (end < value.length()) {
                final int point = value.codePointAt(end);
                final int width = point <= 0x7f ? 1 : point <= 0x7ff ? 2 : point <= 0xffff ? 3 : 4;
                if (width > MAX_TEXT - bytes) {
                    break;
                }
                bytes += width;
                end += Character.charCount(point);
            }
            return end;
        }

        private String path(final String parent, final String name) {
            if (name == null || name.isEmpty() || name.length() > MAX_TEXT
                    || parent.length() + name.length() + ("/".equals(parent) ? 0 : 1) > MAX_TEXT) {
                partial = true;
                return null;
            }
            final String result = ("/".equals(parent) ? parent : parent + "/") + name;
            if (textEnd(result) != result.length()) {
                partial = true;
                return null;
            }
            return result;
        }

        Map<String, Object> result(final Group root, final String fileType) {
            format = fileType;
            final var metadata = group(root, "/", 0);
            metadata.put("format", format);
            metadata.put("scope", SCOPE);
            metadata.put("groups", groups);
            return envelope(metadata, fields, identities);
        }

        private Map<String, Object> group(final Group group, final String path, final int depth) {
            final Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("path", path);
            final var dimensions = new ArrayList<Map<String, Object>>();
            metadata.put("dimensions", dimensions);
            take();
            if (!group.getEnumTypedefs().isEmpty() || "HDFEOS_INFORMATION".equals(group.getShortName())) {
                partial = true;
                metadata.put("omitted", "Enum definitions or HDF-EOS interpretation are not represented");
            }
            for (final var dimension : group.getDimensions()) {
                if (!take()) {
                    break;
                }
                final var name = path(path, dimension.getShortName());
                if (name != null) {
                    dimensions.add(Map.of("name", name, "length", dimension.getLength(), "unlimited",
                            dimension.isUnlimited(), "variableLength", dimension.isVariableLength()));
                }
            }
            metadata.put("attributes", attributes(group.attributes()));
            for (final var variable : group.getVariables()) {
                if (!take()) {
                    break;
                }
                variable(variable, path);
            }
            for (final var child : group.getGroups()) {
                if (depth == MAX_DEPTH || elements == MAX_ELEMENTS) {
                    partial = true;
                    break;
                }
                final var childPath = path(path, child.getShortName());
                if (childPath != null) {
                    groups.add(group(child, childPath, depth + 1));
                }
            }
            return metadata;
        }

        private void variable(final Variable variable, final String parent) {
            final var name = path(parent, variable.getShortName());
            if (name == null) {
                return;
            }
            final var dataType = variable.getDataType();
            final var type = dataType == null ? "unknown" : dataType.toString();
            final Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("name", name);
            metadata.put("type", type);
            final var dimensions = new ArrayList<Map<String, Object>>();
            metadata.put("dimensions", dimensions);
            for (final var dimension : variable.getDimensions()) {
                if (!take()) {
                    break;
                }
                final Map<String, Object> description = new LinkedHashMap<>();
                description.put("length", dimension.getLength());
                description.put("unlimited", dimension.isUnlimited());
                description.put("variableLength", dimension.isVariableLength());
                if (dimension.isShared()) {
                    description.put("name", dimensionPath(dimension));
                }
                dimensions.add(description);
            }
            metadata.put("attributes", attributes(variable.attributes()));
            if (!simple(dataType) && dataType != DataType.CHAR && dataType != DataType.BOOLEAN) {
                partial = true;
                metadata.put("omitted", "Detailed metadata for this type are not represented");
            }
            fields.add(Map.of("index", fields.size() + 1, "metadata", metadata));
            identities.add(Map.of("format", format, "kind", "variable", "name", name, "type", type));
        }

        private String dimensionPath(final Dimension dimension) {
            final var owner = dimension.getGroup();
            final var parts = new ArrayList<String>();
            for (var group = owner; group != null && !group.isRoot(); group = group.getParentGroup()) {
                if (parts.size() == MAX_DEPTH) {
                    partial = true;
                    return null;
                }
                parts.add(group.getShortName());
            }
            String result = "/";
            for (int i = parts.size() - 1; i >= 0; i--) {
                result = path(result, parts.get(i));
                if (result == null) {
                    return null;
                }
            }
            return path(result, dimension.getShortName());
        }

        private List<Map<String, Object>> attributes(final Iterable<Attribute> source) {
            final var result = new ArrayList<Map<String, Object>>();
            for (final var attribute : source) {
                if (!take()) {
                    break;
                }
                final Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("name", text(attribute.getShortName()));
                final var type = attribute.getDataType();
                metadata.put("type", type == null ? "unknown" : type.toString());
                final int count = attribute.getLength();
                metadata.put("count", count);
                final var values = new ArrayList<Object>();
                metadata.put("values", values);
                if (count < 0 || !simple(type)) {
                    partial = true;
                    metadata.put("omitted", "Attribute type is not represented");
                } else {
                    final int limit = Math.min(count, MAX_ATTRIBUTE_VALUES);
                    for (int i = 0; i < limit; i++) {
                        if (!take()) {
                            break;
                        }
                        final Object value = type == DataType.STRING ? text(attribute.getStringValue(i))
                                : number(attribute.getNumericValue(i), type);
                        values.add(value);
                    }
                    if (values.size() < count) {
                        partial = true;
                        metadata.put("omitted", "Attribute values exceed capture limits");
                    }
                }
                result.add(metadata);
            }
            return result;
        }

        private Object number(final Number value, final DataType type) {
            if (value == null) {
                partial = true;
                return null;
            }
            return switch (type) {
            case UBYTE -> Byte.toUnsignedInt(value.byteValue());
            case USHORT -> Short.toUnsignedInt(value.shortValue());
            case UINT -> Integer.toUnsignedLong(value.intValue());
            case ULONG -> Long.toUnsignedString(value.longValue());
            case FLOAT -> Float.isFinite(value.floatValue()) ? value : Float.toString(value.floatValue());
            case DOUBLE -> Double.isFinite(value.doubleValue()) ? value : Double.toString(value.doubleValue());
            default -> value;
            };
        }

        private static boolean simple(final DataType type) {
            return type != null && switch (type) {
            case BYTE, UBYTE, SHORT, USHORT, INT, UINT, LONG, ULONG, FLOAT, DOUBLE, STRING -> true;
            default -> false;
            };
        }

        Map<String, Object> overflowResult() {
            partial = true;
            return envelope(Map.of("format", format, "scope", SCOPE, "omitted", "Metadata exceed result limit"),
                    List.of(), List.of());
        }

        private Map<String, Object> envelope(final Map<String, Object> metadata,
                final List<Map<String, Object>> capturedFields, final List<Map<String, Object>> capturedIdentities) {
            final var observations = new ArrayList<Map<String, Object>>();
            final var source = capturedIdentities.isEmpty()
                    ? List.<Map<String, Object>> of(
                            Map.of("format", format, "kind", "dataset", "name", "/", "type", "dataset"))
                    : capturedIdentities;
            for (final var identity : source) {
                observations.add(Map.of("identity", identity, "status", partial ? "unknown" : "supported"));
            }
            return Map.of("record", Map.of("metadata", metadata, "fields", capturedFields), "observations",
                    observations, "partial", partial);
        }
    }

    private static final class ResultBuffer extends OutputStream {
        private final byte[] data = new byte[MAX_RESULT_BYTES];
        private int size;
        private boolean exceeded;

        @Override
        public void write(final int value) throws IOException {
            if (size == data.length) {
                exceeded = true;
                throw failure();
            }
            data[size++] = (byte) value;
        }

        @Override
        public void write(final byte[] bytes, final int offset, final int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            if (length > data.length - size) {
                exceeded = true;
                throw failure();
            }
            System.arraycopy(bytes, offset, data, size, length);
            size += length;
        }

        byte[] bytes() {
            return java.util.Arrays.copyOf(data, size);
        }
    }
}

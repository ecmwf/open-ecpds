// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;

/** Header/structure inspection only; image samples and ancillary metadata are not decoded. */
final class ImageInspectionScanner implements InspectionScanner {
    static final long MAX_READ = 64L * 1024 * 1024;
    private static final byte[] PNG = { (byte) 137, 80, 78, 71, 13, 10, 26, 10 };

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var reader = new Reader(input);
        final Map<String, String> metadata = new LinkedHashMap<>();
        try {
            final int first = reader.u8();
            if (first == 137) {
                for (int i = 1; i < PNG.length; i++) {
                    if (reader.u8() != (PNG[i] & 255)) {
                        throw unsupported("Unrecognized image signature");
                    }
                }
                png(reader, metadata);
            } else if (first == 255) {
                if (reader.u8() != 216) {
                    throw unsupported("Unrecognized image signature");
                }
                jpeg(reader, metadata);
            } else {
                throw unsupported("Unrecognized image signature");
            }
        } catch (final Truncated truncated) {
            throw invalid("Truncated image");
        } catch (final Partial partial) {
            if (metadata.containsKey("width")) {
                emit(consumer, metadata, true);
            }
            throw partial;
        }
        emit(consumer, metadata, false);
    }

    private static void png(final Reader r, final Map<String, String> m) throws IOException {
        m.put("format", "PNG");
        boolean header = false;
        boolean data = false;
        boolean dataEnded = false;
        boolean palette = false;
        int colorType = -1;
        for (int chunks = 0; chunks < 100_000; chunks++) {
            final long size = r.u32();
            if (size > 0x7fffffffL) {
                throw invalid("Invalid PNG chunk length");
            }
            final byte[] type = r.bytes(4);
            final String name = new String(type, StandardCharsets.ISO_8859_1);
            for (final byte b : type) {
                if (!((b >= 'A' && b <= 'Z') || (b >= 'a' && b <= 'z'))) {
                    throw invalid("Invalid PNG chunk type");
                }
            }
            if ((type[2] & 32) != 0) {
                throw invalid("Invalid PNG reserved chunk bit");
            }
            if (!header && !"IHDR".equals(name)) {
                throw invalid("PNG must start with IHDR");
            }
            if ("IHDR".equals(name)) {
                if (header || size != 13) {
                    throw invalid("Invalid PNG IHDR length or order");
                }
                final byte[] body = r.bytes(13);
                final CRC32 crc = new CRC32();
                crc.update(type);
                crc.update(body);
                if (r.u32() != crc.getValue()) {
                    throw invalid("Invalid PNG IHDR checksum");
                }
                final long width = u32(body, 0), height = u32(body, 4);
                final int depth = body[8] & 255, color = body[9] & 255;
                final boolean legalDepth = switch (color) {
                case 0 -> depth == 1 || depth == 2 || depth == 4 || depth == 8 || depth == 16;
                case 2, 4, 6 -> depth == 8 || depth == 16;
                case 3 -> depth == 1 || depth == 2 || depth == 4 || depth == 8;
                default -> false;
                };
                if (width == 0 || height == 0 || width > 0x7fffffffL || height > 0x7fffffffL || !legalDepth
                        || body[10] != 0 || body[11] != 0 || (body[12] != 0 && body[12] != 1)) {
                    throw invalid("Invalid PNG IHDR values");
                }
                m.put("width", Long.toString(width));
                m.put("height", Long.toString(height));
                m.put("bitDepth", Integer.toString(depth));
                m.put("colorType", Integer.toString(color));
                colorType = color;
                header = true;
            } else if ("IEND".equals(name)) {
                if (size != 0 || !data || colorType == 3 && !palette) {
                    throw invalid("Invalid PNG IEND");
                }
                final CRC32 crc = new CRC32();
                crc.update(type);
                if (r.u32() != crc.getValue()) {
                    throw invalid("Invalid PNG IEND checksum");
                }
                if (r.optionalU8() >= 0) {
                    throw partial("Trailing image data is not inspected");
                }
                return;
            } else {
                if ("acTL".equals(name) || "fcTL".equals(name) || "fdAT".equals(name)) {
                    throw partial("Animated PNG is not supported");
                }
                if ("IDAT".equals(name)) {
                    if (dataEnded || colorType == 3 && !palette) {
                        throw invalid("Invalid PNG image data order");
                    }
                    data = true;
                } else {
                    dataEnded |= data;
                    if ("PLTE".equals(name)) {
                        if (palette || data || colorType == 0 || colorType == 4 || size == 0 || size > 768
                                || size % 3 != 0) {
                            throw invalid("Invalid PNG palette");
                        }
                        palette = true;
                    } else if ((type[0] & 32) == 0) {
                        throw partial("Unsupported PNG critical chunk");
                    }
                }
                r.skip(size);
                r.skip(4); // Chunk payload checksums are not verified without reading payload.
            }
        }
        throw partial("PNG chunk limit exceeded");
    }

    private static void jpeg(final Reader r, final Map<String, String> m) throws IOException {
        m.put("format", "JPEG");
        boolean frame = false;
        boolean scanned = false;
        boolean inScan = false;
        for (int markers = 0; markers < 100_000; markers++) {
            int marker;
            if (inScan) {
                do {
                    while (r.u8() != 255) {
                        // Entropy-coded bytes are inspected only for marker framing.
                    }
                    do {
                        marker = r.u8();
                    } while (marker == 255);
                } while (marker == 0 || marker >= 0xd0 && marker <= 0xd7);
                inScan = false;
            } else {
                if (r.u8() != 255) {
                    throw invalid("Invalid JPEG marker");
                }
                do {
                    marker = r.u8();
                } while (marker == 255);
            }
            if (marker == 0xd9) {
                if (!frame || !scanned) {
                    throw invalid("JPEG has no image scan");
                }
                if (r.optionalU8() >= 0) {
                    throw partial("Trailing image data is not inspected");
                }
                return;
            }
            if (marker == 0 || marker == 0xd8 || marker >= 0xd0 && marker <= 0xd7) {
                throw invalid("Unexpected JPEG marker");
            }
            if (marker == 1) {
                continue;
            }
            final int length = r.u16();
            if (length < 2) {
                throw invalid("Invalid JPEG segment length");
            }
            final int payload = length - 2;
            final boolean sof = marker >= 0xc0 && marker <= 0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc;
            if (sof) {
                if (payload < 6 || frame) {
                    throw invalid("Invalid JPEG frame");
                }
                final int precision = r.u8(), height = r.u16(), width = r.u16(), components = r.u8();
                if (height == 0) {
                    throw partial("JPEG deferred height is not supported");
                }
                if (precision == 0 || width == 0 || components == 0 || payload != 6 + 3 * components) {
                    throw invalid("Invalid JPEG frame dimensions or components");
                }
                r.skip(payload - 6);
                m.put("width", Integer.toString(width));
                m.put("height", Integer.toString(height));
                m.put("bitDepth", Integer.toString(precision));
                m.put("components", Integer.toString(components));
                frame = true;
            } else {
                if (marker == 0xda) {
                    if (!frame || payload < 4) {
                        throw invalid("Invalid JPEG scan");
                    }
                    final int components = r.u8();
                    if (components == 0 || payload != 4 + 2 * components) {
                        throw invalid("Invalid JPEG scan components");
                    }
                    r.skip(payload - 1);
                    inScan = true;
                    scanned = true;
                } else {
                    r.skip(payload);
                }
            }
        }
        throw partial("JPEG marker limit exceeded");
    }

    static void emit(final Consumer consumer, final Map<String, String> metadata, final boolean incomplete)
            throws IOException {
        final var field = new LinkedHashMap<String, Object>();
        field.put("index", 1);
        field.put("metadata", metadata);
        field.put("diagnosticKind", null);
        field.put("diagnostic", null);
        final var message = new LinkedHashMap<String, Object>();
        message.put("metadata", metadata);
        message.put("diagnosticKind", null);
        message.put("diagnostic", null);
        if (incomplete) {
            message.put("incomplete", true);
        }
        message.put("limitations", List.of(
                "Image samples and EXIF are not decoded; PNG checksums other than IHDR and IEND are not verified."));
        message.put("fields", List.of(field));
        consumer.accept(message, List.of(new Observation(new LinkedHashMap<>(metadata), "supported")));
    }

    static InvalidFormat invalid(final String message) {
        return new InvalidFormat(message);
    }

    static UnsupportedFormat unsupported(final String message) {
        return new UnsupportedFormat(message);
    }

    static Partial partial(final String message) {
        return new Partial(message);
    }

    static final class Truncated extends EOFException {
        private static final long serialVersionUID = 1L;
    }

    static long u32(final byte[] b, final int offset) {
        return ((long) (b[offset] & 255) << 24) | ((long) (b[offset + 1] & 255) << 16)
                | ((long) (b[offset + 2] & 255) << 8) | (b[offset + 3] & 255);
    }

    /** Bounded physical reads; range-backed streams can skip payload without fetching it. */
    static final class Reader {
        final InputStream input;
        long position;
        long read;
        private final byte[] scratch = new byte[8192];

        Reader(final InputStream input) {
            this.input = input;
        }

        int u8() throws IOException {
            final int b = optionalU8();
            if (b < 0) {
                throw new Truncated();
            }
            return b;
        }

        int optionalU8() throws IOException {
            if (read >= MAX_READ) {
                throw partial("Inspection read limit exceeded");
            }
            final int b = input.read();
            if (b < 0) {
                return -1;
            }
            read++;
            position++;
            return b;
        }

        int u16() throws IOException {
            return u8() << 8 | u8();
        }

        long u32() throws IOException {
            return (long) u16() << 16 | u16();
        }

        byte[] bytes(final int count) throws IOException {
            final byte[] b = new byte[count];
            for (int i = 0; i < count; i++) {
                b[i] = (byte) u8();
            }
            return b;
        }

        void skip(long count) throws IOException {
            if (count < 0 || count > Long.MAX_VALUE - position) {
                throw invalid("Invalid section length");
            }
            if (input instanceof PayloadSkipper skipper) {
                while (count > 0) {
                    final long n = skipper.skipPayload(count);
                    if (n <= 0) {
                        throw new Truncated();
                    }
                    if (n > count) {
                        throw new IOException("Invalid payload skip");
                    }
                    position += n;
                    count -= n;
                }
            } else {
                while (count > 0) {
                    if (read >= MAX_READ) {
                        throw partial("Inspection read limit exceeded");
                    }
                    final int n = input.read(scratch, 0,
                            (int) Math.min(count, Math.min(scratch.length, MAX_READ - read)));
                    if (n < 0) {
                        throw new Truncated();
                    }
                    if (n == 0) {
                        u8();
                        count--;
                    } else {
                        count -= n;
                        read += n;
                        position += n;
                    }
                }
            }
        }
    }
}

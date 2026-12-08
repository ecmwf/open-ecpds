// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import static ecmwf.ecpds.mover.service.ImageInspectionScanner.invalid;
import static ecmwf.ecpds.mover.service.ImageInspectionScanner.partial;
import static ecmwf.ecpds.mover.service.ImageInspectionScanner.unsupported;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ecmwf.ecpds.mover.service.ImageInspectionScanner.Reader;
import ecmwf.ecpds.mover.service.ImageInspectionScanner.Truncated;

/** ISO base media file headers and sample tables, without reading or decoding media samples. */
final class VideoInspectionScanner implements InspectionScanner {
    private static final long MAX_BOXES = 100_000;

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var parser = new Parser(input);
        Partial partial = null;
        try {
            parser.parse();
        } catch (final Truncated truncated) {
            throw invalid("Truncated video container");
        } catch (final Partial failure) {
            partial = failure;
        }
        if (partial != null && !parser.ftyp) {
            throw partial;
        }
        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        for (final Track track : parser.tracks) {
            final Map<String, String> metadata = new LinkedHashMap<>();
            metadata.put("type",
                    "vide".equals(track.handler) ? "video" : "soun".equals(track.handler) ? "audio" : "other");
            metadata.put("handler", track.handler);
            if (track.codec != null) {
                metadata.put("sampleEntry", track.codec);
                if (!"encv".equals(track.codec) && !"enca".equals(track.codec)) {
                    metadata.put("codec", track.codec);
                }
            }
            if ("vide".equals(track.handler)) {
                if (track.width > 0 && track.height > 0) {
                    metadata.put("width", number(track.width / 65536.0));
                    metadata.put("height", number(track.height / 65536.0));
                }
                if (track.timescale > 0 && track.samples.signum() > 0 && track.ticks.signum() > 0) {
                    final double fps = track.samples.doubleValue() * track.timescale / track.ticks.doubleValue();
                    if (Double.isFinite(fps) && fps > 0) {
                        metadata.put("frameRate", number(fps));
                    }
                }
            }
            if (track.timescale > 0 && track.duration >= 0) {
                metadata.put("durationSeconds", number((double) track.duration / track.timescale));
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", fields.size() + 1);
            field.put("metadata", metadata);
            field.put("diagnosticKind", null);
            field.put("diagnostic", null);
            fields.add(field);
            observations.add(new Observation(new LinkedHashMap<>(metadata), "supported"));
        }
        final var record = new LinkedHashMap<String, Object>();
        record.put("metadata", parser.metadata);
        record.put("fields", fields);
        if (partial != null) {
            record.put("incomplete", true);
        }
        record.put("limitations", List
                .of("Media samples and other metadata boxes are not decoded; frame rate is the sample-table average "
                        + "assuming one frame per sample, without edit-list adjustment."));
        consumer.accept(record, observations);
        if (partial != null) {
            throw partial;
        }
    }

    private static String number(final double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static final class Track {
        String handler;
        String codec;
        long width;
        long height;
        long timescale;
        long duration = -1;
        BigInteger samples = BigInteger.ZERO;
        BigInteger ticks = BigInteger.ZERO;
        boolean hasHeader;
        boolean hasTiming;
        boolean hasDescription;
        boolean hasSampleTimes;
    }

    private static final class Parser {
        final Reader r;
        final Map<String, String> metadata = new LinkedHashMap<>();
        final List<Track> tracks = new ArrayList<>();
        long boxes;
        boolean ftyp;
        boolean moov;
        boolean movieHeader;
        boolean mediaData;

        Parser(final InputStream input) {
            r = new Reader(input);
        }

        void parse() throws IOException {
            while (true) {
                final int first = r.optionalU8();
                if (first < 0) {
                    break;
                }
                final Box box = box(Long.MAX_VALUE, first);
                if (!ftyp && !"ftyp".equals(box.type)) {
                    throw unsupported("Unrecognized video container");
                }
                if ("ftyp".equals(box.type)) {
                    if (ftyp || box.length() < 8 || (box.length() - 8) % 4 != 0) {
                        throw invalid("Invalid MP4 file type box");
                    }
                    final String brand = fourcc();
                    r.u32();
                    if (!printable(brand)) {
                        throw invalid("Invalid MP4 brand");
                    }
                    if ((box.end - r.position) / 4 > 4096) {
                        throw partial("MP4 brand limit exceeded");
                    }
                    boolean recognized = knownBrand(brand);
                    while (r.position < box.end) {
                        final String compatible = fourcc();
                        if (!printable(compatible)) {
                            throw invalid("Invalid MP4 brand");
                        }
                        recognized |= knownBrand(compatible);
                    }
                    if (!recognized) {
                        throw unsupported("Unsupported MP4 brand");
                    }
                    metadata.put("format", "qt  ".equals(brand) ? "QuickTime"
                            : brand.startsWith("3gp") ? "3GPP" : brand.startsWith("3g2") ? "3GPP2" : "MP4");
                    metadata.put("majorBrand", brand);
                    ftyp = true;
                } else if ("moov".equals(box.type)) {
                    if (moov) {
                        throw invalid("Duplicate MP4 movie box");
                    }
                    moov = true;
                    children(box.end, "moov", null);
                } else if ("moof".equals(box.type)) {
                    throw partial("Fragmented MP4 is not supported");
                } else {
                    if ("mdat".equals(box.type) && box.length() > 0) {
                        mediaData = true;
                    }
                    r.skip(box.end - r.position);
                }
            }
            if (!ftyp) {
                throw unsupported("Unrecognized video container");
            }
            if (!moov || !movieHeader) {
                throw invalid("Missing MP4 movie metadata");
            }
            if (tracks.stream().noneMatch(t -> "vide".equals(t.handler))) {
                throw unsupported("No supported video track");
            }
            if (!mediaData && tracks.stream().anyMatch(t -> t.samples.signum() > 0)) {
                throw partial("MP4 media data is missing or external");
            }
        }

        private void children(final long end, final String parent, final Track track) throws IOException {
            while (r.position < end) {
                if (end - r.position < 8) {
                    throw invalid("Invalid MP4 box boundary");
                }
                final Box box = box(end, r.u8());
                if ("moov".equals(parent) && "mvex".equals(box.type)) {
                    throw partial("Fragmented MP4 is not supported");
                } else if ("moov".equals(parent) && "mvhd".equals(box.type)) {
                    if (movieHeader) {
                        throw invalid("Duplicate MP4 movie header");
                    }
                    movieHeader = true;
                    timing(box, null);
                } else if ("moov".equals(parent) && "trak".equals(box.type)) {
                    final var child = new Track();
                    children(box.end, "trak", child);
                    if (child.handler == null || !child.hasHeader || !child.hasTiming) {
                        throw invalid("Missing MP4 track metadata");
                    }
                    tracks.add(child);
                } else if ("trak".equals(parent) && "tkhd".equals(box.type)) {
                    if (track.hasHeader) {
                        throw invalid("Duplicate MP4 track header");
                    }
                    track.hasHeader = true;
                    trackHeader(box, track);
                } else if ("trak".equals(parent) && "mdia".equals(box.type)
                        || "mdia".equals(parent) && "minf".equals(box.type)
                        || "minf".equals(parent) && "stbl".equals(box.type)) {
                    children(box.end, box.type, track);
                } else if ("mdia".equals(parent) && "mdhd".equals(box.type)) {
                    if (track.hasTiming) {
                        throw invalid("Duplicate MP4 media header");
                    }
                    track.hasTiming = true;
                    timing(box, track);
                } else if ("mdia".equals(parent) && "hdlr".equals(box.type)) {
                    if (track.handler != null) {
                        throw invalid("Duplicate MP4 track handler");
                    }
                    require(box, 24);
                    r.skip(8);
                    track.handler = fourcc();
                    if (!printable(track.handler)) {
                        throw invalid("Invalid MP4 track handler");
                    }
                } else if ("stbl".equals(parent) && "stsd".equals(box.type)) {
                    if (track.hasDescription) {
                        throw invalid("Duplicate MP4 sample description");
                    }
                    track.hasDescription = true;
                    sampleDescription(box, track);
                } else if ("stbl".equals(parent) && "stts".equals(box.type)) {
                    if (track.hasSampleTimes) {
                        throw invalid("Duplicate MP4 sample timing table");
                    }
                    track.hasSampleTimes = true;
                    sampleTimes(box, track);
                }
                r.skip(box.end - r.position);
            }
        }

        private void timing(final Box box, final Track track) throws IOException {
            final long initialLength = box.end - r.position;
            require(box, 4);
            final int version = r.u8();
            r.skip(3);
            if (version != 0 && version != 1) {
                throw partial("Unsupported MP4 timing version");
            }
            final int minimum = track == null ? (version == 0 ? 100 : 112) : (version == 0 ? 24 : 36);
            if (initialLength < minimum) {
                throw invalid("Invalid MP4 timing header length");
            }
            require(box, version == 0 ? 16 : 28);
            r.skip(version == 0 ? 8 : 16);
            final long scale = r.u32();
            final long duration = version == 0 ? r.u32() : u64();
            if (scale == 0) {
                throw invalid("Invalid MP4 timescale");
            }
            final boolean unknown = version == 0 ? duration == 0xffffffffL : duration == -1;
            if (track == null) {
                if (!unknown) {
                    metadata.put("durationSeconds", number((double) duration / scale));
                }
            } else {
                track.timescale = scale;
                track.duration = unknown ? -1 : duration;
            }
        }

        private void trackHeader(final Box box, final Track track) throws IOException {
            require(box, 4);
            final int version = r.u8();
            r.skip(3);
            if (version != 0 && version != 1) {
                throw partial("Unsupported MP4 track header version");
            }
            // Width and height are the final 16.16 values in the fixed-size tkhd header.
            require(box, version == 0 ? 80 : 92);
            r.skip((version == 0 ? 80 : 92) - 8);
            track.width = r.u32();
            track.height = r.u32();
        }

        private void sampleDescription(final Box box, final Track track) throws IOException {
            require(box, 8);
            if (r.u32() != 0) {
                throw partial("Unsupported MP4 sample description version");
            }
            final long count = r.u32();
            if (count > 1) {
                throw partial("Multiple MP4 sample descriptions are not supported");
            }
            for (long i = 0; i < count; i++) {
                if (box.end - r.position < 8) {
                    throw invalid("Invalid MP4 sample description");
                }
                final Box entry = box(box.end, r.u8());
                if (entry.length < 8) {
                    throw invalid("Invalid MP4 sample entry");
                }
                if (i == 0 && count == 1 && printable(entry.type)) {
                    track.codec = entry.type;
                }
                r.skip(entry.end - r.position);
            }
        }

        private void sampleTimes(final Box box, final Track track) throws IOException {
            require(box, 8);
            if (r.u32() != 0) {
                throw partial("Unsupported MP4 sample timing version");
            }
            final long count = r.u32();
            if (count > 100_000) {
                throw partial("MP4 sample timing limit exceeded");
            }
            if (count > (box.end - r.position) / 8) {
                throw invalid("Invalid MP4 sample timing table");
            }
            for (long i = 0; i < count; i++) {
                final long n = r.u32(), delta = r.u32();
                final var samples = BigInteger.valueOf(n);
                track.samples = track.samples.add(samples);
                track.ticks = track.ticks.add(samples.multiply(BigInteger.valueOf(delta)));
            }
        }

        private Box box(final long parentEnd, final int first) throws IOException {
            if (++boxes > MAX_BOXES) {
                throw partial("MP4 box limit exceeded");
            }
            final long start = r.position - 1;
            final long size32 = (long) first << 24 | (long) r.u8() << 16 | r.u16();
            final String type = fourcc();
            long size = size32;
            int header = 8;
            if (size == 1) {
                if (parentEnd - r.position < 8) {
                    throw invalid("Invalid MP4 extended box length");
                }
                size = u64();
                header = 16;
            } else if (size == 0) {
                throw partial("Unbounded MP4 box is not supported");
            }
            if (size < header || size > Long.MAX_VALUE - start || start + size > parentEnd) {
                throw invalid("Invalid MP4 box length");
            }
            return new Box(type, start + size, size - header);
        }

        private long u64() throws IOException {
            final long high = r.u32(), low = r.u32();
            if (high == 0xffffffffL && low == 0xffffffffL) {
                return -1;
            }
            if (high > 0x7fffffffL) {
                throw partial("MP4 64-bit value exceeds supported range");
            }
            return high << 32 | low;
        }

        private String fourcc() throws IOException {
            return new String(r.bytes(4), StandardCharsets.ISO_8859_1);
        }

        private void require(final Box box, final long bytes) throws IOException {
            if (bytes > box.end - r.position) {
                throw invalid("Invalid MP4 box contents");
            }
        }
    }

    private static boolean printable(final String value) {
        return value.length() == 4 && value.chars().allMatch(c -> c >= 32 && c <= 126);
    }

    private static boolean knownBrand(final String brand) {
        return brand.startsWith("iso") || brand.startsWith("mp4") || brand.startsWith("3gp") || brand.startsWith("3g2")
                || brand.startsWith("avc") || brand.startsWith("M4") || "dash".equals(brand) || "qt  ".equals(brand)
                || "MSNV".equals(brand) || "f4v ".equals(brand);
    }

    private record Box(String type, long end, long length) {
    }
}

// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.util.Arrays;

import ecmwf.ecpds.mover.service.ZarrCodecs.CodecException;

/**
 * Decompresses Zstandard data (RFC 8878) into memory, within a size limit, for the Zarr coordinate arrays. Dictionaries
 * are not supported and the content checksum is skipped rather than verified.
 */
final class ZstdDecoder {
    private static final int MAGIC = 0xFD2FB528;
    private static final int SKIPPABLE = 0x184D2A50;
    private static final int MAX_BLOCK = 128 * 1024;

    private static final int[] LL_BASE = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 20, 22, 24, 28,
            32, 40, 48, 64, 128, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768, 65536 };
    private static final int[] LL_BITS = { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 4, 6,
            7, 8, 9, 10, 11, 12, 13, 14, 15, 16 };
    private static final int[] ML_BASE = { 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23,
            24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 37, 39, 41, 43, 47, 51, 59, 67, 83, 99, 131, 259, 515, 1027,
            2051, 4099, 8195, 16387, 32771, 65539 };
    private static final int[] ML_BITS = { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 };

    private static final int[] LL_DEFAULT = { 4, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2,
            3, 2, 1, 1, 1, 1, 1, -1, -1, -1, -1 };
    private static final int[] ML_DEFAULT = { 1, 4, 3, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1, -1, -1 };
    private static final int[] OF_DEFAULT = { 1, 1, 1, 1, 1, 1, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            -1, -1, -1, -1, -1 };

    private static final class Predefined {
        static final Fse LL = Fse.build(LL_DEFAULT, 36, 6);
        static final Fse ML = Fse.build(ML_DEFAULT, 53, 6);
        static final Fse OF = Fse.build(OF_DEFAULT, 29, 5);
    }

    private ZstdDecoder() {
    }

    /** A finite state entropy decoding table. */
    private static final class Fse {
        int log;
        int[] symbol;
        int[] bits;
        int[] base;

        static Fse build(final int[] counts, final int symbols, final int log) {
            final var table = new Fse();
            final int size = 1 << log;
            table.log = log;
            table.symbol = new int[size];
            table.bits = new int[size];
            table.base = new int[size];
            final var next = new int[symbols];
            int high = size - 1;
            for (int s = 0; s < symbols; s++) {
                if (counts[s] == -1) {
                    table.symbol[high--] = s;
                    next[s] = 1;
                } else {
                    next[s] = counts[s];
                }
            }
            final int step = (size >> 1) + (size >> 3) + 3;
            final int mask = size - 1;
            int position = 0;
            for (int s = 0; s < symbols; s++) {
                for (int i = 0; i < counts[s]; i++) {
                    table.symbol[position] = s;
                    do {
                        position = (position + step) & mask;
                    } while (position > high);
                }
            }
            for (int u = 0; u < size; u++) {
                final int s = table.symbol[u];
                final int n = next[s]++;
                final int nb = log - (31 - Integer.numberOfLeadingZeros(n));
                table.bits[u] = nb;
                table.base[u] = (n << nb) - size;
            }
            return table;
        }

        /** A table with a single symbol, used by the RLE mode. */
        static Fse single(final int symbol) {
            final var table = new Fse();
            table.symbol = new int[] { symbol };
            table.bits = new int[1];
            table.base = new int[1];
            return table;
        }
    }

    /** Reads the bits of a stream from its end towards its start, as the Huffman and FSE streams are written. */
    private static final class Backward {
        private final byte[] data;
        private final int start;
        private final int end;
        long position;

        Backward(final byte[] data, final int offset, final int length) throws CodecException {
            if (length < 1) {
                throw new CodecException("Empty Zstandard bitstream");
            }
            final int last = data[offset + length - 1] & 0xff;
            if (last == 0) {
                throw new CodecException("Invalid Zstandard bitstream end");
            }
            this.data = data;
            this.start = offset;
            this.end = offset + length;
            this.position = (length - 1) * 8L + (31 - Integer.numberOfLeadingZeros(last));
        }

        /** The next {@code n} bits (at most 32) without consuming them; bits before the start read as zero. */
        long peek(final int n) {
            if (n == 0) {
                return 0;
            }
            final long low = position - n;
            if (low >= 0) {
                final int index = start + (int) (low >> 3);
                final int shift = (int) (low & 7);
                long window = 0;
                for (int k = 0; k < 6 && index + k < end; k++) {
                    window |= (data[index + k] & 0xffL) << (8 * k);
                }
                return (window >>> shift) & ((1L << n) - 1);
            }
            long value = 0;
            for (int i = 0; i < n; i++) {
                final long p = low + i;
                if (p >= 0) {
                    value |= (((data[start + (int) (p >> 3)] >> (p & 7)) & 1L)) << i;
                }
            }
            return value;
        }

        long read(final int n) {
            final long value = peek(n);
            position -= n;
            return value;
        }

        boolean overflow() {
            return position < 0;
        }
    }

    /** Reads bits of a forward bitstream, least significant bit first. */
    private static final class Forward {
        private final byte[] data;
        private final int start;
        private final int end;
        long position;

        Forward(final byte[] data, final int offset, final int length) {
            this.data = data;
            this.start = offset;
            this.end = offset + length;
        }

        int peek(final int n) {
            final int index = start + (int) (position >> 3);
            final int shift = (int) (position & 7);
            long window = 0;
            for (int k = 0; k < 4 && index + k < end; k++) {
                window |= (data[index + k] & 0xffL) << (8 * k);
            }
            return (int) ((window >>> shift) & ((1L << n) - 1));
        }

        int read(final int n) {
            final int value = peek(n);
            position += n;
            return value;
        }

        int bytesUsed() {
            return (int) ((position + 7) >> 3);
        }

        boolean overrun() {
            return start + ((position + 7) >> 3) > end;
        }
    }

    /** The state that lasts from one block to the next in a frame. */
    private static final class State {
        int[] huffmanSymbol;
        int[] huffmanBits;
        int huffmanLog;
        Fse ll;
        Fse of;
        Fse ml;
        final int[] repeat = { 1, 4, 8 };
    }

    private static final class Output {
        byte[] buffer;
        int size;
        final int limit;

        Output(final int limit, final int initial) {
            this.limit = limit;
            this.buffer = new byte[Math.max(16, Math.min(limit, initial))];
        }

        void ensure(final int extra) throws CodecException {
            if (extra < 0 || (long) size + extra > limit) {
                throw new CodecException("Chunk is larger than expected");
            }
            if (size + extra > buffer.length) {
                buffer = Arrays.copyOf(buffer, (int) Math.min(limit, Math.max((long) buffer.length * 2, size + extra)));
            }
        }
    }

    /**
     * Decompresses one or more concatenated Zstandard frames.
     *
     * @param limit
     *            the largest output accepted, in bytes
     */
    static byte[] decompress(final byte[] in, final int offset, final int length, final int limit)
            throws CodecException {
        final var out = new Output(limit, Math.min(limit, length * 4));
        int position = offset;
        final int end = offset + length;
        boolean any = false;
        while (position < end) {
            if (end - position < 4) {
                throw new CodecException("Truncated Zstandard frame");
            }
            final int magic = littleInt(in, position);
            if ((magic & 0xFFFFFFF0) == SKIPPABLE) {
                if (end - position < 8) {
                    throw new CodecException("Truncated Zstandard skippable frame");
                }
                final long skip = Integer.toUnsignedLong(littleInt(in, position + 4));
                if (skip > end - position - 8) {
                    throw new CodecException("Truncated Zstandard skippable frame");
                }
                position += 8 + (int) skip;
                continue;
            }
            if (magic != MAGIC) {
                throw new CodecException("Not Zstandard data");
            }
            position = frame(in, position + 4, end, out);
            any = true;
        }
        if (!any) {
            throw new CodecException("No Zstandard frame");
        }
        return Arrays.copyOf(out.buffer, out.size);
    }

    private static int littleInt(final byte[] b, final int p) {
        return (b[p] & 0xff) | (b[p + 1] & 0xff) << 8 | (b[p + 2] & 0xff) << 16 | (b[p + 3] & 0xff) << 24;
    }

    private static int frame(final byte[] in, final int start, final int end, final Output out) throws CodecException {
        int p = start;
        if (p >= end) {
            throw new CodecException("Truncated Zstandard frame header");
        }
        final int descriptor = in[p++] & 0xff;
        final int sizeFlag = descriptor >> 6;
        final boolean single = (descriptor & 0x20) != 0;
        final boolean checksum = (descriptor & 0x04) != 0;
        final int dictionary = descriptor & 3;
        if ((descriptor & 0x08) != 0) {
            throw new CodecException("Invalid Zstandard frame header");
        }
        if (!single) {
            p++; // The window descriptor: the whole output is kept, so the window size does not matter.
        }
        final int dictionaryBytes = new int[] { 0, 1, 2, 4 }[dictionary];
        if (dictionaryBytes > 0) {
            long id = 0;
            for (int i = 0; i < dictionaryBytes && p + i < end; i++) {
                id |= (in[p + i] & 0xffL) << (8 * i);
            }
            if (id != 0) {
                throw new CodecException("Zstandard dictionaries are not supported");
            }
            p += dictionaryBytes;
        }
        final int sizeBytes = sizeFlag == 0 ? (single ? 1 : 0) : 1 << sizeFlag;
        if (p + sizeBytes > end) {
            throw new CodecException("Truncated Zstandard frame header");
        }
        if (sizeBytes > 0) {
            long content = 0;
            for (int i = 0; i < sizeBytes; i++) {
                content |= (in[p + i] & 0xffL) << (8 * i);
            }
            if (sizeBytes == 2) {
                content += 256;
            }
            if (content < 0 || content > out.limit - out.size) {
                throw new CodecException("Chunk is larger than expected");
            }
            p += sizeBytes;
            out.ensure((int) content);
        }
        final var state = new State();
        final int frameStart = out.size;
        boolean last;
        do {
            if (p + 3 > end) {
                throw new CodecException("Truncated Zstandard block header");
            }
            final int header = (in[p] & 0xff) | (in[p + 1] & 0xff) << 8 | (in[p + 2] & 0xff) << 16;
            p += 3;
            last = (header & 1) != 0;
            final int type = (header >> 1) & 3;
            final int size = header >>> 3;
            switch (type) {
            case 0 -> {
                if (size > MAX_BLOCK || p + size > end) {
                    throw new CodecException("Invalid Zstandard raw block");
                }
                out.ensure(size);
                System.arraycopy(in, p, out.buffer, out.size, size);
                out.size += size;
                p += size;
            }
            case 1 -> {
                if (size > MAX_BLOCK || p + 1 > end) {
                    throw new CodecException("Invalid Zstandard RLE block");
                }
                out.ensure(size);
                Arrays.fill(out.buffer, out.size, out.size + size, in[p]);
                out.size += size;
                p += 1;
            }
            case 2 -> {
                if (size > MAX_BLOCK || p + size > end) {
                    throw new CodecException("Invalid Zstandard compressed block");
                }
                compressed(in, p, size, out, state, frameStart);
                p += size;
            }
            default -> throw new CodecException("Invalid Zstandard block type");
            }
        } while (!last);
        if (checksum) {
            if (p + 4 > end) {
                throw new CodecException("Truncated Zstandard checksum");
            }
            p += 4;
        }
        return p;
    }

    private static void compressed(final byte[] in, final int start, final int size, final Output out,
            final State state, final int frameStart) throws CodecException {
        final int end = start + size;
        // The literals section.
        final int first = in[start] & 0xff;
        final int literalType = first & 3;
        final int format = (first >> 2) & 3;
        int p = start;
        final int regenerated;
        int compressedSize = 0;
        int streams = 1;
        if (literalType <= 1) {
            if (format == 0 || format == 2) {
                regenerated = first >> 3;
                p += 1;
            } else if (format == 1) {
                need(p + 2, end);
                regenerated = (first >> 4) | (in[p + 1] & 0xff) << 4;
                p += 2;
            } else {
                need(p + 3, end);
                regenerated = (first >> 4) | (in[p + 1] & 0xff) << 4 | (in[p + 2] & 0xff) << 12;
                p += 3;
            }
        } else {
            final int bytes = format <= 1 ? 3 : format == 2 ? 4 : 5;
            need(p + bytes, end);
            long header = 0;
            for (int i = 0; i < bytes; i++) {
                header |= (in[p + i] & 0xffL) << (8 * i);
            }
            header >>= 4;
            final int bits = format <= 1 ? 10 : format == 2 ? 14 : 18;
            regenerated = (int) (header & ((1 << bits) - 1));
            compressedSize = (int) ((header >> bits) & ((1 << bits) - 1));
            streams = format == 0 ? 1 : 4;
            p += bytes;
        }
        if (regenerated > MAX_BLOCK) {
            throw new CodecException("Invalid Zstandard literals size");
        }
        final byte[] literals;
        switch (literalType) {
        case 0 -> {
            need(p + regenerated, end);
            literals = Arrays.copyOfRange(in, p, p + regenerated);
            p += regenerated;
        }
        case 1 -> {
            need(p + 1, end);
            literals = new byte[regenerated];
            Arrays.fill(literals, in[p]);
            p += 1;
        }
        default -> {
            need(p + compressedSize, end);
            final int literalsEnd = p + compressedSize;
            if (literalType == 2) {
                p = huffmanTable(in, p, literalsEnd, state);
            } else if (state.huffmanSymbol == null) {
                throw new CodecException("Zstandard literals reuse a missing table");
            }
            literals = new byte[regenerated];
            huffmanStreams(in, p, literalsEnd, state, streams, literals);
            p = literalsEnd;
        }
        }
        sequences(in, p, end, out, state, literals, frameStart);
    }

    private static void need(final int position, final int end) throws CodecException {
        if (position > end) {
            throw new CodecException("Truncated Zstandard block");
        }
    }

    /** Reads a Huffman tree description and builds the decoding table; returns the position after it. */
    private static int huffmanTable(final byte[] in, final int start, final int end, final State state)
            throws CodecException {
        need(start + 1, end);
        final int header = in[start] & 0xff;
        final var weights = new int[256];
        int count;
        int p = start + 1;
        if (header >= 128) {
            count = header - 127;
            final int bytes = (count + 1) / 2;
            need(p + bytes, end);
            for (int i = 0; i < count; i++) {
                final int b = in[p + i / 2] & 0xff;
                weights[i] = (i % 2 == 0) ? b >> 4 : b & 15;
            }
            p += bytes;
        } else {
            need(p + header, end);
            count = fseWeights(in, p, header, weights);
            p += header;
        }
        long sum = 0;
        for (int i = 0; i < count; i++) {
            if (weights[i] > 11) {
                throw new CodecException("Invalid Huffman weight");
            }
            if (weights[i] > 0) {
                sum += 1L << (weights[i] - 1);
            }
        }
        if (sum == 0) {
            throw new CodecException("Invalid Huffman weights");
        }
        final int log = 32 - Integer.numberOfLeadingZeros((int) sum);
        final long total = 1L << log;
        final long rest = total - sum;
        if (rest == 0 || (rest & (rest - 1)) != 0 || count >= 256 || log > 11) {
            throw new CodecException("Invalid Huffman weights");
        }
        weights[count] = 32 - Integer.numberOfLeadingZeros((int) rest);
        count++;
        final var rank = new int[13];
        for (int i = 0; i < count; i++) {
            rank[weights[i]]++;
        }
        final var next = new int[13];
        int cumulative = 0;
        for (int w = 1; w <= log; w++) {
            next[w] = cumulative;
            cumulative += rank[w] << (w - 1);
        }
        final int size = 1 << log;
        final var symbol = new int[size];
        final var bits = new int[size];
        for (int s = 0; s < count; s++) {
            final int w = weights[s];
            if (w == 0) {
                continue;
            }
            final int length = 1 << (w - 1);
            final int from = next[w];
            next[w] += length;
            for (int i = from; i < from + length; i++) {
                symbol[i] = s;
                bits[i] = log + 1 - w;
            }
        }
        state.huffmanSymbol = symbol;
        state.huffmanBits = bits;
        state.huffmanLog = log;
        return p;
    }

    /** Decodes the weights stored FSE compressed; returns their number. */
    private static int fseWeights(final byte[] in, final int start, final int length, final int[] weights)
            throws CodecException {
        final var forward = new Forward(in, start, length);
        final var counts = new int[13];
        final var table = readTable(forward, counts, 13, 6);
        final int used = forward.bytesUsed();
        if (used >= length) {
            throw new CodecException("Invalid Huffman weights stream");
        }
        final var stream = new Backward(in, start + used, length - used);
        int s1 = (int) stream.read(table.log);
        int s2 = (int) stream.read(table.log);
        int n = 0;
        for (;;) {
            if (n >= 255) {
                throw new CodecException("Too many Huffman weights");
            }
            weights[n++] = table.symbol[s1];
            s1 = table.base[s1] + (int) stream.read(table.bits[s1]);
            if (stream.overflow()) {
                weights[n++] = table.symbol[s2];
                break;
            }
            if (n >= 255) {
                throw new CodecException("Too many Huffman weights");
            }
            weights[n++] = table.symbol[s2];
            s2 = table.base[s2] + (int) stream.read(table.bits[s2]);
            if (stream.overflow()) {
                weights[n++] = table.symbol[s1];
                break;
            }
        }
        return n;
    }

    /** Reads the normalized counters of an FSE table and builds it. */
    private static Fse readTable(final Forward in, final int[] counts, final int maxSymbols, final int maxLog)
            throws CodecException {
        final int log = in.read(4) + 5;
        if (log > maxLog) {
            throw new CodecException("Invalid Zstandard FSE accuracy");
        }
        int remaining = (1 << log) + 1;
        int threshold = 1 << log;
        int bits = log + 1;
        int symbol = 0;
        while (remaining > 1 && symbol < maxSymbols) {
            final int max = (2 * threshold - 1) - remaining;
            int value;
            final int low = in.peek(bits - 1);
            if (low < max) {
                value = low;
                in.read(bits - 1);
            } else {
                value = in.peek(bits);
                if (value >= threshold) {
                    value -= max;
                }
                in.read(bits);
            }
            final int probability = value - 1;
            remaining -= Math.abs(probability);
            counts[symbol++] = probability;
            if (probability == 0) {
                int repeat;
                do {
                    repeat = in.read(2);
                    for (int i = 0; i < repeat; i++) {
                        if (symbol >= maxSymbols) {
                            throw new CodecException("Invalid Zstandard FSE counters");
                        }
                        counts[symbol++] = 0;
                    }
                } while (repeat == 3);
            }
            while (remaining < threshold) {
                bits--;
                threshold >>= 1;
            }
            if (in.overrun()) {
                throw new CodecException("Truncated Zstandard FSE table");
            }
        }
        if (remaining != 1) {
            throw new CodecException("Invalid Zstandard FSE counters");
        }
        return Fse.build(counts, symbol, log);
    }

    private static void huffmanStreams(final byte[] in, final int start, final int end, final State state,
            final int streams, final byte[] out) throws CodecException {
        if (streams == 1) {
            huffmanStream(in, start, end - start, state, out, 0, out.length);
            return;
        }
        need(start + 6, end);
        final int size1 = (in[start] & 0xff) | (in[start + 1] & 0xff) << 8;
        final int size2 = (in[start + 2] & 0xff) | (in[start + 3] & 0xff) << 8;
        final int size3 = (in[start + 4] & 0xff) | (in[start + 5] & 0xff) << 8;
        final int data = start + 6;
        if (data + size1 + size2 + size3 > end) {
            throw new CodecException("Invalid Zstandard literal streams");
        }
        final int size4 = end - data - size1 - size2 - size3;
        if (size4 < 1) {
            throw new CodecException("Invalid Zstandard literal streams");
        }
        final int each = (out.length + 3) / 4;
        final int[] from = { 0, each, 2 * each, 3 * each };
        final int[] count = { Math.min(each, out.length), Math.min(each, Math.max(0, out.length - each)),
                Math.min(each, Math.max(0, out.length - 2 * each)), Math.max(0, out.length - 3 * each) };
        huffmanStream(in, data, size1, state, out, from[0], count[0]);
        huffmanStream(in, data + size1, size2, state, out, from[1], count[1]);
        huffmanStream(in, data + size1 + size2, size3, state, out, from[2], count[2]);
        huffmanStream(in, data + size1 + size2 + size3, size4, state, out, from[3], count[3]);
    }

    private static void huffmanStream(final byte[] in, final int start, final int length, final State state,
            final byte[] out, final int from, final int count) throws CodecException {
        if (count == 0) {
            return;
        }
        final var stream = new Backward(in, start, length);
        final int log = state.huffmanLog;
        final var symbol = state.huffmanSymbol;
        final var bits = state.huffmanBits;
        for (int i = 0; i < count; i++) {
            final int index = (int) stream.peek(log);
            out[from + i] = (byte) symbol[index];
            stream.position -= bits[index];
        }
        if (stream.overflow()) {
            throw new CodecException("Corrupt Zstandard literals");
        }
    }

    private static void sequences(final byte[] in, final int start, final int end, final Output out, final State state,
            final byte[] literals, final int frameStart) throws CodecException {
        int p = start;
        need(p + 1, end);
        int count = in[p++] & 0xff;
        if (count == 0) {
            appendLiterals(out, literals, 0, literals.length);
            return;
        }
        if (count >= 128) {
            if (count < 255) {
                need(p + 1, end);
                count = ((count - 128) << 8) + (in[p++] & 0xff);
            } else {
                need(p + 2, end);
                count = (in[p] & 0xff) + ((in[p + 1] & 0xff) << 8) + 0x7F00;
                p += 2;
            }
        }
        need(p + 1, end);
        final int modes = in[p++] & 0xff;
        if ((modes & 3) != 0) {
            throw new CodecException("Invalid Zstandard sequence modes");
        }
        // The three tables, in the order literals length, offset, match length.
        final var ll = table(in, p, end, (modes >> 6) & 3, state.ll, Predefined.LL, 36, 9);
        p = ll.next;
        state.ll = ll.table;
        final var of = table(in, p, end, (modes >> 4) & 3, state.of, Predefined.OF, 32, 8);
        p = of.next;
        state.of = of.table;
        final var ml = table(in, p, end, (modes >> 2) & 3, state.ml, Predefined.ML, 53, 9);
        p = ml.next;
        state.ml = ml.table;
        final var stream = new Backward(in, p, end - p);
        int sLl = (int) stream.read(ll.table.log);
        int sOf = (int) stream.read(of.table.log);
        int sMl = (int) stream.read(ml.table.log);
        int literalPosition = 0;
        final var repeat = state.repeat;
        for (int i = 0; i < count; i++) {
            final int ofCode = of.table.symbol[sOf];
            final int mlCode = ml.table.symbol[sMl];
            final int llCode = ll.table.symbol[sLl];
            if (ofCode > 31 || mlCode > 52 || llCode > 35) {
                throw new CodecException("Invalid Zstandard sequence code");
            }
            final long offsetValue = (1L << ofCode) + stream.read(ofCode);
            final int matchLength = ML_BASE[mlCode] + (int) stream.read(ML_BITS[mlCode]);
            final int literalLength = LL_BASE[llCode] + (int) stream.read(LL_BITS[llCode]);
            if (i < count - 1) {
                sLl = ll.table.base[sLl] + (int) stream.read(ll.table.bits[sLl]);
                sMl = ml.table.base[sMl] + (int) stream.read(ml.table.bits[sMl]);
                sOf = of.table.base[sOf] + (int) stream.read(of.table.bits[sOf]);
            }
            if (stream.overflow()) {
                throw new CodecException("Corrupt Zstandard sequences");
            }
            long offset;
            if (offsetValue > 3) {
                offset = offsetValue - 3;
                repeat[2] = repeat[1];
                repeat[1] = repeat[0];
                repeat[0] = (int) Math.min(offset, Integer.MAX_VALUE);
            } else {
                final int index = (int) offsetValue - 1 + (literalLength == 0 ? 1 : 0);
                if (index == 0) {
                    offset = repeat[0];
                } else {
                    offset = index == 3 ? repeat[0] - 1L : repeat[index];
                    if (offset <= 0) {
                        throw new CodecException("Invalid Zstandard repeat offset");
                    }
                    if (index >= 2) {
                        repeat[2] = repeat[1];
                    }
                    repeat[1] = repeat[0];
                    repeat[0] = (int) offset;
                }
            }
            if (literalPosition + literalLength > literals.length) {
                throw new CodecException("Corrupt Zstandard literals length");
            }
            appendLiterals(out, literals, literalPosition, literalLength);
            literalPosition += literalLength;
            if (offset > out.size - frameStart) {
                throw new CodecException("Invalid Zstandard match offset");
            }
            out.ensure(matchLength);
            final var buffer = out.buffer;
            int from = out.size - (int) offset;
            int to = out.size;
            for (int k = 0; k < matchLength; k++) {
                buffer[to++] = buffer[from++];
            }
            out.size = to;
        }
        appendLiterals(out, literals, literalPosition, literals.length - literalPosition);
    }

    private record Chosen(Fse table, int next) {
    }

    private static Chosen table(final byte[] in, final int start, final int end, final int mode, final Fse previous,
            final Fse predefined, final int symbols, final int maxLog) throws CodecException {
        switch (mode) {
        case 0 -> {
            return new Chosen(predefined, start);
        }
        case 1 -> {
            need(start + 1, end);
            final int symbol = in[start] & 0xff;
            if (symbol >= symbols) {
                throw new CodecException("Invalid Zstandard RLE symbol");
            }
            return new Chosen(Fse.single(symbol), start + 1);
        }
        case 2 -> {
            final var forward = new Forward(in, start, end - start);
            final var table = readTable(forward, new int[64], symbols, maxLog);
            return new Chosen(table, start + forward.bytesUsed());
        }
        default -> {
            if (previous == null) {
                throw new CodecException("Zstandard sequences reuse a missing table");
            }
            return new Chosen(previous, start);
        }
        }
    }

    private static void appendLiterals(final Output out, final byte[] literals, final int from, final int length)
            throws CodecException {
        if (length == 0) {
            return;
        }
        out.ensure(length);
        System.arraycopy(literals, from, out.buffer, out.size, length);
        out.size += length;
    }
}

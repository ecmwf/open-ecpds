// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbException;
import ecmwf.fdb.Key;
import ecmwf.fdb.Request;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Explicit eckit codecs for the pinned little-endian FDB build; no object deserialization. */
public final class Wire {
    private Wire() {
    }

    public static FdbException protocol(String message) {
        return new FdbException(FdbException.Kind.PROTOCOL, message);
    }

    public static final class Writer {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);

        private void room(int size) throws IOException {
            if (size < 0 || size > Frame.MAX_PAYLOAD - bytes.size()) {
                throw protocol("Encoded payload exceeds frame limit");
            }
        }

        private Writer numeric(int tag, long value, boolean wide) throws IOException {
            room(wide ? 9 : 5);
            out.writeByte(tag);
            if (wide) {
                out.writeLong(value);
            } else {
                out.writeInt((int) value);
            }
            return this;
        }

        public Writer integer(int value) throws IOException {
            return numeric(5, value, false);
        }

        public Writer unsigned(int value) throws IOException {
            return numeric(6, value, false);
        }

        public Writer nativeLong(long value) throws IOException {
            return numeric(9, value, false);
        }

        public Writer size(long value) throws IOException {
            if (value < 0 || value > 0xffff_ffffL)
                throw protocol("Unrepresentable eckit size");
            return numeric(10, value, false);
        }

        public Writer signed64(long value) throws IOException {
            return numeric(11, value, true);
        }

        public Writer unsigned64(long value) throws IOException {
            return numeric(12, value, true);
        }

        public Writer signedShort(short value) throws IOException {
            return numeric(7, value & 0xffff, false);
        }

        public Writer unsignedShort(int value) throws IOException {
            return numeric(8, value, false);
        }

        public Writer bool(boolean value) throws IOException {
            return integer(value ? 1 : 0);
        }

        public Writer decimal(double value) throws IOException {
            room(9);
            long bits = Double.doubleToRawLongBits(value);
            out.writeByte(14);
            // eckit's native union exposes the low 32-bit word first on little-endian hosts.
            out.writeInt((int) bits);
            out.writeInt((int) (bits >>> 32));
            return this;
        }

        public Writer string(String value) throws IOException {
            byte[] data = value.getBytes(StandardCharsets.UTF_8);
            if (data.length > 1_048_576)
                throw protocol("String exceeds codec limit");
            room(5 + data.length);
            out.writeByte(15);
            out.writeInt(data.length);
            out.write(data);
            return this;
        }

        public Writer object(String type) throws IOException {
            room(1);
            out.writeByte(1);
            return string(type);
        }

        public Writer endObject() throws IOException {
            room(1);
            out.writeByte(2);
            return this;
        }

        public Writer endpoint(Endpoint endpoint) throws IOException {
            return string(endpoint.host()).integer(endpoint.port());
        }

        public Writer key(Key key) throws IOException {
            size(key.values().size());
            for (var entry : new TreeMap<>(key.values()).entrySet()) {
                string(entry.getKey()).string(entry.getValue());
            }
            size(key.values().size());
            for (String name : key.values().keySet()) {
                string(name).string("");
            }
            return this;
        }

        public Writer request(Request request, boolean tool) throws IOException {
            string("retrieve").integer(request.values().size());
            for (var entry : request.values().entrySet()) {
                string(entry.getKey()).integer(entry.getValue().size());
                for (String value : entry.getValue())
                    string(value);
            }
            if (tool)
                bool(request.values().isEmpty());
            return this;
        }

        public Writer value(Object value) throws IOException {
            if (value instanceof Map<?, ?> map) {
                object("OrderedMapContent");
                var sorted = new TreeMap<String, Object>();
                map.forEach((key, content) -> sorted.put((String) key, content));
                for (var entry : sorted.entrySet()) {
                    bool(true).value(entry.getKey()).value(entry.getValue());
                }
                bool(false);
                for (Object key : map.keySet())
                    value(key);
            } else if (value instanceof List<?> list) {
                object("ListContent").nativeLong(list.size());
                for (Object item : list)
                    value(item);
            } else if (value instanceof String text) {
                object("StringContent").string(text);
            } else if (value instanceof Boolean flag) {
                object("BoolContent").bool(flag);
            } else if (value instanceof Number number) {
                object("NumberContent").signed64(number.longValue());
            } else {
                throw protocol("Unsupported negotiation value");
            }
            return endObject();
        }

        public Writer raw(byte[] data) throws IOException {
            room(data.length);
            out.write(data);
            return this;
        }

        public byte[] bytes() {
            return bytes.toByteArray();
        }
    }

    public static final class Reader {
        private final ByteArrayInputStream bytes;
        private final DataInputStream in;
        private int depth;

        public Reader(byte[] data) {
            bytes = new ByteArrayInputStream(data);
            in = new DataInputStream(bytes);
        }

        private void tag(int expected) throws IOException {
            int actual = in.readUnsignedByte();
            if (actual != expected)
                throw protocol("Unexpected eckit type tag " + actual + "; expected " + expected);
        }

        public int integer() throws IOException {
            tag(5);
            return in.readInt();
        }

        public int unsigned() throws IOException {
            tag(6);
            return in.readInt();
        }

        public long nativeLong() throws IOException {
            tag(9);
            return in.readInt();
        }

        public long size() throws IOException {
            tag(10);
            return Integer.toUnsignedLong(in.readInt());
        }

        public long signed64() throws IOException {
            tag(11);
            return in.readLong();
        }

        public long unsigned64() throws IOException {
            tag(12);
            return in.readLong();
        }

        public short signedShort() throws IOException {
            tag(7);
            return (short) in.readInt();
        }

        public int unsignedShort() throws IOException {
            tag(8);
            return in.readInt();
        }

        public boolean bool() throws IOException {
            int value = integer();
            if (value != 0 && value != 1)
                throw protocol("Invalid eckit boolean");
            return value == 1;
        }

        public double decimal() throws IOException {
            tag(14);
            long low = Integer.toUnsignedLong(in.readInt());
            return Double.longBitsToDouble(((long) in.readInt() << 32) | low);
        }

        public String string() throws IOException {
            tag(15);
            int length = in.readInt();
            if (length < 0 || length > 1_048_576 || length > bytes.available()) {
                throw protocol("Invalid or oversized eckit string");
            }
            byte[] data = in.readNBytes(length);
            var decoder = StandardCharsets.UTF_8.newDecoder();
            return decoder.decode(java.nio.ByteBuffer.wrap(data)).toString();
        }

        public int count() throws IOException {
            long value = size();
            if (value > 100_000 || value > bytes.available())
                throw protocol("Invalid or oversized eckit count");
            return (int) value;
        }

        public String object() throws IOException {
            if (++depth > 32)
                throw protocol("Object nesting limit exceeded");
            tag(1);
            return string();
        }

        public void object(String type) throws IOException {
            if (!type.equals(object()))
                throw protocol("Unexpected object type; expected " + type);
        }

        public void endObject() throws IOException {
            tag(2);
            if (--depth < 0)
                throw protocol("Unbalanced object");
        }

        public Endpoint endpoint() throws IOException {
            try {
                return new Endpoint(string(), integer());
            } catch (IllegalArgumentException ex) {
                throw protocol("Invalid advertised endpoint");
            }
        }

        public Key key() throws IOException {
            int count = count();
            Map<String, String> values = new LinkedHashMap<>();
            for (int i = 0; i < count; i++) {
                if (values.put(string(), string()) != null)
                    throw protocol("Duplicate metadata key");
            }
            int ordered = count();
            if (ordered != count)
                throw protocol("Inconsistent metadata ordering");
            Map<String, String> sorted = new LinkedHashMap<>();
            for (int i = 0; i < ordered; i++) {
                String name = string();
                string();
                if (!values.containsKey(name) || sorted.containsKey(name))
                    throw protocol("Invalid metadata ordering");
                sorted.put(name, values.get(name));
            }
            try {
                return new Key(sorted);
            } catch (IllegalArgumentException ex) {
                throw protocol("Invalid returned metadata");
            }
        }

        public Object value() throws IOException {
            String type = object();
            Object value;
            switch (type) {
            case "NumberContent" -> value = signed64();
            case "BoolContent" -> value = bool();
            case "StringContent" -> value = string();
            case "ListContent" -> {
                long length = nativeLong();
                if (length < 0 || length > 100_000 || length > bytes.available()) {
                    throw protocol("Invalid negotiation list");
                }
                var list = new ArrayList<>();
                for (int i = 0; i < length; i++)
                    list.add(value());
                value = List.copyOf(list);
            }
            case "OrderedMapContent", "MapContent" -> {
                Map<String, Object> map = new LinkedHashMap<>();
                while (bool()) {
                    if (map.size() >= 256)
                        throw protocol("Negotiation map exceeds limit");
                    Object key = value();
                    if (!(key instanceof String name) || map.containsKey(name)) {
                        throw protocol("Invalid negotiation map key");
                    }
                    map.put(name, value());
                }
                if (type.equals("OrderedMapContent")) {
                    Map<String, Object> ordered = new LinkedHashMap<>();
                    for (int i = 0; i < map.size(); i++) {
                        Object key = value();
                        if (!(key instanceof String name) || !map.containsKey(name) || ordered.containsKey(name)) {
                            throw protocol("Invalid negotiation key ordering");
                        }
                        ordered.put(name, map.get(name));
                    }
                    map = ordered;
                }
                value = Collections.unmodifiableMap(map);
            }
            default -> throw new FdbException(FdbException.Kind.UNSUPPORTED, "Unknown value type: " + type);
            }
            endObject();
            return value;
        }

        public void finish() throws IOException {
            if (bytes.available() != 0 || depth != 0)
                throw protocol("Trailing or incomplete eckit data");
        }

        public int remaining() {
            return bytes.available();
        }
    }
}

/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/**
 * The documentation and selected source that was packaged into the MCP runtime at build time.
 * <p>
 * The content comes from the same build as the code that serves it, so it always describes the running version.
 * It is loaded once, bounded, kept in memory and searched with a ranked keyword search. It never reads a file path
 * supplied by a caller: only the paths that were packaged can be read.
 */
final class KnowledgeIndex {
    static final String RESOURCE = "/ecpds-knowledge/ecpds-knowledge.zip";
    static final String BUILD_RESOURCE = "/ecpds-knowledge/build.properties";
    static final int MAX_ENTRIES = 600;
    static final int MAX_ENTRY_BYTES = 512 * 1024;
    static final int MAX_TOTAL_BYTES = 16 * 1024 * 1024;
    static final int MAX_CHUNK_LINES = 40;
    static final int MAX_CHUNK_BYTES = 6000;
    static final int MAX_QUERY = 256;
    static final int MAX_READ_LINES = 200;
    private static final Pattern DOCUMENT = Pattern.compile("docs/[A-Za-z0-9_./-]{1,200}\\.md");
    private static final Pattern SOURCE = Pattern.compile("src/main/java/[A-Za-z0-9_./-]{1,200}\\.java");
    private static final Pattern HEADING = Pattern.compile("^(#{1,4})\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9][a-z0-9._-]*[a-z0-9]|[a-z0-9]");
    private static final Pattern PART = Pattern.compile("[a-z0-9]+");
    private static final Set<String> STOP = Set.of("a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does",
            "for", "from", "how", "i", "in", "is", "it", "of", "on", "or", "the", "to", "what", "when", "where", "which",
            "with");

    /** One packaged file. */
    record Document(String path, String title, List<String> lines, boolean source) {
    }

    /** A contiguous part of a document. */
    record Chunk(int document, int start, int end, String section, String text) {
    }

    /** A ranked match. */
    record Match(Chunk chunk, double score) {
    }

    private final String build;
    private final List<Document> documents;
    private final List<Chunk> chunks;
    private final Map<String, Integer> byPath;
    private final List<Map<String, Integer>> frequencies;
    private final int[] lengths;
    private final Map<String, Integer> documentFrequency;
    private final double averageLength;

    private KnowledgeIndex(String build, List<Document> documents) {
        this.build = build;
        this.documents = List.copyOf(documents);
        var paths = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < documents.size(); i++)
            paths.put(documents.get(i).path(), i);
        byPath = Map.copyOf(paths);
        var all = new ArrayList<Chunk>();
        for (int i = 0; i < documents.size(); i++)
            all.addAll(chunk(i, documents.get(i)));
        chunks = List.copyOf(all);
        frequencies = new ArrayList<>(chunks.size());
        lengths = new int[chunks.size()];
        var df = new HashMap<String, Integer>();
        long total = 0;
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            var document = this.documents.get(chunk.document());
            var terms = new HashMap<String, Integer>();
            int length = 0;
            for (var token : tokens(chunk.text())) {
                terms.merge(token, 1, Integer::sum);
                length++;
            }
            // Titles, section headings and file names weigh more than the body text.
            for (var token : tokens(document.title() + " " + chunk.section()))
                terms.merge(token, 3, Integer::sum);
            for (var token : tokens(document.path()))
                terms.merge(token, 2, Integer::sum);
            frequencies.add(terms);
            lengths[i] = Math.max(1, length);
            total += lengths[i];
            for (var token : terms.keySet())
                df.merge(token, 1, Integer::sum);
        }
        documentFrequency = Map.copyOf(df);
        averageLength = chunks.isEmpty() ? 1 : (double) total / chunks.size();
    }

    /** Loads the packaged content; returns an empty index when the runtime was built without it. */
    static KnowledgeIndex load() {
        try (var archive = KnowledgeIndex.class.getResourceAsStream(RESOURCE)) {
            if (archive == null)
                return new KnowledgeIndex("unknown", List.of());
            return new KnowledgeIndex(buildName(), read(archive));
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Invalid packaged knowledge index", e);
        }
    }

    /** For tests and tools: builds an index from already available documents. */
    static KnowledgeIndex of(String build, Map<String, String> files) {
        var list = new ArrayList<Document>();
        for (var entry : new TreeMap<>(files).entrySet())
            list.add(document(entry.getKey(), entry.getValue()));
        return new KnowledgeIndex(build, list);
    }

    private static String buildName() throws IOException {
        try (var input = KnowledgeIndex.class.getResourceAsStream(BUILD_RESOURCE)) {
            if (input == null)
                return "unknown";
            var properties = new Properties();
            properties.load(input);
            var value = properties.getProperty("build", "unknown").trim();
            return value.matches("[A-Za-z0-9._+-]{1,64}") ? value : "unknown";
        }
    }

    private static List<Document> read(InputStream archive) throws IOException {
        var result = new TreeMap<String, Document>();
        long total = 0;
        try (var zip = new ZipInputStream(archive)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.isDirectory())
                    continue;
                var name = entry.getName();
                if (!DOCUMENT.matcher(name).matches() && !SOURCE.matcher(name).matches() || name.contains("..")
                        || name.contains("//") || result.size() >= MAX_ENTRIES)
                    throw new IOException("Unexpected entry " + name);
                var data = new ByteArrayOutputStream();
                var buffer = new byte[8192];
                for (int n; (n = zip.read(buffer)) > 0;) {
                    data.write(buffer, 0, n);
                    if (data.size() > MAX_ENTRY_BYTES)
                        throw new IOException("Entry too large: " + name);
                }
                total += data.size();
                if (total > MAX_TOTAL_BYTES)
                    throw new IOException("Index too large");
                String text;
                try {
                    text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data.toByteArray()))
                            .toString();
                } catch (CharacterCodingException e) {
                    throw new IOException("Not UTF-8: " + name, e);
                }
                if (text.indexOf('\0') >= 0)
                    throw new IOException("Binary content: " + name);
                if (result.put(name, document(name, text)) != null)
                    throw new IOException("Duplicate entry " + name);
            }
        }
        return new ArrayList<>(result.values());
    }

    private static Document document(String path, String text) {
        var lines = List.of(text.replace("\r", "").split("\n", -1));
        if (!lines.isEmpty() && lines.getLast().isEmpty())
            lines = lines.subList(0, lines.size() - 1);
        boolean source = path.endsWith(".java");
        String title = path.substring(path.lastIndexOf('/') + 1);
        if (!source) {
            for (var line : lines) {
                if (line.startsWith("title:"))
                    title = line.substring(6).strip();
                var heading = HEADING.matcher(line);
                if (heading.matches() && heading.group(1).length() == 1) {
                    title = heading.group(2);
                    break;
                }
            }
        }
        return new Document(path, title, List.copyOf(lines), source);
    }

    private static List<Chunk> chunk(int index, Document document) {
        var result = new ArrayList<Chunk>();
        var lines = document.lines();
        String section = document.title();
        int start = 0;
        int bytes = 0;
        String chunkSection = section;
        boolean inFence = false;
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (!document.source() && line.startsWith("```"))
                inFence = !inFence;
            var heading = document.source() || inFence ? null : HEADING.matcher(line);
            boolean isHeading = heading != null && heading.matches();
            int lineBytes = line.getBytes(StandardCharsets.UTF_8).length + 1;
            boolean full = i - start >= MAX_CHUNK_LINES || bytes + lineBytes > MAX_CHUNK_BYTES;
            if (i > start && (full || isHeading)) {
                add(result, index, lines, start, i, chunkSection);
                start = i;
                bytes = 0;
                chunkSection = section;
            }
            if (isHeading) {
                section = heading.group(2);
                chunkSection = section;
            }
            bytes += lineBytes;
        }
        if (start < lines.size())
            add(result, index, lines, start, lines.size(), chunkSection);
        return result;
    }

    private static void add(List<Chunk> result, int index, List<String> lines, int from, int to, String section) {
        var text = String.join("\n", lines.subList(from, to));
        // A single very long line is cut so that every chunk stays bounded.
        if (text.length() > MAX_CHUNK_BYTES * 2)
            text = text.substring(0, MAX_CHUNK_BYTES * 2);
        if (!text.isBlank())
            result.add(new Chunk(index, from + 1, to, section, text));
    }

    static List<String> tokens(String text) {
        var result = new ArrayList<String>();
        var matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            var token = matcher.group();
            if (token.length() > 64)
                continue;
            if (!STOP.contains(token))
                result.add(token);
            // A compound such as ftp.keepControlConnectionAlive is also searchable by its parts.
            if (token.indexOf('.') >= 0 || token.indexOf('_') >= 0 || token.indexOf('-') >= 0) {
                var parts = PART.matcher(token);
                while (parts.find())
                    if (parts.group().length() > 1 && !STOP.contains(parts.group()))
                        result.add(parts.group());
            }
        }
        return result;
    }

    String build() {
        return build;
    }

    boolean isEmpty() {
        return documents.isEmpty();
    }

    boolean hasSource() {
        return documents.stream().anyMatch(Document::source);
    }

    List<Document> documents() {
        return documents;
    }

    Document document(String path) {
        var index = byPath.get(path);
        return index == null ? null : documents.get(index);
    }

    Document documentOf(Chunk chunk) {
        return documents.get(chunk.document());
    }

    int chunkCount() {
        return chunks.size();
    }

    /** Ranked search (BM25 with weighted titles); source selects Java files, otherwise documentation. */
    List<Match> search(String query, boolean source) {
        var terms = new ArrayList<>(new java.util.LinkedHashSet<>(tokens(query)));
        if (terms.size() > 16)
            terms = new ArrayList<>(terms.subList(0, 16));
        if (terms.isEmpty())
            return List.of();
        var phrase = query.strip().toLowerCase(Locale.ROOT);
        var result = new ArrayList<Match>();
        double count = chunks.size();
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            if (documents.get(chunk.document()).source() != source)
                continue;
            var frequency = frequencies.get(i);
            double score = 0;
            int matched = 0;
            for (var term : terms) {
                var tf = frequency.get(term);
                if (tf == null)
                    continue;
                matched++;
                double df = documentFrequency.getOrDefault(term, 1);
                double idf = Math.log(1 + (count - df + 0.5) / (df + 0.5));
                score += idf * tf * 2.2 / (tf + 1.2 * (0.25 + 0.75 * lengths[i] / averageLength));
            }
            if (matched == 0)
                continue;
            // Chunks that hold every term, or the whole phrase, come first.
            score *= 1 + 0.5 * matched / terms.size();
            if (phrase.length() > 3 && chunk.text().toLowerCase(Locale.ROOT).contains(phrase))
                score *= 1.5;
            result.add(new Match(chunk, score));
        }
        result.sort(Comparator.comparingDouble(Match::score).reversed().thenComparing(m -> m.chunk().document())
                .thenComparingInt(m -> m.chunk().start()));
        return result;
    }

    /** The names of the query terms, as used by the ranking (for callers that want to verify relevance). */
    static Set<String> queryTerms(String query) {
        return new HashSet<>(tokens(query));
    }
}

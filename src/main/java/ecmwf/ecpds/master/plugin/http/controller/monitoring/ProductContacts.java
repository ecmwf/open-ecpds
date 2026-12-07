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
package ecmwf.ecpds.master.plugin.http.controller.monitoring;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.model.monitoring.DestinationProductStatus;

/** Retains receiving destinations, not email addresses, across quiet product cycles. */
public final class ProductContacts {
    private static final long RETENTION = Duration.ofDays(35).toMillis();
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Map<String, Map<String, Long>> associations = new TreeMap<>();
    private final Clock clock;

    public record Result(Map<String, String> destinations, TreeSet<String> emails) {
    }

    public ProductContacts() {
        this(Clock.systemUTC());
    }

    ProductContacts(final Clock clock) {
        this.clock = clock;
    }

    public synchronized void observe(final Collection<DestinationProductStatus> statuses) {
        final var now = clock.millis();
        for (final var status : statuses) {
            if (status != null && status.isPresent() && status.getProduct() != null && !status.getProduct().isBlank()
                    && status.getTime() != null && !status.getTime().isBlank() && status.getDestinationName() != null
                    && !status.getDestinationName().isBlank()) {
                associations.computeIfAbsent(status.getProduct() + "@" + status.getTime(), _ -> new TreeMap<>())
                        .put(status.getDestinationName(), now);
            }
        }
        prune();
    }

    private void prune() {
        final var now = clock.millis();
        associations.values().forEach(destinations -> destinations.values()
                .removeIf(seen -> seen == null || seen <= 0 || seen > now || now - seen >= RETENTION));
        associations.values().removeIf(Map::isEmpty);
    }

    public synchronized Result resolve(final Collection<String> cells, final Map<String, String> currentEmails,
            final Set<String> eligibleDestinations) {
        prune();
        return resolveCells(cells, currentEmails, eligibleDestinations);
    }

    public synchronized Map<String, Result> resolveAll(final Map<String, String> currentEmails,
            final Set<String> eligibleDestinations) {
        prune();
        final Map<String, Result> result = new TreeMap<>();
        for (final var cell : associations.keySet()) {
            result.put(cell, resolveCells(java.util.List.of(cell), currentEmails, eligibleDestinations));
        }
        return result;
    }

    private Result resolveCells(final Collection<String> cells, final Map<String, String> currentEmails,
            final Set<String> eligibleDestinations) {
        final var destinations = new TreeMap<String, String>();
        final var emails = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (final var cell : cells) {
            for (final var name : associations.getOrDefault(cell, Map.of()).keySet()) {
                if (!eligibleDestinations.contains(name) || destinations.containsKey(name)) {
                    continue;
                }
                final var addresses = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
                final var current = currentEmails.get(name);
                if (current != null) {
                    for (final var address : current.split("[,;]")) {
                        if (!address.isBlank()) {
                            addresses.add(address.trim());
                        }
                    }
                }
                destinations.put(name, String.join(",", addresses));
                emails.addAll(addresses);
            }
        }
        return new Result(destinations, emails);
    }

    public synchronized void load(final Path file) throws IOException {
        if (Files.exists(file)) {
            final Map<String, Map<String, Long>> loaded = JSON.readValue(Files.readString(file),
                    new TypeReference<Map<String, Map<String, Long>>>() {
                    });
            if (loaded == null || loaded.entrySet().stream()
                    .anyMatch(entry -> !entry.getKey().contains("@") || entry.getValue() == null)) {
                throw new IOException("Invalid product destination history");
            }
            associations.clear();
            associations.putAll(loaded);
            prune();
        }
    }

    public synchronized void save(final Path file) throws IOException {
        prune();
        write(file, JSON.writeValueAsString(associations));
    }

    static void write(final Path file, final String content) throws IOException {
        final var temporary = Files.createTempFile(file.toAbsolutePath().getParent(), ".product-contacts-", ".tmp");
        try {
            Files.writeString(temporary, content);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (final AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}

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
package ecmwf.ecpds.master.plugin.http.controller.admin;

import java.io.InputStream;
import java.io.PrintWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.ProductMetadata;
import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.ProductModels;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStatusHome;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStepStatusHome;

/** Servlet-independent product metadata and model operations. */
public class ProductDescriptionsService {
    private static final Logger _log = LogManager
            .getLogger("ecmwf.ecpds.master.plugin.http.controller.admin.ProductDescriptionsAction");
    private static final ObjectMapper _mapper = new ObjectMapper();
    private static final int MAX_PRODUCT_LENGTH = 64;
    private static final int MAX_TYPE_LENGTH = 32;
    private static final int MAX_TEXT_LENGTH = 4000;
    private final Database database;

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public ProductDescriptionsService() {
        this(MasterManager::getDB);
    }

    public ProductDescriptionsService(final Database database) {
        this.database = database;
    }

    public interface Request {
        InputStream getInputStream() throws IOException;

        void setAttribute(String name, Object value);
    }

    public interface Response {
        void setContentType(String type);

        PrintWriter getWriter() throws IOException;
    }

    public static final class ProductMetadataEntry {

        /** The product name. */
        private final String product;

        /** The product type, or an empty string for the generic (all-types) entry. */
        private final String type;

        /** The description text. */
        private final String description;

        /** The tips text. */
        private final String tips;

        /** Whether this product is currently known to the monitoring interface ({@code /do/monitoring}). */
        private final boolean known;

        /**
         * Whether all cycles/times of this product are grouped into a single monitoring page. Only meaningful on the
         * generic (all-types) entry.
         */
        private final boolean groupTimes;

        /**
         * Whether this product is listed in the Delay Notification matrix. Only meaningful on the generic (all-types)
         * entry.
         */
        private final boolean delayNotification;

        /**
         * Instantiates a new product metadata entry.
         *
         * @param product
         *            the product
         * @param type
         *            the type
         * @param description
         *            the description
         * @param tips
         *            the tips
         * @param known
         *            whether the product currently exists in the monitoring interface
         * @param groupTimes
         *            whether all cycles/times of this product are grouped into a single monitoring page
         * @param delayNotification
         *            whether this product is listed in the Delay Notification matrix
         */
        public ProductMetadataEntry(final String product, final String type, final String description,
                final String tips, final boolean known, final boolean groupTimes, final boolean delayNotification) {
            this.product = product;
            this.type = type;
            this.description = description;
            this.tips = tips;
            this.known = known;
            this.groupTimes = groupTimes;
            this.delayNotification = delayNotification;
        }

        /**
         * Gets the product.
         *
         * @return the product
         */
        public String getProduct() {
            return product;
        }

        /**
         * Gets the type.
         *
         * @return the type
         */
        public String getType() {
            return type;
        }

        /**
         * Checks if is generic (applies to all types of the product).
         *
         * @return true, if is generic
         */
        public boolean isGeneric() {
            return type == null || type.isEmpty();
        }

        /**
         * Gets the description.
         *
         * @return the description
         */
        public String getDescription() {
            return description;
        }

        /**
         * Gets the tips.
         *
         * @return the tips
         */
        public String getTips() {
            return tips;
        }

        /**
         * Checks if is known.
         *
         * @return true, if the product currently exists in the monitoring interface
         */
        public boolean isKnown() {
            return known;
        }

        /**
         * Checks whether all cycles/times of this product are grouped into a single monitoring page.
         *
         * @return true, if all cycles/times are grouped into one page
         */
        public boolean isGroupTimes() {
            return groupTimes;
        }

        /**
         * Checks whether this product is listed in the Delay Notification matrix.
         *
         * @return true, if the product is listed in the Delay Notification matrix
         */
        public boolean isDelayNotification() {
            return delayNotification;
        }
    }

    public void page(final Request request) {
        // Known product names (from live monitoring memory), used to power a suggestions datalist and to flag,
        // in the table below, any configured product that does not (or no longer) exist in the monitoring
        // interface (/do/monitoring).
        final var knownProducts = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        try {
            // findFromMemory() is keyed by "product@time", not by product name, so the product names must be
            // collected from the cached values rather than from the map's key set.
            for (final var status : ProductStatusHome.findFromMemory().values()) {
                knownProducts.add(status.getProduct());
            }
            request.setAttribute("knownProductNames", new ArrayList<>(knownProducts));
        } catch (final Exception e) {
            request.setAttribute("knownProductNames", java.util.Collections.emptyList());
        }

        // Default: list page
        try {
            final var db = database.get();
            final var metadata = db.getProductMetadata();
            final var sorted = new ArrayList<>(metadata);
            sorted.sort(Comparator.comparing(ProductMetadata::getProduct, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(ProductMetadata::getType, String.CASE_INSENSITIVE_ORDER));
            final var entries = new ArrayList<ProductMetadataEntry>(sorted.size());
            for (final var m : sorted) {
                entries.add(new ProductMetadataEntry(m.getProduct(), m.getType(), m.getDescription(), m.getTips(),
                        knownProducts.contains(m.getProduct()), m.isGroupTimes(), m.isDelayNotification()));
            }
            request.setAttribute("productDescriptions", entries);
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction: failed to load product metadata", e);
            request.setAttribute("productDescriptions", java.util.Collections.emptyList());
            request.setAttribute("pdError", "Unable to load product metadata: " + e.getMessage());
        }

        try {
            request.setAttribute("productModels", ProductModels.productsPerModel());
            request.setAttribute("describedProductNames", describedProducts());
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction: failed to load product models", e);
            request.setAttribute("productModels", java.util.Collections.emptyMap());
        }

    }

    public void execute(final String action, final Request request, final Response response) {
        switch (action) {
        case "save" -> handleSave(request, response);
        case "delete" -> handleDelete(request, response);
        case "deleteUnknown" -> handleDeleteUnknown(request, response);
        case "modelsave" -> handleModelSave(request, response);
        case "modeldelete" -> handleModelDelete(request, response);
        case "import" -> handleImport(request, response);
        default -> throw new IllegalArgumentException("Unknown action: " + action);
        }
    }

    private void handleModelSave(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);
            final var name = trimOrNull(body.get("name"));
            final var oldName = trimOrNull(body.get("oldName"));
            final var products = new ArrayList<String>();
            if (body.get("products") instanceof final java.util.Collection<?> c) {
                for (final var p : c) {
                    products.add(String.valueOf(p).trim());
                }
            }
            final var described = describedProducts();
            for (final var product : products) {
                if (!described.contains(product)) {
                    throw new IllegalArgumentException("Product '" + product + "' has no product description");
                }
            }
            ProductModels.save(oldName == null || oldName.isEmpty() ? null : oldName, name, products);
            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleModelSave", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Gets the names of the products having at least one product description.
     */
    private Set<String> describedProducts() throws Exception {
        final var result = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (final var m : database.get().getProductMetadata()) {
            result.add(m.getProduct());
        }
        return result;
    }

    /**
     * Removes from their model the products which no longer have any product description.
     */
    private void cleanModels() {
        try {
            ProductModels.retainProducts(describedProducts());
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction: failed to update the product models", e);
        }
    }

    private void handleModelDelete(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);
            ProductModels.delete(trimOrNull(body.get("name")));
            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleModelDelete", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Handle save.
     *
     * @param request
     *            the request
     * @param response
     *            the response
     */
    private void handleSave(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);

            final var product = trimOrNull(body.get("product"));
            if (product == null || product.isBlank())
                throw new IllegalArgumentException("Product name is required");
            if (product.length() > MAX_PRODUCT_LENGTH)
                throw new IllegalArgumentException("Product name too long (max " + MAX_PRODUCT_LENGTH + ")");
            if (!product.matches("[A-Za-z0-9_.-]+"))
                throw new IllegalArgumentException(
                        "Product name must contain only letters, digits, underscores, dots or hyphens");

            var type = trimOrNull(body.get("type"));
            type = type != null ? type : "";
            if (type.length() > MAX_TYPE_LENGTH)
                throw new IllegalArgumentException("Product type too long (max " + MAX_TYPE_LENGTH + ")");
            if (!type.isEmpty() && !type.matches("[A-Za-z0-9_.-]+"))
                throw new IllegalArgumentException(
                        "Product type must contain only letters, digits, underscores, dots or hyphens");

            var description = body.get("description") != null ? String.valueOf(body.get("description")) : "";
            if (description.length() > MAX_TEXT_LENGTH)
                throw new IllegalArgumentException("Description too long (max " + MAX_TEXT_LENGTH + ")");

            var tips = body.get("tips") != null ? String.valueOf(body.get("tips")) : "";
            if (tips.length() > MAX_TEXT_LENGTH)
                throw new IllegalArgumentException("Tips too long (max " + MAX_TEXT_LENGTH + ")");

            // Only meaningful on the generic (all-types) entry; ignored (stored as false) on type-specific rows.
            final var groupTimes = type.isEmpty() && Boolean.TRUE.equals(body.get("groupTimes"));
            // Same for the Delay Notification flag; type-specific rows and missing values keep the default (listed).
            final var delayNotification = !type.isEmpty() || !Boolean.FALSE.equals(body.get("delayNotification"));

            database.get().setProductMetadata(product, type, description, tips, groupTimes, delayNotification);

            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleSave", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Handle delete.
     *
     * @param request
     *            the request
     * @param response
     *            the response
     */
    private void handleDelete(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);
            final var product = trimOrNull(body.get("product"));
            if (product == null || product.isBlank())
                throw new IllegalArgumentException("Product name is required");
            final var type = trimOrNull(body.get("type"));
            database.get().deleteProductMetadata(product, type != null ? type : "");
            cleanModels();
            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleDelete", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Handle delete unknown. Deletes all configured product metadata entries whose product name does not currently
     * exist in the monitoring interface (/do/monitoring).
     *
     * @param request
     *            the request
     * @param response
     *            the response
     */
    private void handleDeleteUnknown(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var db = database.get();
            final var knownProducts = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            try {
                // findFromMemory() is keyed by "product@time", not by product name, so the product names must be
                // collected from the cached values rather than from the map's key set.
                for (final var status : ProductStatusHome.findFromMemory().values()) {
                    knownProducts.add(status.getProduct());
                }
            } catch (final Exception e) {
                _log.warn("ProductDescriptionsAction.handleDeleteUnknown: failed to load known products", e);
            }
            final var metadata = db.getProductMetadata();
            var deleted = 0;
            var errors = 0;
            for (final var m : metadata) {
                if (!knownProducts.contains(m.getProduct())) {
                    try {
                        db.deleteProductMetadata(m.getProduct(), m.getType());
                        deleted++;
                    } catch (final Exception e) {
                        _log.warn("handleDeleteUnknown: failed to delete product {}/{}", m.getProduct(), m.getType(),
                                e);
                        errors++;
                    }
                }
            }
            cleanModels();
            response.getWriter().write("{\"success\":true,\"deleted\":" + deleted + ",\"errors\":" + errors + "}");
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleDeleteUnknown", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Handle import. Scans every product/type pair currently present in the monitoring interface (the "Type" column
     * shown on e.g. {@code /do/monitoring/summary/GOPER/06}) and creates an empty (blank description/tips) metadata
     * entry for any pair not already configured, so it can be filled in afterwards via Edit.
     *
     * @param request
     *            the request
     * @param response
     *            the response
     */
    private void handleImport(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var db = database.get();
            final var existing = new java.util.HashSet<String>();
            for (final var m : db.getProductMetadata()) {
                existing.add(pairKey(m.getProduct(), m.getType()));
            }
            final var seen = new java.util.HashSet<String>();
            final var imported = new ArrayList<Map<String, String>>();
            for (final var s : ProductStepStatusHome.findAll()) {
                if (!s.isPresent()) {
                    continue;
                }
                final var product = s.getProduct();
                if (product == null || product.isBlank()) {
                    continue;
                }
                final var type = s.getType() != null ? s.getType() : "";
                final var key = pairKey(product, type);
                if (!seen.add(key) || existing.contains(key)) {
                    continue;
                }
                db.setProductMetadata(product, type, "", "", false, true);
                final var entry = new java.util.LinkedHashMap<String, String>();
                entry.put("product", product);
                entry.put("type", type);
                imported.add(entry);
            }
            final var result = new java.util.LinkedHashMap<String, Object>();
            result.put("success", true);
            result.put("imported", imported.size());
            result.put("entries", imported);
            response.getWriter().write(_mapper.writeValueAsString(result));
        } catch (final Exception e) {
            _log.warn("ProductDescriptionsAction.handleImport", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    /**
     * Builds a case-insensitive lookup key for a (product, type) pair.
     *
     * @param product
     *            the product
     * @param type
     *            the type
     *
     * @return the pair key
     */
    private static String pairKey(final String product, final String type) {
        return product.toLowerCase() + "\u0001" + (type != null ? type.toLowerCase() : "");
    }

    /**
     * Trim or null.
     *
     * @param v
     *            the v
     *
     * @return the string
     */
    private static String trimOrNull(final Object v) {
        return v != null ? String.valueOf(v).trim() : null;
    }

    /**
     * Write error.
     *
     * @param response
     *            the response
     * @param msg
     *            the msg
     */
    private static void writeError(final Response response, final String msg) {
        try {
            final var safe = (msg != null ? msg : "error").replace("\"", "'");
            response.getWriter().write("{\"success\":false,\"error\":\"" + safe + "\"}");
        } catch (final Exception ignored) {
        }
    }
}

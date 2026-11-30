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
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.ProductStatusMessages;

/** Framework-independent processing for the product message editor. */
public final class ProductMessagesService {
    private ProductMessagesService() {
    }

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public static Map<String, Object> process(final Database database, final boolean post,
            final Function<String, String> parameter) {
        final Map<String, Object> values = new LinkedHashMap<>();
        final DataBaseInterface db;
        try {
            db = database.get();
        } catch (final Exception e) {
            values.put("pmError", "Unable to connect to the database: " + e.getMessage());
            defaults(values);
            return values;
        }
        if (post) {
            try {
                saveMessage(db, ProductStatusMessages.DELAY_MESSAGE_NAME, parameter.apply("delayMessage"),
                        ProductStatusMessages.DEFAULT_DELAY_MESSAGE);
                saveMessage(db, ProductStatusMessages.RESUMED_MESSAGE_NAME, parameter.apply("resumedMessage"),
                        ProductStatusMessages.DEFAULT_RESUMED_MESSAGE);
                saveMessage(db, ProductStatusMessages.DELAY_MESSAGE_GROUPED_NAME,
                        parameter.apply("delayMessageGrouped"), ProductStatusMessages.DEFAULT_DELAY_MESSAGE_GROUPED);
                saveMessage(db, ProductStatusMessages.RESUMED_MESSAGE_GROUPED_NAME,
                        parameter.apply("resumedMessageGrouped"),
                        ProductStatusMessages.DEFAULT_RESUMED_MESSAGE_GROUPED);
                saveFlag(db, ProductStatusMessages.COMPACT_CYCLE_LISTS_NAME,
                        "on".equals(parameter.apply("compactCycleLists")));
                saveAddress(db, ProductStatusMessages.TO_ADDRESS_NAME, parameter.apply("noticeToAddress"),
                        ProductStatusMessages.DEFAULT_TO_ADDRESS);
                saveAddress(db, ProductStatusMessages.BCC_ADDRESS_NAME, parameter.apply("noticeBccAddress"),
                        ProductStatusMessages.DEFAULT_BCC_ADDRESS);
                saveFlag(db, ProductStatusMessages.MARKDOWN_NAME, "on".equals(parameter.apply("markdownMessages")));
                saveFlag(db, ProductStatusMessages.NOTICE_ALLOW_CC_NAME, "on".equals(parameter.apply("allowNoticeCc")));
                saveFlag(db, ProductStatusMessages.NOTICE_ALLOW_BCC_NAME,
                        "on".equals(parameter.apply("allowNoticeBcc")));
                values.put("pmSuccess", "Product Status Messages saved successfully.");
            } catch (final Exception e) {
                values.put("pmError", "Failed to store the messages: " + e.getMessage());
            }
        }
        try {
            final var markdown = !"false".equals(db.getProductStatusMessage(ProductStatusMessages.MARKDOWN_NAME));
            loadMessage(db, values, "delayMessage", ProductStatusMessages.DELAY_MESSAGE_NAME,
                    ProductStatusMessages.DEFAULT_DELAY_MESSAGE, markdown);
            loadMessage(db, values, "resumedMessage", ProductStatusMessages.RESUMED_MESSAGE_NAME,
                    ProductStatusMessages.DEFAULT_RESUMED_MESSAGE, markdown);
            loadMessage(db, values, "delayMessageGrouped", ProductStatusMessages.DELAY_MESSAGE_GROUPED_NAME,
                    ProductStatusMessages.DEFAULT_DELAY_MESSAGE_GROUPED, markdown);
            loadMessage(db, values, "resumedMessageGrouped", ProductStatusMessages.RESUMED_MESSAGE_GROUPED_NAME,
                    ProductStatusMessages.DEFAULT_RESUMED_MESSAGE_GROUPED, markdown);
            values.put("compactCycleLists",
                    !"false".equals(db.getProductStatusMessage(ProductStatusMessages.COMPACT_CYCLE_LISTS_NAME)));
            values.put("markdownMessages",
                    !"false".equals(db.getProductStatusMessage(ProductStatusMessages.MARKDOWN_NAME)));
            values.put("allowNoticeCc",
                    !"false".equals(db.getProductStatusMessage(ProductStatusMessages.NOTICE_ALLOW_CC_NAME)));
            values.put("allowNoticeBcc",
                    !"false".equals(db.getProductStatusMessage(ProductStatusMessages.NOTICE_ALLOW_BCC_NAME)));
            final var to = db.getProductStatusMessage(ProductStatusMessages.TO_ADDRESS_NAME);
            final var bcc = db.getProductStatusMessage(ProductStatusMessages.BCC_ADDRESS_NAME);
            values.put("noticeToAddress", to != null ? to : ProductStatusMessages.DEFAULT_TO_ADDRESS);
            values.put("noticeBccAddress", bcc != null ? bcc : ProductStatusMessages.DEFAULT_BCC_ADDRESS);
        } catch (final Exception e) {
            values.put("pmError", "Unable to load the current messages: " + e.getMessage());
            defaults(values);
        }
        return values;
    }

    private static void loadMessage(final DataBaseInterface db, final Map<String, Object> values, final String field,
            final String key, final String defaultValue, final boolean markdown) throws Exception {
        final var value = db.getProductStatusMessage(key);
        final var fallback = ProductStatusMessages.defaultFor(defaultValue, markdown);
        values.put(field, value != null ? value : fallback);
        values.put("default" + Character.toUpperCase(field.charAt(0)) + field.substring(1), fallback);
        values.put(field + "Customized", value != null);
    }

    private static void defaults(final Map<String, Object> values) {
        defaultMessage(values, "delayMessage", ProductStatusMessages.DEFAULT_DELAY_MESSAGE);
        defaultMessage(values, "resumedMessage", ProductStatusMessages.DEFAULT_RESUMED_MESSAGE);
        defaultMessage(values, "delayMessageGrouped", ProductStatusMessages.DEFAULT_DELAY_MESSAGE_GROUPED);
        defaultMessage(values, "resumedMessageGrouped", ProductStatusMessages.DEFAULT_RESUMED_MESSAGE_GROUPED);
        values.put("compactCycleLists", true);
        values.put("markdownMessages", true);
        values.put("allowNoticeCc", true);
        values.put("allowNoticeBcc", true);
        values.put("noticeToAddress", ProductStatusMessages.DEFAULT_TO_ADDRESS);
        values.put("noticeBccAddress", ProductStatusMessages.DEFAULT_BCC_ADDRESS);
    }

    private static void defaultMessage(final Map<String, Object> values, final String field, final String value) {
        values.put(field, value);
        values.put("default" + Character.toUpperCase(field.charAt(0)) + field.substring(1), value);
        values.put(field + "Customized", false);
    }

    private static void saveMessage(final DataBaseInterface db, final String name, final String value,
            final String defaultValue) throws Exception {
        if (ProductStatusMessages.isDefault(value, defaultValue))
            db.resetProductStatusMessage(name);
        else
            db.setProductStatusMessage(name, value);
    }

    private static void saveAddress(final DataBaseInterface db, final String name, final String value,
            final String defaultValue) throws Exception {
        final var v = value == null ? "" : value.strip();
        if (v.isEmpty() || v.equals(defaultValue)) {
            db.resetProductStatusMessage(name);
        } else if (v.matches("[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")) {
            db.setProductStatusMessage(name, v);
        } else {
            throw new IllegalArgumentException("Invalid email address: " + v);
        }
    }

    private static void saveFlag(final DataBaseInterface db, final String name, final boolean enabled)
            throws Exception {
        if (enabled)
            db.resetProductStatusMessage(name);
        else
            db.setProductStatusMessage(name, "false");
    }
}

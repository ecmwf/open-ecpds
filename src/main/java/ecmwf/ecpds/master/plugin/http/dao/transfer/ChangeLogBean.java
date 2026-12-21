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

package ecmwf.ecpds.master.plugin.http.dao.transfer;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon <sy8iecmwf.int>, ECMWF.
 * @version 6.7.7
 * @since 2004-10-09
 */

import java.util.Arrays;
import java.util.Date;
import java.util.Scanner;

import com.github.difflib.text.DiffRow;
import com.github.difflib.text.DiffRowGenerator;

import ecmwf.common.database.ChangeLogFields;
import ecmwf.common.database.DataBaseObject;
import ecmwf.ecpds.master.plugin.http.model.transfer.ChangeLog;
import ecmwf.ecpds.master.plugin.http.dao.ModelBeanBase;

/**
 * The Class ChangeLogBean.
 */
public class ChangeLogBean extends ModelBeanBase implements ChangeLog {

    /** The Constant HTML_MULTIPLE_LINES. */
    private static final String HTML_MULTIPLE_LINES = "<i><span class=\"cl-note\">(across-multiple-lines)</span></i>";

    /** The Constant PARAMETER_MODIFIED. */
    private static final String PARAMETER_MODIFIED = "<i><span class=\"cl-note\">(modified)</span></i>";

    private static String translate(final String key) {
        return ChangeLogFields.label(key);
    }

    /** The change log. */
    private final ecmwf.common.database.ChangeLog changeLog;

    /** The current object. */
    private final String currentObject;

    /**
     * {@inheritDoc}
     *
     * Gets the bean interface name.
     */
    @Override
    public String getBeanInterfaceName() {
        return ChangeLog.class.getName();
    }

    /**
     * Instantiates a new change log bean.
     *
     * @param currentObject
     *            the current object
     * @param changeLog
     *            the change log
     */
    protected ChangeLogBean(final String currentObject, final ecmwf.common.database.ChangeLog changeLog) {
        this.currentObject = currentObject;
        this.changeLog = changeLog;
    }

    /**
     * {@inheritDoc}
     *
     * Gets the change log id.
     */
    @Override
    public long getChangeLogId() {
        return changeLog.getId();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the key name.
     */
    @Override
    public String getKeyName() {
        return changeLog.getKeyName();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the key value.
     */
    @Override
    public String getKeyValue() {
        return changeLog.getKeyValue();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the web user id.
     */
    @Override
    public String getWebUserId() {
        return changeLog.getWebUserId();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the date.
     */
    @Override
    public Date getDate() {
        return changeLog.getTime();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the old object.
     */
    @Override
    public String getOldObject() {
        return changeLog.getOldObject();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the new object.
     */
    @Override
    public String getNewObject() {
        return changeLog.getNewObject();
    }

    /**
     * Gets the differences.
     *
     * @return the differences
     */
    public String getDifferences() {
        return process(getDifferences(getOldObject(), getNewObject()));
    }

    /**
     * Gets the differences from current.
     *
     * @return the differences from current
     */
    public String getDifferencesFromCurrent() {
        if (isHostEvent()) {
            return "";
        }
        return process(getDifferences(getNewObject(), currentObject));
    }

    public boolean isHostEvent() {
        return getNewObject() != null && getNewObject().startsWith("[AUDIT_HOST_EVENT]");
    }

    public String getChangeType() {
        return isHostEvent() ? snapshotValue("AUDIT_HOST_EVENT")
                : "HOS_NAME".equals(getKeyName()) ? "Host settings" : "Destination settings";
    }

    public String getHostIdentity() {
        return isHostEvent() ? snapshotValue("HOS_NICKNAME") + " (ID " + snapshotValue("HOS_NAME") + ", "
                + snapshotValue("HOS_HOST") + ")" : "";
    }

    private String snapshotValue(final String name) {
        final var prefix = "[" + name + "]";
        return getNewObject().lines().filter(line -> line.startsWith(prefix))
                .map(line -> line.substring(prefix.length()).strip()).findFirst().orElse("");
    }

    /**
     * Gets the differences.
     *
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the differences
     */
    private static String getDifferences(final String from, final String to) {
        final var result = new StringBuilder();
        for (final DiffRow row : DiffRowGenerator.create().showInlineDiffs(true).mergeOriginalRevised(true)
                .inlineDiffByWord(true)
                .oldTag((_, f) -> Boolean.TRUE.equals(f) ? "<span class=\"cl-del\"><s>" : "</s></span>")
                .newTag((_, f) -> Boolean.TRUE.equals(f) ? "<span class=\"cl-add\">" : "</span>").build()
                .generateDiffRows(Arrays.asList(from.split("\n")), Arrays.asList(to.split("\n")))) {
            if (!result.isEmpty()) {
                result.append("\n");
            }
            result.append(row.getOldLine());
        }
        return result.toString()
                .replace(DataBaseObject.TAG_ACROSS_MULTIPLE_LINES,
                        HTML_MULTIPLE_LINES + "<span class=\"cl-multiline\">")
                .replace(DataBaseObject.TAG_END_OF_LINES, "</span>");
    }

    /**
     * Process.
     *
     * @param differences
     *            the differences
     *
     * @return the string
     */
    private static String process(final String differences) {
        final var result = new StringBuilder();
        try (var scanner = new Scanner(differences)) {
            String paramName = null;
            final var paramValue = new StringBuilder();
            while (scanner.hasNextLine()) {
                final var line = scanner.nextLine();
                final var index = line.indexOf("]");
                if (line.startsWith("[") && index > 1) {
                    // If line starts with '[', it's a parameter name
                    if (paramName != null) {
                        addParameter(result, paramName, paramValue.toString());
                    }
                    paramName = line.substring(1, index);
                    paramValue.setLength(0); // Clear StringBuilder for new value
                    // If line contains a value, add it to the result immediately
                    final var valueStartIndex = index + 1;
                    if (valueStartIndex < line.length()) {
                        addParameter(result, paramName, line.substring(valueStartIndex));
                        paramName = null; // Reset paramName to handle multi-line values
                    }
                } else if (paramName != null) {
                    // If not, it's part of the parameter value
                    paramValue.append(line).append("\n");
                }
            }
            // Add the last parameter
            if (paramName != null) {
                addParameter(result, paramName, paramValue.toString());
            }
        }
        return result.toString().trim();
    }

    /**
     * Adds the parameter. Helper method to add parameter only if some changes have been detected.
     *
     * @param result
     *            the result
     * @param paramName
     *            the param name
     * @param paramValue
     *            the param value
     */
    private static void addParameter(final StringBuilder result, final String paramName, final String paramValue) {
        final var displayName = translate(paramName);
        final var invisible = displayName.endsWith("(*)");
        if (!displayName.isEmpty() && (paramValue.indexOf("<span class=\"cl-del\">") != -1
                || paramValue.indexOf("<span class=\"cl-add\">") != -1)) {
            result.append("<b>").append(invisible ? displayName.substring(0, displayName.length() - 3) : displayName)
                    .append(":</b> ").append(invisible ? PARAMETER_MODIFIED : paramValue.trim()).append("\n");
        }
    }
}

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
package ecmwf.ecpds.master.plugin.http.spring;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.transfer.DestinationEditorData;
import ecmwf.ecpds.master.transfer.DestinationOption;

final class DestinationEditorValues {
    static final List<String> FIELDS = List.of("name", "type", "comment", "transferGroup", "countryIso", "ecUserName",
            "onHostFailure", "ifTargetExist", "keepInSpool", "filterName", "hostForSourceName", "maxConnections",
            "retryCount", "retryFrequency", "maxStart", "startFrequency", "maxRequeue", "maxPending", "maxFileSize",
            "resetFrequency", "maxInactivity", "dateFormat", "userMail", "properties", "javascript", "groupByDate",
            "mailOnUpdate", "mailOnStart", "mailOnEnd", "mailOnError", "stopIfDirty", "acquisition", "active",
            "showInMonitors", "backup");
    static final Set<String> CHECKBOXES = Set.of("groupByDate", "mailOnUpdate", "mailOnStart", "mailOnEnd",
            "mailOnError", "stopIfDirty", "acquisition", "active", "showInMonitors", "backup");
    private static final List<String> INTEGERS = List.of("type", "onHostFailure", "ifTargetExist", "keepInSpool",
            "maxConnections", "retryCount", "retryFrequency", "maxStart", "startFrequency", "maxRequeue", "maxPending",
            "maxInactivity");

    private DestinationEditorValues() {
    }

    static Map<String, String> defaults(final User user) {
        final Map<String, String> result = new LinkedHashMap<>();
        FIELDS.forEach(field -> result.put(field, ""));
        for (final var field : List.of("type", "onHostFailure", "ifTargetExist", "keepInSpool"))
            result.put(field, "0");
        result.put("maxConnections", Cnf.at("DestinationActionForm", "maxConnections", "1"));
        result.put("retryCount", Cnf.at("DestinationActionForm", "retryCount", "-1"));
        result.put("retryFrequency", Cnf.at("DestinationActionForm", "retryFrequency", "30000"));
        result.put("resetFrequency", Cnf.at("DestinationActionForm", "resetFrequency", "1200000"));
        result.put("maxFileSize", Cnf.at("DestinationActionForm", "maxFileSize", "-1"));
        result.put("maxInactivity", Cnf.at("DestinationActionForm", "maxInactivity", "0"));
        result.put("startFrequency", Cnf.at("DestinationActionForm", "startFrequency", "600000"));
        result.put("maxStart", Cnf.at("DestinationActionForm", "maxStart", "2"));
        result.put("maxRequeue", Cnf.at("DestinationActionForm", "maxRequeue", "-1"));
        result.put("maxPending", Cnf.at("DestinationActionForm", "maxPending", "8000"));
        result.put("dateFormat", Cnf.at("DestinationActionForm", "dateFormat", "yyyyMMdd"));
        result.put("hostForSourceName", Cnf.at("DestinationActionForm", "hostForSourceName", ""));
        final var id = user.getId();
        result.put("ecUserName", id == null ? "" : id);
        result.put("userMail", id == null || id.isEmpty() ? "" : id + "@ecmwf.int");
        return result;
    }

    static Map<String, String> from(final Destination destination) {
        final Map<String, String> values = new LinkedHashMap<>();
        values.put("name", destination.getName());
        values.put("type", String.valueOf(destination.getType()));
        values.put("comment", destination.getComment());
        values.put("transferGroup", destination.getTransferGroupName());
        values.put("countryIso", destination.getCountryIso());
        values.put("ecUserName", destination.getEcUserName());
        values.put("onHostFailure", String.valueOf(destination.getOnHostFailure()));
        values.put("ifTargetExist", String.valueOf(destination.getIfTargetExist()));
        values.put("keepInSpool", String.valueOf(destination.getKeepInSpool()));
        values.put("filterName", destination.getFilterName());
        values.put("hostForSourceName", destination.getHostForSourceName());
        values.put("maxConnections", String.valueOf(destination.getMaxConnections()));
        values.put("retryCount", String.valueOf(destination.getRetryCount()));
        values.put("retryFrequency", String.valueOf(destination.getRetryFrequency()));
        values.put("maxStart", String.valueOf(destination.getMaxStart()));
        values.put("startFrequency", String.valueOf(destination.getStartFrequency()));
        values.put("maxRequeue", String.valueOf(destination.getMaxRequeue()));
        values.put("maxPending", String.valueOf(destination.getMaxPending()));
        values.put("maxFileSize", String.valueOf(destination.getMaxFileSize()));
        values.put("resetFrequency", String.valueOf(destination.getResetFrequency()));
        values.put("maxInactivity", String.valueOf(destination.getMaxInactivity()));
        values.put("dateFormat", destination.getDateFormat());
        values.put("userMail", destination.getUserMail());
        values.put("properties", DestinationEditorData
                .stripOrphanedAliasLines(DestinationEditorData.properties(destination.getData()), destination));
        values.put("javascript", DestinationEditorData.script(destination.getData()));
        values.put("groupByDate", checked(destination.getGroupByDate()));
        values.put("mailOnUpdate", checked(destination.getMailOnUpdate()));
        values.put("mailOnStart", checked(destination.getMailOnStart()));
        values.put("mailOnEnd", checked(destination.getMailOnEnd()));
        values.put("mailOnError", checked(destination.getMailOnError()));
        values.put("stopIfDirty", checked(destination.getStopIfDirty()));
        values.put("acquisition", checked(destination.getAcquisition()));
        values.put("active", checked(destination.getActive()));
        values.put("showInMonitors", checked(destination.getShowInMonitors()));
        values.put("backup", checked(destination.getBackup()));
        return values;
    }

    static String validate(final Map<String, String> fields) {
        if (FIELDS.stream().anyMatch(field -> !fields.containsKey(field) || fields.get(field) == null))
            return "The form is incomplete; no changes were saved.";
        try {
            for (final var field : INTEGERS)
                Integer.parseInt(fields.get(field));
            Long.parseLong(fields.get("maxFileSize"));
            Long.parseLong(fields.get("resetFrequency"));
            if (!DestinationOption.exists(Integer.parseInt(fields.get("type")))
                    || !validIndex(fields.get("onHostFailure"), DestinationOption.onHostFailure.size())
                    || !validIndex(fields.get("ifTargetExist"), DestinationOption.ifTargetExist.size())
                    || !validIndex(fields.get("keepInSpool"), DestinationOption.deleteFromSpool.size()))
                return "Choose valid destination options.";
        } catch (final NumberFormatException e) {
            return "Enter valid numeric destination settings.";
        }
        return null;
    }

    /**
     * Checks the references to the other tables: the country and the owner are mandatory (they are not nullable in the
     * database) and must exist, the transfer group is optional but must exist when it is set.
     *
     * @param fields
     *            the submitted fields
     * @param groups
     *            the names of the existing transfer groups
     * @param countries
     *            the ISO codes of the existing countries
     * @param users
     *            the names of the existing users
     *
     * @return the error message, or null if the references are valid
     */
    static String validateReferences(final Map<String, String> fields, final java.util.Collection<String> groups,
            final java.util.Collection<String> countries, final java.util.Collection<String> users) {
        final var group = fields.get("transferGroup");
        if (group != null && !group.isEmpty() && !groups.contains(group))
            return "Choose an existing transfer group.";
        final var country = fields.get("countryIso");
        if (country == null || country.isEmpty() || !countries.contains(country))
            return "Choose a country.";
        final var owner = fields.get("ecUserName");
        if (owner == null || owner.isEmpty() || !users.contains(owner))
            return "Choose an owner.";
        return null;
    }

    /**
     * Checks that the Host For Sources, when chosen, is an existing source host: a name that does not exist (for
     * example a wrong default in the configuration) is refused by the database foreign key.
     *
     * @param fields
     *            the form values
     * @param sourceHosts
     *            the names of the existing source hosts
     *
     * @return the error message, or null if the value is valid
     */
    static String validateSourceHost(final Map<String, String> fields, final java.util.Collection<String> sourceHosts) {
        final var host = fields.get("hostForSourceName");
        return host != null && !host.isEmpty() && !sourceHosts.contains(host)
                ? "Choose an existing source host, or None." : null;
    }

    /**
     * Empties the Host For Sources of a new form when the configured default is not an existing source host.
     *
     * @param fields
     *            the form values
     * @param sourceHosts
     *            the names of the existing source hosts
     */
    static void forgetUnknownSourceHost(final Map<String, String> fields,
            final java.util.Collection<String> sourceHosts) {
        if (validateSourceHost(fields, sourceHosts) != null)
            fields.put("hostForSourceName", "");
    }

    private static boolean validIndex(final String value, final int size) {
        final int index = Integer.parseInt(value);
        return index >= 0 && index < size;
    }

    static void apply(final Destination destination, final String id, final Map<String, String> fields) {
        destination.setId(id);
        destination.setName(id);
        destination.setType(Integer.parseInt(fields.get("type")));
        destination.setComment(fields.get("comment"));
        // The transfer group is optional: no group is stored as NULL, as an empty name is not a valid reference
        destination.setTransferGroupName(fields.get("transferGroup").isEmpty() ? null : fields.get("transferGroup"));
        destination.setCountryIso(fields.get("countryIso"));
        destination.setEcUserName(fields.get("ecUserName"));
        destination.setOnHostFailure(Integer.parseInt(fields.get("onHostFailure")));
        destination.setIfTargetExist(Integer.parseInt(fields.get("ifTargetExist")));
        destination.setKeepInSpool(Integer.parseInt(fields.get("keepInSpool")));
        destination.setFilterName(fields.get("filterName"));
        destination.setHostForSourceName(fields.get("hostForSourceName"));
        destination.setMaxConnections(Integer.parseInt(fields.get("maxConnections")));
        destination.setRetryCount(Integer.parseInt(fields.get("retryCount")));
        destination.setRetryFrequency(Integer.parseInt(fields.get("retryFrequency")));
        destination.setMaxStart(Integer.parseInt(fields.get("maxStart")));
        destination.setStartFrequency(Integer.parseInt(fields.get("startFrequency")));
        destination.setMaxRequeue(Integer.parseInt(fields.get("maxRequeue")));
        destination.setMaxPending(Integer.parseInt(fields.get("maxPending")));
        destination.setMaxFileSize(Long.parseLong(fields.get("maxFileSize")));
        destination.setResetFrequency(Long.parseLong(fields.get("resetFrequency")));
        destination.setMaxInactivity(Integer.parseInt(fields.get("maxInactivity")));
        destination.setDateFormat(fields.get("dateFormat"));
        destination.setUserMail(fields.get("userMail"));
        destination.setData(DestinationEditorData.combine(fields.get("properties"), fields.get("javascript")));
        destination.setGroupByDate(checked(fields.get("groupByDate")));
        destination.setMailOnUpdate(checked(fields.get("mailOnUpdate")));
        destination.setMailOnStart(checked(fields.get("mailOnStart")));
        destination.setMailOnEnd(checked(fields.get("mailOnEnd")));
        destination.setMailOnError(checked(fields.get("mailOnError")));
        destination.setStopIfDirty(checked(fields.get("stopIfDirty")));
        destination.setAcquisition(checked(fields.get("acquisition")));
        destination.setActive(checked(fields.get("active")));
        destination.setShowInMonitors(checked(fields.get("showInMonitors")));
        destination.setBackup(checked(fields.get("backup")));
    }

    private static String checked(final boolean value) {
        return value ? "on" : "";
    }

    private static boolean checked(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }
}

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

package ecmwf.common.database;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;
import java.math.BigDecimal;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.config.Configurator;

import ecmwf.common.technical.ByteSize;

/**
 * The Class SQLParameterParser.
 */
public class SQLParameterParser {

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(SQLParameterParser.class);

    /** The Constant REGEX_BOOLEAN. */
    private static final String REGEX_BOOLEAN = "(?i)^(true|yes|false|no)$";

    /** The Constant REGEX_NUMBER. */
    private static final String REGEX_NUMBER = "-?\\d+(\\.\\d+)?";

    /** The Constant OPERATORS. */
    protected static final String[] OPERATORS = { "!=", "=", "<", ">", "<=", ">=" };

    /** The Constant TYPE_STRING. */
    protected static final String TYPE_STRING = "s"; // default type

    /** The Constant TYPE_DIGITS. */
    protected static final String TYPE_DIGITS = "d";

    /** The Constant TYPE_BYTES. */
    protected static final String TYPE_BYTES = "b";

    /** The Constant TYPE_BOOLEAN. */
    protected static final String TYPE_BOOLEAN = "?";

    /** The Constant CASE_SENSITIVE. */
    protected static final String CASE_SENSITIVE = "s"; // default case

    /** The Constant CASE_INSENSITIVE. */
    protected static final String CASE_INSENSITIVE = "i";

    private static final Set<String> SEARCH_FIELDS = Set.of("field", "DAT_TARGET", "DAF_ORIGINAL", "DAT_TIME_STEP",
            "DAT_PRIORITY", "DAF_CHECKSUM", "DAF_GROUP_BY", "DAT_IDENTITY", "DAT_SIZE", "DAT_REPLICATED", "DAT_ASAP",
            "DAT_EVENT", "DAT_DELETED", "TRS_NAME", "DES_NAME", "DES_COMMENT", "COUNTRY.COU_ISO", "COUNTRY.COU_NAME",
            "DES_DATA", "DES_ACTIVE", "DES_MONITOR", "DES_BACKUP", "DES_FORCE_PROXY", "HOS_NAME", "HOS_LOGIN",
            "HOS_NICKNAME", "HOS_COMMENT", "HOS_DATA", "HOS_DIR", "HOS_HOST", "HOS_ACTIVE", "TME_NAME", "HOS_USER_MAIL",
            "HOS_PASSWD", "DAT_TEST_STEP", "HOS_TOTO", "HOS_EMAIL", "COUNTRY_NAME", "COUNTRY_ISO", "FILE_SIZE",
            "DAT_EXPIRY_TIME < UNIX_TIMESTAMP() * 1000", "HOS_NAME_PROXY is not null", "HOS_ACTIVE is NULL",
            "DAT_EXPIRY_TIME > UNIX_TIMESTAMP() * 1000",
            "CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END");

    /** The prefix of the rules on the metadata of the data files, e.g. meta.stream=oper. */
    public static final String METADATA_PREFIX = "meta.";
    /** The option to give to the constructor to accept the rules on the metadata. */
    public static final String METADATA_OPTION = "meta.*";
    /** The maximum number of rules on the metadata in one search. */
    public static final int MAX_METADATA_RULES = 8;
    private static final int MAX_METADATA_VALUE = 256;
    private static final java.util.regex.Pattern METADATA_NAME = java.util.regex.Pattern.compile("[a-z0-9_.-]{1,26}");
    /** The rules on the metadata: name, operator, value. */
    private final List<String[]> metadataRules = new ArrayList<>();
    private boolean metadataAllowed;
    /** The params. */
    private final Map<String, List<Map.Entry<String, String>>> params = new LinkedHashMap<>();

    /** The allowed options. */
    private final ArrayList<String> allowedOptions = new ArrayList<>();

    /** The option types. */
    private final ArrayList<String> optionTypes = new ArrayList<>();

    /** The is case sensitive. */
    private final boolean isCaseSensitive;

    /** The search. */
    private final String search;

    /**
     * Instantiates a new SQL parameter parser.
     *
     * @param search
     *            the search
     * @param defaultOption
     *            the default option
     * @param otherOptions
     *            the other options
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public SQLParameterParser(final String search, final String defaultOption, final String... otherOptions)
            throws IOException {
        add(defaultOption);
        for (final String otherOption : otherOptions) {
            if (METADATA_OPTION.equals(otherOption)) {
                metadataAllowed = true;
            } else {
                add(otherOption);
            }
        }
        this.search = search;
        var sensitive = true;
        if (search != null && !search.isEmpty()) {
            final var tokens = tokenizeInput(search);
            if (tokens.size() == 1 && extractKeyValue(tokens.get(0))[0].equalsIgnoreCase(search)) {
                final List<Map.Entry<String, String>> list = new ArrayList<>();
                list.add(new AbstractMap.SimpleEntry<>("=", getSQLString(defaultOption, search.trim(), getType(0))));
                params.put(defaultOption, list);
            } else {
                for (final String token : tokens) {
                    final var keyValue = extractKeyValue(token);
                    final var keyName = keyValue[0];
                    if ("case".equals(keyName)) {
                        sensitive = CASE_SENSITIVE.equalsIgnoreCase(keyValue[2]);
                    } else if (metadataAllowed && keyName.startsWith(METADATA_PREFIX)) {
                        addMetadataRule(keyName.substring(METADATA_PREFIX.length()), keyValue[1], keyValue[2]);
                    } else {
                        if (!isValid(allowedOptions.stream(), keyName)) {
                            throw new IOException("Rule '" + keyName + "' not known");
                        }
                        final var list = params.getOrDefault(keyName, new ArrayList<>());
                        list.add(new AbstractMap.SimpleEntry<>(keyValue[1],
                                getSQLString(keyName, keyValue[2], getType(keyName))));
                        params.put(keyName, list);
                    }
                }
            }
        }
        isCaseSensitive = sensitive;
    }

    /**
     * Gets the type.
     *
     * @param keyname
     *            the keyname
     *
     * @return the type
     */
    private void addMetadataRule(final String name, final String operator, final String value) throws IOException {
        if (!METADATA_NAME.matcher(name).matches()) {
            throw new IOException("Invalid metadata name in rule '" + METADATA_PREFIX + name + "'");
        }
        if (operator.isEmpty()) {
            throw new IOException("An operator is needed for the rule '" + METADATA_PREFIX + name + "'");
        }
        if (value.isBlank() || value.length() > MAX_METADATA_VALUE) {
            throw new IOException("Invalid value for the rule '" + METADATA_PREFIX + name + "'");
        }
        if (metadataRules.size() >= MAX_METADATA_RULES) {
            throw new IOException("At most " + MAX_METADATA_RULES + " metadata rules are allowed");
        }
        final var numeric = value.matches(REGEX_NUMBER);
        if ((operator.startsWith("<") || operator.startsWith(">")) && !numeric) {
            throw new IOException(
                    "Only '=' and '!=' allowed for the non numeric rule '" + METADATA_PREFIX + name + "'");
        }
        metadataRules.add(new String[] { name, operator, value.trim() });
    }

    /**
     * Tells if the search contains rules on the metadata of the data files.
     *
     * @return true if there is at least one
     */
    public boolean hasMetadata() {
        return !metadataRules.isEmpty();
    }

    /**
     * Gets the conditions for the rules on the metadata, to be added to a query on DATA_FILE. Each rule is a bounded
     * sub-query on METADATA_VALUE for the data file; all the rules must be satisfied. Values are always bound.
     *
     * @param dataFileAlias
     *            the alias of DATA_FILE in the query (letters only)
     *
     * @return the fragment, empty if there is no rule
     *
     * @throws IOException
     *             if a value is not valid
     */
    public SQLBindings.Fragment getMetadata(final String dataFileAlias) throws IOException {
        if (!dataFileAlias.matches("[A-Z]{1,4}")) {
            throw new IllegalArgumentException("Invalid alias");
        }
        final var sql = new StringBuilder();
        final Map<String, SQLBindings.Type> types = new LinkedHashMap<>();
        final Map<String, Object> values = new LinkedHashMap<>();
        for (var i = 0; i < metadataRules.size(); i++) {
            final var rule = metadataRules.get(i);
            final var operator = rule[1];
            final var value = rule[2];
            final var m = "M" + i;
            final var name = "metaName" + i;
            final var text = "metaText" + i;
            final var number = "metaNumber" + i;
            final var numeric = value.matches(REGEX_NUMBER);
            final var base = "SELECT 1 FROM METADATA_VALUE " + m + " WHERE " + m + ".DAF_ID = " + dataFileAlias
                    + ".DAF_ID AND " + m + ".MEA_NAME = :" + name;
            types.put(name, SQLBindings.Type.STRING);
            values.put(name, rule[0]);
            final String equal;
            if (value.indexOf('*') >= 0 || value.indexOf('?') >= 0) {
                equal = m + ".MEV_VALUE LIKE :" + text;
                types.put(text, SQLBindings.Type.STRING);
                values.put(text, getSQLString(METADATA_PREFIX + rule[0], value, TYPE_STRING));
            } else {
                // Equal as text, or as a number (so that 24 matches 024)
                final var asText = m + ".MEV_VALUE = :" + text;
                types.put(text, SQLBindings.Type.STRING);
                values.put(text, value);
                if (numeric) {
                    types.put(number, SQLBindings.Type.DECIMAL);
                    values.put(number, new BigDecimal(value));
                    equal = "(" + asText + " OR (" + m + ".MEV_VALUE REGEXP '^-?[0-9]' AND CAST(" + m
                            + ".MEV_VALUE AS DECIMAL(24,6)) = :" + number + "))";
                } else {
                    equal = asText;
                }
            }
            switch (operator) {
            case "=" -> sql.append(" AND EXISTS (").append(base).append(" AND ").append(equal).append(')');
            case "!=" -> sql.append(" AND NOT EXISTS (").append(base).append(" AND ").append(equal).append(')');
            case "<", ">", "<=", ">=" -> {
                types.put(number, SQLBindings.Type.DECIMAL);
                values.put(number, new BigDecimal(value));
                sql.append(" AND EXISTS (").append(base).append(" AND ").append(m)
                        .append(".MEV_VALUE REGEXP '^-?[0-9]' AND CAST(").append(m)
                        .append(".MEV_VALUE AS DECIMAL(24,6)) ").append(operator).append(" :").append(number)
                        .append(')');
            }
            default -> throw new IOException(
                    "Operator '" + operator + "' not allowed for the rule '" + METADATA_PREFIX + rule[0] + "'");
            }
        }
        return SQLBindings.fragment(sql.toString(), types, values);
    }

    private String getType(final String keyname) {
        return getType(allowedOptions.indexOf(keyname));
    }

    /**
     * Gets the type.
     *
     * @param keyPosition
     *            the key position
     *
     * @return the type
     */
    private String getType(final int keyPosition) {
        return optionTypes.get(keyPosition);
    }

    /**
     * Adds the.
     *
     * @param option
     *            the option
     */
    private void add(final String option) {
        final var parts = option.split("=");
        allowedOptions.add(parts[0].toLowerCase());
        optionTypes.add(parts.length > 1 ? parts[1].toLowerCase() : TYPE_STRING);
    }

    /**
     * Gets the search.
     *
     * @return the search
     */
    public String getSearch() {
        return search;
    }

    /**
     * Checks if is case sensitive.
     *
     * @return true, if is case sensitive
     */
    public boolean isCaseSensitive() {
        return isCaseSensitive;
    }

    /**
     * Tokenize input.
     *
     * @param input
     *            the input
     *
     * @return the list
     */
    private static List<String> tokenizeInput(final String input) {
        final List<String> tokens = new ArrayList<>();
        final var token = new StringBuilder();
        var inQuotes = false;
        var escaped = false;
        for (final char c : input.toCharArray()) {
            if (escaped) {
                if (c != '"' && c != '\\' && c != ' ') {
                    token.append('\\');
                }
                token.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ' ' && !inQuotes) {
                tokens.add(token.toString());
                token.setLength(0);
            } else {
                token.append(c);
            }
        }
        if (escaped) {
            token.append('\\');
        }
        if (token.length() > 0) {
            tokens.add(token.toString());
        }
        return tokens;
    }

    /**
     * Extract key value.
     *
     * @param statement
     *            the statement
     *
     * @return the string[]
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String[] extractKeyValue(final String statement) throws IOException {
        final var keyName = new StringBuilder();
        final var operator = new StringBuilder();
        final var value = new StringBuilder();
        var operatorFound = false;
        for (var i = 0; i < statement.length(); i++) {
            final var c = statement.charAt(i);
            if (!operatorFound) {
                if (c == '=' || c == '!' || c == '<' || c == '>') {
                    operator.append(c);
                    if (i + 1 < statement.length()
                            && (statement.charAt(i + 1) == '=' || statement.charAt(i + 1) == '>')) {
                        operator.append(statement.charAt(i + 1));
                        i++;
                    }
                    operatorFound = true;
                    if (!isValid(Stream.of(OPERATORS), operator)) {
                        throw new IOException("Operator '" + operator + "' not known for rule '" + keyName + "'");
                    }
                } else {
                    keyName.append(c);
                }
            } else {
                value.append(c);
            }
        }
        return new String[] { keyName.toString().toLowerCase(), operator.toString(), value.toString() };
    }

    /**
     * Checks if is valid.
     *
     * @param allowed
     *            the allowed
     * @param operator
     *            the operator
     *
     * @return true, if is valid
     */
    private static boolean isValid(final Stream<String> allowed, final CharSequence operator) {
        return allowed.anyMatch(op -> op.equals(operator.toString()));
    }

    /**
     * Gets the SQL string.
     *
     * @param keyName
     *            the key name
     * @param search
     *            the search
     * @param type
     *            the type
     *
     * @return the SQL string
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static final String getSQLString(final String keyName, final String search, final String type)
            throws IOException {
        if (search == null || "".equals(search.trim())) {
            return "%";
        }
        final var result = new StringBuilder();
        var foundWildcards = false;
        for (final char c : search.toCharArray()) {
            switch (c) {
            case '%':
                result.append("\\%");
                break;
            case '_':
                result.append("\\_");
                break;
            case '*':
                result.append('%');
                foundWildcards = true;
                break;
            case '?':
                result.append('_');
                foundWildcards = true;
                break;
            default:
                result.append(c);
                break;
            }
        }
        if (!TYPE_STRING.equals(type) && foundWildcards) {
            throw new IOException("No wildcards allowed for rule '" + keyName + "'");
        }
        final var stringResult = result.toString();
        if (TYPE_BYTES.equals(type)) {
            try {
                return "" + ByteSize.parse(stringResult).size();
            } catch (final IllegalArgumentException e) {
                throw new IOException("Cannot parse number of bytes for rule '" + keyName + "' (e.g. 10MB or 1024B)");
            }
        }
        if (TYPE_BOOLEAN.equals(type)) {
            if (!stringResult.matches(REGEX_BOOLEAN)) {
                throw new IOException("Only 'yes|no' or 'true|false' allowed for rule '" + keyName + "'");
            }
            return stringResult.matches("(?i)^(true|yes)$") ? "1" : "0";
        } else {
            return stringResult;
        }
    }

    /**
     * Gets the case string.
     *
     * @param isCaseSensitive
     *            the is case sensitive
     *
     * @return the case string
     */
    private static String getCaseString(final boolean isCaseSensitive) {
        final var sensitive = isCaseSensitive ? CASE_SENSITIVE : CASE_INSENSITIVE;
        return "COLLATE latin1_general_c" + sensitive + " ";
    }

    /**
     * Gets the operator.
     *
     * @param operator
     *            the operator
     * @param isBooleanOrNumber
     *            the is boolean or number
     *
     * @return the operator
     */
    private String getOperator(final String operator, final boolean isBooleanOrNumber) {
        return switch (operator) {
        case "=" -> isBooleanOrNumber ? "=" : getCaseString(isCaseSensitive) + "LIKE";
        case "!=" -> isBooleanOrNumber ? "!=" : getCaseString(isCaseSensitive) + "NOT LIKE";
        default -> operator;
        };
    }

    /**
     * Gets the SQL statement.
     *
     * @param keyName
     *            the key name
     * @param operator
     *            the operator
     * @param value
     *            the value
     *
     * @return the SQL statement
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private String getSQLStatement(final String keyName, final String operator, final String value,
            final String parameter, final Map<String, SQLBindings.Type> types, final Map<String, Object> values)
            throws IOException {
        final var isNumber = value.matches(REGEX_NUMBER);
        if ((operator.startsWith("<") || operator.startsWith(">")) && !isNumber) {
            throw new IOException("Only '=' and '!=' allowed for the rule '" + keyName + "'");
        }
        final var optionType = getType(keyName);
        if (isNumber && TYPE_BOOLEAN.equals(optionType)) {
            types.put(parameter, SQLBindings.Type.BOOLEAN);
            values.put(parameter, "1".equals(value));
        } else if (isNumber && TYPE_BYTES.equals(optionType)) {
            types.put(parameter, SQLBindings.Type.LONG);
            values.put(parameter, Long.valueOf(value));
        } else if (isNumber && TYPE_DIGITS.equals(optionType)) {
            types.put(parameter, SQLBindings.Type.DECIMAL);
            values.put(parameter, new BigDecimal(value));
        } else {
            types.put(parameter, SQLBindings.Type.STRING);
            values.put(parameter, value);
        }
        return " " + getOperator(operator, value.matches(REGEX_BOOLEAN) || isNumber) + " :" + parameter;
    }

    /**
     * Gets the position for key. Return -1 if not found.
     *
     * @param keyName
     *            the key name
     *
     * @return the position for key
     */
    private int getPositionForKey(final String keyName) {
        return IntStream.range(0, allowedOptions.size()).filter(i -> allowedOptions.get(i).equals(keyName)).findAny()
                .orElse(-1);
    }

    /**
     * Removes the.
     *
     * @param keyPosition
     *            the key position
     *
     * @return the list
     */
    public List<Map.Entry<String, String>> remove(final int keyPosition) {
        return remove(allowedOptions.get(keyPosition));
    }

    /**
     * Removes the.
     *
     * @param keyName
     *            the key name
     *
     * @return the list
     */
    public List<Map.Entry<String, String>> remove(final String keyName) {
        final var lowerCaseKeyName = keyName.toLowerCase();
        final var position = getPositionForKey(lowerCaseKeyName);
        if (position >= 0) {
            final var result = params.remove(lowerCaseKeyName);
            allowedOptions.remove(position);
            optionTypes.remove(position);
            return result;
        }
        return Collections.emptyList();
    }

    /**
     * Checks for.
     *
     * @param keyPosition
     *            the key position
     *
     * @return true, if successful
     */
    public boolean has(final int keyPosition) {
        return has(allowedOptions.get(keyPosition));
    }

    /**
     * Checks for.
     *
     * @param key
     *            the key
     *
     * @return true, if successful
     */
    public boolean has(final String key) {
        return params.containsKey(key.toLowerCase());
    }

    /**
     * Gets the.
     *
     * @param keyPosition
     *            the key position
     * @param dataBaseFieldNames
     *            the data base field names
     *
     * @return the string
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public SQLBindings.Fragment get(final int keyPosition, final String... dataBaseFieldNames) throws IOException {
        return get(allowedOptions.get(keyPosition), dataBaseFieldNames);
    }

    /**
     * Process field entry.
     *
     * @param field
     *            the field
     *
     * @return the string
     */
    private static String processFieldEntry(final String field) {
        if (!SEARCH_FIELDS.contains(field)) {
            throw new IllegalArgumentException("Invalid search field");
        }
        return field.contains(" ") ? "(" + field + ")" : field;
    }

    /**
     * Gets the.
     *
     * @param keyName
     *            the key name
     * @param dataBaseFieldNames
     *            the data base field names
     *
     * @return the string
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public SQLBindings.Fragment get(final String keyName, final String... dataBaseFieldNames) throws IOException {
        return getCombined(new String[] { keyName }, new String[][] { dataBaseFieldNames });
    }

    public SQLBindings.Fragment getCombined(final String[] keyNames, final String[][] fields) throws IOException {
        if (keyNames.length != fields.length) {
            throw new IllegalArgumentException("Search keys and fields must correspond");
        }
        final var result = new StringBuilder();
        final Map<String, SQLBindings.Type> types = new LinkedHashMap<>();
        final Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < keyNames.length; i++) {
            appendClause(result, keyNames[i], fields[i], types, values);
        }
        return SQLBindings.fragment(result.toString(), types, values);
    }

    private void appendClause(final StringBuilder result, final String keyName, final String[] dataBaseFieldNames,
            final Map<String, SQLBindings.Type> types, final Map<String, Object> values) throws IOException {
        final var lowerCaseKeyName = keyName.toLowerCase();
        final var operations = params.get(lowerCaseKeyName);
        if ((operations == null) || operations.isEmpty()) {
            return;
        }
        final var clause = new StringBuilder();
        for (final String field : dataBaseFieldNames) {
            final var sb = new StringBuilder("(");
            for (final Map.Entry<String, String> pair : operations) {
                if (sb.length() > 1) {
                    sb.append(" AND ");
                }
                sb.append(processFieldEntry(field)).append(getSQLStatement(lowerCaseKeyName, pair.getKey(),
                        pair.getValue(), "filter" + types.size(), types, values));
            }
            sb.append(")");
            if (clause.length() > 0) {
                clause.append(" OR ");
            }
            clause.append(sb);
        }
        if (dataBaseFieldNames.length > 1) {
            clause.insert(0, "(").append(")");
        }
        result.append("AND ").append(clause);
        result.append(' ');
    }

    /**
     * The main method.
     *
     * @param args
     *            the arguments
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void main(final String[] args) throws IOException {
        Configurator.setAllLevels(LogManager.getRootLogger().getName(), Level.ALL);
        for (final String input : new String[] {
                "ts!=12 ts>100 ts<100 options=\"*mqtt=t?st*\" filename='*'.dat priority<=100 priority>10 filename!=\"*t?st\\\" *.dat\" target=*.bin country=u? case=i",
                "filename=*.dat size<=10MB", "EGS", "country=us", "priority>=10", "test=yes" }) {
            final var statements = new SQLParameterParser(input, "filename", "ts=d", "priority=d", "options", "toto",
                    "email", "target", "country", "size=b", "test=?");
            if (_log.isInfoEnabled()) {
                _log.info(
                        "Search:{}\nfilename={}\nts={}\npriority={}\noptions={}\ntoto={}\nemail={}\ncountry={}\nsize={}\ntest={}\n\n",
                        statements.getSearch(), statements.get(0, "DAT_TARGET"),
                        statements.get("ts", "DAT_TIME_STEP", "DAT_TEST_STEP"),
                        statements.get("priority", "DAT_PRIORITY"), statements.get("options", "HOS_DATA"),
                        statements.get(4, "HOS_TOTO"), statements.get("email", "HOS_EMAIL"),
                        statements.get("country", "COUNTRY_NAME", "COUNTRY_ISO"), statements.get("size", "FILE_SIZE"),
                        statements.get("test", "HOS_ACTIVE is NULL", "DAT_EXPIRY_TIME > UNIX_TIMESTAMP() * 1000"));
            }
        }
    }
}

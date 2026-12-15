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

package ecmwf.common.ftpd;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.util.StringTokenizer;

import ecmwf.common.technical.Cnf;
import ecmwf.common.text.Format;

/**
 * The Class Util.
 */
public final class Util {

    /** The Constant _CRLFc. */
    private static final char[] _CRLFc = { (char) 0x0d, (char) 0x0a };

    /** The Constant CRLF. */
    static final String CRLF = new String(_CRLFc); // CRLF for Telnet.

    /**
     * display.
     *
     * @param currentContext
     *            the current context
     * @param in
     *            the in
     * @param code
     *            the code
     * @param tail
     *            the tail
     */
    public static void display(final CurrentContext currentContext, final BufferedReader in, final int code,
            final String tail) {
        try {
            String line;
            try {
                while ((line = in.readLine()) != null) {
                    currentContext.respond(code + "-" + line);
                }
            } catch (final Exception e) {
            } finally {
                in.close();
            }
        } catch (final Exception ignored) {
        }
        currentContext.respond(code + " " + tail);
    }

    /**
     * Display.
     *
     * @param currentContext
     *            the current context
     * @param file
     *            the file
     * @param code
     *            the code
     * @param tail
     *            the tail
     */
    public static void display(final CurrentContext currentContext, final File file, final int code,
            final String tail) {
        try {
            display(currentContext, new BufferedReader(new InputStreamReader(new FileInputStream(file))), code, tail);
        } catch (final FileNotFoundException e) {
            display(currentContext, "", code, tail);
        }
    }

    /**
     * Display.
     *
     * @param currentContext
     *            the current context
     * @param message
     *            the message
     * @param code
     *            the code
     * @param tail
     *            the tail
     */
    public static void display(final CurrentContext currentContext, final String message, final int code,
            final String tail) {
        if (message == null || message.isEmpty()) {
            currentContext.respond(code + " " + tail);
        } else {
            display(currentContext, new BufferedReader(new StringReader(message)), code, tail);
        }
    }

    /**
     * Parses the mode.
     *
     * @param mode
     *            the mode
     *
     * @return the int
     *
     * @throws java.lang.NumberFormatException
     *             the number format exception
     */
    public static int parseMode(String mode) throws NumberFormatException {
        var imode = Integer.parseInt(mode);
        if (imode < 0) {
            imode = imode * -1;
        }
        mode = String.valueOf(imode);
        for (var i = 0; i < mode.length(); i++) {
            final var digit = Integer.parseInt(mode.substring(i, i + 1));
            if (digit > 7) {
                throw new NumberFormatException(mode);
            }
        }
        return imode;
    }

    /**
     * Parses the parameter.
     *
     * @param curCon
     *            the cur con
     * @param command
     *            the command
     * @param request
     *            the request
     *
     * @return the string
     */
    public static String parseParameter(final CurrentContext curCon, final Class<?> command, String request) {
        var name = command.getName();
        name = name.substring(name.lastIndexOf(".") + 1);
        if ((request = request.trim()).isEmpty()) {
            curCon.respond(501, name + " parse error");
            return null;
        }
        return request;
    }

    /**
     * Gets the path.
     *
     * @param currentContext
     *            the current context
     * @param path
     *            the path
     * @param update
     *            the update
     * @param file
     *            the file
     *
     * @return the path
     *
     * @throws java.io.FileNotFoundException
     *             the file not found exception
     */
    public static String getPath(final CurrentContext currentContext, String path, final boolean update,
            final boolean file) throws FileNotFoundException {
        final var upath = path.toUpperCase();
        for (final String ext : Cnf.listAt("FtpPlugin", "ext")) {
            if (upath.startsWith(ext.toUpperCase() + ":")) {
                return path;
            }
        }
        final var root = path.startsWith("/");
        path = (root ? "" : currentContext.getPath() + '/') + path;
        if (currentContext.browser && !"*".equals(currentContext.domainName)) {
            path = (root ? "" : "/" + currentContext.domainName.toUpperCase() + "/") + path;
        }
        path = Format.normalizePath(path);
        var domainValue = currentContext.domainValue;
        if (currentContext.browser) {
            if ("/".equals(path)) {
                throw new FileNotFoundException("*");
            }
            final var token = new StringTokenizer(path, "/");
            final var domainName = token.nextToken();
            if (file && ("/" + domainName).equals(path)) {
                throw new FileNotFoundException("*");
            }
            domainValue = DOMAIN.getDomainValue(domainName);
            if (domainValue == null) {
                throw new FileNotFoundException(domainName);
            }
            path = path.substring(domainName.length() + 1);
            if (update) {
                currentContext.domainName = domainName;
                currentContext.domainValue = domainValue;
            }
        }
        return "[" + currentContext.domainUser + "]" + domainValue + path;
    }

}

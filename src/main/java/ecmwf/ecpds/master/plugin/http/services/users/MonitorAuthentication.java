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

package ecmwf.ecpds.master.plugin.http.services.users;

import java.util.function.Function;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.model.users.UserException;

/**
 * Authenticates Monitor request credentials without depending on a servlet API.
 */
public final class MonitorAuthentication {
    public static final String USER_PARAMETER = "user";
    public static final String PASS_PARAMETER = "password";
    public static final String USER_REQUEST_KEY = "ECPDS-NAME";
    public static final String CERT_REQUEST_KEY = "ECPDS-CERT";

    private static final Logger LOG = LogManager
            .getLogger("ecmwf.ecpds.master.plugin.http.controller.login.EcPdsUserAuthStrategy");

    private MonitorAuthentication() {
    }

    public record AuthMode(boolean showPassword, boolean showOtp) {
    }

    public static AuthMode authMode(final String mode) {
        var showPassword = false;
        var showOtp = false;
        for (final var token : mode.toLowerCase().split(",")) {
            final var value = token.trim();
            if ("password".equals(value)) {
                showPassword = true;
            } else if ("otp".equals(value)) {
                showOtp = true;
            }
        }
        if (!showPassword && !showOtp) {
            showPassword = true;
            showOtp = true;
        }
        return new AuthMode(showPassword, showOtp);
    }

    public static User authenticate(final Function<String, String> parameters,
            final Function<String, Object> attributes, final Supplier<String> remoteHost, final Supplier<String> agent)
            throws UserException {
        return authenticate(parameters, attributes, remoteHost, agent, UserHome::findByUidAndPass);
    }

    static User authenticate(final Function<String, String> parameters, final Function<String, Object> attributes,
            final Supplier<String> remoteHost, final Supplier<String> agent, final Authenticator authenticator)
            throws UserException {
        var user = parameters.apply(USER_PARAMETER);
        var password = parameters.apply(PASS_PARAMETER);
        if (user == null || "".equals(user) || password == null || "".equals(password)) {
            final var userAttribute = attributes.apply(USER_REQUEST_KEY);
            final var certificate = attributes.apply(CERT_REQUEST_KEY);
            if (userAttribute == null || certificate == null) {
                throw new UserException("We need an user parameter or a certificate");
            }
            user = userAttribute.toString();
            password = certificate.toString();
            LOG.debug("Trying to get user with certificate for '{}'", user);
        } else {
            LOG.debug("Trying to get user with password for '{}'", user);
        }
        final var host = remoteHost.get();
        final var userAgent = agent.get();
        if (user == null || password == null || "".equals(user) || "".equals(password)) {
            throw new UserException("Fill both 'User name' and 'Password' fields.");
        }
        try {
            return authenticator.authenticate(user, password, host, userAgent, null);
        } catch (final UserException e) {
            LOG.warn("Login failed for user '{}'", user, e);
            throw new UserException("Problem getting user", e);
        }
    }

    @FunctionalInterface
    interface Authenticator {
        User authenticate(String uid, String password, String host, String agent, String comment) throws UserException;
    }
}

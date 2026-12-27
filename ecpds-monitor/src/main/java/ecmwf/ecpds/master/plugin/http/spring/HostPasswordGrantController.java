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
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.database.HostPasswordGrantStore.Operation;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public final class HostPasswordGrantController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(HostPasswordGrantController.class);

    interface Backend {
        String[] manage(User actor, String user, String destination, Operation operation) throws Exception;
    }

    interface UserLookup {
        Collection<String> users() throws Exception;
    }

    interface DestinationLookup {
        Collection<Pair> destinations() throws Exception;
    }

    private final Backend backend;
    private final UserLookup userLookup;
    private final DestinationLookup destinationLookup;

    public HostPasswordGrantController() {
        this((actor, user, destination, operation) -> MasterManager.getPasswordRotationMI()
                .manageHostPasswordGrants(Util.getECpdsSessionFromObject(actor), user, destination, operation), () -> {
                    final var users = new ArrayList<String>();
                    for (final var value : UserHome.findAll()) {
                        if (value instanceof final User user && user.getUid() != null && !user.getUid().isBlank()) {
                            users.add(user.getUid());
                        }
                    }
                    return users;
                }, DestinationHome::findAllNamesAndComments);
    }

    HostPasswordGrantController(final Backend backend) {
        this(backend, java.util.List::of);
    }

    HostPasswordGrantController(final Backend backend, final UserLookup userLookup) {
        this(backend, userLookup, java.util.List::of);
    }

    HostPasswordGrantController(final Backend backend, final UserLookup userLookup,
            final DestinationLookup destinationLookup) {
        this.backend = backend;
        this.userLookup = userLookup;
        this.destinationLookup = destinationLookup;
    }

    @GetMapping("/user/rotationGrants/")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = authorize(request, response);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        final var view = page(request);
        final var user = single(request, "user");
        if (user != null && !user.isBlank()) {
            try {
                view.addObject("grantUser", user);
                final var grants = backend.manage(actor(request), user, null, Operation.LIST);
                view.addObject("grants", grants);
                view.addObject("grantsLoaded", true);
                try {
                    final var granted = new java.util.HashSet<>(java.util.Arrays.asList(grants));
                    final var visible = new java.util.HashSet<>(
                            java.util.Arrays.asList(backend.manage(actor(request), user, null, Operation.AVAILABLE)));
                    view.addObject("grantDestinations",
                            Util.getDestinationPairList(destinationLookup.destinations(), java.util.List.of()).stream()
                                    .filter(destination -> visible.contains(destination.getName())
                                            && !granted.contains(destination.getName()))
                                    .toList());
                    view.addObject("grantBulkAvailable", visible.stream().anyMatch(name -> !granted.contains(name)));
                } catch (final Exception e) {
                    view.addObject("grantDestinationsUnavailable", true);
                }
            } catch (final Exception e) {
                LOG.warn("Unable to load rotation grants: {} (see Master log for backend failures)",
                        e.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                view.addObject("grantError", "Unable to load rotation grants.");
            }
        } else if (request.getParameterValues("user") != null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            view.addObject("grantError", "Enter one Web User login.");
        }
        return view;
    }

    @PostMapping("/user/rotationGrants/")
    public ModelAndView mutate(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = authorize(request, response);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        if (request.getQueryString() != null || single(request, "csrf") == null
                || !HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var user = single(request, "user");
        final var destination = single(request, "destination");
        final var action = single(request, "action");
        try {
            final var operation = Operation.valueOf(action);
            if (operation != Operation.ADD && operation != Operation.ADD_ALL && operation != Operation.DELETE
                    && operation != Operation.DELETE_ALL)
                throw new IllegalArgumentException();
            backend.manage(actor(request), user,
                    operation == Operation.ADD_ALL || operation == Operation.DELETE_ALL ? null : destination, operation);
            return new ModelAndView(
                    "redirect:/do/user/rotationGrants/?user=" + URLEncoder.encode(user, StandardCharsets.UTF_8));
        } catch (final Exception e) {
            LOG.warn("Unable to change rotation grant: {} (see Master log for backend failures)",
                    e.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            final var view = page(request);
            view.addObject("grantUser", user);
            view.addObject("grantError", operationError(action));
            return view;
        }
    }

    private static String operationError(final String action) {
        return "ADD".equals(action)
                ? "Unable to grant rotation. The destination must be visible to the user and have at least one "
                        + "eligible dedicated SFTP Host; shared Hosts cannot be rotated. Check configuration "
                        + "and the Master log if the problem persists."
                : "Unable to change the rotation grant. Check the Master log.";
    }

    private static MonitorAuthorization.Result authorize(final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!request.isSecure()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return MonitorAuthorization.Result.UNAUTHORIZED;
        }
        return MonitorAuthorization.check(request, response, request.getPathInfo());
    }

    private static String single(final HttpServletRequest request, final String name) {
        final var values = request.getParameterValues(name);
        return values != null && values.length == 1 ? values[0] : null;
    }

    private static User actor(final HttpServletRequest request) {
        return (User) request.getSession(false).getAttribute(User.SESSION_KEY);
    }

    private ModelAndView page(final HttpServletRequest request) {
        final var view = new ModelAndView("user/rotation-grants");
        view.addObject("title", "Rotation Grants");
        view.addObject("grantCsrf", HostActionController.token(request.getSession()));
        try {
            view.addObject("grantUsers", userLookup.users().stream().filter(java.util.Objects::nonNull)
                    .filter(name -> !name.isBlank()).distinct().sorted().toList());
        } catch (final Exception e) {
            view.addObject("grantUsersUnavailable", true);
        }
        return view;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}

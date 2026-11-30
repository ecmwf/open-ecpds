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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.transfer.DestinationDAOHandler;
import ecmwf.ecpds.master.plugin.http.home.ecuser.EcUserHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.EcUser;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationAssociationsController {
    private static final Set<String> ACTIONS = Set.of("addHost", "deleteHost", "deleteAllHosts", "addPolicy",
            "deletePolicy", "deleteAllPolicies", "increaseHostPriority", "decreaseHostPriority", "addEcUser",
            "deleteEcUser", "deleteAllEcUsers", "addAlias", "deleteAlias", "deleteAllAliases", "deleteMetadataFile");
    private static final Set<String> HOST_TYPES = Set.of("Dissemination", "Acquisition", "Proxy");

    interface Backend {
        Destination destination(String id) throws Exception;

        Host host(String id) throws Exception;

        IncomingPolicy policy(String id) throws Exception;

        EcUser ecUser(String id) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationAssociationsController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String id) throws Exception {
                return new DestinationDAOHandler().findByPrimaryKey(id, false);
            }

            public Host host(final String id) throws Exception {
                return HostHome.findByPrimaryKey(id);
            }

            public IncomingPolicy policy(final String id) throws Exception {
                return IncomingPolicyHome.findByPrimaryKey(id);
            }

            public EcUser ecUser(final String id) throws Exception {
                return EcUserHome.findByPrimaryKey(id);
            }
        });
    }

    DestinationAssociationsController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @PostMapping("/transfer/destination/associations/{id}/{action}/{target}")
    public ModelAndView change(@PathVariable("id") final String id, @PathVariable("action") final String action,
            @PathVariable("target") final String target, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)
                || !DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (!ACTIONS.contains(action)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        if (target.isBlank() || target.contains("/") || target.contains("\\") || target.contains("?")
                || target.contains("#") || "deleteAllHosts".equals(action) && !HOST_TYPES.contains(target)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if ("addAlias".equals(action)
                && (!DestinationSelectionController.canRead(target, request, messages) || id.equals(target))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var destination = backend.destination(id);
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            switch (action) {
            case "addHost" -> {
                final var host = backend.host(target);
                if (host == null || !HOST_TYPES.contains(host.getType())) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                destination.addHost(host);
            }
            case "deleteHost", "increaseHostPriority", "decreaseHostPriority" -> {
                final var host = backend.host(target);
                final var associated = host != null && destination.getHostsAndPriorities().stream().anyMatch(
                        pair -> pair.getName() instanceof Host existing && existing.getName().equals(host.getName()));
                if (!associated) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                if ("deleteHost".equals(action))
                    destination.deleteHost(host);
                else {
                    if ("increaseHostPriority".equals(action))
                        host.increasePriorityWithinDestination(destination, 1);
                    else
                        host.decreasePriorityWithinDestination(destination, 1);
                    host.save(user);
                    return redirect(id);
                }
            }
            case "deleteAllHosts" -> {
                for (final var pair : new ArrayList<>(destination.getHostsAndPriorities())) {
                    final var host = (Host) pair.getName();
                    if (target.equals(host.getType()))
                        destination.deleteHost(host);
                }
            }
            case "addPolicy" -> destination.addIncomingPolicy(backend.policy(target));
            case "deletePolicy" -> destination.deleteIncomingPolicy(backend.policy(target));
            case "deleteAllPolicies" -> {
                for (final var policy : new ArrayList<>(destination.getAssociatedIncomingPolicies()))
                    destination.deleteIncomingPolicy(policy);
            }
            case "addEcUser" -> destination.addAssociatedEcUser(backend.ecUser(target));
            case "deleteEcUser" -> destination.deleteAssociatedEcUser(backend.ecUser(target));
            case "deleteAllEcUsers" -> {
                for (final var ecUser : new ArrayList<>(destination.getAssociatedEcUsers()))
                    destination.deleteAssociatedEcUser(ecUser);
            }
            case "addAlias" -> destination.addAlias(backend.destination(target));
            case "deleteAlias" -> destination.deleteAlias(backend.destination(target));
            case "deleteAllAliases" -> {
                for (final var alias : new ArrayList<>(destination.getAliases()))
                    destination.deleteAlias(alias);
            }
            case "deleteMetadataFile" -> {
                if (destination.getMetaData().stream().noneMatch(file -> target.equals(file.getName()))) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                destination.deleteMetadataFile(target);
            }
            default -> throw new IllegalStateException(action);
            }
            destination.save(user);
            return redirect(id);
        } catch (final Exception e) {
            throw new ECMWFException("Could not change destination association", e);
        }
    }

    private static ModelAndView redirect(final String id) {
        return new ModelAndView("redirect:/do/transfer/destination/edit/update_form/"
                + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }
}

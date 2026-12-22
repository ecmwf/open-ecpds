/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebUser;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;
import ecmwf.ecpds.master.transfer.StatusFactory;

/**
 * "My access": what the signed-in user is and may see in the Monitor. It uses the checks of the navigation menu and the
 * queries of the Destinations page, so it never shows more than the Monitor itself shows to that user.
 */
@Controller
public final class MyAccessController {
    private static final Logger LOG = LogManager.getLogger(MyAccessController.class);

    /** The most destinations whose names are listed. */
    static final int MAX_DESTINATIONS = 200;

    /** A profile (category) of the user. */
    public record Profile(String name, String description) {
    }

    /** An area of the Monitor, as in the navigation menu. */
    public record Area(String title, String icon, String href, boolean allowed) {
    }

    /** A destination the user may see. */
    public record DestinationRow(String name, String comment, boolean active, String href) {
    }

    /** What the page shows. */
    record Summary(List<Profile> profiles, List<Area> areas, int destinationCount, List<DestinationRow> destinations) {
    }

    interface Backend {
        int destinationCount(User user) throws Exception;

        Collection<Destination> destinations(User user, int limit) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public MyAccessController(final MessageSource messages) {
        this(messages, new Backend() {
            // The values of the Destinations page when nothing is searched or filtered
            private final String status = StatusFactory.getDestinationStatusCode("All Status");

            public int destinationCount(final User user) throws Exception {
                return DestinationHome.countByUser(user, "", "All", status, "", "All");
            }

            public Collection<Destination> destinations(final User user, final int limit) throws Exception {
                return DestinationHome.findByUser(user, "", "All", 0, true, 0, limit, status, "", "All");
            }
        });
    }

    MyAccessController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/myaccess")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "same-origin");
        response.setHeader("X-Content-Type-Options", "nosniff");
        final var session = request.getSession(false);
        final var candidate = session == null ? null : session.getAttribute(User.SESSION_KEY);
        if (candidate == null || candidate instanceof WebUser anonymous && MonitorAccess.isAnonymous(anonymous)) {
            // Session expired or not signed in: go to the login page like the other pages do.
            return MonitorAuthorization.signIn(request, response, "/myaccess");
        }
        if (!(candidate instanceof WebUser user) || !user.getActive()) {
            response.setStatus(401);
            return null;
        }
        try {
            if (MonitorAuthorization.check(request, response, "/myaccess",
                    (actor, path) -> actor == user) != MonitorAuthorization.Result.ALLOWED) {
                response.setStatus(403);
                return null;
            }
            final var summary = summary(user, request.getServerName(), request.getContextPath(),
                    request.getLocale());
            final var view = new ModelAndView("myaccess/index");
            view.addObject("title", "My access");
            view.addObject("myUser", user);
            view.addObject("myProfiles", summary.profiles());
            view.addObject("myAreas", summary.areas());
            view.addObject("myDestinationCount", summary.destinationCount());
            view.addObject("myDestinations", summary.destinations());
            view.addObject("myDestinationsShown", summary.destinations().size());
            view.addObject("myAuthentication", user.getAuthenticationMethod());
            view.addObject("myTokens", Boolean.TRUE.equals(request.getServletContext().getAttribute(
                    "ecpds.mcp.personalTokens")));
            return view;
        } catch (final Exception e) {
            LOG.warn("Cannot show the access of {}", user.getUid(), e);
            response.setStatus(503);
            return null;
        }
    }

    Summary summary(final User user, final String host, final String contextPath, final java.util.Locale locale)
            throws Exception {
        final var profiles = new ArrayList<Profile>();
        for (final var category : user.getCategories()) {
            if (category instanceof ecmwf.ecpds.master.plugin.http.model.users.Category value) {
                profiles.add(new Profile(value.getName(), value.getDescription()));
            }
        }
        profiles.sort(java.util.Comparator.comparing(Profile::name, String.CASE_INSENSITIVE_ORDER));
        return new Summary(List.copyOf(profiles), areas(user, host, contextPath, locale), backend.destinationCount(user),
                destinationRows(user, host, contextPath, locale));
    }

    private List<Area> areas(final User user, final String host, final String contextPath, final java.util.Locale locale) {
        final var data = messages.getMessage("data.basepath", null, "", locale);
        final var transfer = messages.getMessage("transfer.basepath", null, "", locale);
        final var access = messages.getMessage("accesscontrol.basepath", null, "", locale);
        final var admin = messages.getMessage("admin.basepath", null, "", locale);
        final var feedback = messages.getMessage("admin.feedback.basepath", null, "", locale);
        final var monitoring = messages.getMessage("monitoring.basepath", null, "", locale);
        final var history = messages.getMessage("transferhistory.basepath", null, "", locale);
        final var areas = new ArrayList<Area>();
        add(areas, "Data Storage", "bi-database", contextPath + data, MonitorNavigation.canAccess(user, host, data),
                data);
        add(areas, "Transmission", "bi-send", contextPath + transfer, MonitorNavigation.canAccess(user, host, transfer),
                transfer);
        add(areas, "Access Control", "bi-shield-lock", contextPath + access,
                MonitorNavigation.canAccess(user, host, access), access);
        for (final var category : AdminNavigation.Category.values()) {
            add(areas, category.title(), category.icon(), contextPath + category.href(admin),
                    AdminNavigation.visible(category, admin, feedback,
                            path -> MonitorNavigation.canAccess(user, host, path)),
                    admin);
        }
        add(areas, "Operations", "bi-eye", contextPath + "/do/operations",
                !monitoring.isEmpty() && !history.isEmpty()
                        && MonitorNavigation.canAccess(user, host, monitoring + "/")
                        && MonitorNavigation.canAccess(user, host, history + "/"),
                monitoring);
        return List.copyOf(areas);
    }

    /** An area is listed when its path is configured; the link is given only when it is allowed. */
    private static void add(final List<Area> areas, final String title, final String icon, final String href,
            final boolean allowed, final String configured) {
        if (configured != null && !configured.isEmpty()) {
            areas.add(new Area(title, icon, allowed ? href : null, allowed));
        }
    }

    private List<DestinationRow> destinationRows(final User user, final String host, final String contextPath,
            final java.util.Locale locale) throws Exception {
        final var base = messages.getMessage("destination.basepath", null, "", locale);
        final var rows = new ArrayList<DestinationRow>();
        for (final var destination : backend.destinations(user, MAX_DESTINATIONS)) {
            final var name = destination.getName();
            rows.add(new DestinationRow(name, destination.getComment(), destination.getActive(),
                    MonitorNavigation.canAccess(user, host, base + "/" + name) ? contextPath + base + "/"
                            + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8) : null));
        }
        return List.copyOf(rows);
    }
}

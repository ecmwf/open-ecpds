/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.api.PersonalTokens;
import ecmwf.ecpds.extension.InteractiveLogins;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;

@Controller
public final class PersonalTokensController {
    private static final String FEATURE = "ecpds.mcp.personalTokens";
    private static final String CSRF = PersonalTokensController.class.getName() + ".csrf";
    private static final String NONCE = PersonalTokensController.class.getName() + ".nonce";
    private static final String FLASH = PersonalTokensController.class.getName() + ".flash";

    interface Backend {
        PersonalTokens.Policy policy(User actor) throws Exception;

        List<PersonalTokens.Token> list(User actor) throws Exception;

        /** The recent activity of the user, or null when it is not available. */
        default PersonalTokens.Activity activity(final User actor) throws Exception {
            return null;
        }

        PersonalTokens.Issued create(User actor, String name, int days, String resource) throws Exception;

        boolean revoke(User actor, String id) throws Exception;
    }

    private final Backend backend;

    @Autowired
    public PersonalTokensController() {
        this(new Backend() {
            public PersonalTokens.Policy policy(final User actor) throws Exception {
                return MasterManager.getMI().getPersonalTokenPolicy(Util.getECpdsSessionFromObject(actor));
            }

            public PersonalTokens.Activity activity(final User actor) throws Exception {
                return MasterManager.getMI().getPersonalTokenActivity(Util.getECpdsSessionFromObject(actor));
            }

            public List<PersonalTokens.Token> list(final User actor) throws Exception {
                return MasterManager.getMI().listPersonalTokens(Util.getECpdsSessionFromObject(actor));
            }

            public PersonalTokens.Issued create(final User actor, final String name, final int days,
                    final String resource) throws Exception {
                return MasterManager.getMI().createPersonalToken(Util.getECpdsSessionFromObject(actor), name, days,
                        resource);
            }

            public boolean revoke(final User actor, final String id) throws Exception {
                return MasterManager.getMI().revokePersonalToken(Util.getECpdsSessionFromObject(actor), id);
            }
        });
    }

    PersonalTokensController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/mcptokens")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response) {
        return handle(request, response, false);
    }

    @PostMapping("/mcptokens")
    public ModelAndView submit(final HttpServletRequest request, final HttpServletResponse response) {
        return handle(request, response, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response,
            final boolean post) {
        response.setHeader("Cache-Control", "no-store, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "same-origin");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!Boolean.TRUE.equals(request.getServletContext().getAttribute(FEATURE))) {
            return refuse(request, response, 404);
        }
        if (!request.isSecure() || request.getQueryString() != null) {
            return refuse(request, response, 403);
        }
        final var session = request.getSession(false);
        final var candidate = session == null ? null : session.getAttribute(User.SESSION_KEY);
        if (candidate == null || candidate instanceof WebUser anonymous && MonitorAccess.isAnonymous(anonymous)) {
            // Session expired or not signed in: go to the login page like the other pages do.
            return MonitorAuthorization.signIn(request, response, "/mcptokens");
        }
        if (!(candidate instanceof WebUser user) || !user.getActive()) {
            return refuse(request, response, 401);
        }
        try {
            if (MonitorAuthorization.check(request, response, "/mcptokens",
                    (actor, path) -> actor == user) != MonitorAuthorization.Result.ALLOWED) {
                return refuse(request, response, 403);
            }
            var allowed = backend.policy(user);
            // monitor.apiEnabled="no" in the properties of the user: the page stays available to list and revoke
            // tokens, but no new token can be created.
            final var blocked = allowed != null && !allowed.enabled();
            if (blocked) {
                allowed = new PersonalTokens.Policy(true, allowed.defaultDays(), allowed.maxDays(),
                        allowed.maxActive(), allowed.resource(), allowed.resources(), allowed.maxConcurrent(), allowed.own());
                request.setAttribute("tokenBlocked", Boolean.TRUE);
            }
            if (!validPolicy(allowed)) {
                return refuse(request, response, 404);
            }
            // The Master accepts several Monitor public addresses: tokens are issued for the one the user is on.
            final var policy = sameOrigin(request, allowed, post);
            if (policy == null) {
                wrongAddress(request, response, allowed);
                return null;
            }
            PersonalTokens.Issued issued = null;
            String notice = null;
            if (post) {
                if (!validCsrf(request, session)) {
                    return refuse(request, response, 403);
                }
                final var operation = single(request, "operation");
                if ("create".equals(operation)) {
                    if (blocked) {
                        return refuse(request, response, 403);
                    }
                    if (!request.getParameterMap().keySet()
                            .equals(Set.of("operation", "csrf", "nonce", "name", "days"))) {
                        return refuse(request, response, 400);
                    }
                    final var name = single(request, "name");
                    final var daysValue = single(request, "days");
                    final var nonce = single(request, "nonce");
                    int days;
                    try {
                        days = Integer.parseInt(daysValue);
                    } catch (final RuntimeException e) {
                        days = 0;
                    }
                    if (name == null || name.isBlank() || !name.equals(name.strip()) || name.length() > 100
                            || name.codePoints().anyMatch(Character::isISOControl) || days < 1
                            || days > policy.maxDays()) {
                        response.setStatus(400);
                        return render(request, user, policy, null, "Enter a valid name and expiry.");
                    }
                    synchronized (session) {
                        if (!equal(nonce, session.getAttribute(NONCE))) {
                            return refuse(request, response, 409);
                        }
                        session.removeAttribute(NONCE);
                    }
                    issued = backend.create(user, name, days, policy.resource());
                    if (issued == null || issued.secret() == null || issued.secret().isBlank()) {
                        return refuse(request, response, 503);
                    }
                } else if ("revoke".equals(operation)) {
                    if (!request.getParameterMap().keySet().equals(Set.of("operation", "csrf", "id"))) {
                        return refuse(request, response, 400);
                    }
                    final var id = single(request, "id");
                    if (id == null || id.isBlank() || id.length() > 256) {
                        return refuse(request, response, 400);
                    }
                    notice = backend.revoke(user, id) ? "Token revoked."
                            : "Token was not found or was already revoked.";
                } else {
                    return refuse(request, response, 400);
                }
            }
            if (post && issued == null) {
                // Post/Redirect/Get for results that hold no secret (a reload must not re-submit the form). A newly
                // issued token is never stored in the session: it is shown only in the response that creates it.
                synchronized (session) {
                    session.setAttribute(FLASH, notice);
                }
                response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                response.setHeader("Location", request.getContextPath() + "/do/mcptokens");
                return null;
            }
            String flash = null;
            if (!post) {
                synchronized (session) {
                    flash = session.getAttribute(FLASH) instanceof String value ? value : null;
                    session.removeAttribute(FLASH);
                }
            }
            return render(request, user, policy, issued, post ? notice : flash);
        } catch (final Exception e) {
            LOG.warn("Access tokens page failed for {}", user.getUid(), e);
            return refuse(request, response, 503);
        }
    }

    /** A lifetime that can be chosen for a new token. */
    public record DayChoice(int days, String label) {
    }

    private static final int[] DAY_PRESETS = { 7, 14, 30, 60, 90, 180, 270, 365 };

    /**
     * The lifetimes offered when creating a token: the usual ones up to the maximum of the policy, plus the default and
     * the maximum themselves when they are not among them.
     *
     * @param defaultDays
     *            the default lifetime in days
     * @param maxDays
     *            the longest lifetime in days
     *
     * @return the choices, shortest first
     */
    static List<DayChoice> dayChoices(final int defaultDays, final int maxDays) {
        final var days = new java.util.TreeSet<Integer>();
        for (final int preset : DAY_PRESETS) {
            if (preset <= maxDays) {
                days.add(preset);
            }
        }
        days.add(defaultDays);
        days.add(maxDays);
        final var choices = new ArrayList<DayChoice>();
        for (final int value : days) {
            final var months = value >= 30 && value % 30 == 0 ? value / 30 : value == 365 ? 12 : 0;
            choices.add(new DayChoice(value, value + (value == 1 ? " day" : " days")
                    + (months > 0 ? " (" + months + (months == 1 ? " month)" : " months)") : "")));
        }
        return choices;
    }

    /**
     * The name under which an AI client registers this Monitor: its nickname in lowercase, reduced to letters, digits
     * and dashes so that it is safe in a shell command, or {@code ecpds} when there is no usable nickname.
     */
    static String serverName(final String nickname) {
        final var name = nickname == null ? ""
                : nickname.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return name.isEmpty() ? "ecpds" : name.length() > 32 ? name.substring(0, 32).replaceAll("-+$", "") : name;
    }

    private ModelAndView render(final HttpServletRequest request, final User user, final PersonalTokens.Policy policy,
            final PersonalTokens.Issued issued, final String notice) {
        final var view = new ModelAndView("mcptokens/index");
        view.addObject("title", "Access tokens");
        view.addObject("tokenDefaultDays", policy.defaultDays());
        view.addObject("tokenMaxDays", policy.maxDays());
        view.addObject("tokenDayChoices", dayChoices(policy.defaultDays(), policy.maxDays()));
        view.addObject("tokenMaxActive", policy.maxActive());
        view.addObject("tokenMaxConcurrent", policy.maxConcurrent());
        view.addObject("tokenOwnActive", (policy.own() & PersonalTokens.Policy.OWN_ACTIVE) != 0);
        view.addObject("tokenOwnDays", (policy.own() & PersonalTokens.Policy.OWN_DAYS) != 0);
        view.addObject("tokenOwnConcurrent", (policy.own() & PersonalTokens.Policy.OWN_CONCURRENT) != 0);
        view.addObject("tokenResource", policy.resource());
        view.addObject("tokenServerName", serverName(System.getProperty("monitor.nickName")));
        view.addObject("tokenBlocked", request.getAttribute("tokenBlocked") != null);
        view.addObject("tokenIssued", issued);
        view.addObject("tokenNotice", notice);
        final var rows = new ArrayList<java.util.Map<String, String>>();
        try {
            for (final var token : backend.list(user)) {
                final var row = new LinkedHashMap<String, String>();
                row.put("id", token.id());
                row.put("name", token.name());
                row.put("created", text(token.createdAt()));
                row.put("expires", text(token.expiresAt()));
                row.put("lastUsed", text(token.lastUsedAt()));
                row.put("status",
                        token.revoked() ? "Revoked"
                                : token.expiresAt() == null || !token.expiresAt().isAfter(Instant.now()) ? "Expired"
                                        : "Active");
                rows.add(row);
            }
        } catch (final Exception e) {
            view.addObject("tokenListError", "Token list is temporarily unavailable.");
        }
        view.addObject("tokenRows", rows);
        view.addObject("tokenActiveCount", rows.stream().filter(row -> "Active".equals(row.get("status"))).count());
        try {
            final var activity = backend.activity(user);
            if (activity != null) {
                view.addObject("tokenActivityCalls", activity.calls());
                view.addObject("tokenActivityErrors", activity.errors());
                view.addObject("tokenActivityLimited", activity.rateLimited());
                view.addObject("tokenActivitySince", text(Instant.ofEpochMilli(activity.since())));
            }
        } catch (final Exception e) {
            LOG.debug("Access token activity not available for {}", user.getUid(), e);
        }
        final var session = request.getSession(false);
        synchronized (session) {
            if (!(session.getAttribute(CSRF) instanceof String))
                session.setAttribute(CSRF, InteractiveLogins.random());
            final var nonce = InteractiveLogins.random();
            session.setAttribute(NONCE, nonce);
            view.addObject("tokenCsrf", session.getAttribute(CSRF));
            view.addObject("tokenNonce", nonce);
        }
        return view;
    }

    private static String text(final Instant value) {
        return value == null ? "—" : value.toString();
    }

    private static boolean validPolicy(final PersonalTokens.Policy policy) {
        if (policy == null || !policy.enabled() || policy.defaultDays() < 1 || policy.maxDays() < policy.defaultDays()
                || policy.maxActive() < 1)
            return false;
        return !policy.resources().isEmpty() && policy.resources().stream().allMatch(PersonalTokensController::validResource);
    }

    private static boolean validResource(final String value) {
        try {
            final var resource = URI.create(value);
            return "https".equalsIgnoreCase(resource.getScheme()) && resource.getHost() != null
                    && resource.getUserInfo() == null && resource.getFragment() == null && resource.getQuery() == null;
        } catch (final RuntimeException e) {
            return false;
        }
    }

    private static String single(final HttpServletRequest request, final String name) {
        final var values = request.getParameterValues(name);
        return values != null && values.length == 1 ? values[0] : null;
    }

    private static boolean equal(final String actual, final Object expected) {
        return actual != null && expected instanceof String value && MessageDigest
                .isEqual(actual.getBytes(StandardCharsets.UTF_8), value.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean validCsrf(final HttpServletRequest request, final HttpSession session) {
        return equal(single(request, "csrf"), session.getAttribute(CSRF));
    }

    /** Asks the standard error page to explain which address to use; the text only holds the configured URL. */
    private static void wrongAddress(final HttpServletRequest request, final HttpServletResponse response,
            final PersonalTokens.Policy policy) {
        try {
            final var addresses = policy.resources().stream().map(value -> {
                final var resource = URI.create(value);
                return resource.getScheme() + "://" + resource.getRawAuthority();
            }).distinct().toList();
            request.setAttribute(MonitorErrorController.ERROR_DETAIL,
                    "Access tokens are only available at the Monitor's configured public "
                            + (addresses.size() == 1 ? "address, " : "addresses, ") + String.join(", ", addresses)
                            + ". Open the Monitor at "
                            + (addresses.size() == 1 ? "that address" : "one of these addresses")
                            + " and sign in again.");
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } catch (final Exception ignored) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    /**
     * Answers with the Monitor error page. A bare status without a body has no content type and, with the nosniff
     * header, some mobile browsers then offer to download an empty file instead of showing a message.
     */
    private static ModelAndView refuse(final HttpServletRequest request, final HttpServletResponse response,
            final int status) {
        try {
            response.sendError(status);
        } catch (final Exception e) {
            response.setStatus(status);
        }
        return null;
    }

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(PersonalTokensController.class);

    /**
     * The policy narrowed to the configured public address the request comes from, or null (after logging why) when
     * it comes from none of them.
     */
    private static PersonalTokens.Policy sameOrigin(final HttpServletRequest request,
            final PersonalTokens.Policy policy, final boolean post) {
        final var reasons = new ArrayList<String>();
        for (final var resource : policy.resources()) {
            final var narrowed = policy.forResource(resource);
            final var reason = originMismatch(request, narrowed, post);
            if (reason == null)
                return narrowed;
            reasons.add(resource + ": " + reason);
        }
        try {
            LOG.warn("Access tokens refused: {} (method={}, protocol={}, secure={}, server={}:{}, host={}, "
                    + "origin={})", String.join("; ", reasons), request.getMethod(), request.getProtocol(),
                    request.isSecure(), request.getServerName(), request.getServerPort(), request.getHeader("Host"),
                    request.getHeader("Origin"));
        } catch (final RuntimeException ignored) {
            // Diagnostics only: never change the outcome.
        }
        return null;
    }

    /** Returns why the request does not come from the configured public origin, or null when it does. */
    private static String originMismatch(final HttpServletRequest request, final PersonalTokens.Policy policy,
            final boolean post) {
        final var headers = Collections.list(request.getHeaders("Origin"));
        final var hosts = Collections.list(request.getHeaders("Host"));
        if (headers.size() > 1)
            return "several Origin headers";
        if (post && headers.size() != 1)
            return "the Origin header is missing on a form submission";
        if (hosts.size() > 1)
            return "several Host headers";
        try {
            final var resource = URI.create(policy.resource());
            final var authority = resource.getRawAuthority();
            if (!request.isSecure())
                return "the connection is not HTTPS";
            if (!unbracket(resource.getHost()).equalsIgnoreCase(unbracket(request.getServerName())))
                return "the server name differs from the public address";
            if (request.getServerPort() != (resource.getPort() < 0 ? 443 : resource.getPort()))
                return "the server port differs from the public address";
            if (!hosts.isEmpty() && !authority.equalsIgnoreCase(hosts.getFirst()))
                return "the Host header differs from the public address";
            if (!headers.isEmpty()) {
                final var origin = URI.create(headers.getFirst());
                if (!"https".equalsIgnoreCase(origin.getScheme()) || origin.getRawAuthority() == null
                        || !authority.equalsIgnoreCase(origin.getRawAuthority()) || origin.getUserInfo() != null
                        || origin.getRawQuery() != null || origin.getRawFragment() != null
                        || !origin.getRawPath().isEmpty())
                    return "the Origin header differs from the public address";
            }
            if (!"HTTP/2.0".equals(request.getProtocol()))
                return hosts.size() == 1 ? null : "the Host header is missing";
            final var jetty = org.eclipse.jetty.ee11.servlet.ServletContextRequest.getServletContextRequest(request);
            return authority.equalsIgnoreCase(jetty.getHttpURI().getAuthority()) ? null
                    : "the HTTP/2 authority differs from the public address";
        } catch (final RuntimeException e) {
            return "the request could not be checked (" + e.getClass().getSimpleName() + ")";
        }
    }

    private static String unbracket(final String host) {
        return host != null && host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }
}

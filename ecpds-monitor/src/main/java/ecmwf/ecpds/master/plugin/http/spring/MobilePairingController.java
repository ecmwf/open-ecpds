/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.api.OperationalApi.ApiException;
import ecmwf.ecpds.api.Pairing;
import ecmwf.ecpds.api.PersonalTokens;
import ecmwf.ecpds.extension.InteractiveLogins;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;

/**
 * The page where a signed-in web user pairs a mobile application: the user types the code shown in the application,
 * checks the device that asked and approves or denies. The code is never taken from the address (a link must not be
 * able to approve a device); the page has the same protections as the access tokens page.
 */
@Controller
public final class MobilePairingController {
    private static final String FEATURE = "ecpds.mcp.personalTokens";
    private static final String CSRF = MobilePairingController.class.getName() + ".csrf";
    private static final String NONCE = MobilePairingController.class.getName() + ".nonce";
    private static final String FLASH = MobilePairingController.class.getName() + ".flash";
    private static final String SERVER = MobilePairingController.class.getName() + ".server";
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(MobilePairingController.class);

    /**
     * Whether the Master accepts pairing now, kept for a minute: the menu of every page asks. Any failure counts as
     * not available, so a menu entry never leads to a page that cannot work.
     */
    static final class Availability {
        interface Source {
            boolean get() throws Exception;
        }

        private final Source source;
        private final long keepMillis;
        private final java.util.function.LongSupplier clock;
        private volatile long checkedAt = Long.MIN_VALUE;
        private volatile boolean value;

        Availability(final Source source, final long keepMillis, final java.util.function.LongSupplier clock) {
            this.source = source;
            this.keepMillis = keepMillis;
            this.clock = clock;
        }

        boolean get() {
            final var now = clock.getAsLong();
            if (checkedAt != Long.MIN_VALUE && now - checkedAt < keepMillis)
                return value;
            boolean fresh;
            try {
                fresh = source.get();
            } catch (final Exception e) {
                fresh = false;
            }
            value = fresh;
            checkedAt = now;
            return fresh;
        }
    }

    private static final Availability AVAILABLE = new Availability(() -> MasterManager.getDB().pairingAvailable(),
            60_000, System::currentTimeMillis);

    /** True when the Master accepts pairing: used by the menu and the access tokens page to offer the link. */
    public static boolean pairingAvailable() {
        return AVAILABLE.get();
    }

    interface Backend {
        PersonalTokens.Policy policy(User actor) throws Exception;

        Pairing.Description describe(User actor, String code) throws Exception;

        void decide(User actor, String code, boolean approve) throws Exception;
    }

    private final Backend backend;

    @Autowired
    public MobilePairingController() {
        this(new Backend() {
            public PersonalTokens.Policy policy(final User actor) throws Exception {
                return MasterManager.getMI().getPersonalTokenPolicy(Util.getECpdsSessionFromObject(actor));
            }

            public Pairing.Description describe(final User actor, final String code) throws Exception {
                return MasterManager.getMI().describePairing(Util.getECpdsSessionFromObject(actor), code);
            }

            public void decide(final User actor, final String code, final boolean approve) throws Exception {
                MasterManager.getMI().decidePairing(Util.getECpdsSessionFromObject(actor), code, approve);
            }
        });
    }

    MobilePairingController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/mobilepairing")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response) {
        return handle(request, response, false);
    }

    @PostMapping("/mobilepairing")
    public ModelAndView submit(final HttpServletRequest request, final HttpServletResponse response) {
        return handle(request, response, true);
    }

    /** The error of the Master behind an RMI call, if it is one of ours. */
    private static ApiException api(final Throwable failure) {
        for (var e = failure; e != null; e = e.getCause())
            if (e instanceof ApiException found)
                return found;
        return null;
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response,
            final boolean post) {
        response.setHeader("Cache-Control", "no-store, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "same-origin");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!Boolean.TRUE.equals(request.getServletContext().getAttribute(FEATURE)))
            return PersonalTokensController.refuse(request, response, 404);
        if (!request.isSecure() || request.getQueryString() != null)
            return PersonalTokensController.refuse(request, response, 403);
        final var session = request.getSession(false);
        final var candidate = session == null ? null : session.getAttribute(User.SESSION_KEY);
        if (candidate == null || candidate instanceof WebUser anonymous && MonitorAccess.isAnonymous(anonymous))
            return MonitorAuthorization.signIn(request, response, "/mobilepairing");
        if (!(candidate instanceof WebUser user) || !user.getActive())
            return PersonalTokensController.refuse(request, response, 401);
        try {
            if (MonitorAuthorization.check(request, response, "/mobilepairing",
                    (actor, path) -> actor == user) != MonitorAuthorization.Result.ALLOWED)
                return PersonalTokensController.refuse(request, response, 403);
            final var allowed = backend.policy(user);
            if (!PersonalTokensController.validPolicy(allowed) || !allowed.enabled())
                return PersonalTokensController.refuse(request, response, 404);
            final var narrowed = PersonalTokensController.sameOrigin(request, allowed, post);
            if (narrowed == null) {
                PersonalTokensController.wrongAddress(request, response, allowed);
                return null;
            }
            request.setAttribute(SERVER, serverAddress(narrowed.resource()));
            if (!post) {
                String flash;
                synchronized (session) {
                    flash = session.getAttribute(FLASH) instanceof String value ? value : null;
                    session.removeAttribute(FLASH);
                }
                return render(request, session, "mobilepairing/index", null, null, flash, null);
            }
            if (!PersonalTokensController.equal(PersonalTokensController.single(request, "csrf"),
                    session.getAttribute(CSRF)))
                return PersonalTokensController.refuse(request, response, 403);
            final var operation = PersonalTokensController.single(request, "operation");
            final var code = PersonalTokensController.single(request, "code");
            if (!Set.of("operation", "csrf", "nonce", "code").equals(request.getParameterMap().keySet())
                    || code == null || code.length() > 32 || operation == null)
                return PersonalTokensController.refuse(request, response, 400);
            synchronized (session) {
                if (!PersonalTokensController.equal(PersonalTokensController.single(request, "nonce"),
                        session.getAttribute(NONCE)))
                    return PersonalTokensController.refuse(request, response, 409);
                session.removeAttribute(NONCE);
            }
            switch (operation) {
            case "lookup" -> {
                try {
                    final var description = backend.describe(user, code);
                    return render(request, session, "mobilepairing/index", description, code, null, sameAddress(request, description));
                } catch (final Exception e) {
                    response.setStatus(api(e) != null && api(e).error() == ecmwf.ecpds.api.OperationalApi.Error.RATE_LIMITED
                            ? 429 : 400);
                    return render(request, session, "mobilepairing/index", null, null,
                            api(e) != null && api(e).error() == ecmwf.ecpds.api.OperationalApi.Error.RATE_LIMITED
                                    ? "Too many wrong codes. Wait ten minutes and try again."
                                    : "This code is not valid or has expired. Check the code shown in the application, or start again in the application.",
                            null);
                }
            }
            case "approve", "deny" -> {
                final var approve = operation.equals("approve");
                String notice;
                try {
                    backend.decide(user, code, approve);
                    notice = approve ? "The device is paired. Return to the application: it collects its access automatically. You can revoke it at any time on the access tokens page."
                            : "The request was denied.";
                } catch (final Exception e) {
                    final var found = api(e);
                    LOG.info("Pairing decision failed for {}: {}", user.getUid(), found == null ? e.getClass().getSimpleName() : found.error());
                    notice = found != null && found.error() == ecmwf.ecpds.api.OperationalApi.Error.INVALID_ARGUMENT
                            ? "The device could not be paired: you may have reached your limit of active tokens, or tokens are disabled for your account. Revoke a token on the access tokens page and start again in the application."
                            : "The request is no longer valid. Start again in the application.";
                }
                synchronized (session) {
                    session.setAttribute(FLASH, notice);
                }
                response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                response.setHeader("Location", request.getContextPath() + "/do/mobilepairing");
                return null;
            }
            default -> {
                return PersonalTokensController.refuse(request, response, 400);
            }
            }
        } catch (final Exception e) {
            LOG.warn("Mobile pairing page failed for {}", user.getUid(), e);
            return PersonalTokensController.refuse(request, response, 503);
        }
    }

    /** The public address of this Monitor taken from the MCP resource URL of the policy (".../mcp/"), or empty. */
    static String serverAddress(final String resource) {
        if (resource == null)
            return "";
        var address = resource.trim();
        while (address.endsWith("/"))
            address = address.substring(0, address.length() - 1);
        if (address.endsWith("/mcp"))
            address = address.substring(0, address.length() - "/mcp".length());
        return address.startsWith("https://") ? address : "";
    }

    private static Boolean sameAddress(final HttpServletRequest request, final Pairing.Description description) {
        return description.address() != null && description.address().equals(request.getRemoteAddr());
    }

    private static ModelAndView render(final HttpServletRequest request, final jakarta.servlet.http.HttpSession session,
            final String name, final Pairing.Description description, final String code, final String notice,
            final Boolean sameAddress) {
        final var view = new ModelAndView(name);
        view.addObject("title", "Pair a mobile application");
        view.addObject("pairNotice", notice);
        if (request.getAttribute(SERVER) instanceof String server && !server.isEmpty()) {
            view.addObject("pairServer", server);
            // What the QR code carries: only the address of this Monitor, never a secret. The app asks before it connects.
            view.addObject("pairLink", "openecpds://connect?server="
                    + java.net.URLEncoder.encode(server, java.nio.charset.StandardCharsets.UTF_8));
        }
        if (description != null) {
            view.addObject("pairDevice", description);
            view.addObject("pairCode", code);
            view.addObject("pairWhen", java.time.Instant.ofEpochMilli(description.createdAt()).toString());
            view.addObject("pairSameAddress", sameAddress);
        }
        synchronized (session) {
            if (!(session.getAttribute(CSRF) instanceof String))
                session.setAttribute(CSRF, InteractiveLogins.random());
            final var nonce = InteractiveLogins.random();
            session.setAttribute(NONCE, nonce);
            view.addObject("pairCsrf", session.getAttribute(CSRF));
            view.addObject("pairNonce", nonce);
        }
        return view;
    }
}

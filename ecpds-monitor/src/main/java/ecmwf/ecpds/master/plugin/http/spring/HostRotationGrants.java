/*
 * Licensed under the Apache License, Version 2.0.
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.util.Arrays;
import java.util.Set;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;

final class HostRotationGrants {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(HostRotationGrants.class);

    private HostRotationGrants() {
    }

    static Set<String> forUser(final User user) {
        try {
            return Set.copyOf(Arrays.asList(MasterManager.getPasswordRotationMI()
                    .getOwnHostPasswordGrants(Util.getECpdsSessionFromObject(user))));
        } catch (final Exception failure) {
            LOG.warn("Unable to load current user's rotation grants: {}", failure.getClass().getSimpleName());
            return Set.of();
        }
    }
}

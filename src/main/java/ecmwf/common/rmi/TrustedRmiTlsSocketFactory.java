/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges and immunities.
 */
package ecmwf.common.rmi;

/** Mutual TLS with trusted certificates, without matching the advertised hostname. */
public final class TrustedRmiTlsSocketFactory extends StrictRmiTlsSocketFactory {
    private static final long serialVersionUID = 1L;

    @Override
    protected boolean verifyHostname() {
        return false;
    }
}

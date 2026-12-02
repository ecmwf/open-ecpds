/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges and immunities.
 */
package ecmwf.common.database;

/** Issued credentials are immutable through ORM; conditional SQL owns lifecycle updates. */
public final class PersonalToken extends DataBaseObject {
    private static final long serialVersionUID = 1L;

    protected String PAT_ID;
    protected String PAT_OWNER;
    protected String PAT_NAME;
    protected transient String PAT_DIGEST;
    protected String PAT_CLIENT;
    protected String PAT_SCOPES;
    protected String PAT_DESTINATIONS;
    protected String PAT_ISSUER;
    protected String PAT_RESOURCE;
    protected long PAT_CREATED;
    protected long PAT_EXPIRES;
    protected long PAT_LAST_USED;
    protected boolean PAT_REVOKED;

    public PersonalToken() {
    }

    public PersonalToken(final String id) {
        PAT_ID = id;
    }

    public PersonalToken(final ECpdsBase.PersonalTokenRow row) {
        PAT_ID = row.id();
        PAT_OWNER = row.owner();
        PAT_NAME = row.name();
        PAT_DIGEST = row.digest();
        PAT_CLIENT = row.client();
        PAT_SCOPES = row.scopes();
        PAT_DESTINATIONS = row.destinations();
        PAT_ISSUER = row.issuer();
        PAT_RESOURCE = row.resource();
        PAT_CREATED = row.created();
        PAT_EXPIRES = row.expires();
    }

    public String getId() {
        return PAT_ID;
    }

    public ECpdsBase.PersonalTokenRow row() {
        return new ECpdsBase.PersonalTokenRow(PAT_ID, PAT_OWNER, PAT_NAME, PAT_DIGEST, PAT_CLIENT, PAT_SCOPES,
                PAT_DESTINATIONS, PAT_ISSUER, PAT_RESOURCE, PAT_CREATED, PAT_EXPIRES, PAT_LAST_USED, PAT_REVOKED);
    }
}

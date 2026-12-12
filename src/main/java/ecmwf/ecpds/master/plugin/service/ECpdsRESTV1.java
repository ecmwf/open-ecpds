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

package ecmwf.ecpds.master.plugin.service;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.DestinationBackup;
import ecmwf.common.text.BASE64Coder;
import ecmwf.common.version.Version;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.MonitoringRequest;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStatusHome;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStepStatusHome;
import ecmwf.ecpds.master.plugin.http.model.monitoring.ProductStepStatus;
import ecmwf.ecpds.master.transfer.DestinationOption;

/**
 * The Class ECpdsRESTV1.
 */
@Path("v1")
public final class ECpdsRESTV1 {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(ECpdsRESTV1.class);

    /**
     * The service name used to gate access to every {@code monitoring/summary*} endpoint below - a single permission
     * covers the merged all-products/all-cycles list, the per-product all-cycles list, the per-product/cycle list and
     * the per-step/type history, since they're all just different scopes/filters of the same underlying "read the
     * product monitoring summary" data. Shown as a checkbox in the API client Service Permissions guide
     * ({@code /do/user/api/{clientId}}).
     */
    private static final String MONITORING_SUMMARY_SERVICE = "monitoringSummaryList";

    private static final String MONITORING_CONTACTS_SERVICE = "monitoringContactsList";

    /**
     * The service name used to gate whether sensitive fields (e.g. {@code Host}/{@code IncomingUser} passwords, and
     * destination-metadata fields of type {@code password}) are included in otherwise-permitted JSON responses. Unlike
     * every other service name checked via {@link ecmwf.ecpds.master.DataBaseInterface#checkApiPermission}, this one is
     * checked via the non-throwing {@link ecmwf.ecpds.master.DataBaseInterface#hasApiPermission} - its absence never
     * fails a request, it only redacts sensitive fields. Disabled by default (no permission pattern matches it out of
     * the box). Shown as a checkbox in the API client Service Permissions guide ({@code /do/user/api/{clientId}}).
     */
    private static final String SHOW_SENSITIVE_INFO_SERVICE = "showSensitiveInfo";

    // Version

    /**
     * Gets the version.
     *
     * @param request
     *            the request
     *
     * @return the version
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("version")
    public Response getVersion(@Context final HttpServletRequest request) {
        _log.debug("getVersion");
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("version", Version.getFullVersion());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getVersion", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("getVersion", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming user add.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param pass
     *            the pass
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); optional, defaults to
     *            "standard-login" on creation
     * @param active
     *            whether the user should be active; optional, defaults to {@code false} (inactive) on creation, or
     *            leaves it unchanged on update. See the `incoming/category/add` endpoint for the legacy activation
     *            mechanism
     *
     * @return the response
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/user/add")
    public Response incomingUserAdd(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("pass") final String pass, @QueryParam("email") final String email,
            @QueryParam("iso") final String iso, @QueryParam("portalService") final String portalService,
            @QueryParam("active") final String active) {
        _log.debug("incomingUserAdd");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            MasterManager.getDB().incomingUserAdd(userNameAndPassword, id, pass, email, iso, portalService, active);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingUserAdd", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingUserAdd", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming user add2.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); optional, defaults to
     *            "standard-login"
     * @param active
     *            whether the user should be active; optional, defaults to {@code true}
     *
     * @return the response
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/user/add2")
    public Response incomingUserAdd2(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("email") final String email, @QueryParam("iso") final String iso,
            @QueryParam("portalService") final String portalService, @QueryParam("active") final String active) {
        _log.debug("incomingUserAdd2");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            _checkParameter("email", email);
            _checkParameter("iso", iso);
            final var message = RESTMessage.getSuccessMessage();
            message.put("pass",
                    MasterManager.getDB().incomingUserAdd2(userNameAndPassword, id, email, iso, portalService, active));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingUserAdd2", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingUserAdd2", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming user list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param destination
     *            the destination
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/user/list")
    public Response incomingUserList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("destination") final String destination) {
        _log.debug("incomingUserList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var userList = MasterManager.getDB().incomingUserList(userNameAndPassword, destination);
            final var message = RESTMessage.getSuccessMessage();
            message.put("userList", userList);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingUserList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingUserList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * User del.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     *
     * @return the response
     */
    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/user/del/{id}")
    public Response userDel(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("id") final String id) {
        _log.debug("incomingUserDel");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            MasterManager.getDB().incomingUserDel(userNameAndPassword, id);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingUserDel", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingUserDel", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Web user add. Creates or updates a web (admin console) user. Does not grant any ACL category - the account cannot
     * access anything behind the console's Category/Resource ACL until an administrator assigns one via
     * {@code /do/user/user}.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param pass
     *            the password
     * @param name
     *            the common name
     * @param active
     *            the active
     *
     * @return the response
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/add")
    public Response webUserAdd(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("pass") final String pass, @QueryParam("name") final String name,
            @QueryParam("active") final String active) {
        _log.debug("webUserAdd");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            MasterManager.getDB().webUserAdd(userNameAndPassword, id, pass, name, active);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("webUserAdd", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("webUserAdd", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Web user add 2. Creates a new web (admin console) user with a generated password. Does not grant any ACL category
     * (see {@link #webUserAdd}).
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param name
     *            the common name
     * @param active
     *            the active
     *
     * @return the response
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/add2")
    public Response webUserAdd2(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("name") final String name, @QueryParam("active") final String active) {
        _log.debug("webUserAdd2");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            final var message = RESTMessage.getSuccessMessage();
            message.put("pass", MasterManager.getDB().webUserAdd2(userNameAndPassword, id, name, active));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("webUserAdd2", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("webUserAdd2", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Web user list. Lists active web users, optionally filtered by ACL category id, without credentials.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param category
     *            the category
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/list")
    public Response webUserList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("category") final String category) {
        _log.debug("webUserList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var userList = MasterManager.getDB().webUserList(userNameAndPassword, category);
            final var message = RESTMessage.getSuccessMessage();
            message.put("userList", userList);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("webUserList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("webUserList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/rotation-grants")
    public Response listHostPasswordGrants(@HeaderParam("authorization") final String auth,
            @Context final HttpServletRequest request, @QueryParam("user") final String user) {
        return hostPasswordGrants(auth, request, user, null,
                ecmwf.common.database.HostPasswordGrantStore.Operation.LIST);
    }

    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/rotation-grants")
    public Response addHostPasswordGrant(@HeaderParam("authorization") final String auth,
            @Context final HttpServletRequest request, @QueryParam("user") final String user,
            @QueryParam("destination") final String destination) {
        return hostPasswordGrants(auth, request, user, destination,
                ecmwf.common.database.HostPasswordGrantStore.Operation.ADD);
    }

    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/rotation-grants")
    public Response deleteHostPasswordGrant(@HeaderParam("authorization") final String auth,
            @Context final HttpServletRequest request, @QueryParam("user") final String user,
            @QueryParam("destination") final String destination) {
        return hostPasswordGrants(auth, request, user, destination,
                ecmwf.common.database.HostPasswordGrantStore.Operation.DELETE);
    }

    private Response hostPasswordGrants(final String auth, final HttpServletRequest request, final String user,
            final String destination, final ecmwf.common.database.HostPasswordGrantStore.Operation operation) {
        try {
            final var credentials = _getUserNameAndPassword(auth, request);
            _checkParameter("user", user);
            if (operation != ecmwf.common.database.HostPasswordGrantStore.Operation.LIST)
                _checkParameter("destination", destination);
            final var grants = MasterManager.getDB().manageHostPasswordGrants(credentials, user, destination,
                    operation);
            final var message = RESTMessage.getSuccessMessage();
            if (operation == ecmwf.common.database.HostPasswordGrantStore.Operation.LIST)
                message.put("destinations", grants);
            return Response.fromResponse(message.getResponse()).header("Cache-Control", "no-store").build();
        } catch (final WebApplicationException e) {
            throw e;
        } catch (final Throwable t) {
            _log.warn("Host password grant operation failed");
            final var message = operation == ecmwf.common.database.HostPasswordGrantStore.Operation.ADD
                    ? "Host password grant failed; the destination must be visible to the user and have an eligible "
                            + "dedicated SFTP Host. Shared Hosts cannot be rotated."
                    : "Host password grant operation failed";
            return RESTMessage.getErrorMessage(new IllegalStateException(message)).getResponse();
        }
    }

    /**
     * Web user del.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     *
     * @return the response
     */
    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @Path("web/user/del/{id}")
    public Response webUserDel(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("id") final String id) {
        _log.debug("webUserDel");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            MasterManager.getDB().webUserDel(userNameAndPassword, id);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("webUserDel", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("webUserDel", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming category add.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param categories
     *            the categories
     *
     * @return the response
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/category/add")
    public Response incomingCategoryAdd(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            final List<String> categories) {
        _log.debug("incomingCategoryAdd");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            _checkParameter("categories", categories);
            MasterManager.getDB().incomingCategoryAdd(userNameAndPassword, id, categories);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingCategoryAdd", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingCategoryAdd", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming association add.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @return the response
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/association/add")
    public Response incomingAssociationAdd(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("destination") final String destination) {
        _log.debug("incomingAssociationAdd");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            _checkParameter("destination", destination);
            MasterManager.getDB().incomingAssociationAdd(userNameAndPassword, id, destination);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingAssociationAdd", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingAssociationAdd", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming association del.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @return the response
     */
    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/association/del")
    public Response incomingAssociationDel(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id,
            @QueryParam("destination") final String destination) {
        _log.debug("incomingAssociationDel");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            _checkParameter("destination", destination);
            MasterManager.getDB().incomingAssociationDel(userNameAndPassword, id, destination);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingAssociationDel", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingAssociationDel", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming association list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("incoming/association/list")
    public Response incomingAssociationList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final String id) {
        _log.debug("incomingAssociationList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            final var message = RESTMessage.getSuccessMessage();
            message.put("associationList",
                    Arrays.asList(MasterManager.getDB().incomingAssociationList(userNameAndPassword, id)));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("incomingAssociationList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("incomingAssociationList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * GET /v1/destination/metadata/fields Returns all active metadata field definitions. Each field's {@code
     * defaultValue} is redacted (returned as {@code null}) when its {@code type} is {@code password} unless the caller
     * also has the {@link #SHOW_SENSITIVE_INFO_SERVICE} permission, matching the redaction already applied to stored
     * values by {@link #destinationMetadata}.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     *
     * @return the response
     */
    @GET
    @Path("destination/metadata/fields")
    @Produces(MediaType.APPLICATION_JSON)
    public Response destinationMetaFields(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request) {
        _log.debug("destinationMetaFields");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var showSensitiveInfo = MasterManager.getDB().hasApiPermission(userNameAndPassword,
                    SHOW_SENSITIVE_INFO_SERVICE);
            final var fields = new java.util.ArrayList<java.util.Map<String, Object>>();
            for (final var f : MasterManager.getDB().getDestinationMetaFields(userNameAndPassword)) {
                final var m = new java.util.LinkedHashMap<String, Object>();
                m.put("id", f.getId());
                m.put("name", f.getName());
                m.put("label", f.getLabel());
                m.put("type", f.getType());
                m.put("category", f.getCategory());
                m.put("tooltip", f.getTooltip());
                m.put("defaultValue",
                        !showSensitiveInfo && "password".equals(f.getType()) ? null : f.getDefaultValue());
                m.put("editable", f.getEditable());
                m.put("maxOccurs", f.getMaxOccurs());
                m.put("position", f.getPosition());
                m.put("active", f.getActive());
                fields.add(m);
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("fields", fields);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destinationMetaFields", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destinationMetaFields", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * GET /v1/destination/{name}/metadata Returns all metadata values for a destination grouped by category, matching
     * the structure of the UI JSON export. Each category contains field names mapped to their value(s); fields with no
     * value are included as null. Multi-value fields are returned as arrays. Structured types (contact, mail-group,
     * switchboard) are parsed from JSON to nested objects. A field not editable at the destination level always
     * reflects the field definition's current {@code defaultValue} instead of any stored value, matching how it is
     * displayed on the Destination Metadata page and exported to Opsview notes (see
     * {@code ExportDestinationMetaNotesAction}). A separate {@code includeInNotes} object, grouped the same way, says
     * which fields are currently flagged to be included in the Opsview notes export for this destination.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param name
     *            the destination name
     *
     * @return the response
     */
    @GET
    @Path("destination/{name}/metadata")
    @Produces(MediaType.APPLICATION_JSON)
    public Response destinationMetadata(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("name") final String name) {
        _log.debug("destinationMetadata");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("name", name);
            final var fields = MasterManager.getDB().getDestinationMetaFields(userNameAndPassword);
            final var rawValues = MasterManager.getDB().getDestinationMetaValuesByDestination(userNameAndPassword,
                    name);
            final var showSensitiveInfo = MasterManager.getDB().hasApiPermission(userNameAndPassword,
                    SHOW_SENSITIVE_INFO_SERVICE);
            // Build fieldId → list of stored rows map
            final var rowsByField = new java.util.LinkedHashMap<Integer, java.util.List<ecmwf.common.database.DestinationMetaValue>>();
            for (final var v : rawValues) {
                rowsByField.computeIfAbsent(v.getFieldId(), _ -> new java.util.ArrayList<>()).add(v);
            }
            // Build grouped structure: category → { fieldName → value/array/null }
            final var STRUCTURED = java.util.Set.of("contact", "mail-group", "switchboard");
            final var metadata = new java.util.LinkedHashMap<String, java.util.LinkedHashMap<String, Object>>();
            final var includeInNotes = new java.util.LinkedHashMap<String, java.util.LinkedHashMap<String, Object>>();
            for (final var f : fields) {
                if (!showSensitiveInfo && "password".equals(f.getType())) {
                    // Never export a password field's plaintext value without the showSensitiveInfo permission.
                    continue;
                }
                final var category = f.getCategory() != null ? f.getCategory() : "General";
                final var group = metadata.computeIfAbsent(category,
                        _ -> new java.util.LinkedHashMap<String, Object>());
                final var notesGroup = includeInNotes.computeIfAbsent(category,
                        _ -> new java.util.LinkedHashMap<String, Object>());
                final var rows = rowsByField.getOrDefault(f.getId(), java.util.List.of());
                notesGroup.put(f.getName(), !rows.isEmpty() && rows.get(0).getIncludeInNotes());
                // A field not editable at the destination level always reflects its current Default Value, live -
                // never the stored value, which (if present) only exists to carry the includeInNotes flag above.
                final var rawList = f.getEditable()
                        ? rows.stream().map(ecmwf.common.database.DestinationMetaValue::getValue).toList()
                        : (f.getDefaultValue() != null && !f.getDefaultValue().isBlank()
                                ? java.util.List.of(f.getDefaultValue()) : java.util.List.<String> of());
                final var parsed = new java.util.ArrayList<Object>();
                for (final var raw : rawList) {
                    if (raw == null || raw.isBlank()) {
                        continue;
                    }
                    if (STRUCTURED.contains(f.getType())) {
                        try {
                            final var obj = new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw);
                            // Skip objects where every field is null/blank
                            final var hasContent = new boolean[] { false };
                            obj.fields().forEachRemaining(e -> {
                                if (e.getValue() != null && !e.getValue().isNull()
                                        && !e.getValue().asText().isBlank()) {
                                    hasContent[0] = true;
                                }
                            });
                            if (hasContent[0]) {
                                parsed.add(obj);
                            }
                        } catch (final Exception ignored) {
                            parsed.add(raw);
                        }
                    } else {
                        parsed.add(raw);
                    }
                }
                if (parsed.isEmpty()) {
                    group.put(f.getName(), null);
                } else if (parsed.size() == 1) {
                    group.put(f.getName(), parsed.get(0));
                } else {
                    group.put(f.getName(), parsed);
                }
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("destination", name);
            message.put("exportedAt", java.time.Instant.now().toString());
            message.put("metadata", metadata);
            message.put("includeInNotes", includeInNotes);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destinationMetadata", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destinationMetadata", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * PUT /v1/destination/{name}/metadata Replace all metadata values for a destination.
     *
     * <p>
     * Body (grouped format, matching the GET response):
     * {@code {"metadata":{"General":{"organisationWebPage":"..."},"Contacts":{"computerOperations":[{"name":"...","email":"..."}]}},"includeInNotes":{"General":{"organisationWebPage":true}}}}
     * Field names are resolved to IDs via the DB field definitions. Null or missing fields are skipped (no value
     * stored). {@code includeInNotes} is optional - a field omitted from it is saved with the flag off, matching this
     * endpoint's full-replace semantics (so a round-trip GET followed by PUT must resend it to keep it set). A field
     * not editable at the destination level ({@link ecmwf.common.database.DestinationMetaField#getEditable()}) always
     * has its submitted value(s) ignored (logged, not an error) in favour of the field definition's current {@code
     * defaultValue} - matching the read-only rendering on the Destination Metadata page - so {@code includeInNotes} can
     * still be set for it even though its content cannot be customised per destination.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param name
     *            the destination name
     * @param body
     *            the request body
     *
     * @return the response
     */
    @PUT
    @Path("destination/{name}/metadata")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response setDestinationMetadata(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("name") final String name,
            final Map<String, Object> body) {
        _log.debug("setDestinationMetadata");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("name", name);
            final var user = userNameAndPassword.split(":")[0];
            @SuppressWarnings("unchecked")
            final var grouped = (Map<String, Object>) body.get("metadata");
            if (grouped == null) {
                throw new IllegalArgumentException("Request body must contain a 'metadata' object grouped by category");
            }
            // Flatten the submitted "metadata" into a field-name -> raw value(s) map.
            final var rawByFieldName = new java.util.HashMap<String, Object>();
            for (final var categoryEntry : grouped.entrySet()) {
                @SuppressWarnings("unchecked")
                final var fieldMap = (Map<String, Object>) categoryEntry.getValue();
                if (fieldMap == null) {
                    continue;
                }
                rawByFieldName.putAll(fieldMap);
            }
            // Flatten the optional "includeInNotes" the same way - a field-name -> boolean map.
            @SuppressWarnings("unchecked")
            final var includeInNotesGrouped = (Map<String, Object>) body.get("includeInNotes");
            final var includeInNotesByFieldName = new java.util.HashMap<String, Boolean>();
            if (includeInNotesGrouped != null) {
                for (final var categoryEntry : includeInNotesGrouped.entrySet()) {
                    @SuppressWarnings("unchecked")
                    final var fieldMap = (Map<String, Object>) categoryEntry.getValue();
                    if (fieldMap == null) {
                        continue;
                    }
                    for (final var fieldEntry : fieldMap.entrySet()) {
                        includeInNotesByFieldName.put(fieldEntry.getKey(), Boolean.TRUE.equals(fieldEntry.getValue()));
                    }
                }
            }
            final var fieldByName = new java.util.HashMap<String, ecmwf.common.database.DestinationMetaField>();
            for (final var f : MasterManager.getDB().getDestinationMetaFields(userNameAndPassword)) {
                fieldByName.put(f.getName(), f);
            }
            for (final var fieldName : rawByFieldName.keySet()) {
                if (!fieldByName.containsKey(fieldName)) {
                    _log.warn("setDestinationMetadata: unknown field name '{}', skipping", fieldName);
                }
            }
            final var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            final var values = new java.util.ArrayList<ecmwf.common.database.DestinationMetaValue>();
            for (final var fieldDef : fieldByName.values()) {
                final var fieldName = fieldDef.getName();
                final var includeInNotes = includeInNotesByFieldName.getOrDefault(fieldName, false);
                final Object raw;
                if (!fieldDef.getEditable()) {
                    if (rawByFieldName.containsKey(fieldName)) {
                        _log.warn("setDestinationMetadata: field '{}' is not editable at the destination level, "
                                + "ignoring submitted value(s)", fieldName);
                    }
                    raw = fieldDef.getDefaultValue();
                } else {
                    raw = rawByFieldName.get(fieldName);
                }
                if (raw == null) {
                    continue;
                }
                final var items = raw instanceof java.util.List ? (java.util.List<?>) raw : java.util.List.of(raw);
                var pos = 0;
                for (final var item : items) {
                    if (item == null) {
                        continue;
                    }
                    final String strVal = item instanceof String ? ((String) item).trim()
                            : mapper.writeValueAsString(item);
                    if (strVal.isBlank()) {
                        continue;
                    }
                    final var v = new ecmwf.common.database.DestinationMetaValue();
                    v.setFieldId(fieldDef.getId());
                    v.setValue(strVal);
                    v.setPosition(pos++);
                    v.setIncludeInNotes(includeInNotes);
                    v.setBy(user);
                    values.add(v);
                }
            }
            MasterManager.getDB().setDestinationMetaValues(userNameAndPassword, name, values);
            try {
                MasterManager.getMI().refreshContactsCache();
            } catch (final Exception ex) {
                _log.warn("setDestinationMetadata: could not refresh contacts cache", ex);
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("destination", name);
            message.put("count", values.size());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("setDestinationMetadata", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("setDestinationMetadata", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param iso
     *            the iso
     * @param id
     *            the id
     * @param type
     *            the type
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/list")
    public Response destinationList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("iso") final String iso,
            @QueryParam("id") final String id, @QueryParam("type") final Integer type) {
        _log.debug("destinationList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var message = RESTMessage.getSuccessMessage();
            message.put("destinationList", ECpdsApplication.toDestinationForRESTList(
                    MasterManager.getDB().destinationList(userNameAndPassword, id, iso, type)));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destinationList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destinationList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param name
     *            the name
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/{name}")
    public Response destination(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("name") final String name) {
        _log.debug("destination");
        try {
            final var credentials = _getUserNameAndPassword(authString, request);
            if (!MasterManager.getDB().hasApiPermission(credentials, null)) {
                throw _newException(Status.UNAUTHORIZED, "Operation only available to registered users");
            }
            _checkParameter("name", name);
            final var message = RESTMessage.getSuccessMessage();
            message.put("destination",
                    new ECpdsApplication.DestinationForREST(MasterManager.getDB().getDestination(name, false)));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destination", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destination", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param iso
     *            the iso
     * @param id
     *            the id
     * @param type
     *            the type
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/backup")
    public Response getDestinationBackup(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("iso") final String iso,
            @QueryParam("id") final String id, @QueryParam("type") final Integer type) {
        _log.debug("getDestinationBackup");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var backup = MasterManager.getDB().getDestinationBackup(userNameAndPassword, id, iso, type, null);
            _redactBackupHostPasswordsIfNotPermitted(userNameAndPassword, backup);
            final var message = RESTMessage.getSuccessMessage();
            message.put("backup", backup);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getDestinationBackup", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("getDestinationBackup", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param name
     *            the name
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/backup/{name}")
    public Response getDestinationBackup(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("name") final String name) {
        _log.debug("getDestinationBackup");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("name", name);
            final var backup = MasterManager.getDB().getDestinationBackup(userNameAndPassword, null, null, null, name);
            _redactBackupHostPasswordsIfNotPermitted(userNameAndPassword, backup);
            final var message = RESTMessage.getSuccessMessage();
            message.put("backup", backup);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getDestinationBackup", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("getDestinationBackup", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * The Class PutDestinationBackupRequest.
     */
    static final class PutDestinationBackupRequest implements Serializable {

        /** The Constant serialVersionUID. */
        private static final long serialVersionUID = 4903532344315324986L;

        /** The backup. */
        public DestinationBackup backup;

        /** The success. */
        public String success;
    }

    /**
     * Put destination backup.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param copySharedHost
     *            the copy shared host
     * @param backupRequest
     *            the backup request
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/backup")
    public Response putDestinationBackup(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("copySharedHost") final Boolean copySharedHost,
            final PutDestinationBackupRequest backupRequest) {
        _log.debug("putDestinationBackup");
        try {
            final var message = RESTMessage.getSuccessMessage();
            final var copy = copySharedHost != null && copySharedHost;
            message.put("message", "Number of Destination(s) created: " + MasterManager.getDB()
                    .putDestinationBackup(_getUserNameAndPassword(authString, request), backupRequest.backup, copy));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("putDestinationBackup", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("putDestinationBackup", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Incoming association add.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param hostid
     *            the hostid
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @return the response
     */
    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("host/option")
    public Response hostSetOption(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("hostid") final String hostid,
            @QueryParam("name") final String name, @FormParam("value") final String value) {
        _log.debug("hostSetOption");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("hostid", hostid);
            _checkParameter("name", name);
            _checkParameter("value", value);
            final var parts = name.split("\\.", 2);
            if (parts.length == 2) {
                MasterManager.getDB().updateHostOption(userNameAndPassword, hostid, parts[0], parts[1], value);
                return RESTMessage.getSuccessMessage().getResponse();
            } else {
                return RESTMessage.getErrorMessage("Malformed name: " + name).getResponse();
            }
        } catch (final WebApplicationException w) {
            _log.warn("hostSetOption", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("hostSetOption", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination type list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/type/list")
    public Response destinationTypeList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request) {
        _log.debug("destinationTypeList");
        try {
            _getUserNameAndPassword(authString, request);
            final var message = RESTMessage.getSuccessMessage();
            message.put("typeList", DestinationOption.getTypes(false));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destinationTypeList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destinationTypeList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Destination country list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("destination/country/list")
    public Response destinationCountryList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request) {
        _log.debug("destinationCountryList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            final var message = RESTMessage.getSuccessMessage();
            message.put("countryList", MasterManager.getDB().destinationCountryList(userNameAndPassword));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("destinationCountryList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("destinationCountryList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /** Lists current contact addresses for retained receiving destinations, grouped by product and cycle. */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("monitoring/contacts")
    public Response monitoringContacts(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("product") final String product,
            @QueryParam("time") final String time, @QueryParam("monitoredOnly") final String monitoredOnly) {
        try {
            final var user = _getUserNameAndPassword(authString, request);
            MasterManager.getDB().checkApiPermission(user, MONITORING_CONTACTS_SERVICE);
            if (monitoredOnly != null && !"true".equalsIgnoreCase(monitoredOnly)
                    && !"false".equalsIgnoreCase(monitoredOnly)) {
                throw _newException(Status.BAD_REQUEST, "Invalid monitoredOnly: use true or false");
            }
            final var grouped = new java.util.TreeMap<String, Map<String, Object>>();
            for (final var entry : MonitoringRequest.productContacts(true, !Boolean.parseBoolean(monitoredOnly))
                    .entrySet()) {
                final var at = entry.getKey().lastIndexOf('@');
                final var productName = entry.getKey().substring(0, at);
                final var cycle = entry.getKey().substring(at + 1);
                if (product != null && !product.isBlank() && !product.equalsIgnoreCase(productName)
                        || time != null && !time.isBlank() && !time.equalsIgnoreCase(cycle)) {
                    continue;
                }
                final var group = grouped.computeIfAbsent(productName, _ -> {
                    final Map<String, Object> value = new java.util.LinkedHashMap<>();
                    value.put("product", productName);
                    value.put("emails", new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER));
                    value.put("cycles", new ArrayList<Map<String, Object>>());
                    return value;
                });
                @SuppressWarnings("unchecked")
                final var emails = (java.util.Set<String>) group.get("emails");
                emails.addAll(entry.getValue().emails());
                @SuppressWarnings("unchecked")
                final var cycles = (List<Map<String, Object>>) group.get("cycles");
                cycles.add(Map.of("time", cycle, "emails", entry.getValue().emails(), "destinations",
                        entry.getValue().destinations().keySet()));
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("productContacts", new ArrayList<>(grouped.values()));
            message.put("exportedAt", java.time.Instant.now().toString());
            return Response.fromResponse(message.getResponse()).header("Cache-Control", "no-store").build();
        } catch (final WebApplicationException e) {
            throw e;
        } catch (final Throwable t) {
            _log.warn("monitoringContacts", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Monitoring summary list - every product/cycle currently known, optionally narrowed down with the
     * {@code product}/{@code time}/{@code step}/{@code type}/{@code status} query filters. Mirrors the merged "All
     * Cycles and Products" view available in the web interface at {@code /do/monitoring/summary/}.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param product
     *            optional product name filter (exact match, case-insensitive)
     * @param time
     *            optional cycle/time filter (exact match, case-insensitive)
     * @param step
     *            optional step filter (exact match)
     * @param type
     *            optional product type filter (exact match, case-insensitive)
     * @param status
     *            optional raw generation status code filter (e.g. "DONE"), case-insensitive
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("monitoring/summary")
    public Response summaryList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("product") final String product,
            @QueryParam("time") final String time, @QueryParam("step") final String step,
            @QueryParam("type") final String type, @QueryParam("status") final String status) {
        _log.debug("summaryList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            MasterManager.getDB().checkApiPermission(userNameAndPassword, MONITORING_SUMMARY_SERVICE);
            final var message = RESTMessage.getSuccessMessage();
            message.put("stepStatusList", _filterAndConvert(_findAllStepStatii(), product, time, step, type, status));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("summaryList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("summaryList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Monitoring summary list for a single product - every cycle currently known for it, optionally narrowed down with
     * the {@code time}/{@code step}/{@code type}/{@code status} query filters. Mirrors the merged "All Cycles" view
     * available in the web interface at {@code /do/monitoring/summary/{product}}.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param product
     *            the product
     * @param time
     *            optional cycle/time filter (exact match, case-insensitive)
     * @param step
     *            optional step filter (exact match)
     * @param type
     *            optional product type filter (exact match, case-insensitive)
     * @param status
     *            optional raw generation status code filter (e.g. "DONE"), case-insensitive
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("monitoring/summary/{product}")
    public Response summaryListForProduct(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("product") final String product,
            @QueryParam("time") final String time, @QueryParam("step") final String step,
            @QueryParam("type") final String type, @QueryParam("status") final String status) {
        _log.debug("summaryListForProduct");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            MasterManager.getDB().checkApiPermission(userNameAndPassword, MONITORING_SUMMARY_SERVICE);
            _checkParameter("product", product);
            final var message = RESTMessage.getSuccessMessage();
            message.put("stepStatusList",
                    _filterAndConvert(_findAllStepStatiiForProduct(product), null, time, step, type, status));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("summaryListForProduct", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("summaryListForProduct", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Monitoring status list for a single product/cycle, optionally narrowed down with the
     * {@code step}/{@code type}/{@code status} query filters.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param product
     *            the product
     * @param time
     *            the time
     * @param step
     *            optional step filter (exact match)
     * @param type
     *            optional product type filter (exact match, case-insensitive)
     * @param status
     *            optional raw generation status code filter (e.g. "DONE"), case-insensitive
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("monitoring/summary/{product}/{time}")
    public Response stepStatusList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("product") final String product,
            @PathParam("time") final String time, @QueryParam("step") final String step,
            @QueryParam("type") final String type, @QueryParam("status") final String status) {
        _log.debug("stepStatusList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            MasterManager.getDB().checkApiPermission(userNameAndPassword, MONITORING_SUMMARY_SERVICE);
            _checkParameter("product", product);
            _checkParameter("time", time);
            final var message = RESTMessage.getSuccessMessage();
            message.put("stepStatusList",
                    _filterAndConvert(ProductStepStatusHome.findAll(product, time), null, null, step, type, status));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("stepStatusList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("stepStatusList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Monitoring status history list.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param product
     *            the product
     * @param time
     *            the time
     * @param step
     *            the step
     * @param type
     *            the type
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("monitoring/summary/{product}/{time}/{step}/{type}")
    public Response stepStatusHistoryList(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @PathParam("product") final String product,
            @PathParam("time") final String time, @PathParam("step") final String step,
            @PathParam("type") final String type) {
        _log.debug("stepStatusHistoryList");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            MasterManager.getDB().checkApiPermission(userNameAndPassword, MONITORING_SUMMARY_SERVICE);
            _checkParameter("product", product);
            _checkParameter("time", time);
            _checkParameter("step", step);
            _checkParameter("type", type);
            var stepValue = 0L;
            try {
                stepValue = Long.parseLong(step);
            } catch (final NumberFormatException e) {
                throw _newException(Status.PRECONDITION_FAILED, "'step' has to be a number");
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("stepStatusHistoryList", ECpdsApplication.toProductStepStatusForRESTList(
                    ProductStepStatusHome.findHistory(product, time, stepValue, type, -1)));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("stepStatusHistoryList", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("stepStatusHistoryList", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Datafile put.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param destination
     *            the destination
     * @param metadata
     *            the metadata
     * @param source
     *            the source
     * @param uniquename
     *            the uniquename
     * @param target
     *            the target
     * @param priority
     *            the priority
     * @param lifetime
     *            the lifetime
     * @param at
     *            the at
     * @param standby
     *            the standby
     * @param force
     *            the force
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("datafile/put")
    public Response datafilePut(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("destination") final String destination,
            @QueryParam("metadata") final String metadata, @QueryParam("source") final String source,
            @QueryParam("uniquename") final String uniquename, @QueryParam("target") final String target,
            @QueryParam("priority") final Integer priority, @QueryParam("lifetime") final String lifetime,
            @QueryParam("at") final String at, @QueryParam("standby") final Boolean standby,
            @QueryParam("force") final Boolean force) {
        _log.debug("datafilePut");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("destination", destination);
            _checkParameter("source", source);
            final var message = RESTMessage.getSuccessMessage();
            message.put("id", MasterManager.getDB().datafilePut(userNameAndPassword, request.getRemoteHost(),
                    destination, metadata, source, uniquename, target, priority, lifetime, at, standby, force));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("datafilePut", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("datafilePut", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Datafile size.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("datafile/size")
    public Response datafileSize(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final Long id) {
        _log.debug("datafileSize");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            final var message = RESTMessage.getSuccessMessage();
            message.put("size", MasterManager.getDB().datafileSize(userNameAndPassword, id));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("datafileSize", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("datafileSize", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Datafile del.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param id
     *            the id
     *
     * @return the response
     */
    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @Path("datafile/del")
    public Response datafileDel(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @QueryParam("id") final Long id) {
        _log.debug("datafileDel");
        try {
            final var userNameAndPassword = _getUserNameAndPassword(authString, request);
            _checkParameter("id", id);
            MasterManager.getDB().datafileDel(userNameAndPassword, id);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("datafileDel", w);
            throw w;
        } catch (final Throwable t) {
            _log.warn("datafileDel", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    // Utilities

    /**
     * Every product/cycle currently known to the monitoring subsystem (the in-memory {@link ProductStatusHome} cache),
     * each expanded into its full list of step statuses - i.e. the same data merged together for the "All Cycles and
     * Products" web view at {@code /do/monitoring/summary/}.
     *
     * @return the collection
     *
     * @throws ecmwf.ecpds.master.plugin.http.model.monitoring.MonitoringException
     *             the monitoring exception
     */
    private static Collection<ProductStepStatus> _findAllStepStatii() throws Exception {
        final List<ProductStepStatus> result = new ArrayList<>();
        for (final var ps : ProductStatusHome.findFromMemory().values()) {
            result.addAll(ProductStepStatusHome.findAll(ps.getProduct(), ps.getTime()));
        }
        return result;
    }

    /**
     * Every cycle currently known for the given product, each expanded into its full list of step statuses - i.e. the
     * same data merged together for the "All Cycles" web view at {@code /do/monitoring/summary/{product}}.
     *
     * @param product
     *            the product
     *
     * @return the collection
     *
     * @throws ecmwf.ecpds.master.plugin.http.model.monitoring.MonitoringException
     *             the monitoring exception
     */
    private static Collection<ProductStepStatus> _findAllStepStatiiForProduct(final String product) throws Exception {
        final List<ProductStepStatus> result = new ArrayList<>();
        for (final var ps : ProductStatusHome.findFromMemory().values()) {
            if (product.equals(ps.getProduct())) {
                result.addAll(ProductStepStatusHome.findAll(product, ps.getTime()));
            }
        }
        return result;
    }

    /**
     * Applies the optional {@code product}/{@code time}/{@code step}/{@code type}/{@code status} filters (each
     * {@code null}/blank filter is ignored) to the given step statuses, then converts the result to the REST- friendly
     * bean list. String filters match case-insensitively; {@code status} matches the raw generation status code (e.g.
     * "DONE"), not the human-friendly label.
     *
     * @param list
     *            the unfiltered step statuses
     * @param product
     *            optional product name filter
     * @param time
     *            optional cycle/time filter
     * @param step
     *            optional step filter (must be numeric if provided)
     * @param type
     *            optional product type filter
     * @param status
     *            optional raw generation status code filter
     *
     * @return the filtered, REST-friendly list
     */
    private static List<ECpdsApplication.ProductStepStatusForREST> _filterAndConvert(
            final Collection<ProductStepStatus> list, final String product, final String time, final String step,
            final String type, final String status) {
        Long stepValue = null;
        if (step != null && !step.isBlank()) {
            try {
                stepValue = Long.parseLong(step);
            } catch (final NumberFormatException e) {
                throw _newException(Status.PRECONDITION_FAILED, "'step' has to be a number");
            }
        }
        final List<ProductStepStatus> filtered = new ArrayList<>();
        for (final var pss : list) {
            if (product != null && !product.isBlank() && !product.equalsIgnoreCase(pss.getProduct())) {
                continue;
            }
            if (time != null && !time.isBlank() && !time.equalsIgnoreCase(pss.getTime())) {
                continue;
            }
            if (stepValue != null && stepValue.longValue() != pss.getStep()) {
                continue;
            }
            if (type != null && !type.isBlank() && !type.equalsIgnoreCase(pss.getType())) {
                continue;
            }
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase(pss.getGenerationStatusCode())) {
                continue;
            }
            filtered.add(pss);
        }
        return ECpdsApplication.toProductStepStatusForRESTList(filtered);
    }

    /**
     * Gets the user name.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     *
     * @return the string
     *
     * @throws WebApplicationException
     *             the web application exception
     */
    private static String _getUserNameAndPassword(final String authString, final HttpServletRequest request)
            throws WebApplicationException {
        if ("http".equalsIgnoreCase(request.getScheme())) {
            throw _newException(Status.FORBIDDEN, "Operation only available through a secure connection (https)");
        }
        String userNameAndPassword = null;
        if (authString != null && authString.toLowerCase().startsWith("basic ")) {
            // Header is in the format "Basic 5tyc0uiDat4". Let's decode the data back to
            // its original string!
            try {
                final var decodedAuth = new String(BASE64Coder.decode(authString.split("\\s+")[1]));
                final var credentials = decodedAuth.split(":");
                if (credentials.length == 2) {
                    userNameAndPassword = decodedAuth;
                }
            } catch (final Throwable t) {
                _log.warn("_getUserNameAndPassword", t);
            }
        }
        if (userNameAndPassword == null) {
            throw _newException(Status.UNAUTHORIZED, "Operation only available to registered users");
        }
        return userNameAndPassword;
    }

    /**
     * _new exception.
     *
     * @param status
     *            the status
     * @param message
     *            the message
     *
     * @return the web application exception
     */
    private static WebApplicationException _newException(final Response.Status status, final String message) {
        return new WebApplicationException(Response.status(status).entity(message).build());
    }

    /**
     * _check parameter.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     */
    private static void _checkParameter(final String name, final String value) {
        if (value == null || value.trim().isEmpty()) {
            throw _newException(Status.PRECONDITION_FAILED, "Missing parameter: " + name);
        }
    }

    /**
     * _check parameter.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     */
    private static void _checkParameter(final String name, final Object value) {
        if (value == null) {
            throw _newException(Status.PRECONDITION_FAILED, "Missing parameter: " + name);
        }
    }

    /**
     * Nulls out {@link ecmwf.common.database.Host#getPasswd()} on every host reachable from the given backup (through
     * each destination's associations) unless the caller has been granted the {@link #SHOW_SENSITIVE_INFO_SERVICE}
     * permission. Safe to mutate: by the time {@code backup} reaches this REST plugin it has already crossed RMI as a
     * deep, disconnected copy of whatever the master server holds, so this never touches the master's live, shared,
     * in-memory objects.
     *
     * @param userNameAndPassword
     *            the "clientId:secret" credentials string
     * @param backup
     *            the backup to redact in place
     *
     * @throws Exception
     *             if the permission check itself fails
     */
    private static void _redactBackupHostPasswordsIfNotPermitted(final String userNameAndPassword,
            final DestinationBackup backup) throws Exception {
        if (backup == null || backup.getDestinations() == null
                || MasterManager.getDB().hasApiPermission(userNameAndPassword, SHOW_SENSITIVE_INFO_SERVICE)) {
            return;
        }
        for (final var destinationList : backup.getDestinations()) {
            if (destinationList.getAssociations() == null) {
                continue;
            }
            for (final var association : destinationList.getAssociations()) {
                final var host = association.getHost();
                if (host != null) {
                    host.setPasswd(null);
                }
            }
        }
    }

    /**
     * The Class RESTMessage.
     */
    private static final class RESTMessage {
        /** The _message. */
        private final Map<String, Object> _message = new HashMap<>();

        /**
         * Gets the throwable message.
         *
         * @param t
         *            the t
         *
         * @return the string
         */
        private static String _getThrowableMessage(Throwable t) {
            String message = null;
            while (t != null && (message = t.getMessage()) == null && t.getCause() != null) {
                t = t.getCause();
            }
            return message == null ? "Server Error" : message;
        }

        /**
         * Gets the error message.
         *
         * @param t
         *            the t
         *
         * @return the error message
         */
        static RESTMessage getErrorMessage(final Throwable t) {
            return getErrorMessage(_getThrowableMessage(t));
        }

        /**
         * Gets the error message.
         *
         * @param error
         *            the error
         *
         * @return the error message
         */
        static RESTMessage getErrorMessage(final String error) {
            final var message = new RESTMessage();
            message.put("success", "no");
            message.put("error", error);
            return message;
        }

        /**
         * Gets the success message.
         *
         * @return the success message
         */
        static RESTMessage getSuccessMessage() {
            final var message = new RESTMessage();
            message.put("success", "yes");
            return message;
        }

        /**
         * Puts the.
         *
         * @param key
         *            the key
         * @param value
         *            the value
         */
        void put(final String key, final Object value) {
            _message.put(key, value);
        }

        /**
         * Gets the response.
         *
         * @return the response
         */
        Response getResponse() {
            return Response.ok().entity(_message).build();
        }
    }
}

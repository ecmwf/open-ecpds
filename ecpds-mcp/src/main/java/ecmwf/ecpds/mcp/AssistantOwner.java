/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

/** The signed-in web user and opaque web-session binding an embed challenge was issued for. */
public record AssistantOwner(String subject, String binding) {
}

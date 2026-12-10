/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * ECMWF does not waive its privileges and immunities.
 */
package ecmwf.ecpds.master;

import java.io.Serializable;

/** Normalized upload target and times, without a destination configuration or repository ticket. */
public record DirectUploadPreflight(String target, long timeFile, long timeBase) implements Serializable {
    private static final long serialVersionUID = 1L;
}

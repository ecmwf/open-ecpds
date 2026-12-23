/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * (C) Copyright 2025- ECMWF.
 *
 * This software is licensed under the terms of the Apache Licence Version 2.0 which can be obtained at
 * http://www.apache.org/licenses/LICENSE-2.0.
 *
 * In applying this licence, ECMWF does not waive the privileges and immunities granted to it by virtue of its status
 * as an intergovernmental organisation nor does it submit to any jurisdiction.
 */

package ecmwf.common.database;

import java.math.BigDecimal;

/**
 * ECMWF Product Data Store (OpenECPDS) Project.
 *
 * What the transfer module reported about one delivery attempt (protocol library lines, steps with their timing, how it
 * ended). Written for the failed attempts (and for every attempt of a host traced with "all") and purged after the
 * retention of the history. It is read through the operational SQL scripts only.
 */
public final class TransferTrace extends DataBaseObject {

    private static final long serialVersionUID = 1L;

    protected Long TRT_ID;
    protected BigDecimal DAT_ID;
    protected Integer HOS_NAME;
    protected String DES_NAME;
    protected String TRS_NAME;
    protected BigDecimal TRT_TIME;
    protected String TRT_PROTOCOL;
    protected int TRT_ERROR;
    protected String TRT_TEXT;

    public long getId() {
        return TRT_ID != null ? TRT_ID : 0;
    }

    public void setId(final long v) {
        TRT_ID = v;
    }

    public long getDataTransferId() {
        return DAT_ID != null ? DAT_ID.longValue() : 0;
    }

    public void setDataTransferId(final long v) {
        DAT_ID = BigDecimal.valueOf(v);
    }

    public void setHostName(final String name) {
        HOS_NAME = stringToInteger(name);
    }

    public void setDestinationName(final String name) {
        DES_NAME = strim(name, 32);
    }

    public void setTransferServerName(final String name) {
        TRS_NAME = strim(name, 32);
    }

    public void setTime(final long time) {
        TRT_TIME = BigDecimal.valueOf(time);
    }

    public void setProtocol(final String protocol) {
        TRT_PROTOCOL = strim(protocol, 16);
    }

    public void setError(final boolean error) {
        TRT_ERROR = error ? 1 : 0;
    }

    public boolean getError() {
        return TRT_ERROR != 0;
    }

    public String getTransferServerName() {
        return TRS_NAME;
    }

    public long getTime() {
        return TRT_TIME != null ? TRT_TIME.longValue() : 0;
    }

    public java.util.Date getTimeDate() {
        return new java.util.Date(getTime());
    }

    public String getProtocol() {
        return TRT_PROTOCOL;
    }

    public String getText() {
        return TRT_TEXT;
    }

    public void setText(final String text) {
        TRT_TEXT = text;
    }
}

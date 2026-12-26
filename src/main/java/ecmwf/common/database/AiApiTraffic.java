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

package ecmwf.common.database;

import java.sql.Timestamp;

/**
 * ECMWF Product Data Store (OpenECPDS) Project. Represents one hour (or one day) of the calls that a web user made with
 * a personal access token (AI clients and the REST API): the number of calls, the failed ones, the ones refused by a
 * limit and the time spent.
 */
public final class AiApiTraffic extends DataBaseObject {

    private static final long serialVersionUID = 1L;

    protected String AAT_USER = "";
    protected Timestamp AAT_TIME;
    protected long AAT_CALLS = 0;
    protected long AAT_ERRORS = 0;
    protected long AAT_LIMITED = 0;
    protected long AAT_DURATION = 0;

    public String getUser() {
        return AAT_USER;
    }

    public void setUser(final String v) {
        AAT_USER = v;
    }

    public Timestamp getTime() {
        return AAT_TIME;
    }

    public void setTime(final Timestamp v) {
        AAT_TIME = v;
    }

    public long getCalls() {
        return AAT_CALLS;
    }

    public void setCalls(final long v) {
        AAT_CALLS = v;
    }

    public long getErrors() {
        return AAT_ERRORS;
    }

    public void setErrors(final long v) {
        AAT_ERRORS = v;
    }

    public long getLimited() {
        return AAT_LIMITED;
    }

    public void setLimited(final long v) {
        AAT_LIMITED = v;
    }

    public long getDuration() {
        return AAT_DURATION;
    }

    public void setDuration(final long v) {
        AAT_DURATION = v;
    }

    /** Thread-safe in-place accumulation used by the in-memory buffer. */
    public synchronized void accumulate(final long calls, final long errors, final long limited, final long duration) {
        AAT_CALLS += calls;
        AAT_ERRORS += errors;
        AAT_LIMITED += limited;
        AAT_DURATION += duration;
    }
}

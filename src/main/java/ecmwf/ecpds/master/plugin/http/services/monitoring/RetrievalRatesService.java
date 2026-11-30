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
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.Collection;
import java.util.Date;

import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.home.datafile.RatesHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.Rates;

/** Search logic shared by the legacy and Jakarta retrieval rates pages. */
public final class RetrievalRatesService {
    private RetrievalRatesService() {
    }

    public record Criteria(String fromDate, String fromTime, String toDate, String toTime, String transferServerName,
            boolean perTransferServer, String caller, String sourceHost) {
    }

    public record Result(String option, String caller, String sourceHost, String transferServerName,
            Collection<Rates> rates) {
    }

    public interface Backend {
        Collection<Rates> grouped(Date from, Date to, boolean perServer, String caller, String sourceHost)
                throws Exception;

        Collection<Rates> server(Date from, Date to, String server, String caller, String sourceHost) throws Exception;
    }

    public static Backend defaultBackend() {
        return new Backend() {
            public Collection<Rates> grouped(final Date from, final Date to, final boolean perServer,
                    final String caller, final String sourceHost) throws Exception {
                return RatesHome.findByDates(from, to, perServer, caller, sourceHost);
            }

            public Collection<Rates> server(final Date from, final Date to, final String server, final String caller,
                    final String sourceHost) throws Exception {
                return RatesHome.findByDates(from, to, server, caller, sourceHost);
            }
        };
    }

    public static Result search(final Criteria criteria) throws Exception {
        return search(criteria, defaultBackend());
    }

    public static Result search(final Criteria c, final Backend backend) throws Exception {
        final var format = "yyyy-MM-dd HH:mm:ss";
        final var from = new Date(Format.toTime(format, c.fromDate() + " " + c.fromTime()));
        final var to = new Date(Format.toTime(format, c.toDate() + " " + c.toTime()));
        final var fromTime = new Date(Format.toTime(format, c.fromDate() + " " + c.fromTime()));
        final var toTime = new Date(Format.toTime(format, c.fromDate() + " " + c.toTime()));
        if (to.before(from) || toTime.before(fromTime)) {
            throw new Exception("Please select a correct date and time range!");
        }
        final var caller = "*".equals(c.caller()) ? "All" : c.caller();
        final var sourceHost = "*".equals(c.sourceHost()) ? "All" : c.sourceHost();
        if (!c.perTransferServer()) {
            return new Result("rates", caller, sourceHost, null,
                    backend.grouped(from, to, false, c.caller(), c.sourceHost()));
        }
        if ("All".equals(c.transferServerName())) {
            return new Result("ratesPerTransferServer", caller, sourceHost, null,
                    backend.grouped(from, to, true, c.caller(), c.sourceHost()));
        }
        return new Result("ratesPerFileSystem", caller, sourceHost, c.transferServerName(),
                backend.server(from, to, c.transferServerName(), c.caller(), c.sourceHost()));
    }
}

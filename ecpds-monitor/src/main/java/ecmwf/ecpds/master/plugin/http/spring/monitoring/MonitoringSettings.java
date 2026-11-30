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
package ecmwf.ecpds.master.plugin.http.spring.monitoring;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.function.Function;

/** Per-session Monitor filters, retaining the legacy form's defaults and update semantics. */
public final class MonitoringSettings implements Serializable {
    private static final long serialVersionUID = 1L;
    private String refreshPeriod = "60";
    private String status = "";
    private String type = "";
    private String network = "";
    private String application = "";
    private List<String> statusList;
    private List<String> typesList;
    private List<String> networksList;

    public void update(final Function<String, String> parameter) {
        var value = parameter.apply("refreshPeriod");
        if (value != null) {
            refreshPeriod = value;
        }
        value = parameter.apply("status");
        if (value != null) {
            status = value;
            statusList = split(value);
        }
        value = parameter.apply("type");
        if (value != null) {
            type = value;
            typesList = split(value);
        }
        value = parameter.apply("network");
        if (value != null) {
            network = value;
            networksList = split(value);
        }
        value = parameter.apply("application");
        if (value != null) {
            application = value;
        }
    }

    private static List<String> split(final String value) {
        return value.isEmpty() ? List.of() : Arrays.asList(value.split("\\|"));
    }

    public String getRefreshPeriod() {
        return refreshPeriod;
    }

    public String getStatus() {
        return status;
    }

    public String getType() {
        return type;
    }

    public String getNetwork() {
        return network;
    }

    public String getApplication() {
        return application;
    }

    public List<String> getStatusList() {
        return statusList;
    }

    public List<String> getTypesList() {
        return typesList;
    }

    public List<String> getNetworksList() {
        return networksList;
    }

    public Date getUpdated() {
        return new Date();
    }
}

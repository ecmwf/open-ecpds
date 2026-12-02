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

package ecmwf.ecpds.master.plugin.http.spring;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.ui.Model;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Common data used by the Monitor's landing pages. */
public final class MonitorPageData {
    private static final Logger LOG = LogManager.getLogger(MonitorPageData.class);

    private MonitorPageData() {
    }

    public static void journal(final Model model, final User user) {
        try {
            final var status = MasterManager.getMI()
                    .getOperationalEventJournalStatus(Util.getECpdsSessionFromObject(user), false);
            model.addAttribute("journalStatus", status);
            model.addAttribute("journalEnabled", status.enabled());
            model.addAttribute("journalDanger", status.danger());
            model.addAttribute("journalAttention", status.attention());
            model.addAttribute("journalHadPersistenceFailures", status.hasUnacknowledgedPersistenceFailures());
        } catch (final Exception e) {
            LOG.warn("Cannot retrieve operational event journal runtime status", e);
            model.addAttribute("journalUnavailable", true);
        }
    }

    static void systemMessages(final Model model) {
        try {
            final var active = new ArrayList<ecmwf.common.database.SystemMessage>();
            final var now = System.currentTimeMillis();
            for (final var message : MasterManager.getDB().getSystemMessages()) {
                if (message.isActiveAt(now)) {
                    active.add(message);
                }
            }
            model.addAttribute("activeSystemMessages", active);
        } catch (final Exception e) {
            model.addAttribute("activeSystemMessages", List.of());
        }
    }

    static void admin(final Model model) {
        try {
            model.addAttribute("certStatus", MasterManager.getMI().getOverallCertStatus());
        } catch (final Exception e) {
            model.addAttribute("certStatus", "UNKNOWN");
        }
        try {
            model.addAttribute("criticalPasswordNotSet", !MasterManager.getDB().hasCriticalActionPassword());
        } catch (final Exception e) {
            model.addAttribute("criticalPasswordNotSet", false);
        }
        try {
            model.addAttribute("hasUnreviewedFeedback", MasterManager.getMI().hasUnreviewedFeedback());
        } catch (final Exception e) {
            model.addAttribute("hasUnreviewedFeedback", false);
        }
        try {
            model.addAttribute("hasBadTransfers", MasterManager.hasBadDataTransfers());
        } catch (final Exception e) {
            model.addAttribute("hasBadTransfers", false);
        }
        try {
            model.addAttribute("originLocationNotResolved", MasterManager.getMI().getLiveTransferOrigin() == null);
        } catch (final Exception e) {
            model.addAttribute("originLocationNotResolved", false);
        }
    }
}

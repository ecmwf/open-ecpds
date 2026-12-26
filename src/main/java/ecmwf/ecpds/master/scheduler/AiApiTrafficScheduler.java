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

package ecmwf.ecpds.master.scheduler;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.AiApiTraffic;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.ecaccess.MBeanScheduler;
import ecmwf.common.technical.Cnf;

/**
 * Writes to the database, once a minute, the calls that the web users made with their personal access tokens (AI
 * clients and the REST API). The counts are added to the hour they belong to, so that several Masters can write to the
 * same hour.
 */
public final class AiApiTrafficScheduler extends MBeanScheduler {
    private static final Logger _log = LogManager.getLogger("ecmwf.ecpds.master.MasterServer");
    private final Supplier<ECpdsBase> database;
    private final Supplier<List<AiApiTraffic>> source;
    private final Consumer<AiApiTraffic> giveBack;

    /**
     * Instantiates a new scheduler.
     *
     * @param name
     *            the name
     * @param database
     *            the database
     * @param source
     *            takes the calls recorded since the last flush
     * @param giveBack
     *            puts back an entry that could not be written
     */
    public AiApiTrafficScheduler(final String name, final Supplier<ECpdsBase> database,
            final Supplier<List<AiApiTraffic>> source, final Consumer<AiApiTraffic> giveBack) {
        super(name);
        this.database = database;
        this.source = source;
        this.giveBack = giveBack;
        setDelay(Cnf.durationAt("Scheduler", "aiApiTrafficScheduler", Timer.ONE_MINUTE));
        setJammedTimeout(Cnf.durationAt("Scheduler", "aiApiTrafficSchedulerJammedTimeout", 5 * Timer.ONE_MINUTE));
    }

    /**
     * Writes the calls recorded so far. It is also called when the Master stops.
     */
    public void flush() {
        final var base = database.get();
        for (final var traffic : source.get()) {
            try {
                base.upsertAiApiTraffic(traffic);
            } catch (final DataBaseException e) {
                giveBack.accept(traffic);
                _log.warn("AiApiTrafficScheduler: failed to write the traffic of user={} time={}", traffic.getUser(),
                        traffic.getTime(), e);
            }
        }
    }

    @Override
    public int nextStep() {
        flush();
        return NEXT_STEP_DELAY;
    }
}

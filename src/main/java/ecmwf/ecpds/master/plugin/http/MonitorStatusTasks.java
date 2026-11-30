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
package ecmwf.ecpds.master.plugin.http;

import javax.management.timer.Timer;

import ecmwf.common.ecaccess.MBeanScheduler;

/** Stops both status tasks and confirms their work has ended before replacement. */
public final class MonitorStatusTasks {
    private MonitorStatusTasks() {
    }

    public static void stop(final MBeanScheduler... tasks) throws Exception {
        Exception failure = null;
        for (final var task : tasks) {
            if (task == null)
                continue;
            try {
                task.shutdown();
            } catch (final RuntimeException e) {
                if (failure == null)
                    failure = e;
                else
                    failure.addSuppressed(e);
            }
        }
        for (final var task : tasks) {
            if (task == null)
                continue;
            try {
                task.join(30 * Timer.ONE_SECOND);
                if (task.isAlive())
                    throw new IllegalStateException("Monitor status task did not stop");
            } catch (final Exception e) {
                if (e instanceof InterruptedException)
                    Thread.currentThread().interrupt();
                if (failure == null)
                    failure = e;
                else
                    failure.addSuppressed(e);
            }
        }
        if (failure != null)
            throw failure;
    }
}

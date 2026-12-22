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

package ecmwf.common.mbean;

/**
 * Management interface of the on-demand profiler: time-limited CPU, allocation, wall-clock or lock profiling of the
 * running JVM, with the reports kept in a dedicated directory. Only available when the profiler is enabled.
 */
public interface ProfilerControlMBean {
    /**
     * Starts a profiling run with the default sampling interval of the event. The run stops by itself after the given
     * duration and writes its report.
     *
     * @param event
     *            cpu, alloc, wall or lock
     * @param seconds
     *            the duration, between 5 seconds and the configured maximum
     *
     * @return what was started, with the name of the report that will be written
     */
    String start(String event, int seconds);

    /**
     * Starts a profiling run with a given sampling interval.
     *
     * @param event
     *            cpu, alloc, wall or lock
     * @param seconds
     *            the duration, between 5 seconds and the configured maximum
     * @param interval
     *            a time (for example 10ms) for cpu, wall and lock, a size (for example 4m) for alloc
     *
     * @return what was started, with the name of the report that will be written
     */
    String startWithInterval(String event, int seconds, String interval);

    /**
     * Stops the current run before its end and writes its report.
     *
     * @return the name of the report, or a message if nothing is running
     */
    String stop();

    /**
     * Tells if a run is in progress.
     *
     * @return true if a run is in progress
     */
    boolean isRunning();

    /**
     * Describes the current run, or the last one.
     *
     * @return the status
     */
    String getStatus();

    /**
     * Gets the version of the profiler.
     *
     * @return the version
     */
    String getVersion();

    /**
     * Gets the directory where the reports are written.
     *
     * @return the directory
     */
    String getReportDirectory();

    /**
     * Lists the reports, newest first.
     *
     * @return the report names
     */
    String[] listReports();

    /**
     * Gets the text summary of a report: the most expensive methods or the most allocating classes, and the most
     * frequent call stacks. The flame graph itself is the .html file of the same name in the report directory.
     *
     * @param report
     *            a name returned by listReports
     *
     * @return the summary
     */
    String getSummary(String report);
}

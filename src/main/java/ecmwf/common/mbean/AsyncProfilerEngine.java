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

import one.profiler.AsyncProfiler;

/**
 * The async-profiler behind {@link ProfilerControl}. Kept in its own class so that nothing refers to the profiler
 * library unless the profiler is enabled and its jar is on the class path.
 */
final class AsyncProfilerEngine implements ProfilerControl.Engine {
    private final AsyncProfiler profiler = AsyncProfiler.getInstance();

    @Override
    public String execute(final String command) throws Exception {
        return profiler.execute(command);
    }

    @Override
    public String version() {
        return profiler.getVersion();
    }

    @Override
    public long samples() {
        return profiler.getSamples();
    }

    @Override
    public String flat(final int max) {
        return profiler.dumpFlat(max);
    }

    @Override
    public String traces(final int max) {
        return profiler.dumpTraces(max);
    }
}

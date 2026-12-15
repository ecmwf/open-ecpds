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

package ecmwf.common.ssh;

/**
 * Decides how a read stream moves forward when a client asks for data further in the file.
 */
public final class SeekPolicy {
    /** Forward seeks longer than this (in bytes) reopen the stream instead of reading the skipped bytes. */
    private static final long REOPEN_DISTANCE = 4L * 1024 * 1024;

    private SeekPolicy() {
    }

    /**
     * Checks if a forward seek of the given distance should reopen the stream at the new offset, which is faster than
     * reading and discarding all the bytes in between (a client reading the end of a large file for instance).
     *
     * @param distance
     *            the number of bytes to skip
     *
     * @return true, if the stream should be reopened at the new offset
     */
    public static boolean reopen(final long distance) {
        return distance > REOPEN_DISTANCE;
    }
}

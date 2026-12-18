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

package ecmwf.ecpds.mover;

import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_FILTER_INPUT_STREAM;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_GET_HANDLER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_INITIAL_INPUT_FILTER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_AVISO_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_RETRIEVAL_CHUNK_CONNECTIONS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_RETRIEVAL_CHUNK_MINIMUM_FILE_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_RETRIEVAL_CHUNK_PATTERN;
import static ecmwf.common.ectrans.ECtransOptions.HOST_RETRIEVAL_CHUNK_SIZE;

import java.util.Set;

import ecmwf.common.database.DataFile;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.StreamManagerImp;

/**
 * Describes how a file is retrieved by chunks (see the retrieval.chunk* options of the host). The plan only exists if
 * every condition for retrieving the file by chunks is met, otherwise the file is retrieved in one piece.
 *
 * @param chunkSize
 *            the size of the chunks
 * @param connections
 *            the number of chunks retrieved in parallel
 */
public record ChunkPlan(long chunkSize, int connections) {
    /** The modules able to retrieve a range of a file. */
    private static final Set<String> RANGE_MODULES = Set.of("sftp", "http", "ecauth");

    /**
     * Gets the plan for the file.
     *
     * @param setup
     *            the setup of the host
     * @param module
     *            the name of the transfer module
     * @param name
     *            the name of the file on the source
     * @param size
     *            the size of the file on the source
     * @param posn
     *            the position from which the file is retrieved
     * @param dataFile
     *            the data file
     *
     * @return the plan, or null if the file must be retrieved in one piece
     */
    public static ChunkPlan of(final ECtransSetup setup, final String module, final String name, final long size,
            final long posn, final DataFile dataFile) {
        final var configured = setup.getByteSize(HOST_RETRIEVAL_CHUNK_SIZE);
        if (configured == null || configured.size() <= 0 || posn != 0 || size <= 0 || dataFile.getDeleteOriginal()
                || !RANGE_MODULES.contains(module) || setup.getBoolean(HOST_ECTRANS_GET_HANDLER)
                || StreamManagerImp.isFiltered(setup.getString(HOST_ECTRANS_INITIAL_INPUT_FILTER))
                || StreamManagerImp.isFiltered(setup.getString(HOST_ECTRANS_FILTER_INPUT_STREAM))
                || setup.getBoolean(ECtransOptions.HOST_ECAUTH_USEMGET) && "ecauth".equals(module)
                || "http".equals(module)
                        && (setup.getBoolean(HOST_HTTP_GRIB_INDEX_MODE) || setup.getBoolean(HOST_HTTP_AVISO_MODE))
                || !setup.matches(HOST_RETRIEVAL_CHUNK_PATTERN, name)) {
            return null;
        }
        var chunk = Math.max(configured.size(), Cnf.at("ChunkedRetrieval", "minimumChunkSize", 1024L * 1024L));
        // Never more than a reasonable number of chunks for one file!
        final var maximumChunks = Cnf.at("ChunkedRetrieval", "maximumChunks", 10_000L);
        if ((size + chunk - 1) / chunk > maximumChunks) {
            chunk = (size + maximumChunks - 1) / maximumChunks;
        }
        final var minimum = setup.getByteSize(HOST_RETRIEVAL_CHUNK_MINIMUM_FILE_SIZE);
        final var minimumSize = minimum == null || minimum.size() <= 0 ? 2 * chunk : minimum.size();
        if (size < minimumSize || size <= chunk) {
            return null;
        }
        final var connections = Math.max(1, Math.min(setup.getInteger(HOST_RETRIEVAL_CHUNK_CONNECTIONS),
                Cnf.at("ChunkedRetrieval", "maximumConnections", 16)));
        return new ChunkPlan(chunk, connections);
    }
}

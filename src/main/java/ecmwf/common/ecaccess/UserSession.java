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

package ecmwf.common.ecaccess;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;
import java.io.Serializable;
import java.util.List;

import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.ProxyEvent;

/**
 * The Class UserSession.
 */
public abstract class UserSession {
    public record DownloadRange(long offset, long length) implements Serializable {
    }

    @FunctionalInterface
    public interface DownloadOpener {
        List<ProxySocket> open(List<DownloadRange> ranges, boolean storedOnly) throws EccmdException, IOException;
    }

    /** File metadata and its request-scoped download operation. */
    public record DownloadFile(FileListElement element, DownloadOpener opener) {
    }

    public DownloadFile prepareDownload(final String source) throws EccmdException, IOException {
        throw new IOException("Prepared downloads are not supported by this data service");
    }

    public static String gribIndexName(final String name) {
        return name != null && name.matches("(?i).+\\.(grib|grib1|grib2|grb|grb1|grb2)")
                ? name.replaceFirst("(?i)\\.(grib|grib1|grib2|grb|grb1|grb2)$", ".index") : null;
    }

    protected FileListElement[] gribIndexCandidates(final String directory) throws EccmdException, IOException {
        return getFileList(directory);
    }

    public final String findGribIndexSource(final String directory, final String alias)
            throws EccmdException, IOException {
        String source = null;
        for (final var entry : gribIndexCandidates(directory)) {
            if (alias.equals(entry.getName())) {
                return null;
            }
            if (!entry.isDirectory() && alias.equals(gribIndexName(entry.getName()))) {
                if (source != null) {
                    return null;
                }
                source = entry.getName();
            }
        }
        if (source != null) {
            prepareDownload(directory + "/" + source);
        }
        return source;
    }

    /** Authorizes a retained immutable generation without resolving the mutable ordinary file. */
    public void checkGribSnapshotPermission(final String source,
            final ecmwf.common.database.GribSnapshotStore.Generation generation) throws EccmdException, IOException {
        throw new EccmdException("Permission denied for GRIB snapshot");
    }

    public void cancelDownloads(final List<ProxySocket> proxies) throws EccmdException, IOException {
        for (final var proxy : proxies) {
            proxy.close();
        }
    }

    public void recordDownloadEvent(final ProxySocket proxy, final ProxyEvent event, final boolean success)
            throws EccmdException, IOException {
        throw new IOException("Download event recording is not supported by this data service");
    }

    /** The _user. */
    private final String _user;

    /** The _token. */
    private final String _token;

    /**
     * Instantiates a new user session.
     *
     * @param user
     *            the user
     * @param token
     *            the token
     */
    public UserSession(final String user, final String token) {
        _user = user;
        _token = token;
    }

    /**
     * Gets the user.
     *
     * @return the user
     */
    public String getUser() {
        return _user;
    }

    /**
     * Gets the token.
     *
     * @return the token
     */
    public String getToken() {
        return _token;
    }

    /**
     * Gets the default group.
     *
     * @return the default group
     */
    public String getDefaultGroup() {
        return "ecaccess";
    }

    /**
     * Gets the default domain.
     *
     * @return the default domain
     */
    public String getDefaultDomain() {
        return null;
    }

    /**
     * Gets the welcome.
     *
     * @return the welcome
     */
    public String getWelcome() {
        return null;
    }

    /**
     * Sets the client agent string for this session (e.g. HTTP User-Agent, SSH client version, FTP CLNT name). Default
     * implementation is a no-op; overridden by data-portal sessions.
     *
     * @param clientAgent
     *            the client agent string
     */
    public void setClientAgent(final String clientAgent) {
        // no-op by default
    }

    /**
     * Gets the portal service mode for this session. Returns "standard-login" by default; overridden by data-portal
     * sessions.
     *
     * @return the portal service ("standard-login", "open-access", or "self-service")
     */
    public String getPortalService() {
        return "standard-login";
    }

    /**
     * Gets the setup.
     *
     * @return the setup
     */
    public ECtransSetup getECtransSetup() {
        return null;
    }

    /**
     * Gets the incoming profile this session was admitted with. Returns null by default; overridden by data-portal
     * sessions so callers do not need to ask the Master for the profile a second time.
     *
     * @return the incoming profile, or null
     */
    public ecmwf.ecpds.master.IncomingProfile getIncomingProfile() {
        return null;
    }

    /**
     * Checks if the user has been granted the named permission for any path. Returns false by default; overridden by
     * implementations that have a permission model (e.g. data-portal sessions).
     *
     * @param permission
     *            the operation name (e.g. "put", "delete")
     *
     * @return true if the permission is granted
     */
    public boolean hasPermission(final String permission) {
        return false;
    }

    /**
     * Checks whether file metadata may be returned for a resolved portal path.
     */
    public void checkFileMetadataPermission(final String path, final FileListElement element) throws EccmdException {
        throw new EccmdException("Permission denied for file metadata");
    }

    /**
     * Chmod.
     *
     * @param mode
     *            the mode
     * @param path
     *            the path
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void chmod(final int mode, final String path) throws EccmdException, IOException {
        throw new EccmdException("chmod: operation not supported");
    }

    /**
     * Gets the file size.
     *
     * @param source
     *            the source
     *
     * @return the file size
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long getFileSize(String source) throws EccmdException, IOException;

    /**
     * Delete file.
     *
     * @param source
     *            the source
     * @param force
     *            the force
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void deleteFile(final String source, final boolean force) throws EccmdException, IOException {
        throw new EccmdException("del: operation not supported");
    }

    /**
     * Gets the file list.
     *
     * @param path
     *            the path
     *
     * @return the file list
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract FileListElement[] getFileList(String path) throws EccmdException, IOException;

    /**
     * Gets the file list.
     *
     * @param path
     *            the path
     * @param options
     *            the options
     *
     * @return the file list
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract FileListElement[] getFileList(String path, String options) throws EccmdException, IOException;

    /**
     * Searches the files of a destination by the metadata of their data files.
     *
     * @param path
     *            the path of the destination
     * @param rules
     *            the rules, e.g. "meta.stream=oper meta.step&gt;=24"
     * @param fromTime
     *            the start of the period, in milliseconds
     * @param toTime
     *            the end of the period, in milliseconds
     * @param limit
     *            the maximum number of files
     *
     * @return the files found, with their path relative to the root of the destination
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             if the search is not available or not valid
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public FileListElement[] search(final String path, final String rules, final long fromTime, final long toTime,
            final int limit) throws EccmdException, IOException {
        throw new EccmdException("Search is not supported by this service");
    }

    /**
     * Gets the file list element.
     *
     * @param path
     *            the path
     *
     * @return the file list element
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract FileListElement getFileListElement(String path) throws EccmdException, IOException;

    /**
     * Gets the file last modified.
     *
     * @param source
     *            the source
     *
     * @return the file last modified
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long getFileLastModified(String source) throws EccmdException, IOException;

    /**
     * Mkdir.
     *
     * @param dir
     *            the dir
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void mkdir(final String dir) throws EccmdException, IOException {
        throw new EccmdException("mkdir: operation not supported");
    }

    /**
     * Rmdir.
     *
     * @param dir
     *            the dir
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void rmdir(final String dir) throws EccmdException, IOException {
        throw new EccmdException("rmdir: operation not supported");
    }

    /**
     * Move file.
     *
     * @param source
     *            the source
     * @param target
     *            the target
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void moveFile(final String source, final String target) throws EccmdException, IOException {
        throw new EccmdException("mv: operation not supported");
    }

    /**
     * Copy file.
     *
     * @param source
     *            the source
     * @param target
     *            the target
     * @param erase
     *            the erase
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void copyFile(final String source, final String target, final boolean erase)
            throws EccmdException, IOException {
        throw new EccmdException("cp: operation not supported");
    }

    /**
     * Gets the temp file.
     *
     * @return the temp file
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     */
    public String getTempFile() throws IOException, EccmdException {
        throw new EccmdException("mktmp: operation not supported");
    }

    /**
     * Gets the proxy socket input.
     *
     * @param source
     *            the source
     * @param offset
     *            the offset
     *
     * @return the proxy socket input
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract ProxySocket getProxySocketInput(String source, long offset) throws EccmdException, IOException;

    /**
     * Gets the proxy socket input.
     *
     * @param source
     *            the source
     * @param offset
     *            the offset
     * @param length
     *            the length
     *
     * @return the proxy socket input
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract ProxySocket getProxySocketInput(String source, long offset, long length)
            throws EccmdException, IOException;

    /** Open retained bytes only; version-pinned HTTP retrieval must not refetch an unversioned original. */
    public ProxySocket getStoredProxySocketInput(final String source, final long offset, final long length)
            throws EccmdException, IOException {
        throw new IOException("Stored-only retrieval is not supported by this session");
    }

    /**
     * Gets the proxy socket output.
     *
     * @param target
     *            the target
     * @param offset
     *            the offset
     * @param umask
     *            the umask
     *
     * @return the proxy socket output
     *
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract ProxySocket getProxySocketOutput(String target, long offset, int umask)
            throws EccmdException, IOException;

    /**
     * Obtain an upload socket for a producer with an explicit completion boundary. Sessions may prepare a direct upload
     * before allocating a legacy relay ticket.
     */
    public ProxySocket getPreparedProxySocketOutput(final String target, final long offset, final int umask)
            throws EccmdException, IOException {
        return getProxySocketOutput(target, offset, umask);
    }

    /**
     * Check.
     *
     * @param proxy
     *            the proxy
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     * @throws ecmwf.common.ecaccess.EccmdException
     *             the eccmd exception
     */
    public abstract void check(ProxySocket proxy) throws IOException, EccmdException;

    /**
     * Adds bytes sent to the client for this session.
     *
     * @param n
     *            the number of bytes
     */
    public void addBytesOut(final long n) {
    }

    /**
     * Adds bytes received from the client for this session.
     *
     * @param n
     *            the number of bytes
     */
    public void addBytesIn(final long n) {
    }

    /**
     * Signals that a download stream has started for this session.
     */
    public void startStreamOut() {
    }

    /**
     * Signals that a download stream has ended for this session.
     */
    public void endStreamOut() {
    }

    /**
     * Signals that an upload stream has started for this session.
     */
    public void startStreamIn() {
    }

    /**
     * Signals that an upload stream has ended for this session.
     */
    public void endStreamIn() {
    }

    /**
     * Close.
     *
     * @param remove
     *            the remove
     */
    public void close(final boolean remove) {
    }
}

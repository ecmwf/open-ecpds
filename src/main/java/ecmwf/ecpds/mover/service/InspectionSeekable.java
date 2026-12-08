// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;

interface InspectionSeekable {
    long length();

    long fetched();

    void seek(long position) throws IOException;

    void attach(Process process) throws IOException;

    void detach(Process process);
}

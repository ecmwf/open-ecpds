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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.view.RedirectView;

/**
 * Redirect without putting a session identifier in the URL.
 */
public final class MonitorRedirectView extends RedirectView {
    public MonitorRedirectView(final String url, final boolean contextRelative) {
        super(url, contextRelative);
        setExposeModelAttributes(false);
    }

    @Override
    protected void sendRedirect(final HttpServletRequest request, final HttpServletResponse response,
            final String targetUrl, final boolean http10Compatible) throws IOException {
        response.sendRedirect(targetUrl);
    }
}

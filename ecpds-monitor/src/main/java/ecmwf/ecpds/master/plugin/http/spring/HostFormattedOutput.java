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

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

final class HostFormattedOutput {
    private static final Safelist TAGS = Safelist.none().addTags("a", "font", "p").addAttributes("a", "href")
            .addAttributes("font", "color");

    private HostFormattedOutput() {
    }

    static String render(final String html, final String contextPath) {
        if (html == null)
            return "";
        final var clean = Jsoup.clean(html, "", TAGS, new Document.OutputSettings().prettyPrint(false));
        final var document = Jsoup.parseBodyFragment(clean);
        document.outputSettings().prettyPrint(false);
        for (final var link : document.select("a[href]")) {
            final var href = link.attr("href");
            if (href.startsWith("/do/"))
                link.attr("href", contextPath + href);
            else if (!href.matches("(?i)^(https?|ftp)://.*"))
                link.removeAttr("href");
        }
        return document.body().html();
    }
}

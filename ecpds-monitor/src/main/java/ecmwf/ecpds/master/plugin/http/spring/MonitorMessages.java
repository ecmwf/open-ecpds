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

import java.util.List;
import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.web.util.HtmlUtils;

/**
 * Message keys and arguments for the Jakarta Monitor's views.
 */
public final class MonitorMessages {
    public static final String ERRORS = MonitorMessages.class.getName() + ".errors";

    private MonitorMessages() {
    }

    public static List<DefaultMessageSourceResolvable> error(final String key, final Object... arguments) {
        return List.of(new DefaultMessageSourceResolvable(new String[] { key }, arguments));
    }

    public static String renderErrors(final List<? extends MessageSourceResolvable> errors, final MessageSource source,
            final Locale locale) {
        if (errors == null || errors.isEmpty()) {
            return "";
        }
        final var result = new StringBuilder(source.getMessage("errors.header", null, "", locale));
        for (final var error : errors) {
            final var arguments = error.getArguments();
            final var escaped = arguments == null ? null : arguments.clone();
            if (escaped != null) {
                for (var i = 0; i < escaped.length; i++) {
                    if (escaped[i] instanceof String value) {
                        escaped[i] = HtmlUtils.htmlEscape(value);
                    }
                }
            }
            result.append(source.getMessage(
                    new DefaultMessageSourceResolvable(error.getCodes(), escaped, error.getDefaultMessage()), locale));
        }
        return result.append(source.getMessage("errors.footer", null, "", locale)).toString();
    }
}

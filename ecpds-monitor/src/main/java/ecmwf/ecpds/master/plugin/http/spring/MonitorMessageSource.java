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

import java.text.MessageFormat;
import java.util.Locale;

import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * Preserves the existing resource bundle's literal apostrophes in formatted messages.
 */
public final class MonitorMessageSource extends ResourceBundleMessageSource {
    @Override
    protected MessageFormat resolveCode(final String code, final Locale locale) {
        final var pattern = resolveCodeWithoutArguments(code, locale);
        return pattern == null ? null : new MessageFormat(pattern.replace("'", "''"), locale);
    }
}

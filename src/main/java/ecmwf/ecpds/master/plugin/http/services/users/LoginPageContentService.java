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

package ecmwf.ecpds.master.plugin.http.services.users;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.function.Function;

import ecmwf.common.text.LoginPageContent;
import ecmwf.ecpds.master.DataBaseInterface;

/** Framework-independent processing of the public login content editor. */
public final class LoginPageContentService {
    private LoginPageContentService() {
    }

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public record Result(LoginPageContent.Configuration config, String error, String success, String preview) {
    }

    public static String previewPage(final String content) {
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"UTF-8\">" + """
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Login content preview</title>
                <script>
                (function(){
                  var source=parent.document.documentElement;
                  function syncTheme(){
                    document.documentElement.setAttribute('data-bs-theme',
                      source.getAttribute('data-bs-theme')==='dark'?'dark':'light');
                  }
                  syncTheme();
                  new MutationObserver(syncTheme).observe(source,
                    {attributes:true,attributeFilter:['data-bs-theme']});
                }());
                </script>
                <link rel="stylesheet" href="/bootstrap/css/bootstrap.min.css">
                <style>body{padding:1rem;background:var(--bs-body-bg);color:var(--bs-body-color)}</style>
                </head><body>
                """ + content + "</body></html>";
    }

    public static Result process(final Database database, final boolean post, final String token,
            final Function<String, String> parameter, final Function<String, String[]> parameters) {
        var config = LoginPageContent.defaults();
        try {
            final var db = database.get();
            config = LoginPageContent.parse(db.getMonitorConfigGroup(LoginPageContent.GROUP).get(LoginPageContent.KEY));
            if (post) {
                final var submitted = parameter.apply("csrf");
                if (submitted == null || submitted.length() > 128 || !MessageDigest
                        .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                    throw new IllegalArgumentException("The form expired; reload before saving.");
                }
                final var texts = parameters.apply("phrase");
                if (texts != null && texts.length > 50) {
                    throw new IllegalArgumentException("Provide at most 50 messages");
                }
                final var messages = new ArrayList<LoginPageContent.Message>();
                for (var i = 0; texts != null && i < texts.length; i++) {
                    messages.add(new LoginPageContent.Message(texts[i].trim(), value(parameters, "article", i),
                            value(parameters, "label", i), value(parameters, "audience", i),
                            Boolean.parseBoolean(value(parameters, "visible", i)),
                            Boolean.parseBoolean(optionalValue(parameters, "markdown", i))));
                }
                config = new LoginPageContent.Configuration("true".equals(parameter.apply("enabled")), messages);
                LoginPageContent.validate(config);
                final var operation = parameter.apply("op");
                if ("preview".equals(operation)) {
                    final var audience = parameter.apply("previewAudience");
                    if (!"monitor".equals(audience) && !"portal".equals(audience)) {
                        throw new IllegalArgumentException("Choose Monitor or Data Portal for preview");
                    }
                    return new Result(config, null, null, LoginPageContent.render(config, audience));
                }
                if (!"save".equals(operation)) {
                    throw new IllegalArgumentException("Unknown operation");
                }
                db.setMonitorConfigValue(LoginPageContent.GROUP, LoginPageContent.KEY,
                        LoginPageContent.serialize(config));
                return new Result(config, null, "Login page content saved.", null);
            }
        } catch (final Exception e) {
            return new Result(config, e.getMessage(), null, null);
        }
        return new Result(config, null, null, null);
    }

    private static String value(final Function<String, String[]> parameters, final String name, final int index) {
        final var values = parameters.apply(name);
        if (values == null || index >= values.length) {
            throw new IllegalArgumentException("Incomplete message row");
        }
        return values[index].trim();
    }

    private static String optionalValue(final Function<String, String[]> parameters, final String name,
            final int index) {
        final var values = parameters.apply(name);
        return values == null || index >= values.length ? "false" : values[index];
    }
}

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
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.math.BigDecimal;
import java.util.function.Function;
import java.util.function.Supplier;

import ecmwf.common.database.Feedback;

/** Shared processing for Monitor feedback submissions. */
public final class FeedbackService {
    @FunctionalInterface
    public interface Store {
        boolean insert(Feedback feedback) throws Exception;
    }

    @FunctionalInterface
    public interface Invalidator {
        void invalidate() throws Exception;
    }

    private FeedbackService() {
    }

    public static String submit(final Function<String, String> parameter, final Supplier<String> userId,
            final Store store, final Invalidator invalidate) {
        try {
            final var ratingStr = parameter.apply("rating");
            final var anonymous = "true".equals(parameter.apply("anonymous"));
            final var rating = ratingStr != null ? Integer.parseInt(ratingStr.trim()) : 0;
            if (rating < 1 || rating > 5) {
                return "{\"ok\":false,\"error\":\"Invalid rating\"}";
            }
            final var feedback = new Feedback();
            feedback.setTime(new BigDecimal(System.currentTimeMillis()));
            feedback.setRating(rating);
            feedback.setComment(trim(parameter.apply("comment")));
            feedback.setUsage(trim(parameter.apply("usage")));
            feedback.setComponent(trim(parameter.apply("component")));
            feedback.setOneThing(trim(parameter.apply("oneThing")));
            final var recommend = parameter.apply("recommend");
            if ("yes".equals(recommend)) {
                feedback.setRecommend(Boolean.TRUE);
            } else if ("no".equals(recommend)) {
                feedback.setRecommend(Boolean.FALSE);
            }
            feedback.setQuoteOk("true".equals(parameter.apply("quoteOk")));
            if (!anonymous) {
                feedback.setWebUserId(userId.get());
                feedback.setContact(trim(parameter.apply("contact")));
            }
            final var ok = store.insert(feedback);
            if (ok) {
                try {
                    invalidate.invalidate();
                } catch (final Exception ignored) {
                }
            }
            return ok ? "{\"ok\":true}" : "{\"ok\":false,\"error\":\"Failed to save\"}";
        } catch (final NumberFormatException e) {
            return "{\"ok\":false,\"error\":\"Invalid input\"}";
        } catch (final Exception e) {
            return "{\"ok\":false,\"error\":\"Server error\"}";
        }
    }

    private static String trim(final String value) {
        if (value == null) {
            return null;
        }
        final var trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

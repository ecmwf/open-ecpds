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
package ecmwf.ecpds.master.plugin.http.spring.monitoring;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.Constants;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.DataTransferComparator;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStatusHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MonitoringImageRenderer;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class ProductChartController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        Destination destination(String name) throws ECMWFException;

        Collection<Pair> products() throws ECMWFException;

        Collection<DataTransfer> transfers(Destination destination, String product, String time, Date date)
                throws ECMWFException;

        BufferedImage image(List<DataTransfer> transfers, String product, boolean transfer) throws ECMWFException;
    }

    @Autowired
    public ProductChartController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String name) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(name);
            }

            public Collection<Pair> products() throws ECMWFException {
                return ProductStatusHome.findAllProductNameTimePairs();
            }

            public Collection<DataTransfer> transfers(final Destination destination, final String product,
                    final String time, final Date date) throws ECMWFException {
                return destination.getDataTransfersByProductAndTimeOnDate(product, time, date);
            }

            public BufferedImage image(final List<DataTransfer> transfers, final String product, final boolean transfer)
                    throws ECMWFException {
                return new MonitoringImageRenderer().getImage(transfers, product, transfer);
            }
        });
    }

    ProductChartController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @RequestMapping({ "/monitoring/arrival/{destination}", "/monitoring/transfer/{destination}" })
    public ModelAndView firstProduct(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException {
        final var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (result != MonitorAuthorization.Result.ALLOWED) {
            return denial(result);
        }
        backend.destination(name);
        final var pairs = backend.products();
        if (pairs.isEmpty()) {
            throw new ECMWFException("No MetaData 'tag' where to redirect");
        }
        final var pair = pairs.iterator().next();
        final var prefix = request.getPathInfo().startsWith("/monitoring/transfer/") ? "transfer" : "arrival";
        final var target = "/do/monitoring/" + prefix + "/" + segment(name) + "/"
                + segment(String.valueOf(pair.getName())) + "/" + segment(String.valueOf(pair.getValue()));
        return new ModelAndView(new MonitorRedirectView(target, true));
    }

    @RequestMapping({ "/monitoring/arrival/{destination}/{product}/{time}",
            "/monitoring/transfer/{destination}/{product}/{time}" })
    public ModelAndView chart(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name, @PathVariable("product") final String product,
            @PathVariable("time") final String time) throws ECMWFException, IOException {
        var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (result != MonitorAuthorization.Result.ALLOWED) {
            return denial(result);
        }
        final var transfer = request.getPathInfo().startsWith("/monitoring/transfer/");
        final var image = "image".equals(request.getParameter("mode"));
        if (image) {
            result = MonitorAuthorization.check(request, response,
                    "/monitoring/" + (transfer ? "transfer" : "arrival") + "/getimage");
            if (result != MonitorAuthorization.Result.ALLOWED) {
                return denial(result);
            }
        }
        final var destination = backend.destination(name);
        var date = request.getParameter("date");
        if (date == null || date.isEmpty() || "All".equals(date)) {
            date = new SimpleDateFormat(Constants.ISO_FORMAT).format(new Date());
        }
        request.getSession().setAttribute(Constants.LAST_PRODUCT_SESSION_KEY, product);
        request.getSession().setAttribute(Constants.LAST_TIME_SESSION_KEY, time);
        final var products = backend.products();
        final var transfers = new ArrayList<>(backend.transfers(destination, product, time, Constants.getDate(date)));
        transfers.sort(new DataTransferComparator("scheduledDate", true));
        if (image) {
            response.setContentType("image/png");
            ImageIO.write(backend.image(transfers, product, transfer), "png", response.getOutputStream());
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var authorized = !transfer
                || BadTransfersController.destinationAuthorized(messages, request, user, destination);
        final var view = new ModelAndView("monitoring/product-chart");
        view.addObject("title",
                (transfer ? "Transfer" : "Arrival") + " Chart for " + name + ": " + time + "-" + product);
        view.addObject("chartTransfer", transfer);
        view.addObject("destination", destination);
        view.addObject("destinationAuthorized", authorized);
        view.addObject("product", product);
        view.addObject("time", time);
        view.addObject("products", products);
        view.addObject("times", Constants.TIMES);
        view.addObject("selectedDate", date);
        view.addObject("dateOptions", Constants.getDateOptions());
        if (authorized) {
            view.addObject("hasTransfers", !transfers.isEmpty());
            view.addObject("chartJson", JSON.writeValueAsString(rows(transfers, transfer)));
        }
        return view;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case ALLOWED, UNAUTHORIZED -> null;
        };
    }

    private static String segment(final String value) {
        return UriUtils.encodePathSegment(value, StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    private interface Checked<T> {
        T get() throws Exception;
    }

    private static <T> T safe(final Checked<T> getter, final T fallback) {
        try {
            final var value = getter.get();
            return value == null ? fallback : value;
        } catch (final Exception e) {
            return fallback;
        }
    }

    private static long millis(final Checked<Date> getter) {
        return safe(() -> {
            final var date = getter.get();
            return date == null ? 0L : date.getTime();
        }, 0L);
    }

    private static List<Map<String, Object>> rows(final List<DataTransfer> transfers, final boolean transfer) {
        final List<Map<String, Object>> rows = new ArrayList<>(transfers.size());
        for (final var item : transfers) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", transfer ? safe(item::getId, "") : String.valueOf(item.getDataFileId()));
            row.put("target", safe(item::getTarget, ""));
            row.put("status", Math.max(0, safe(transfer ? item::getTransferStatus : item::getArrivalStatus, 0)));
            if (transfer) {
                row.put("fmtStatus", safe(item::getFormattedStatus, "unknown"));
            }
            row.put("earliest", millis(transfer ? item::getTransferEarliestTime : item::getArrivalEarliestTime));
            row.put("latest", millis(transfer ? item::getTransferLatestTime : item::getArrivalLatestTime));
            row.put("targetT", millis(transfer ? item::getTransferTargetTime : item::getArrivalTargetTime));
            row.put("predicted", millis(transfer ? item::getTransferPredictedTime : item::getArrivalPredictedTime));
            row.put(transfer ? "finish" : "arrived",
                    millis(transfer ? item::getFinishTime : () -> item.getDataFile().getArrivedTime()));
            row.put("scheduled", millis(item::getScheduledTime));
            row.put("ts", safe(() -> item.getDataFile().getTimeStep(), 0L));
            rows.add(row);
        }
        return rows;
    }
}

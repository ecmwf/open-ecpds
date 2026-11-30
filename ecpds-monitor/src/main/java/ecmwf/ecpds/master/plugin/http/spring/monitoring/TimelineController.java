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

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.Constants;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.DataTransferComparator;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MonitoringImageRenderer;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class TimelineController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        Destination destination(String name) throws ECMWFException;

        Collection<DataTransfer> transfers(Destination destination, Date date) throws ECMWFException;

        BufferedImage image(List<DataTransfer> transfers, int step) throws ECMWFException;
    }

    @Autowired
    public TimelineController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String name) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(name);
            }

            public Collection<DataTransfer> transfers(final Destination destination, final Date date)
                    throws ECMWFException {
                return destination.getDataTransfersIncludingRetriesOnTransmissionDate(date);
            }

            public BufferedImage image(final List<DataTransfer> transfers, final int step) throws ECMWFException {
                return new MonitoringImageRenderer().getTimelineImage(transfers, step, Constants.TIMELINE_STEP_WIDTH);
            }
        });
    }

    TimelineController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @RequestMapping("/monitoring/timeline/{destination}")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException, IOException {
        var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        var denial = denial(result);
        if (result != MonitorAuthorization.Result.ALLOWED) {
            return denial;
        }
        final var image = "image".equals(request.getParameter("mode"));
        if (image) {
            result = MonitorAuthorization.check(request, response, "/monitoring/timeline/getimage");
            denial = denial(result);
            if (result != MonitorAuthorization.Result.ALLOWED) {
                return denial;
            }
        }
        var date = request.getParameter("date");
        if (date == null || date.isEmpty() || "All".equals(date)) {
            date = new SimpleDateFormat(Constants.ISO_FORMAT).format(new Date());
        }
        final var destination = backend.destination(name);
        final var transfers = new ArrayList<>(backend.transfers(destination, Constants.getDate(date)));
        transfers.sort(new DataTransferComparator("startDate", true));
        if (image) {
            final int step;
            try {
                step = Integer.parseInt(request.getParameter("step"));
            } catch (final NumberFormatException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid timeline step.");
                return null;
            }
            if (step < 1 || step > transfers.size() / Constants.TIMELINE_STEP_WIDTH + 1) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid timeline step.");
                return null;
            }
            response.setContentType("image/png");
            ImageIO.write(backend.image(transfers, step), "png", response.getOutputStream());
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var authorized = BadTransfersController.destinationAuthorized(messages, request, user, destination);
        final var view = new ModelAndView("monitoring/timeline");
        view.addObject("title", "Transfer Timeline for " + destination.getName());
        view.addObject("destination", destination);
        view.addObject("destinationAuthorized", authorized);
        view.addObject("selectedDate", date);
        view.addObject("dateOptions", Constants.getDateOptions());
        view.addObject("transferBase", messages.getMessage("datatransfer.basepath", null, "", request.getLocale()));
        if (authorized) {
            view.addObject("timelineJson", JSON.writeValueAsString(rows(transfers)));
            view.addObject("hasTransfers", !transfers.isEmpty());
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

    private static List<Map<String, Object>> rows(final List<DataTransfer> transfers) {
        final List<Map<String, Object>> rows = new ArrayList<>(transfers.size());
        for (final var transfer : transfers) {
            final var target = text(transfer.getTarget());
            var label = target;
            try {
                final var file = transfer.getDataFile();
                label = file.getMetaTime() + "-" + file.getMetaStream() + "-" + file.getMetaType();
            } catch (final Exception ignored) {
            }
            final var start = transfer.getStartTime();
            final var finish = transfer.getFinishTime();
            final var scheduled = transfer.getScheduledTime();
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", text(transfer.getId()));
            row.put("label", label);
            row.put("target", target);
            row.put("start", start != null ? start.getTime() : scheduled != null ? scheduled.getTime() : -1);
            row.put("end", finish != null ? finish.getTime() : -1);
            row.put("inProg", finish == null && start != null);
            row.put("status", text(transfer.getStatusCode()));
            row.put("tries", transfer.getRequeueCount() + 1);
            row.put("priority", transfer.getPriority());
            row.put("host", text(transfer.getHostName()));
            row.put("size", transfer.getSize());
            rows.add(row);
        }
        return rows;
    }

    private static String text(final String value) {
        return value == null ? "" : value;
    }
}

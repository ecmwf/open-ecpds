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

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.datafile.DataFileHome;
import ecmwf.ecpds.master.plugin.http.home.datafile.MetaDataHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.DataFile;
import ecmwf.ecpds.master.plugin.http.model.datafile.MetaData;

@Controller
public class DataFileListController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<MetaData> names() throws ECMWFException;

        Collection<MetaData> values(String name) throws ECMWFException;

        Collection<DataFile> files(String name, String value, String search, Date date, DataBaseCursor cursor)
                throws ECMWFException;
    }

    @Autowired
    public DataFileListController() {
        this(new Backend() {
            public Collection<MetaData> names() throws ECMWFException {
                return MetaDataHome.findAllMetaDataNames();
            }

            public Collection<MetaData> values(final String name) throws ECMWFException {
                return MetaDataHome.findByAttributeName(name);
            }

            public Collection<DataFile> files(final String name, final String value, final String search,
                    final Date date, final DataBaseCursor cursor) throws ECMWFException {
                return DataFileHome.findByMetaDataAndDate(name, value, search, date, cursor);
            }
        });
    }

    DataFileListController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/datafile")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var format = new SimpleDateFormat("yyyy-MM-dd");
        final var today = format.format(new Date());
        var date = value(request, "date", () -> today);
        try {
            format.parse(date);
        } catch (final java.text.ParseException e) {
            date = today;
            request.getSession().setAttribute("date", date);
        }
        final var names = metadataNames();
        final var oldName = request.getSession().getAttribute("metaDataName");
        final var name = value(request, "metaDataName", () -> firstName(names));
        final var values = metadataValues(name);
        final var selectedValue = name.equals(oldName) ? value(request, "metaDataValue", () -> firstValue(values))
                : firstValue(values);
        request.getSession().setAttribute("metaDataValue", selectedValue);
        final var dates = new ArrayList<String>();
        final var calendar = Calendar.getInstance();
        for (var i = 0; i < 9; i++) {
            dates.add(format.format(calendar.getTime()));
            calendar.add(Calendar.DATE, -1);
        }
        final var view = new ModelAndView("datafile/datafile-list");
        view.addObject("title", "Data Files");
        view.addObject("selectedDate", date);
        view.addObject("dateOptions", dates);
        view.addObject("selectedMetaDataName", name);
        view.addObject("selectedMetaDataValue", selectedValue);
        view.addObject("metaDataNameOptions", names);
        view.addObject("metaDataValueOptions", values);
        return view;
    }

    @GetMapping("/datafile/datafile/list")
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var draw = integer(request.getParameter("draw"), 1);
        final var name = value(request, "metaDataName", () -> "");
        final var selected = value(request, "metaDataValue", () -> "");
        final var search = like(value(request, "datafileSearch", () -> ""));
        final var format = new SimpleDateFormat("yyyy-MM-dd");
        Date date;
        try {
            date = format.parse(value(request, "date", () -> ""));
        } catch (final java.text.ParseException e) {
            date = new Date();
        }
        final var start = Math.max(0, Math.min(integer(request.getParameter("start"), 0), Integer.MAX_VALUE - 250));
        final var length = Math.max(1, Math.min(integer(request.getParameter("length"), 25), 250));
        final var column = integer(request.getParameter("order[0][column]"), 1);
        final var sort = column >= 0 && column < 4 ? column : 1;
        final var order = "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2";
        final var cursor = new DataBaseCursor(String.valueOf(sort), order, start, start + length);
        final var files = backend.files(name, selected, search, date, cursor);
        final var result = JSON.createObjectNode();
        result.put("draw", draw);
        final var size = Util.getCollectionSizeFrom(files);
        result.put("recordsTotal", size);
        result.put("recordsFiltered", size);
        final var rows = result.putArray("data");
        for (final var file : files) {
            final var row = rows.addArray();
            final var id = UriUtils.encodePathSegment(file.getId(), StandardCharsets.UTF_8);
            final var original = HtmlUtils.htmlEscape(file.getOriginal() == null ? "" : file.getOriginal());
            final var formattedSize = Format.formatSize(file.getSize());
            row.add("<a href=\"" + HtmlUtils.htmlEscape(request.getContextPath()) + "/do/datafile/datafile/" + id
                    + "\" class=\"text-decoration-none text-break\" title=\"Size: "
                    + HtmlUtils.htmlEscape(formattedSize) + "\">" + original + "</a>");
            row.add(file.getProductTime() == null ? ""
                    : Format.formatTime("HH:mm:ss", file.getProductTime().getTime()));
            row.add(formattedSize);
            row.add(String.valueOf(file.getTimeStep()));
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private Collection<MetaData> metadataNames() {
        try {
            return backend.names();
        } catch (final Exception e) {
            return List.of();
        }
    }

    private Collection<MetaData> metadataValues(final String name) {
        try {
            return name.isEmpty() ? List.of() : backend.values(name);
        } catch (final Exception e) {
            return List.of();
        }
    }

    private static String value(final HttpServletRequest request, final String key, final Supplier<String> fallback) {
        final var parameter = request.getParameter(key);
        final var stored = request.getSession().getAttribute(key);
        final var selected = parameter == null ? (stored instanceof String ? (String) stored : null) : parameter.trim();
        final var result = selected == null || selected.isEmpty() ? fallback.get() : selected;
        request.getSession().setAttribute(key, result);
        return result;
    }

    private static String firstName(final Collection<MetaData> values) {
        return values.isEmpty() ? "" : values.iterator().next().getName();
    }

    private static String firstValue(final Collection<MetaData> values) {
        return values.isEmpty() ? "" : values.iterator().next().getValue();
    }

    private static int integer(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static String like(final String input) {
        if (input.isBlank())
            return "";
        var result = input.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        result = result.replace("*", "%").replace("?", "_");
        return result.contains("%") || result.contains("_") ? result : "%" + result + "%";
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}

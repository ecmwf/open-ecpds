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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.TreeSet;
import java.util.function.BiConsumer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.ECMWFActionFormException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.DestinationComparator;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.MonitoringRequest;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.ProductStatusComparator;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStatusHome;
import ecmwf.ecpds.master.plugin.http.home.monitoring.ProductStepStatusHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.monitoring.ProductStatus;
import ecmwf.ecpds.master.plugin.http.model.monitoring.ProductStepStatus;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.services.monitoring.ProductSummaryMessages;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class ProductSummaryController {
    interface Backend {
        Collection<Destination> destinations() throws ECMWFException;

        Collection<ProductStatus> products() throws ECMWFException;

        ProductStatus product(String product, String time) throws ECMWFException;

        Collection<ProductStepStatus> steps(String product, String time) throws ECMWFException;

        Collection<ProductStepStatus> history(String product, String time, long step, String type)
                throws ECMWFException;

        Object snapshot(String page, MonitoringSettings settings) throws ECMWFException;

        void messages(BiConsumer<String, Object> output, String product, String time,
                Collection<ProductStepStatus> steps, String type, Collection<String> cycles);
    }

    private final Backend backend;

    @Autowired
    public ProductSummaryController() {
        this(new Backend() {
            public Collection<Destination> destinations() throws ECMWFException {
                return DestinationHome.findAll();
            }

            public Collection<ProductStatus> products() throws ECMWFException {
                return ProductStatusHome.findFromMemory().values();
            }

            public ProductStatus product(final String product, final String time) throws ECMWFException {
                return ProductStatusHome.findByProduct(product, time);
            }

            public Collection<ProductStepStatus> steps(final String product, final String time) throws ECMWFException {
                return ProductStepStatusHome.findAll(product, time);
            }

            public Collection<ProductStepStatus> history(final String product, final String time, final long step,
                    final String type) throws ECMWFException {
                return ProductStepStatusHome.findHistory(product, time, step, type, -1);
            }

            public Object snapshot(final String page, final MonitoringSettings settings) throws ECMWFException {
                return new MonitoringRequest(page, settings.getNetworksList(), settings.getTypesList(),
                        settings.getStatusList(), settings.getApplication());
            }

            public void messages(final BiConsumer<String, Object> output, final String product, final String time,
                    final Collection<ProductStepStatus> steps, final String type, final Collection<String> cycles) {
                ProductSummaryMessages.populate(output, product, time, steps, type, cycles);
            }
        });
    }

    ProductSummaryController(final Backend backend) {
        this.backend = backend;
    }

    @RequestMapping({ "/monitoring/summary", "/monitoring/summary/", "/monitoring/summary/{product}",
            "/monitoring/summary/{product}/{time}", "/monitoring/summary/{product}/{time}/{step}/{type}" })
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable(value = "product", required = false) final String product,
            @PathVariable(value = "time", required = false) final String time,
            @PathVariable(value = "step", required = false) final String stepText,
            @PathVariable(value = "type", required = false) final String type) throws ECMWFException {
        final var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (result != MonitorAuthorization.Result.ALLOWED) {
            return switch (result) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case ALLOWED, UNAUTHORIZED -> null;
            };
        }
        final var settings = MonitoringOverviewController.settings(request);
        final var destinations = new ArrayList<>(backend.destinations());
        destinations.sort(new DestinationComparator("name", true));
        final var knownProducts = new ArrayList<>(backend.products());
        final var products = new ArrayList<>(knownProducts);
        products.sort(new ProductStatusComparator());
        final List<ProductStepStatus> steps = new ArrayList<>();
        final TreeSet<String> cycles = new TreeSet<>();
        Long step = null;
        if (product == null) {
            for (final var status : knownProducts) {
                steps.addAll(backend.steps(status.getProduct(), status.getTime()));
            }
        } else if (time == null) {
            for (final var status : products) {
                if (product.equals(status.getProduct()))
                    cycles.add(status.getTime());
            }
            for (final var cycle : cycles)
                steps.addAll(backend.steps(product, cycle));
        } else if (stepText == null) {
            steps.addAll(backend.steps(product, time));
        } else {
            try {
                step = Long.parseLong(stepText);
            } catch (final NumberFormatException e) {
                throw new ECMWFActionFormException("'step' has to be a number", e);
            }
            steps.addAll(backend.history(product, time, step, type));
        }
        final ProductStatus status;
        final String label;
        if (product == null) {
            status = products.isEmpty() ? null : MonitoringRequest.mergeProductStatuses("All Products", products);
            label = "All Products";
        } else if (time == null) {
            final var matches = products.stream().filter(p -> product.equals(p.getProduct())).toList();
            status = matches.isEmpty() ? null : MonitoringRequest.mergeProductStatuses(product, matches);
            label = product;
        } else {
            status = backend.product(product, time);
            label = time + "-" + product;
        }
        final var view = new ModelAndView("monitoring/product-summary");
        view.addObject("title", label);
        view.addObject("destinations", destinations);
        if (!destinations.isEmpty())
            view.addObject("firstDestination", destinations.get(0));
        view.addObject("productStatus", status);
        view.addObject("productNameAndTime", label);
        view.addObject("productName", product);
        view.addObject("products", products);
        view.addObject("monSesForm", settings);
        view.addObject("reqData", backend.snapshot(request.getParameter("page"), settings));
        view.addObject("stepsPerColumn", step != null ? steps.size() : steps.size() / 2 + 1);
        view.addObject("nearestToScheduleIndex", MonitoringRequest.getNearestToScheduleIndex(products));
        view.addObject("productStepStatii", steps);
        view.addObject("allProducts", product == null);
        if (product != null && time == null)
            view.addObject("productTimes", cycles);
        if (step != null) {
            view.addObject("step", step);
            view.addObject("type", type);
        }
        view.addObject("updated", new Date());
        backend.messages(view::addObject, product, time == null ? "" : time, steps, type,
                product != null && time == null ? cycles : null);
        return view;
    }
}

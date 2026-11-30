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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Supplier;

import javax.management.timer.Timer;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.technical.Cnf;
import ecmwf.common.ecaccess.MBeanScheduler;
import ecmwf.ecpds.master.plugin.http.HandlerReceiver;
import ecmwf.ecpds.master.plugin.http.MonitorContextOwnership;
import ecmwf.ecpds.master.plugin.http.MonitorStatusTasks;
import ecmwf.ecpds.master.plugin.http.dao.monitoring.DestinationProductStatusResetterTask;
import ecmwf.ecpds.master.plugin.http.dao.monitoring.MonitoringEventHandler;
import ecmwf.ecpds.master.plugin.http.dao.monitoring.MonitoringStatusCalculatorTask;
import ecmwf.ecpds.master.plugin.http.services.config.ConfigService;

/** Lifecycle for a standalone Jakarta Monitor replacing, not running beside, the legacy Monitor. */
public final class MonitorContextLifecycle implements ServletContextListener {
    private static final Logger LOG = LogManager.getLogger(MonitorContextLifecycle.class);
    private final Path home;
    private final Services services;
    private final boolean exclusive;
    private AutoCloseable monitoring;
    private MonitorContextOwnership.Lease ownership;

    interface Services {
        void initialize(Path home) throws Exception;

        AutoCloseable startMonitoring() throws Exception;
    }

    public MonitorContextLifecycle(final Path home, final HandlerReceiver receiver) {
        this(home, productionServices(Objects.requireNonNull(receiver)), true);
    }

    MonitorContextLifecycle(final Path home, final Services services) {
        this(home, services, false);
    }

    MonitorContextLifecycle(final Path home, final Services services, final boolean exclusive) {
        this.home = Objects.requireNonNull(home).toAbsolutePath().normalize();
        this.services = Objects.requireNonNull(services);
        this.exclusive = exclusive;
    }

    @Override
    public synchronized void contextInitialized(final ServletContextEvent event) {
        if (monitoring != null)
            throw new IllegalStateException("Jakarta Monitor is already initialized");
        if (exclusive)
            ownership = MonitorContextOwnership.acquire();
        try {
            services.initialize(home);
            monitoring = Objects.requireNonNull(services.startMonitoring());
        } catch (final Exception e) {
            releaseAfterFailedStart(e);
            throw new IllegalStateException("Could not initialize the Jakarta Monitor", e);
        } catch (final Error e) {
            releaseAfterFailedStart(e);
            throw e;
        }
    }

    private void releaseAfterFailedStart(final Throwable failure) {
        if (ownership != null && failure.getSuppressed().length == 0) {
            ownership.close();
            ownership = null;
        }
    }

    @Override
    public synchronized void contextDestroyed(final ServletContextEvent event) {
        if (monitoring != null) {
            try {
                monitoring.close();
                if (ownership != null) {
                    ownership.close();
                    ownership = null;
                }
            } catch (final Exception e) {
                LOG.error("Could not stop the Monitor status tasks", e);
            } finally {
                monitoring = null;
            }
        }
    }

    private static Services productionServices(final HandlerReceiver receiver) {
        return new Services() {
            public void initialize(final Path home) throws Exception {
                if (!Files.isDirectory(home.resolve("WEB-INF/config")))
                    throw new IllegalArgumentException("Monitor configuration directory is missing");
                ConfigService.init(home.toString(), "/WEB-INF/config/");
            }

            public AutoCloseable startMonitoring() {
                if (!Cnf.at("MonitorPlugin", "statusCalculator", false))
                    return () -> {
                    };
                return MonitorContextLifecycle.startMonitoring(receiver,
                        () -> new MonitoringStatusCalculatorTask("StatusCalculator"),
                        () -> new DestinationProductStatusResetterTask("DestinationProductStatusResetter"),
                        Cnf.at("MonitorPlugin", "statusCalculatorTimeout", 15) * Timer.ONE_MINUTE,
                        Cnf.at("MonitorPlugin", "destinationProductStatusResetterTimeout", 15) * Timer.ONE_MINUTE);
            }
        };
    }

    static AutoCloseable startMonitoring(final HandlerReceiver receiver, final Supplier<MBeanScheduler> statusFactory,
            final Supplier<MBeanScheduler> destinationFactory, final long statusTimeout,
            final long destinationTimeout) {
        final var status = statusFactory.get();
        MBeanScheduler destination = null;
        var registrationAttempted = false;
        try {
            destination = destinationFactory.get();
            status.setJammedTimeout(statusTimeout);
            status.start();
            destination.setJammedTimeout(destinationTimeout);
            destination.start();
            final var handler = new MonitoringEventHandler();
            registrationAttempted = true;
            receiver.registerEventHandler(handler);
        } catch (final RuntimeException | Error e) {
            try {
                try {
                    if (registrationAttempted)
                        receiver.registerEventHandler(null);
                } finally {
                    MonitorStatusTasks.stop(status, destination);
                }
            } catch (final Throwable cleanup) {
                e.addSuppressed(cleanup == e ? new IllegalStateException("Status task cleanup failed") : cleanup);
            }
            throw e;
        }
        final var resetter = destination;
        return () -> {
            try {
                receiver.registerEventHandler(null);
            } finally {
                MonitorStatusTasks.stop(status, resetter);
            }
        };
    }

}

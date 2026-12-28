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

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

import ecmwf.ecpds.master.plugin.http.spring.admin.MonitoringColorsController;
import ecmwf.ecpds.master.plugin.http.spring.admin.OperationalEventRoutingController;
import ecmwf.ecpds.master.plugin.http.spring.admin.LoginPageContentController;
import ecmwf.ecpds.master.plugin.http.spring.admin.OriginLocationController;
import ecmwf.ecpds.master.plugin.http.spring.admin.ProductMessagesController;
import ecmwf.ecpds.master.plugin.http.spring.admin.ProductDescriptionsController;
import ecmwf.ecpds.master.plugin.http.spring.admin.SystemMessagesController;
import ecmwf.ecpds.master.plugin.http.spring.admin.StoragePoliciesController;
import ecmwf.ecpds.master.plugin.http.spring.admin.MetaFieldsController;
import ecmwf.ecpds.master.plugin.http.spring.admin.UploadController;
import ecmwf.ecpds.master.plugin.http.spring.admin.FilterController;
import ecmwf.ecpds.master.plugin.http.spring.admin.CriticalPasswordController;
import ecmwf.ecpds.master.plugin.http.spring.admin.AdminFeedbackController;
import ecmwf.ecpds.master.plugin.http.spring.admin.PurgeController;
import ecmwf.ecpds.master.plugin.http.spring.admin.AllBadTransfersController;
import ecmwf.ecpds.master.plugin.http.spring.admin.NetworkWeatherController;
import ecmwf.ecpds.master.plugin.http.spring.admin.SchedulerTrafficController;
import ecmwf.ecpds.master.plugin.http.spring.admin.CertificatesController;
import ecmwf.ecpds.master.plugin.http.spring.login.InteractiveLoginController;
import ecmwf.ecpds.master.plugin.http.spring.login.LoginController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.GlobeKeepAliveController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.GlobeController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.MonitoringOverviewController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.BadTransfersController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.BadTransferOperationsController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.DestinationBadgeController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.TimelineController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.ProductChartController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.ProductSummaryController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.DelayNotificationController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.SystemTopologyController;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.WeatherController;

/**
 * Explicit configuration for the opt-in Jakarta Monitor.
 */
@Configuration
@EnableWebMvc
@Import({ MonitoringColorsController.class, GlobeKeepAliveController.class, InteractiveLoginController.class,
        LoginController.class, MonitorErrorController.class, StartController.class, OperationsController.class,
        AssistantEmbedController.class, PersonalTokensController.class, MobilePairingController.class,
        MyAccessController.class, AdminController.class,
        NavigationController.class, WeatherController.class, MqttActivityController.class,
        LoginPageContentController.class, SystemTopologyController.class, SchedulerTrafficController.class,
        GlobeController.class, OriginLocationController.class, PortalTrafficController.class, AiApiTrafficController.class, DataRatesController.class,
        MoverDownloadsController.class, RetrievalRatesController.class, FeedbackController.class,
        DetailerController.class, OperationalEventJournalController.class, MonitoringOverviewController.class,
        BadTransfersController.class, BadTransferOperationsController.class, DestinationBadgeController.class,
        TimelineController.class, ProductChartController.class, ProductSummaryController.class,
        DelayNotificationController.class, ProductMessagesController.class, ProductDescriptionsController.class,
        SystemMessagesController.class, StoragePoliciesController.class, OperationalEventRoutingController.class,
        MetaFieldsController.class, UploadController.class, FilterController.class, CriticalPasswordController.class,
        AdminFeedbackController.class, PurgeController.class, AllBadTransfersController.class,
        NetworkWeatherController.class, HostMapController.class, TransferMethodController.class,
        TransferMethodEditController.class, TransferModuleController.class, HostGeoIpController.class,
        HostRecentTransfersController.class, HostListController.class, HostActionController.class,
        HostChangeLogController.class, HostOutputController.class, HostDetailController.class, HostEditController.class,
        GroupDiskUsageController.class, MoverAvailabilityController.class, MoverDiskUsageController.class,
        MoverVolumeController.class, MoverController.class, MoverEditController.class, MetadataController.class,
        DataFileListController.class, UserEventController.class, ApiEventController.class, ApiClientController.class,
        ApiClientDetailController.class, ApiClientEditController.class, IncomingHistoryController.class,
        IncomingPolicyController.class, IncomingPolicyEditController.class, CategoryController.class,
        CategoryEditController.class, ResourceController.class, ResourceEditController.class,
        WebUserDetailController.class, WebUserListController.class, WebUserEditController.class,
        HostPasswordGrantController.class, IncomingUserDetailController.class, PortalSubscribersController.class,
        IncomingUserListController.class, IncomingUserEditController.class, DestinationChangeLogController.class,
        DestinationDataUsersController.class, DestinationAliasesController.class, DestinationTrafficController.class,
        DestinationListController.class, DestinationParametersController.class, DestinationAliasGraphController.class,
        DestinationHostsStatusController.class, DestinationMainController.class, DestinationEditController.class,
        DestinationSelectionController.class, DestinationTransferListController.class,
        DestinationBasketController.class, DestinationBasketListController.class,
        DestinationBulkOperationsController.class, DestinationOperationsController.class,
        DestinationInspectionController.class, DestinationGribIndexController.class,
        DestinationPasswordRotationController.class, DestinationAssociationsController.class,
        DestinationDeleteController.class, DestinationNotesController.class, DestinationMetadataSaveController.class,
        DestinationMetadataController.class, DataFileDetailController.class, TransferDirectOperationsController.class,
        TransferDetailController.class, TransferProgressController.class, TransferHistoryListController.class,
        TransferHistoryPageController.class, TransferHistoryRowsController.class, TransferHistoryDetailController.class,
        TransferListPageController.class, TransferListRowsController.class, TransferDeleteController.class,
        TransferGroupController.class, TransferGroupEditController.class })
public class MonitorWebConfiguration {
    @Bean
    public CertificatesController certificatesController() {
        return new CertificatesController();
    }

    @Bean
    public MonitorMessageSource messageSource() {
        final var messages = new MonitorMessageSource();
        messages.setBasename("ecmwf.ecpds.master.plugin.http.resources");
        messages.setDefaultEncoding("UTF-8");
        return messages;
    }

    @Bean
    public InternalResourceViewResolver monitorViews() {
        return new InternalResourceViewResolver("/WEB-INF/jsp/", ".jsp");
    }
}

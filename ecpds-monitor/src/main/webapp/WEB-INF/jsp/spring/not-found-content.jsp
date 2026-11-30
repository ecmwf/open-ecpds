<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>

<div class="alert alert-warning d-flex align-items-start gap-2 mt-3" role="alert">
  <i class="bi bi-question-circle-fill flex-shrink-0 mt-1" style="font-size:1.1rem;"></i>
  <div data-ecpds-error-message>Page not found<c:choose><c:when test="${not empty errorRequestUri}">: <code><c:out value="${errorRequestUri}"/></code></c:when><c:otherwise>.</c:otherwise></c:choose></div>
</div>

<p class="text-muted mt-3 mb-2" style="font-size:0.9rem;">
  <i class="bi bi-compass me-1"></i>Here are the sections available to you:
</p>

<div class="row g-3">
  <nav:authorized basePathKey="datafile.basepath" paths="/">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
      <div class="home-section-card">
        <div class="home-section-hdr" style="background:#e8f4fd;">
          <a href="<c:out value='${pageContext.request.contextPath}'/>/do/datafile" class="home-section-hdr-link"><i class="bi bi-database text-primary"></i> Data Storage</a>
        </div>
        <ul class="home-menu">
          <nav:authorizedLink basePathKey="datafile.basepath" href="" wrappingTags="li"><i class="bi bi-file-earmark-text"></i>Data Files</nav:authorizedLink>
          <nav:authorizedLink basePathKey="metadata.basepath" href="" wrappingTags="li"><i class="bi bi-tags"></i>Meta Data</nav:authorizedLink>
          <nav:authorizedLink basePathKey="transfergroup.basepath" href="" wrappingTags="li"><i class="bi bi-collection"></i>Transfer Groups</nav:authorizedLink>
          <nav:authorizedLink basePathKey="transferserver.basepath" href="" wrappingTags="li"><i class="bi bi-server"></i>Data Movers</nav:authorizedLink>
          <nav:authorizedLink basePathKey="retrievalmonitoring.basepath" href="" wrappingTags="li"><i class="bi bi-speedometer2"></i>Retrieval Rates</nav:authorizedLink>
          <nav:authorizedLink basePathKey="moverdownloads.basepath" href="" wrappingTags="li"><i class="bi bi-grid-3x3"></i>Download Activity</nav:authorizedLink>
          <nav:authorizedLink basePathKey="datarates.basepath" href="" wrappingTags="li"><i class="bi bi-bar-chart-line"></i>Data Rates</nav:authorizedLink>
          <nav:authorizedLink basePathKey="portaltraffic.basepath" href="" wrappingTags="li"><i class="bi bi-graph-up-arrow"></i>Portal Traffic</nav:authorizedLink>
        </ul>
      </div>
    </div>
  </nav:authorized>

  <nav:authorized basePathKey="datatransfer.basepath" paths="/">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
      <div class="home-section-card">
        <div class="home-section-hdr" style="background:#e9f7ef;">
          <a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer" class="home-section-hdr-link"><i class="bi bi-send"></i> Transmission</a>
        </div>
        <ul class="home-menu">
          <nav:authorizedLink basePathKey="datatransfer.basepath" href="" wrappingTags="li"><i class="bi bi-arrow-left-right"></i>Data Transfers</nav:authorizedLink>
          <nav:authorizedLink basePathKey="destination.basepath" href="?destinationType=-1" wrappingTags="li"><i class="bi bi-geo-alt"></i>Destinations</nav:authorizedLink>
          <nav:authorized basePathKey="transferhistory.basepath" paths="/">
            <nav:authorizedLink basePathKey="destination.basepath" href="?destinationType=-2" wrappingTags="li"><i class="bi bi-broadcast"></i>Dissemination</nav:authorizedLink>
            <nav:authorizedLink basePathKey="destination.basepath" href="?destinationType=-3" wrappingTags="li"><i class="bi bi-cloud-download"></i>Acquisition</nav:authorizedLink>
          </nav:authorized>
          <nav:authorizedLink basePathKey="host.basepath" href="" wrappingTags="li"><i class="bi bi-pc-display"></i>Transfer Hosts</nav:authorizedLink>
          <nav:authorizedLink basePathKey="transferhistory.basepath" href="" wrappingTags="li"><i class="bi bi-clock-history"></i>Transfer History</nav:authorizedLink>
          <nav:authorizedLink basePathKey="method.basepath" href="" wrappingTags="li"><i class="bi bi-diagram-3"></i>Transfer Methods</nav:authorizedLink>
          <nav:authorizedLink basePathKey="module.basepath" href="" wrappingTags="li"><i class="bi bi-puzzle"></i>Transfer Modules</nav:authorizedLink>
        </ul>
      </div>
    </div>
  </nav:authorized>

  <nav:authorized basePathKey="user.basepath" paths="/">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
      <div class="home-section-card">
        <div class="home-section-hdr" style="background:#fff8e6;">
          <a href="<c:out value='${pageContext.request.contextPath}'/>/do/user" class="home-section-hdr-link"><i class="bi bi-shield-lock text-warning"></i> Access Control</a>
        </div>
        <ul class="home-menu">
          <nav:authorizedLink basePathKey="user.basepath" href="" wrappingTags="li"><i class="bi bi-people"></i>Web Users</nav:authorizedLink>
          <nav:authorizedLink basePathKey="category.basepath" href="" wrappingTags="li"><i class="bi bi-folder"></i>Web Categories</nav:authorizedLink>
          <nav:authorizedLink basePathKey="resource.basepath" href="" wrappingTags="li"><i class="bi bi-files"></i>Web Resources</nav:authorizedLink>
          <nav:authorizedLink basePathKey="event.basepath" href="" wrappingTags="li"><i class="bi bi-journal-text"></i>Web Events Log</nav:authorizedLink>
          <nav:authorizedLink basePathKey="incoming.basepath" href="" wrappingTags="li"><i class="bi bi-person-badge"></i>Data Users</nav:authorizedLink>
          <nav:authorizedLink basePathKey="policy.basepath" href="" wrappingTags="li"><i class="bi bi-shield-check"></i>Data Policies</nav:authorizedLink>
          <nav:authorizedLink basePathKey="history.basepath" href="" wrappingTags="li"><i class="bi bi-list-ul"></i>Data Events Log</nav:authorizedLink>
        </ul>
      </div>
    </div>
  </nav:authorized>

  <nav:authorized basePathKey="admin.basepath" paths="/">
    <div class="col-xl-4 col-md-6 d-flex flex-column">
      <div class="home-section-card">
        <div class="home-section-hdr" style="background:#f3f4f6;">
          <a href="<c:out value='${pageContext.request.contextPath}'/>/do/admin" class="home-section-hdr-link"><i class="bi bi-gear text-secondary"></i> Admin Tasks</a>
        </div>
        <ul class="home-menu">
          <nav:authorizedLink basePathKey="admin.basepath" href="/filter" wrappingTags="li"><i class="bi bi-file-zip"></i>Compress Files</nav:authorizedLink>
          <nav:authorizedLink basePathKey="admin.basepath" href="/requeue" wrappingTags="li"><i class="bi bi-hourglass-split"></i>Outstanding Transfers</nav:authorizedLink>
          <nav:authorizedLink basePathKey="admin.basepath" href="/schedulertraffic" wrappingTags="li"><i class="bi bi-arrow-left-right"></i>Scheduler Traffic</nav:authorizedLink>
          <nav:authorizedLink basePathKey="admin.basepath" href="/upload" wrappingTags="li"><i class="bi bi-upload"></i>Upload Files</nav:authorizedLink>
          <nav:authorizedLink basePathKey="admin.feedback.basepath" href="" wrappingTags="li"><i class="bi bi-chat-left-text"></i>User Feedback</nav:authorizedLink>
        </ul>
      </div>
    </div>
  </nav:authorized>

  <nav:authorized basePathKey="monitoring.basepath" paths="/">
    <nav:authorized basePathKey="transferhistory.basepath" paths="/">
      <div class="col-xl-4 col-md-6 d-flex flex-column">
        <div class="home-section-card">
          <div class="home-section-hdr" style="background:#e8f7f7;">
            <a href="<c:out value='${pageContext.request.contextPath}'/>/do/operations" class="home-section-hdr-link"><i class="bi bi-eye text-info"></i> Operations</a>
          </div>
          <ul class="home-menu">
            <nav:authorizedLink basePathKey="monitoring.basepath" href="?type=9|10|11|12|13|14|15|16|17|19|21|22|24|25|26|28|29|30&status=&network=&" wrappingTags="li"><i class="bi bi-broadcast-pin"></i>Dissemination</nav:authorizedLink>
            <nav:authorizedLink basePathKey="monitoring.basepath" href="?type=0|1|2|3|4|5|6|7|8|18|20|21|22|23|27&status=&network=&" wrappingTags="li"><i class="bi bi-cloud-arrow-down"></i>Acquisition</nav:authorizedLink>
          </ul>
        </div>
      </div>
    </nav:authorized>
  </nav:authorized>
</div>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<%
    var menuDestinationBean = request.getAttribute("destination");
    pageContext.setAttribute("menuDestinationPropertyErrors",
            menuDestinationBean instanceof ecmwf.ecpds.master.plugin.http.model.transfer.Destination
            && ecmwf.ecpds.master.plugin.http.spring.DestinationListSupport.hasPropertyErrors(
                    (ecmwf.ecpds.master.plugin.http.model.transfer.Destination) menuDestinationBean));
%>
<c:if test="${not empty destination.id}">
  <c:set var="menuDestination"><nav:pathSegment value="${destination.id}" escapeXml="false"/></c:set>
  <c:set var="menuDestinationQuery"><nav:queryValue value="${destination.id}"/></c:set>
  <c:set var="menuDate" value="${not empty destinationDetailActionForm.date ? destinationDetailActionForm.date : (not empty selectedDate ? selectedDate : param.date)}"/>
  <c:set var="menuDateQuery"><nav:queryValue value="${menuDate}"/></c:set>
  <nav:authorized basePathKey="monitoring.basepath" paths="">
    <table class="spareBox2">
      <tr><th><nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}">Destination</nav:authorizedLink></th></tr>
      <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
      <nav:authorized basePathKey="destination.basepath" paths="/edit/insert_form">
        <nav:authorizedLink basePathKey="destination.basepath" href="/edit/insert_form" wrappingTags="tr,td"><i class="bi bi-plus-circle sidebar-icon"></i> Create</nav:authorizedLink>
        <nav:authorizedLink basePathKey="destination.basepath" href="/edit/update_form/${menuDestination}" wrappingTags="tr,td"><i class="bi bi-pencil sidebar-icon"></i> Edit</nav:authorizedLink>
        <nav:authorizedLink basePathKey="destination.basepath" href="/edit/delete_form/${menuDestination}" wrappingTags="tr,td"><i class="bi bi-trash sidebar-icon"></i> Delete</nav:authorizedLink>
        <nav:authorizedLink basePathKey="destination.basepath" href="/edit/insert_form?fromDestination=${menuDestinationQuery}" wrappingTags="tr,td"><i class="bi bi-copy sidebar-icon"></i> Duplicate</nav:authorizedLink>
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
      </nav:authorized>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=parameters" wrappingTags="tr,td" styleClass="d-inline-flex align-items-center gap-1"><i class="bi bi-sliders sidebar-icon"></i> Parameters<c:if test="${menuDestinationPropertyErrors}"><span class="badge bg-danger" style="font-size:0.6rem;padding:2px 4px;line-height:1;" title="Properties contain errors"><i class="bi bi-exclamation-circle-fill" aria-hidden="true"></i></span></c:if></nav:authorizedLink>
      <nav:authorized basePathKey="transferhistory.basepath" paths="/">
        <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=datausers" wrappingTags="tr,td"><i class="bi bi-person-badge sidebar-icon"></i> Data Users<span class="badge rounded-pill bg-success ms-1" style="font-size:0.6rem;padding:2px 4px;line-height:1;vertical-align:middle;" data-destination-count="dataUsersCount" hidden></span></nav:authorizedLink>
      </nav:authorized>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=traffic" wrappingTags="tr,td"><i class="bi bi-graph-up sidebar-icon"></i> Data Rates</nav:authorizedLink>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=changelog" wrappingTags="tr,td"><i class="bi bi-clock-history sidebar-icon"></i> Changes Log</nav:authorizedLink>
      <nav:authorizedLink basePathKey="monitoring.timeline.basepath" href="/${menuDestination}?date=${menuDateQuery}" wrappingTags="tr,td"><i class="bi bi-calendar3 sidebar-icon"></i> Transfer Timeline</nav:authorizedLink>
      <nav:authorizedLink basePathKey="monitoring.basepath" href="/unsuccessful/${menuDestination}" wrappingTags="tr,td"><i class="bi bi-hourglass-split sidebar-icon"></i> Outstanding<span class="badge rounded-pill bg-danger ms-1" style="font-size:0.6rem;padding:2px 4px;line-height:1;vertical-align:middle;" data-destination-count="badTransfersCount" hidden></span></nav:authorizedLink>
      <nav:authorizedLink basePathKey="transferhistory.basepath" href="?destinationName=${menuDestinationQuery}&date=${menuDateQuery}&fromDestination=true" wrappingTags="tr,td"><i class="bi bi-archive sidebar-icon"></i> Transfer History</nav:authorizedLink>
      <nav:authorizedLink basePathKey="destination.basepath" href="/metadata/${menuDestination}" wrappingTags="tr,td"><i class="bi bi-paperclip sidebar-icon"></i> Metadata</nav:authorizedLink>
      <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=aliasgraph" wrappingTags="tr,td"><i class="bi bi-diagram-3 sidebar-icon"></i> Alias Graph</nav:authorizedLink>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=aliasesfrom" wrappingTags="tr,td"><i class="bi bi-arrow-left-circle sidebar-icon"></i> Aliased From</nav:authorizedLink>
      <nav:authorizedLink basePathKey="destination.basepath" href="/${menuDestination}?mode=aliasesto" wrappingTags="tr,td"><i class="bi bi-arrow-right-circle sidebar-icon"></i> Aliases To</nav:authorizedLink>
    </table>
    <c:if test="${not empty products and destination.monitoringStatus.present}">
      <table class="spareBox2 spb-products">
        <tr><th><i class="bi bi-box-seam sidebar-icon"></i> Products</th></tr>
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
        <c:forEach var="menuProduct" items="${products}">
          <c:set var="menuProductKey" value="${menuProduct.name}@${menuProduct.value}"/>
          <c:set var="menuProductStatus" value="${destination.statusMapForProducts[menuProductKey]}"/>
          <c:if test="${menuProductStatus.present}">
            <c:set var="menuProductName"><nav:pathSegment value="${menuProduct.name}" escapeXml="false"/></c:set>
            <c:set var="menuProductTime"><nav:pathSegment value="${menuProduct.value}" escapeXml="false"/></c:set>
            <tr><td style="padding:5px 10px;">
              <nav:authorized basePathKey="transferhistory.basepath" paths="/">
                <nav:authorizedLink basePathKey="monitoring.basepath" href="/arrival/${menuDestination}/${menuProductName}/${menuProductTime}?date=${menuDateQuery}" styleClass="mon-letter mon-letter-s${menuProductStatus.arrivalStatus lt 0 ? 0 : menuProductStatus.arrivalStatus}" title="${menuProduct.value}-${menuProduct.name} Arrival (status ${menuProductStatus.arrivalStatus})">a</nav:authorizedLink>
              </nav:authorized>
              <nav:authorizedLink basePathKey="monitoring.basepath" href="/transfer/${menuDestination}/${menuProductName}/${menuProductTime}?date=${menuDateQuery}" styleClass="mon-letter mon-letter-s${menuProductStatus.transferStatus lt 0 ? 0 : menuProductStatus.transferStatus}" title="${menuProduct.value}-${menuProduct.name} Transfer (status ${menuProductStatus.transferStatus})">t</nav:authorizedLink>
            </td></tr>
          </c:if>
        </c:forEach>
      </table>
    </c:if>
    <c:if test="${not empty times and not empty product}">
      <c:set var="menuCurrentProduct"><nav:pathSegment value="${product}" escapeXml="false"/></c:set>
      <table class="spareBox2 spb-times">
        <tr><th><i class="bi bi-clock sidebar-icon"></i> Times</th></tr>
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
        <tr><td style="padding:8px 12px;"><div class="d-flex flex-wrap gap-1">
          <c:forEach var="menuTime" items="${times}">
            <c:set var="menuTimePath"><nav:pathSegment value="${menuTime}" escapeXml="false"/></c:set>
            <nav:authorizedLink basePathKey="monitoring.basepath" href="/${chartTransfer ? 'transfer' : 'arrival'}/${menuDestination}/${menuCurrentProduct}/${menuTimePath}?date=${menuDateQuery}" styleClass="badge text-decoration-none bg-secondary bg-opacity-25 text-dark border"><c:out value="${menuTime}"/></nav:authorizedLink>
          </c:forEach>
        </div></td></tr>
      </table>
    </c:if>
  </nav:authorized>
</c:if>

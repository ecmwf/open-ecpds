<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:choose>
  <c:when test="${not destinationAuthorized}">
    <div class="alert alert-danger d-flex align-items-center gap-2 mt-3" role="alert">
      <i class="bi bi-exclamation-triangle-fill"></i>
      <span>Not authorised to view destination <strong><c:out value="${destination.name}"/></strong>.</span>
    </div>
  </c:when>
  <c:otherwise>
    <jsp:include page="/WEB-INF/jsp/monitoring/timeline-date.jsp"/>
    <c:choose>
      <c:when test="${not hasTransfers}">
        <div class="alert alert-info d-flex align-items-center gap-2 mt-3" role="alert">
          <i class="bi bi-info-circle-fill"></i>
          <span>No transfer data for <strong><c:out value="${destination.name}"/></strong> / <strong><c:out value="${product}"/></strong> / <strong><c:out value="${time}"/></strong> on <strong><c:out value="${selectedDate}"/></strong>.</span>
        </div>
      </c:when>
      <c:otherwise>
        <div id="productChartData" data-transfers="<c:out value='${chartJson}'/>" data-context="<c:out value='${pageContext.request.contextPath}'/>" data-destination="<c:out value='${destination.name}'/>" data-product="<c:out value='${product}'/>" data-time="<c:out value='${time}'/>" data-date="<c:out value='${selectedDate}'/>"></div>
        <script>
        var _productChart = document.getElementById('productChartData');
        function _productHtml(value) {
          return String(value == null ? '' : value).replace(/&/g, '&amp;').replace(/</g, '&lt;')
            .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
        }
        </script>
        <c:choose>
          <c:when test="${chartTransfer}"><jsp:include page="/WEB-INF/jsp/monitoring/product-transfer-chart.jsp"/></c:when>
          <c:otherwise><jsp:include page="/WEB-INF/jsp/monitoring/product-arrival-chart.jsp"/></c:otherwise>
        </c:choose>
      </c:otherwise>
    </c:choose>
  </c:otherwise>
</c:choose>

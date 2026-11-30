<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<jsp:include page="/WEB-INF/jsp/transfer/submenu.jsp"/>
<table class="spareBox" id="mode-menu">
  <tr><th>Mode</th></tr>
  <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
  <c:choose>
    <c:when test="${selectedMode == 'productDate'}">
      <tr><td style="background-color:var(--bs-secondary-bg); padding-left:10px;"><i class="bi bi-tag"></i> Product Date</td></tr>
      <tr><td><a href="?destinationName=<monitor:queryValue value='${selectedDestinationName}'/>&amp;mode=historyDate&amp;date=<monitor:queryValue value='${selectedDate}'/><c:if test='${not empty destination}'>&amp;fromDestination=true</c:if><c:if test='${not empty param.clientId}'>&amp;clientId=<monitor:queryValue value='${param.clientId}'/></c:if><c:if test='${not empty param.search}'>&amp;search=<monitor:queryValue value='${param.search}'/></c:if>"><i class="bi bi-clock-history"></i> History Date</a></td></tr>
    </c:when>
    <c:otherwise>
      <tr><td><a href="?destinationName=<monitor:queryValue value='${selectedDestinationName}'/>&amp;mode=productDate&amp;date=<monitor:queryValue value='${selectedDate}'/><c:if test='${not empty destination}'>&amp;fromDestination=true</c:if><c:if test='${not empty param.clientId}'>&amp;clientId=<monitor:queryValue value='${param.clientId}'/></c:if><c:if test='${not empty param.search}'>&amp;search=<monitor:queryValue value='${param.search}'/></c:if>"><i class="bi bi-tag"></i> Product Date</a></td></tr>
      <tr><td style="background-color:var(--bs-secondary-bg); padding-left:10px;"><i class="bi bi-clock-history"></i> History Date</td></tr>
    </c:otherwise>
  </c:choose>
</table>
<script>
(function () {
    var menu = document.getElementById('mode-menu');
    var anchor = sessionStorage.getItem('scrollAnchor');
    if (anchor) {
        sessionStorage.removeItem('scrollAnchor');
        var target = document.getElementById(anchor);
        if (target) requestAnimationFrame(function () { target.scrollIntoView({ behavior: 'instant', block: 'nearest' }); });
    }
    menu.querySelectorAll('a').forEach(function (link) {
        link.addEventListener('click', function () { sessionStorage.setItem('scrollAnchor', 'mode-menu'); });
    });
})();
</script>

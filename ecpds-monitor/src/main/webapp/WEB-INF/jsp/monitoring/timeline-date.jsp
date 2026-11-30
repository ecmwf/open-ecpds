<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="monitor" %>
<div class="date-strip">
    <c:if test="${not empty dateOptions}">
        <div class="date-strip-pills">
            <c:forEach items="${dateOptions}" var="dateOption">
                <a class="date-pill<c:if test='${dateOption == selectedDate}'> active</c:if>" href="?date=<monitor:queryValue value='${dateOption}'/><%
                    for (var key : new String[] { "mode", "fromDestination", "destinationName", "clientId", "search" }) {
                        var value = request.getParameter(key);
                        if (value != null && !value.isEmpty()) {
                            out.print("&amp;" + key + "=" + java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8));
                        }
                    }
                %>"><c:out value="${dateOption}"/></a>
            </c:forEach>
        </div>
    </c:if>
    <c:if test="${empty dateOptions}"><span class="text-muted fst-italic small">No dates available</span></c:if>
    <span class="text-muted ms-auto" style="font-size:0.75rem; white-space:nowrap;" title="All times displayed on this page are in Coordinated Universal Time (UTC)">
        <i class="bi bi-clock"></i> All times UTC
    </span>
</div>
<jsp:include page="/WEB-INF/jsp/common/date-pill-titles.jsp"/>

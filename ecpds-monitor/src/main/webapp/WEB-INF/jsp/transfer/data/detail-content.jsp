<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:if test="${not empty destinationOperationSuccess}"><div class="alert alert-success" role="status"><c:out value="${destinationOperationSuccess}"/></div></c:if>
<c:if test="${not empty destinationOperationError}"><div class="alert alert-warning" role="alert"><c:out value="${destinationOperationError}"/></div></c:if>
<jsp:include page="/WEB-INF/jsp/transfer/data/actions.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/file-inspector.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/metrics.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/identity.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/timing.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/statistics.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/history.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/trace.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/identity-history.jsp"/>
<jsp:include page="/WEB-INF/jsp/datafile/datafile-lifecycle.jsp"/>
<jsp:include page="/WEB-INF/jsp/transfer/data/progress.jsp"/>
<c:if test="${canListTransfers}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/data" class="btn btn-outline-primary"><i class="bi bi-arrow-left me-1"></i>All Data Transfers</a></c:if>

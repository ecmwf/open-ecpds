<%@ page pageEncoding="UTF-8"%>
<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt"%>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav"%>

<c:forEach var="product" items="${reqData.productWindow}"
	varStatus="status">
	<td colspan="2" data-prod-idx="${status.index}" style="white-space: nowrap"><a
		title="Product for <fmt:formatDate value='${product.productTime}' pattern='dd MMM yyyy HH:mm'/>"
		href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value='${product.product}'/>/<nav:pathSegment value='${product.time}'/>">
			<c:out value="${product.product}"/><br> <fmt:formatDate value="${product.scheduledTime}" pattern="HH:mm" />
	</a><br><c:out value="${product.time}"/>z</td>
</c:forEach>
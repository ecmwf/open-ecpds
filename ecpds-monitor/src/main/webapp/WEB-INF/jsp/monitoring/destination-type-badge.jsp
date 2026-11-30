<%@ page trimDirectiveWhitespaces="true" %><%@ taglib uri="jakarta.tags.core" prefix="c"%>
<c:if test="${not empty destination.typeText}"><c:choose
><c:when test="${destination.typeText == 'Gold'}"
><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationType=<c:out value='${destination.type}'/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value='${destination.typeText}'/> destinations"><span class="dest-page-type dest-type-gold"><i class="bi bi-trophy-fill"></i> Gold</span></a
></c:when
><c:when test="${destination.typeText == 'Silver'}"
><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationType=<c:out value='${destination.type}'/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value='${destination.typeText}'/> destinations"><span class="dest-page-type dest-type-silver"><i class="bi bi-award-fill"></i> Silver</span></a
></c:when
><c:when test="${destination.typeText == 'Bronze'}"
><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationType=<c:out value='${destination.type}'/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value='${destination.typeText}'/> destinations"><span class="dest-page-type dest-type-bronze"><i class="bi bi-award"></i> Bronze</span></a
></c:when
><c:when test="${destination.typeText == 'Basic'}"
><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationType=<c:out value='${destination.type}'/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value='${destination.typeText}'/> destinations"><span class="dest-page-type dest-type-basic"><i class="bi bi-patch-check"></i> Basic</span></a
></c:when
><c:otherwise
><a href="<c:out value='${pageContext.request.contextPath}'/>/do/transfer/destination?destinationType=<c:out value='${destination.type}'/>&amp;destinationSearch=" class="dest-type-link" title="Show all <c:out value='${destination.typeText}'/> destinations"><span class="dest-page-type"><c:out value='${destination.typeText}'/></span></a
></c:otherwise
></c:choose></c:if>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:set var="layoutContent" value="/WEB-INF/jsp/transfer/history/list-content.jsp" scope="request"/>
<c:set var="layoutLocation" value="/WEB-INF/jsp/transfer/location.jsp" scope="request"/>
<c:set var="layoutSubmenu" value="/WEB-INF/jsp/transfer/history/menu.jsp" scope="request"/>
<c:if test="${not empty destination}"><c:set var="layoutSpare" value="/WEB-INF/jsp/transfer/destination/menu.jsp" scope="request"/></c:if>
<c:set var="submenuWidth" value="150" scope="request"/>
<jsp:include page="/WEB-INF/jsp/spring/layout.jsp"/>

<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="http://www.springframework.org/tags" prefix="spring" %>
<spring:message code="errors.title" var="title" scope="request"/>
<c:set var="layoutContent" value="/WEB-INF/jsp/spring/error-content.jsp" scope="request"/>
<c:set var="layoutLocation" value="/WEB-INF/jsp/start/location.jsp" scope="request"/>
<c:set var="submenuWidth" value="150" scope="request"/>
<c:set var="layoutFullscreen" value="${false}" scope="request"/>
<c:remove var="layoutSubmenu" scope="request"/>
<c:remove var="layoutEditBean" scope="request"/>
<c:remove var="layoutSpare" scope="request"/>
<c:remove var="_globalNavRendered" scope="request"/>
<jsp:include page="/WEB-INF/jsp/spring/layout.jsp"/>

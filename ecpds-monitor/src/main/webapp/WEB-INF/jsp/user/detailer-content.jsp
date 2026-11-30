<%@ page session="true" pageEncoding="UTF-8" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    var messages = org.springframework.web.servlet.support.RequestContextUtils.findWebApplicationContext(request);
    request.setAttribute("categoryBasePath", messages.getMessage("category.basepath", null, "", request.getLocale()));
    request.setAttribute("userBasePath", messages.getMessage("user.basepath", null, "", request.getLocale()));
%>

<div class="d-flex flex-column gap-3">

<%-- Resource path header --%>
<div class="d-flex align-items-center gap-2 px-2 py-2 rounded"
     style="background:rgba(255,193,7,0.08); border-left:4px solid #ffc107; color:var(--bs-body-color);">
    <i class="bi bi-link-45deg text-warning flex-shrink-0"></i>
    <span>Resource path: <code class="fw-semibold"><c:out value="${resource.path}"/></code></span>
</div>

<%-- Categories this resource belongs to --%>
<div class="card assoc-card">
    <div class="card-header">
        <i class="bi bi-folder2-open text-secondary"></i>
        <strong>Categories</strong>
        <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
            <div class="input-group input-group-sm" style="width:auto">
                <span class="input-group-text"><i class="bi bi-search"></i></span>
                <input type="text" id="detailerCatSearch" class="form-control" placeholder="Search..." style="min-width:150px">
            </div>
            <div class="input-group flex-nowrap input-group-sm" style="width:auto" title="Page size">
                <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
                <select id="detailerCatPageSize" class="form-select form-select-sm" style="width:auto">
                    <option value="10">10</option>
                    <option value="25">25</option>
                    <option value="50">50</option>
                    <option value="100">100</option>
                    <option value="250">250</option>
                </select>
            </div>
        </div>
    </div>
    <div class="table-responsive">
        <table id="detailerCatTable" class="table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
            <thead class="table-warning">
                <tr>
                    <th>Name</th>
                    <th>Description</th>
                </tr>
            </thead>
            <tbody>
            <c:forEach var="category" items="${categories}">
                <tr>
                    <td><a href="<c:out value='${pageContext.request.contextPath}'/><c:out value='${categoryBasePath}'/>/<c:out value='${category.id}'/>"><c:out value="${category.name}"/></a></td>
                    <td><c:out value="${category.description}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </div>
</div>
<script>
$(document).ready(function() {
    var dtCat = $('#detailerCatTable').DataTable({
        dom: 't<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',
        paging: true, searching: true, ordering: true, info: true
    });
    $('#detailerCatSearch').on('input', function() {
        dtCat.search(this.value).draw();
    });
    $('#detailerCatPageSize').on('change', function() {
        dtCat.page.len(this.value).draw();
    });
});
</script>

<%-- Users with access --%>
<div class="card assoc-card">
    <div class="card-header">
        <i class="bi bi-person-check-fill text-success"></i>
        <strong>Users with Access</strong>
        <div class="ms-auto d-flex flex-wrap align-items-center gap-2">
            <div class="input-group input-group-sm" style="width:auto">
                <span class="input-group-text"><i class="bi bi-search"></i></span>
                <input type="text" id="detailerUserSearch" class="form-control" placeholder="Search..." style="min-width:150px">
            </div>
            <div class="input-group flex-nowrap input-group-sm" style="width:auto" title="Page size">
                <span class="input-group-text px-2"><i class="bi bi-list-ol"></i></span>
                <select id="detailerUserPageSize" class="form-select form-select-sm" style="width:auto">
                    <option value="10">10</option>
                    <option value="25">25</option>
                    <option value="50">50</option>
                    <option value="100">100</option>
                    <option value="250">250</option>
                </select>
            </div>
        </div>
    </div>
    <div class="table-responsive">
        <table id="detailerUsersWithTable" class="table table-sm table-hover table-striped align-middle mb-0" style="width:100%">
            <thead class="table-warning">
                <tr>
                    <th>UID</th>
                    <th>Name</th>
                </tr>
            </thead>
            <tbody>
            <c:forEach var="userWith" items="${users}">
                <tr>
                    <td><a href="<c:out value='${pageContext.request.contextPath}'/><c:out value='${userBasePath}'/>/<c:out value='${userWith.id}'/>"><c:out value="${userWith.id}"/></a></td>
                    <td><c:out value="${userWith.commonName}"/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </div>
</div>
<script>
$(document).ready(function() {
    var dt = $('#detailerUsersWithTable').DataTable({
        dom: 't<"d-flex align-items-start mt-2 px-3 pb-2"i<"ms-auto"p>>',
        paging: true, searching: true, ordering: true, info: true
    });
    $('#detailerUserSearch').on('input', function() {
        dt.search(this.value).draw();
    });
    $('#detailerUserPageSize').on('change', function() {
        dt.page.len(this.value).draw();
    });
});
</script>

</div>

<div class="mt-3">
<c:choose>
  <c:when test="${not empty detailerBackPath}">
    <a href="<c:out value='${detailerBackPath}'/>" class="btn btn-outline-primary">
        <i class="bi bi-arrow-left me-1"></i>Back
    </a>
  </c:when>
  <c:otherwise>
    <button type="button" class="btn btn-outline-primary" onclick="history.back()">
        <i class="bi bi-arrow-left me-1"></i>Back
    </button>
  </c:otherwise>
</c:choose>
</div>


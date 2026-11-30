<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<c:if test="${not empty host.id}">
  <c:set var="menuHost"><nav:pathSegment value="${host.id}" escapeXml="false"/></c:set>
  <c:set var="menuHostHistory" value="false"/>
  <nav:authorized basePathKey="transferhistory.basepath" paths="/"><c:set var="menuHostHistory" value="true"/></nav:authorized>
  <nav:authorized basePathKey="host.basepath" paths="/edit/resetStats/">
    <table class="spareBox2">
      <tr><th><nav:authorizedLink basePathKey="host.basepath" href="/${menuHost}" styleClass="d-inline-flex align-items-center gap-1">Host<c:if test="${hostPropErrors}"><span class="badge bg-danger" style="font-size:0.6rem;padding:2px 4px;line-height:1;" title="Properties contain errors"><i class="bi bi-exclamation-circle-fill" aria-hidden="true"></i></span></c:if></nav:authorizedLink></th></tr>
      <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
      <nav:authorized basePathKey="host.basepath" paths="/edit/insert_form">
        <nav:authorizedLink basePathKey="host.basepath" href="/edit/insert_form" wrappingTags="tr,td"><i class="bi bi-plus-circle sidebar-icon"></i> Create</nav:authorizedLink>
        <nav:authorizedLink basePathKey="host.basepath" href="/edit/update_form/${menuHost}" wrappingTags="tr,td"><i class="bi bi-pencil sidebar-icon"></i> Edit</nav:authorizedLink>
        <nav:authorizedLink basePathKey="host.basepath" href="/edit/delete_form/${menuHost}" wrappingTags="tr,td"><i class="bi bi-trash sidebar-icon"></i> Delete</nav:authorizedLink>
        <c:if test="${hostSidebarActions and menuHostHistory and not empty host.destinations}">
          <tr><td><button type="button" class="sidebar-action" data-host-sidebar-target="hostDuplicate"><i class="bi bi-copy sidebar-icon"></i> Duplicate</button></td></tr>
        </c:if>
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
      </nav:authorized>
      <c:if test="${menuHostHistory or host.type != 'Proxy'}">
        <nav:authorizedLink basePathKey="host.basepath" href="/${menuHost}?mode=changelog" wrappingTags="tr,td"><i class="bi bi-clock-history sidebar-icon"></i> Changes Log</nav:authorizedLink>
      </c:if>
      <nav:authorized basePathKey="host.basepath" paths="/edit/getOutput/">
        <c:choose>
          <c:when test="${host.type == 'Acquisition'}"><nav:authorizedLink basePathKey="host.basepath" href="/edit/getOutput/view/${menuHost}" wrappingTags="tr,td"><i class="bi bi-terminal sidebar-icon"></i> Acquisition Console</nav:authorizedLink></c:when>
          <c:otherwise><tr><td><span class="sidebar-disabled-item" title="Acquisition hosts only"><i class="bi bi-terminal sidebar-icon"></i> Acquisition Console</span></td></tr></c:otherwise>
        </c:choose>
      </nav:authorized>
      <nav:authorizedLink basePathKey="host.basepath" href="/edit/getReport/${menuHost}" wrappingTags="tr,td"><i class="bi bi-wifi sidebar-icon"></i> Network Info</nav:authorizedLink>
      <c:choose>
        <c:when test="${not empty moduleGuide}"><tr><td><button type="button" class="sidebar-action" data-bs-toggle="offcanvas" data-bs-target="#moduleGuideOffcanvas"><i class="bi bi-book sidebar-icon"></i> Module Guide</button></td></tr></c:when>
        <c:otherwise><tr><td><span class="sidebar-disabled-item" title="No module guide available"><i class="bi bi-book sidebar-icon"></i> Module Guide</span></td></tr></c:otherwise>
      </c:choose>
      <c:if test="${hostSidebarActions and menuHostHistory}">
        <tr><td style="padding:1px 32px 1px 22px;"><hr style="margin:1px 0;opacity:0.15;border-top:1px solid currentColor;"/></td></tr>
        <tr><td><button type="button" class="sidebar-action" data-host-sidebar-operation="cleanDataWindow"><i class="bi bi-sliders sidebar-icon"></i> Clean Options</button></td></tr>
        <tr><td><button type="button" class="sidebar-action" data-host-sidebar-operation="resetStats"><i class="bi bi-arrow-counterclockwise sidebar-icon"></i> Reset Stats</button></td></tr>
      </c:if>
    </table>
    <script>
    document.querySelectorAll('[data-host-sidebar-target], [data-host-sidebar-operation]').forEach(function(button) {
      button.addEventListener('click', function() {
        var target = button.dataset.hostSidebarTarget
            ? document.getElementById(button.dataset.hostSidebarTarget)
            : document.querySelector('#host-action-bar [data-host-operation="' + button.dataset.hostSidebarOperation + '"]');
        if (target) target.click();
      });
    });
    </script>
  </nav:authorized>
</c:if>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:set var="grantPath"><c:out value="${pageContext.request.contextPath}"/>/do/user/rotationGrants/</c:set>
<div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
     style="background:rgba(108,117,125,0.06); border-left:4px solid #6c757d;">
  <i class="bi bi-shield-lock text-secondary flex-shrink-0"></i>
  <span>Manage which Web Users may rotate Host passwords for each destination.</span>
  <button type="button" class="btn btn-sm btn-outline-info ms-auto flex-shrink-0"
          data-bs-toggle="offcanvas" data-bs-target="#rotationGrantsGuide" aria-controls="rotationGrantsGuide"
          title="Open Rotation Grants Guide" aria-label="Open Rotation Grants Guide">
    <i class="bi bi-book"></i><span class="d-none d-sm-inline ms-1">Rotation Grants Guide</span>
  </button>
</div>
<div class="card">
  <div class="card-header"><i class="bi bi-shield-lock"></i> <strong>Host Password Rotation Grants</strong></div>
  <div class="card-body">
    <p>These grants do not give access to view a destination or to its Destination Operations.
      A grant requires at least one eligible dedicated SFTP Host. Shared Hosts cannot be rotated.
      Rotation also requires the existing probe and reauthentication checks.</p>
    <c:if test="${not empty grantError}"><div class="alert alert-danger"><c:out value="${grantError}"/></div></c:if>
    <form method="get" action="${grantPath}" class="d-flex gap-2 mb-3">
      <label for="grantUser" class="visually-hidden">Web User login</label>
      <input id="grantUser" name="user" class="form-control" maxlength="32" required list="grantUsers" placeholder="Web User login" value="<c:out value="${grantUser}"/>">
      <datalist id="grantUsers">
        <c:forEach items="${grantUsers}" var="user"><option value="<c:out value="${user}"/>"></option></c:forEach>
      </datalist>
      <button class="btn btn-outline-primary" type="submit">Show grants</button>
    </form>
    <c:if test="${grantUsersUnavailable}"><p class="text-muted">User suggestions are unavailable; enter a login manually.</p></c:if>
    <c:if test="${grantsLoaded}">
      <h2 class="h6">Destinations for <c:out value="${grantUser}"/></h2>
      <c:if test="${empty grants}"><p class="text-muted">No rotation grants.</p></c:if>
      <c:if test="${not empty grants}">
        <form method="post" action="${grantPath}" class="mb-3"
              data-confirm="Revoke all the rotation grants of this Web User? A password already activated is not changed.">
          <input type="hidden" name="csrf" value="<c:out value="${grantCsrf}"/>">
          <input type="hidden" name="user" value="<c:out value="${grantUser}"/>">
          <input type="hidden" name="action" value="DELETE_ALL">
          <button type="submit" class="btn btn-outline-danger"><i class="bi bi-slash-circle me-1"></i>Revoke all</button>
        </form>
      </c:if>
      <c:forEach items="${grants}" var="destination">
        <form method="post" action="${grantPath}" class="d-flex align-items-center gap-2 mb-2"
              data-confirm="Revoke this rotation grant?">
          <input type="hidden" name="csrf" value="<c:out value="${grantCsrf}"/>">
          <input type="hidden" name="user" value="<c:out value="${grantUser}"/>">
          <input type="hidden" name="destination" value="<c:out value="${destination}"/>">
          <input type="hidden" name="action" value="DELETE">
          <span><c:out value="${destination}"/></span>
          <button type="submit" class="btn btn-sm btn-outline-danger">Revoke</button>
        </form>
      </c:forEach>
      <form method="post" action="${grantPath}" class="d-flex gap-2 mt-3">
        <input type="hidden" name="csrf" value="<c:out value="${grantCsrf}"/>">
        <input type="hidden" name="user" value="<c:out value="${grantUser}"/>">
        <input type="hidden" name="action" value="ADD">
        <div class="position-relative flex-grow-1" style="min-width:0">
          <label for="grantDestination" class="visually-hidden">Destination</label>
          <div class="input-group">
            <span class="input-group-text text-muted"><i class="bi bi-search"></i></span>
            <input id="grantDestination" name="destination" class="form-control" maxlength="32" required
                   placeholder="Search destination..." autocomplete="off" role="combobox"
                   aria-autocomplete="list" aria-expanded="false" aria-controls="grantDestinationDropdown">
          </div>
          <ul id="grantDestinationDropdown" role="listbox" aria-label="Available destinations"
              class="list-unstyled border rounded bg-body shadow-sm mb-0"
              style="display:none;position:absolute;z-index:1050;width:100%;max-height:260px;overflow-y:auto;top:100%;left:0;margin-top:2px;padding:3px 0"></ul>
        </div>
        <button type="submit" class="btn btn-outline-success">Grant</button>
      </form>
      <form method="post" action="${grantPath}" class="mt-2"
            data-confirm="Grant rotation for all visible destinations with an eligible dedicated SFTP Host?">
        <input type="hidden" name="csrf" value="<c:out value="${grantCsrf}"/>">
        <input type="hidden" name="user" value="<c:out value="${grantUser}"/>">
        <input type="hidden" name="action" value="ADD_ALL">
        <button type="submit" class="btn btn-outline-success" ${grantBulkAvailable ? '' : 'disabled'}>Grant all eligible visible destinations</button>
      </form>
      <c:if test="${grantDestinationsUnavailable}"><p class="text-muted">Destination suggestions are unavailable; enter a name manually.</p></c:if>
      <ul id="grantDestinationData" hidden>
        <c:forEach items="${grantDestinations}" var="destination">
          <li data-name="<c:out value="${destination.name}"/>" data-label="<c:out value="${destination.value}"/>"></li>
        </c:forEach>
      </ul>
      <script>
      (function() {
        var input = document.getElementById('grantDestination');
        var dropdown = document.getElementById('grantDestinationDropdown');
        var options = Array.from(document.querySelectorAll('#grantDestinationData li')).map(function(item) {
          return { name: item.dataset.name, label: item.dataset.label };
        });
        var matches = [], active = -1;

        function close() {
          dropdown.style.display = 'none';
          input.setAttribute('aria-expanded', 'false');
          input.removeAttribute('aria-activedescendant');
          active = -1;
        }
        function pick(index) {
          if (matches[index]) {
            input.value = matches[index].name;
            close();
          }
        }
        function render() {
          var query = input.value.toLowerCase();
          matches = options.filter(function(option) {
            return option.name.toLowerCase().indexOf(query) !== -1
                || option.label.toLowerCase().indexOf(query) !== -1;
          });
          dropdown.replaceChildren();
          active = -1;
          input.removeAttribute('aria-activedescendant');
          if (!matches.length) {
            var empty = document.createElement('li');
            empty.className = 'text-muted small px-2 py-1';
            empty.textContent = 'No match';
            dropdown.appendChild(empty);
          }
          matches.forEach(function(option, index) {
            var item = document.createElement('li');
            item.id = 'grantDestinationOption' + index;
            item.setAttribute('role', 'option');
            item.setAttribute('aria-selected', 'false');
            item.style.cssText = 'padding:5px 10px;cursor:pointer;line-height:1.3';
            item.appendChild(document.createTextNode(option.name));
            if (option.label) {
              var label = document.createElement('small');
              label.className = 'text-muted d-block';
              label.textContent = option.label;
              item.appendChild(label);
            }
            item.addEventListener('mousedown', function(event) { event.preventDefault(); });
            item.addEventListener('click', function() { pick(index); });
            dropdown.appendChild(item);
          });
          dropdown.style.display = 'block';
          input.setAttribute('aria-expanded', 'true');
        }
        function move(index) {
          var items = dropdown.querySelectorAll('[role=option]');
          if (!items.length) return;
          active = Math.max(0, Math.min(index, items.length - 1));
          items.forEach(function(item, i) {
            item.setAttribute('aria-selected', String(i === active));
            item.style.background = i === active ? 'var(--bs-secondary-bg)' : '';
          });
          input.setAttribute('aria-activedescendant', items[active].id);
          items[active].scrollIntoView({ block: 'nearest' });
        }
        input.addEventListener('focus', render);
        input.addEventListener('input', render);
        input.addEventListener('blur', close);
        input.addEventListener('keydown', function(event) {
          if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            event.preventDefault();
            if (dropdown.style.display === 'none') render();
            move(active + (event.key === 'ArrowDown' ? 1 : -1));
          } else if (event.key === 'Enter' && dropdown.style.display !== 'none'
              && (active >= 0 || matches.length === 1)) {
            event.preventDefault();
            pick(active >= 0 ? active : 0);
          } else if (event.key === 'Escape') {
            close();
          }
        });
      })();
      </script>
    </c:if>
  </div>
  <jsp:include page="/WEB-INF/jsp/user/rotation-grants-guide.jsp"/>
</div>

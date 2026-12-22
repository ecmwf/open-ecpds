<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<section class="mx-auto" style="max-width:70rem">
  <div class="d-flex align-items-center gap-2 mb-3 px-3 py-2 rounded"
       style="background:rgba(108,117,125,0.07); color:var(--bs-body-color); border-left:4px solid #6c757d;">
    <i class="bi bi-person-badge-fill text-secondary flex-shrink-0" aria-hidden="true"></i>
    <span><strong>My access</strong> &mdash; who you are in this Monitor and what you can see</span>
  </div>
  <p class="small text-muted">This is what the Monitor allows your account today. A token created on the
    <c:choose><c:when test="${myTokens}"><a href="<c:out value='${pageContext.request.contextPath}'/>/do/mcptokens">Access tokens</a></c:when><c:otherwise>access tokens page</c:otherwise></c:choose>
    (for an AI assistant or a script) can read the same destinations and no more. If something is missing, send this
    page to the administrators with your request.</p>

  <div class="row g-3 mb-3">
    <div class="col-12 col-lg-6">
      <div class="card shadow-sm h-100">
        <div class="card-header fw-semibold"><i class="bi bi-person-circle me-2" aria-hidden="true"></i>Account</div>
        <div class="card-body">
          <dl class="row mb-0 small">
            <dt class="col-5">Name</dt><dd class="col-7"><c:out value="${myUser.commonName}"/></dd>
            <dt class="col-5">Login</dt><dd class="col-7 font-monospace"><c:out value="${myUser.uid}"/></dd>
            <dt class="col-5">Signed in with</dt><dd class="col-7"><c:out value="${myAuthentication}"/></dd>
            <dt class="col-5">Account</dt><dd class="col-7"><c:choose><c:when test="${myUser.active}"><span class="badge text-bg-success">Active</span></c:when><c:otherwise><span class="badge text-bg-secondary">Disabled</span></c:otherwise></c:choose></dd>
          </dl>
        </div>
      </div>
    </div>
    <div class="col-12 col-lg-6">
      <div class="card shadow-sm h-100">
        <div class="card-header fw-semibold"><i class="bi bi-people me-2" aria-hidden="true"></i>Profiles</div>
        <div class="card-body">
          <c:choose>
            <c:when test="${empty myProfiles}"><p class="text-muted small mb-0">No profile: the account only has the public pages.</p></c:when>
            <c:otherwise>
              <p class="small text-muted">Your profiles decide which parts of the Monitor you can open.</p>
              <ul class="list-unstyled small mb-0">
                <c:forEach var="profile" items="${myProfiles}">
                  <li class="mb-1"><span class="badge text-bg-secondary"><c:out value="${profile.name()}"/></span>
                    <c:if test="${not empty profile.description()}"><span class="text-muted ms-1"><c:out value="${profile.description()}"/></span></c:if></li>
                </c:forEach>
              </ul>
            </c:otherwise>
          </c:choose>
        </div>
      </div>
    </div>
  </div>

  <div class="card shadow-sm mb-3">
    <div class="card-header fw-semibold"><i class="bi bi-grid me-2" aria-hidden="true"></i>Areas of the Monitor</div>
    <div class="card-body">
      <div class="table-responsive"><table class="table table-sm align-middle mb-0">
        <thead><tr><th>Area</th><th>Access</th></tr></thead>
        <tbody>
          <c:forEach var="area" items="${myAreas}"><tr>
            <td><i class="bi <c:out value='${area.icon()}'/> me-2" aria-hidden="true"></i>
              <c:choose><c:when test="${area.allowed()}"><a href="<c:out value='${area.href()}'/>"><c:out value="${area.title()}"/></a></c:when><c:otherwise><c:out value="${area.title()}"/></c:otherwise></c:choose></td>
            <td><c:choose><c:when test="${area.allowed()}"><span class="badge text-bg-success">Allowed</span></c:when><c:otherwise><span class="badge text-bg-secondary">Not allowed</span></c:otherwise></c:choose></td>
          </tr></c:forEach>
        </tbody>
      </table></div>
    </div>
  </div>

  <div class="card shadow-sm">
    <div class="card-header fw-semibold"><i class="bi bi-send me-2" aria-hidden="true"></i>Destinations you can see
      <span class="badge text-bg-primary ms-1"><c:out value="${myDestinationCount}"/></span></div>
    <div class="card-body">
      <c:choose>
        <c:when test="${myDestinationCount == 0}"><p class="text-muted mb-0">No destination.</p></c:when>
        <c:otherwise>
          <c:if test="${myDestinationCount > myDestinationsShown}"><p class="small text-muted">The first <c:out value="${myDestinationsShown}"/> of <c:out value="${myDestinationCount}"/> are listed. Use the Destinations page to search the others.</p></c:if>
          <div class="table-responsive" style="max-height:28rem; overflow-y:auto;"><table class="table table-sm align-middle mb-0">
            <thead class="sticky-top"><tr><th>Destination</th><th>State</th><th>Comment</th></tr></thead>
            <tbody>
              <c:forEach var="destination" items="${myDestinations}"><tr>
                <td class="text-break"><c:choose><c:when test="${not empty destination.href()}"><a href="<c:out value='${destination.href()}'/>"><c:out value="${destination.name()}"/></a></c:when><c:otherwise><c:out value="${destination.name()}"/></c:otherwise></c:choose></td>
                <td><c:choose><c:when test="${destination.active()}"><span class="badge text-bg-success">Active</span></c:when><c:otherwise><span class="badge text-bg-secondary">Disabled</span></c:otherwise></c:choose></td>
                <td class="text-muted small text-break"><c:out value="${destination.comment()}"/></td>
              </tr></c:forEach>
            </tbody>
          </table></div>
        </c:otherwise>
      </c:choose>
    </div>
  </div>
</section>

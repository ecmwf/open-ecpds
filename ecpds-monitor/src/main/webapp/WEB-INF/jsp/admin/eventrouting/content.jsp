<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="mb-4 px-3 py-3 rounded" style="background:rgba(108,117,125,0.07);border-left:4px solid #6c757d;">
    <i class="bi bi-signpost-split text-secondary"></i>
    Choose which operational event categories may be emitted to Splunk and native OpenTelemetry.
    Changes are saved centrally and apply to new events without restarting the Master.
</div>
<c:if test="${not empty routingError}">
    <div class="alert alert-danger" role="alert"><c:out value="${routingError}"/></div>
</c:if>
<c:if test="${not empty routingSuccess}">
    <div class="alert alert-success" role="status"><c:out value="${routingSuccess}"/></div>
</c:if>
<c:if test="${routingLoaded}">
    <div class="d-flex flex-wrap gap-3 mb-3">
        <span>Splunk output: <span class="badge ${splunkActive ? 'bg-success' : 'bg-secondary'}">${splunkActive ? 'Enabled' : 'Disabled by deployment settings'}</span></span>
        <span>OpenTelemetry output: <span class="badge ${openTelemetryConfigured && !collectionPaused ? 'bg-success' : 'bg-secondary'}">${!openTelemetryConfigured ? 'Disabled by deployment settings' : collectionPaused ? 'Collection paused' : 'Enabled'}</span></span>
    </div>
    <form method="post" action="<c:out value='${pageContext.request.contextPath}'/>/do/admin/eventrouting">
        <input type="hidden" name="csrf" value="<c:out value='${routingCsrf}'/>">
        <div class="table-responsive">
            <table class="table table-striped align-middle">
                <caption class="caption-top">A checked switch permits emission to that channel. Both channels are permitted by default.</caption>
                <thead><tr><th scope="col">Category</th><th scope="col">Description</th><th scope="col" class="text-center">Splunk</th><th scope="col" class="text-center">OpenTelemetry</th></tr></thead>
                <tbody>
                    <c:forEach var="row" items="${routingRows}">
                        <tr>
                            <th scope="row"><code><c:out value="${row.code}"/></code><br><span class="fw-normal"><c:out value="${row.name}"/></span></th>
                            <td><c:out value="${row.description}"/></td>
                            <td class="text-center">
                                <input type="hidden" name="present.<c:out value='${row.code}'/>" value="1">
                                <div class="form-check form-switch d-inline-block">
                                    <input class="form-check-input" type="checkbox" role="switch" name="route.<c:out value='${row.code}'/>.splunk" id="splunk-<c:out value='${row.code}'/>" ${row.splunk ? 'checked' : ''}>
                                    <label class="visually-hidden" for="splunk-<c:out value='${row.code}'/>">Permit <c:out value="${row.code}"/> via Splunk</label>
                                </div>
                            </td>
                            <td class="text-center">
                                <div class="form-check form-switch d-inline-block">
                                    <input class="form-check-input" type="checkbox" role="switch" name="route.<c:out value='${row.code}'/>.openTelemetry" id="otel-<c:out value='${row.code}'/>" ${row.openTelemetry ? 'checked' : ''}>
                                    <label class="visually-hidden" for="otel-<c:out value='${row.code}'/>">Permit <c:out value="${row.code}"/> via OpenTelemetry</label>
                                </div>
                            </td>
                        </tr>
                    </c:forEach>
                </tbody>
            </table>
        </div>
        <div class="d-flex flex-wrap gap-2">
            <button type="submit" name="operation" value="save" class="btn btn-primary"><i class="bi bi-check-lg"></i> Save routing</button>
            <button type="submit" name="operation" value="reset" class="btn btn-outline-secondary">Restore defaults</button>
        </div>
    </form>
    <div class="alert alert-info mt-4" role="note">
        These switches do not enable an output disabled by deployment settings, resume paused OpenTelemetry collection,
        or override event-generation options such as <code>portal.recordSplunk</code>.
        Already queued OpenTelemetry events remain eligible for delivery; in-flight emissions may finish.
        Transfer traces, metrics and application logs are unaffected.
        An enabled output indicates producer configuration, not confirmed downstream delivery.
    </div>
</c:if>

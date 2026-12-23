<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="http://www.springframework.org/tags" prefix="spring" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>

<style>
table.listing td {
	padding: 1pt;
	padding-right: 12pt;
}

table.fields {
	border: 1pt solid #d5d5d5;
}

table.fields td {
	padding: 1pt;
}

th {
    cursor: pointer;
}

/* Status info card at top of page */
.mon-info-card {
    background: var(--bs-tertiary-bg);
    border: 1px solid var(--bs-border-color);
    border-radius: 8px;
    padding: 0.75rem 1rem;
    margin-top: 1rem;
    margin-bottom: 1rem;
    display: flex;
    flex-wrap: wrap;
    gap: 1.5rem;
    align-items: center;
    font-size: 0.85rem;
}
.mon-info-card .mon-field { display: flex; flex-direction: column; }
.mon-info-card .mon-label { font-size: 0.7rem; font-weight: 600; text-transform: uppercase; color: var(--bs-secondary-color); letter-spacing: 0.04em; }
.mon-info-card .mon-value { color: var(--bs-body-color); font-weight: 500; }
.mon-info-card .mon-status { display: flex; align-items: center; gap: 0.4rem; }
</style>

<jsp:include page="/WEB-INF/jsp/monitoring/overview-reload.jsp" />

<script>
	// The all-products page lists too many rows for the split view: always use a single table there.
	var _forceSingle = ${allProducts ? 'true' : 'false'};
	var _pLayout = _forceSingle ? 'single' : (localStorage.getItem('productLayout') || 'split');

	// Same limit as the Delay Notification page for the length of an Outlook link.
	var MAX_MAIL_URL = 6000;
	function setHrefForSendingEmail(anchor, aliasBcc, subject, body) {
		try {
			const data = document.getElementById('summaryMailData').dataset;
			// The body is already percent-encoded by the server. Empty addresses are dropped so that a list
			// never starts with, or contains, a stray comma.
			const clean = (list) => (list || '').split(/[,;]/).map((address) => address.trim()).filter(Boolean)
					.filter((address, index, all) => all.findIndex((other) => other.toLowerCase() === address.toLowerCase()) === index)
					.join(',');
			const to = encodeURIComponent(clean(data.to));
			// The server sends the body partly or fully percent-encoded. Decode it, then encode it completely: a
			// '#', '&' or '+' left as is in the text would cut the link and lose the Bcc.
			let text;
			try {
				text = decodeURIComponent(body);
			} catch (e) {
				text = body.replace(/%(2C|3C|3E|22|3A|2F|0A)/gi, (m, hex) => String.fromCharCode(parseInt(hex, 16)));
			}
			const encodedBody = encodeURIComponent(text);
			const link = (bcc) => 'https://outlook.office365.com/mail/deeplink/compose'
					+ '?subject=' + encodeURIComponent(subject) + '&body=' + encodedBody
					+ '&from=' + to + '&to=' + to + '&bcc=' + encodeURIComponent(clean(bcc));
			// BCC: the contacts of the product (what "Copy BCC Emails" copies) and the address always in Bcc. When
			// that makes the link too long, the product distribution list is used instead.
			let href = clean(data.emails) ? link((data.always || '') + ',' + data.emails) : link(aliasBcc);
			if (href.length > MAX_MAIL_URL) {
				href = link(aliasBcc);
				anchor.title += ' (too many contacts for the link: the product distribution list is used, use Copy BCC Emails for the explicit list)';
			}
			anchor.href = href;
		} catch (e) {
			showToast("Error: " + e, "danger");
		}
	}
	function isDuration(value) {
	    return /^-?\d+m$/.test(value);  // Matches strings like "-10m" or "300m"
	}
	function getDuration(value) {
	    var match = value.match(/^(-?\d+)(m)$/);  // Matches number followed by "m"
	    if (match) {
	        return parseInt(match[1], 10);  // Return the numeric value (in minutes)
	    }
	    return 0;  // Default to 0 if it's not a valid duration
	}
	function sortTable(columnIndex) {
	    var tables = document.querySelectorAll('.sortableTable');
	    if (!tables.length) return;
	    var th = tables[0].rows[0].cells[columnIndex];
	    var isAscending = th.getAttribute("data-order") === "asc";
	    // Collect all rows from both tables
	    var rows = [];
	    tables.forEach(function(t) {
	        rows = rows.concat(Array.prototype.slice.call(t.tBodies[0].rows));
	    });
	    rows.sort(function (rowA, rowB) {
	        var cellA = rowA.cells[columnIndex].innerText.trim();
	        var cellB = rowB.cells[columnIndex].innerText.trim();
	        if (isDuration(cellA) && isDuration(cellB)) {
	            return isAscending ? getDuration(cellA) - getDuration(cellB) : getDuration(cellB) - getDuration(cellA);
	        }
	        if (!isNaN(cellA) && !isNaN(cellB) && cellA !== '' && cellB !== '') {
	            return isAscending ? cellA - cellB : cellB - cellA;
	        }
	        return isAscending ? cellA.localeCompare(cellB) : cellB.localeCompare(cellA);
	    });
	    // Update data-order and sort icons on both table headers
	    tables.forEach(function(t) {
	        t.rows[0].cells[columnIndex].setAttribute("data-order", isAscending ? "desc" : "asc");
	        Array.prototype.slice.call(t.rows[0].cells).forEach(function(cell) {
	            var icon = cell.querySelector('i.bi');
	            if (icon) { icon.className = 'bi bi-arrow-down-up text-muted'; icon.style.fontSize = '0.6rem'; }
	        });
	        var activeIcon = t.rows[0].cells[columnIndex].querySelector('i.bi');
	        if (activeIcon) { activeIcon.className = 'bi ' + (isAscending ? 'bi-arrow-up' : 'bi-arrow-down') + ' text-primary'; activeIcon.style.fontSize = '0.6rem'; }
	    });
	    // Redistribute rows based on current layout
	    tables.forEach(function(t) { while (t.tBodies[0].rows.length) t.tBodies[0].deleteRow(0); });
	    if (_pLayout === 'split' && tables.length > 1) {
	        var half = Math.ceil(rows.length / 2);
	        rows.forEach(function(row, i) {
	            (i < half ? tables[0] : tables[1]).tBodies[0].appendChild(row);
	        });
	    } else {
	        rows.forEach(function(row) { tables[0].tBodies[0].appendChild(row); });
	    }
	}
	function _updateProductLayoutBtn() {
	    var icon  = document.getElementById('btnProductLayoutIcon');
	    var label = document.getElementById('btnProductLayoutLabel');
	    var btn   = document.getElementById('btnProductLayout');
	    if (!icon) return;
	    var canSplit = !!document.getElementById('productTable2Wrap');
	    if (_pLayout === 'split') {
	        icon.className    = 'bi bi-layout-three-columns';
	        label.textContent = 'Single';
	        btn.disabled      = false;
	    } else {
	        icon.className    = 'bi bi-layout-sidebar-inset';
	        label.textContent = 'Split';
	        btn.disabled      = !canSplit || _forceSingle;
	    }
	    var wrap = document.getElementById('btnProductLayoutWrap');
	    if (wrap) {
	        wrap.title = _forceSingle
	            ? 'Split view is not available on the all-products page: the table is too large to be split in two columns, so it is always shown as a single table.'
	            : 'Toggle between split and single table view';
	    }
	}
	function toggleProductLayout() {
	    if (_forceSingle) return;
	    var tables = document.querySelectorAll('.sortableTable');
	    var wrap2  = document.getElementById('productTable2Wrap');
	    if (_pLayout === 'split') {
	        _pLayout = 'single';
	        // Move all rows from table[1] into table[0]
	        if (tables.length > 1) {
	            var r2 = Array.prototype.slice.call(tables[1].tBodies[0].rows);
	            r2.forEach(function(row) { tables[0].tBodies[0].appendChild(row); });
	        }
	        if (wrap2) wrap2.style.display = 'none';
	    } else {
	        _pLayout = 'split';
	        if (wrap2) wrap2.style.display = '';
	        // Redistribute rows evenly
	        var allRows = [];
	        tables.forEach(function(t) {
	            allRows = allRows.concat(Array.prototype.slice.call(t.tBodies[0].rows));
	        });
	        var half = Math.ceil(allRows.length / 2);
	        tables.forEach(function(t) { while (t.tBodies[0].rows.length) t.tBodies[0].deleteRow(0); });
	        allRows.forEach(function(row, i) {
	            (i < half ? tables[0] : (tables[1] || tables[0])).tBodies[0].appendChild(row);
	        });
	    }
	    localStorage.setItem('productLayout', _pLayout);
	    _updateProductLayoutBtn();
	}
	document.addEventListener("DOMContentLoaded", function () {
		sortTable(${allProducts ? 1 : 0} + 2); // Sort by 'Type' column when the page loads
		// Apply saved layout preference
		if (_pLayout === 'single') {
		    var tables = document.querySelectorAll('.sortableTable');
		    var wrap2  = document.getElementById('productTable2Wrap');
		    if (tables.length > 1) {
		        var r2 = Array.prototype.slice.call(tables[1].tBodies[0].rows);
		        r2.forEach(function(row) { tables[0].tBodies[0].appendChild(row); });
		    }
		    if (wrap2) wrap2.style.display = 'none';
		}
		_updateProductLayoutBtn();
	});
</script>

<c:if test="${productStatus.calculated}">
	<div class="mon-info-card">
		<div class="mon-field">
			<span class="mon-label">Product</span>
			<span class="mon-value">
				<c:choose>
					<c:when test="${allProducts}">
						All Products <span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted">All cycles</span>
					</c:when>
					<c:when test="${not empty productStatus.time}">
						<a href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value="${productName}"/>/<nav:pathSegment value="${productStatus.time}"/>"><c:out value="${productStatus.time}"/>-<c:out value="${productName}"/></a><c:if test="${not empty step and not empty type}">, Step <u><c:out value="${step}"/></u>, Type <u><c:out value="${type}"/></u></c:if>
					</c:when>
					<c:otherwise>
						<a href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value="${productName}"/>"><c:out value="${productName}"/></a> <span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted">All cycles</span>
					</c:otherwise>
				</c:choose>
			</span>
		</div>
		<div class="mon-field">
			<span class="mon-label"><c:choose><c:when test="${not empty productStatus.time}">Product Time (UTC)</c:when><c:otherwise>Most Recent Time (UTC)</c:otherwise></c:choose></span>
			<span class="mon-value"><c:out value="${productStatus.productTime}"/></span>
		</div>
		<div class="mon-field">
			<span class="mon-label"><c:choose><c:when test="${not empty productStatus.time}">Scheduled (UTC)</c:when><c:otherwise>Earliest Scheduled (UTC)</c:otherwise></c:choose></span>
			<span class="mon-value"><c:out value="${productStatus.scheduledTime}"/></span>
		</div>
		<div class="mon-field">
			<span class="mon-label"><c:choose><c:when test="${not empty productStatus.time}">Last Update (UTC)</c:when><c:otherwise>Most Recent Update (UTC)</c:otherwise></c:choose></span>
			<span class="mon-value">
				<c:choose>
					<c:when test="${not empty productStatus.lastUpdate}"><c:out value="${productStatus.lastUpdate}"/></c:when>
					<c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise>
				</c:choose>
			</span>
		</div>
		<div class="mon-field">
			<span class="mon-label">Arrival (UTC)</span>
			<span class="mon-value">
				<c:choose>
					<c:when test="${not empty productStatus.arrivalTime}"><c:out value="${productStatus.arrivalTime}"/></c:when>
					<c:otherwise><span class="badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic">None</span></c:otherwise>
				</c:choose>
			</span>
		</div>
		<div class="mon-field">
			<span class="mon-label">Status</span>
			<span class="mon-value mon-status">
				<span class="mon-dot mon-dot-${productStatus.generationStatus lt 0 ? 'n1' : productStatus.generationStatus}" title="(${productStatus.generationStatus}) - <spring:message code='ecpds.monitoring.productStatus.${productStatus.generationStatus}' htmlEscape='true'/>"></span>
				<c:out value="${productStatus.generationStatusFormattedCode}"/>
			</span>
		</div>
		<c:choose>
			<c:when test="${not empty productTips}">
				<button class="btn btn-link btn-sm p-0 ms-auto" type="button" data-bs-toggle="collapse"
						data-bs-target="#productTipsPanel" aria-expanded="false"
						title="${not empty type ? 'Show tips for this product/type' : 'Show tips for all types of this product'}">
					<i class="bi bi-info-circle" style="font-size:1.1rem;"></i>
				</button>
			</c:when>
			<c:otherwise>
				<button class="btn btn-link btn-sm p-0 ms-auto text-muted" type="button" disabled
						title="No tips configured for this product">
					<i class="bi bi-info-circle" style="font-size:1.1rem; opacity:0.4;"></i>
				</button>
			</c:otherwise>
		</c:choose>
	</div>

	<c:if test="${not empty productTips}">
	<div class="collapse mb-3" id="productTipsPanel">
		<div class="card card-body py-2 px-3" style="font-size:0.85rem; white-space:pre-wrap; border-left:4px solid var(--bs-primary,#0d6efd);"><c:out value="${productTips}"/></div>
	</div>
	</c:if>

	<c:set var="arrival" value="${empty step ? 'Arrival' : 'Update'}"/>
	<c:set var="totalSteps" value="${fn:length(productStepStatii)}"/>
	<c:set var="splitIndex" value="${totalSteps % 2 == 0 ? totalSteps / 2 : (totalSteps + 1) / 2}"/>
	<%-- When showing all products merged onto one page (bare /monitoring/summary), an extra "Prod" column is
	     added before the others so rows from different products stay identifiable; colOffset shifts every other
	     column's sortTable() index accordingly. --%>
	<c:set var="colOffset" value="${allProducts ? 1 : 0}"/>

	<%-- Shared thead macro --%>
	<div class="d-flex gap-2 align-items-start">
	<div style="flex:1; min-width:0;">
	<table class="sortableTable table table-sm table-striped table-hover table-bordered align-middle" style="font-size:0.78rem; white-space:nowrap;">
		<thead class="table-info">
			<tr>
				<c:if test="${allProducts}">
				<th onclick="sortTable(0)" data-order="asc" style="cursor:pointer;" title="Sort by Product">Prod <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				</c:if>
				<th onclick="sortTable(${colOffset + 0})" data-order="asc" style="cursor:pointer;" title="Sort by Time (UTC)">T <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 1})" data-order="asc" style="cursor:pointer;" title="Sort by Step">Step <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 2})" data-order="asc" style="cursor:pointer;" title="Sort by Type">Type <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 3})" data-order="asc" style="cursor:pointer;" title="Sort by Notification">Notif. <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 4})" data-order="asc" style="cursor:pointer;" title="Sort by ${arrival} Time (UTC)">${arrival} <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 5})" data-order="asc" style="cursor:pointer;" title="Sort by Schedule (UTC)">Sched. <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th onclick="sortTable(${colOffset + 6})" data-order="asc" style="cursor:pointer;" title="Sort by Before">Before <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
				<th class="text-center" title="Status"></th>
			</tr>
		</thead>
		<tbody>
			<c:forEach var="stepStatus" items="${productStepStatii}" varStatus="loopStatus">
				<c:if test="${loopStatus.index == splitIndex}">
					</tbody></table></div>
				<div id="productTable2Wrap" style="flex:1; min-width:0;">
					<table class="sortableTable table table-sm table-striped table-hover table-bordered align-middle" style="font-size:0.78rem; white-space:nowrap;">
						<thead class="table-info">
							<tr>
								<c:if test="${allProducts}">
								<th onclick="sortTable(0)" data-order="asc" style="cursor:pointer;" title="Sort by Product">Prod <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								</c:if>
								<th onclick="sortTable(${colOffset + 0})" data-order="asc" style="cursor:pointer;" title="Sort by Time (UTC)">T <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 1})" data-order="asc" style="cursor:pointer;" title="Sort by Step">Step <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 2})" data-order="asc" style="cursor:pointer;" title="Sort by Type">Type <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 3})" data-order="asc" style="cursor:pointer;" title="Sort by Notification">Notif. <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 4})" data-order="asc" style="cursor:pointer;" title="Sort by ${arrival} Time (UTC)">${arrival} <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 5})" data-order="asc" style="cursor:pointer;" title="Sort by Schedule (UTC)">Sched. <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th onclick="sortTable(${colOffset + 6})" data-order="asc" style="cursor:pointer;" title="Sort by Before">Before <i class="bi bi-arrow-down-up text-muted" style="font-size:0.6rem;"></i></th>
								<th class="text-center" title="Status"></th>
							</tr>
						</thead>
						<tbody>
				</c:if>
				<tr>
						<c:if test="${allProducts}">
						<td class="text-nowrap">
							<a title="See all cycles for this product"
							   href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value="${stepStatus.product}"/>">
								<c:out value="${stepStatus.product}"/>
							</a>
						</td>
						</c:if>
						<td class="text-nowrap"><c:out value="${stepStatus.time}"/></td>
						<td class="text-nowrap">
							<a title="See history for Product, Time, Step and Type"
							   href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value="${stepStatus.product}"/>/<nav:pathSegment value="${stepStatus.time}"/>/<nav:pathSegment value="${stepStatus.step}"/>/<nav:pathSegment value="${stepStatus.type}"/>">
								<c:out value="${stepStatus.step}"/>
							</a>
						</td>
						<td class="text-nowrap">
							<a title="See history for Product, Time, Step and Type"
							   href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/summary/<nav:pathSegment value="${stepStatus.product}"/>/<nav:pathSegment value="${stepStatus.time}"/>/<nav:pathSegment value="${stepStatus.step}"/>/<nav:pathSegment value="${stepStatus.type}"/>">
								<c:out value="${stepStatus.type}"/>
							</a>
						</td>
						<td>
							<c:if test="${not empty stepStatus.generationStatusFormattedCode}">
								<span class="badge rounded-pill
									<c:choose>
										<c:when test="${stepStatus.generationStatusCode == 'DONE'}">bg-success</c:when>
										<c:when test="${stepStatus.generationStatusCode == 'INIT'}">bg-secondary</c:when>
										<c:otherwise>bg-warning text-dark</c:otherwise>
									</c:choose>
								" style="font-size:0.72rem;"><c:out value="${stepStatus.generationStatusFormattedCode}"/></span>
							</c:if>
						</td>
						<td class="text-nowrap">
							<c:choose>
								<c:when test="${not empty stepStatus.arrivalTime}">
									<c:choose><c:when test="${not empty stepStatus.arrivalTime}"><fmt:formatDate value="${stepStatus.arrivalTime}" pattern="yyyy-MM-dd HH:mm:ss"/></c:when><c:otherwise>***</c:otherwise></c:choose>
								</c:when>
								<c:when test="${empty stepStatus.arrivalTime and empty step and stepStatus.generationStatusCode!=''}">
									<span class="text-muted fst-italic" style="font-size:0.78rem;">Didn't Arrive Yet</span>
								</c:when>
								<c:when test="${empty step and stepStatus.generationStatusCode==''}">
									<span class="text-danger fst-italic" style="font-size:0.78rem;">Notification Missing</span>
								</c:when>
								<c:when test="${empty stepStatus.arrivalTime and not empty step}">
									<span class="text-muted fst-italic">
										<c:choose><c:when test="${not empty stepStatus.lastUpdate}"><fmt:formatDate value="${stepStatus.lastUpdate}" pattern="yyyy-MM-dd HH:mm:ss"/></c:when><c:otherwise>***</c:otherwise></c:choose>
									</span>
								</c:when>
							</c:choose>
						</td>
						<td class="text-nowrap">
							<c:choose><c:when test="${not empty stepStatus.scheduledTime}"><fmt:formatDate value="${stepStatus.scheduledTime}" pattern="yyyy-MM-dd HH:mm:ss"/></c:when><c:otherwise>***</c:otherwise></c:choose>
						</td>
						<td class="text-nowrap text-end">
							<c:if test="${(empty step or stepStatus.generationStatusCode=='DONE') and stepStatus.generationStatusCode!=''}">
								<span style="font-size:0.8rem; font-weight:600;
									<c:choose>
										<c:when test="${stepStatus.minutesBeforeSchedule gt 0}">color:#198754;</c:when>
										<c:when test="${stepStatus.minutesBeforeSchedule lt 0}">color:#dc3545;</c:when>
										<c:otherwise>color:#6c757d;</c:otherwise>
									</c:choose>
								"><c:out value="${stepStatus.minutesBeforeSchedule}"/>m</span>
							</c:if>
						</td>
						<td class="text-center">
							<c:if test="${empty step or stepStatus.generationStatusCode=='DONE'}">
								<span class="mon-dot mon-dot-${stepStatus.generationStatus lt 0 ? 'n1' : stepStatus.generationStatus}"
									  title="(${stepStatus.generationStatus}) - <spring:message code='ecpds.monitoring.productStatus.${stepStatus.generationStatus}' htmlEscape='true'/>"></span>
							</c:if>
						</td>
					</tr>
				</c:forEach>
			</tbody>
		</table>
	</div>
	</div><%-- end two-column flex --%>
</c:if>

<c:if test="${!productStatus.calculated}">
	<div class="alert alert-info d-flex align-items-center gap-2 mt-3" role="alert">
		<i class="bi bi-info-circle-fill"></i>
		No information about this product and cycle yet.
	</div>
</c:if>


<c:set var="key" value="${productName}@${productStatus.time}" />
<c:if test="${allProducts}"><c:set var="key" value="*@" /></c:if>
<c:set var="emails" value="${reqData.contacts[key]}" />
<c:if test="${not empty emails}">
<c:set var="regProduct" value="${allProducts ? '*' : productStatus.product}" />
<c:set var="regTime" value="${empty productStatus.time ? '*' : productStatus.time}" />
<c:set var="emailBcc" value="${noticeBccAddress}" />
<c:choose>
    <c:when test="${allProducts}">
        <c:forEach var="emailProduct" items="${products}">
            <c:set var="emailBcc" value="${emailBcc},ecpds-product-${emailProduct.time}-${emailProduct.product}@ecmwf.int" />
        </c:forEach>
    </c:when>
    <c:otherwise>
        <c:set var="emailBcc" value="${emailBcc},ecpds-product-${productNameAndTime}@ecmwf.int" />
    </c:otherwise>
</c:choose>
<c:choose>
    <c:when test="${allProducts}"><c:set var="regLabel" value="all products" /></c:when>
    <c:when test="${empty productStatus.time}"><c:set var="regLabel" value="${productStatus.product} (all cycles)" /></c:when>
    <c:otherwise><c:set var="regLabel" value="${productNameAndTime}" /></c:otherwise>
</c:choose>
<div class="card mt-4 border-secondary-subtle">
    <div class="card-header py-2 px-3 d-flex align-items-center gap-2">
        <i class="bi bi-envelope-fill text-secondary"></i>
        <span class="fw-semibold text-secondary" style="font-size:0.82rem;">Email Notifications &mdash; <c:out value="${productNameAndTime}"/></span>
    </div>
    <div class="card-body d-flex flex-column flex-xl-row gap-3">
            <div class="card border-secondary-subtle" style="flex:1; min-width:0;">
                <div class="card-header py-2 px-3 d-flex align-items-center gap-2">
                    <i class="bi bi-journal-text text-secondary"></i>
                    <span class="fw-semibold text-secondary" style="font-size:0.82rem;">Delay Notification</span>
                </div>
                <div class="card-body py-2 px-3">
                    <div class="text-muted mb-2" style="font-size:0.72rem;">Register a notice (opens the Delay Notification page)</div>
                    <div class="d-flex flex-wrap gap-2">
                        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/delaynotification?action=delay&amp;product=<nav:queryValue value="${regProduct}"/>&amp;time=<nav:queryValue value="${regTime}"/>"
                           title="Register a delay notice for <c:out value="${regLabel}"/>, to be confirmed once sent"
                           class="btn btn-sm btn-warning">
                            <i class="bi bi-journal-plus me-1"></i>Register Delay Notice
                        </a>
                        <a href="<c:out value='${pageContext.request.contextPath}'/>/do/monitoring/delaynotification?action=resumed&amp;product=<nav:queryValue value="${regProduct}"/>&amp;time=<nav:queryValue value="${regTime}"/>"
                           title="Register the resolution of the open notice(s) covering <c:out value="${regLabel}"/>, to be confirmed once sent"
                           class="btn btn-sm btn-success">
                            <i class="bi bi-journal-check me-1"></i>Register Resumed Notice
                        </a>
                    </div>
                </div>
            </div>
    <div class="card border-secondary-subtle" style="flex:1; min-width:0;">
        <div class="card-header py-2 px-3 d-flex align-items-center gap-2">
            <i class="bi bi-envelope-fill text-secondary"></i>
            <span class="fw-semibold text-secondary" style="font-size:0.82rem;">Legacy Email Actions</span>
        </div>
        <div class="card-body py-2 px-3 d-flex align-items-stretch flex-wrap gap-3">
            <div class="border rounded px-2 py-1">
                <div class="text-muted mb-1" style="font-size:0.72rem;"><i class="bi bi-envelope-arrow-up me-1"></i>Open in Outlook</div>
                <div class="d-flex flex-wrap gap-2">
            <a id="delayEmail" target="_blank"
               title="Open Outlook: Products Delay Email for <c:out value='${productNameAndTime}'/>"
               class="btn btn-sm btn-outline-warning">
                <i class="bi bi-exclamation-triangle-fill me-1"></i>Products Delay
            </a>
            <a id="productEmail" target="_blank"
               title="Open Outlook: Products Resumed Email for <c:out value='${productNameAndTime}'/>"
               class="btn btn-sm btn-outline-success">
                <i class="bi bi-check-circle-fill me-1"></i>Products Resumed
            </a>
                </div>
            </div>
            <div class="border rounded px-2 py-1">
                <div class="text-muted mb-1" style="font-size:0.72rem;"><i class="bi bi-tools me-1"></i>Tools</div>
            <button type="button"
                    class="btn btn-sm btn-outline-secondary"
                    title="Copy BCC email addresses to clipboard"
                    data-emails="<c:out value='${emails}'/>" onclick="copyToClipboard(this.dataset.emails)">
                <i class="bi bi-clipboard me-1"></i>Copy BCC Emails
            </button>
            </div>
        </div>
    </div>
    </div>
</div>

    <div id="summaryMailData" hidden data-to="<c:out value='${noticeToAddress}'/>" data-bcc="<c:out value='${emailBcc}'/>" data-always="<c:out value='${noticeBccAddress}'/>" data-emails="<c:out value='${emails}'/>" data-label="<c:out value='${productNameAndTime}'/>" data-delay="<c:out value='${ECMWFProductsDelay}'/>" data-resumed="<c:out value='${ECMWFProducts}'/>"></div>
    <script>
        function copyToClipboard(text) {
            if (!text || text.trim() === 'undefined') {
                showToast("No emails to copy!", "warning");
                return;
            }
            const emailArray = text.split(',');
            const emailCount = emailArray.length;
            if (navigator.clipboard && window.isSecureContext) {
                navigator.clipboard.writeText(text).then(function() {
                    showToast(emailCount + " email" + (emailCount !== 1 ? "s" : "") + " copied to clipboard", "success");
                }, function() {
                    showToast("Failed to copy to clipboard", "danger");
                });
            } else {
                const textarea = document.createElement("textarea");
                textarea.value = text;
                textarea.style.position = "fixed";
                textarea.style.opacity = "0";
                document.body.appendChild(textarea);
                textarea.select();
                try {
                    document.execCommand("copy");
                    showToast(emailCount + " email" + (emailCount !== 1 ? "s" : "") + " copied to clipboard", "success");
                } catch (e) {
                    showToast("Failed to copy to clipboard", "danger");
                } finally {
                    document.body.removeChild(textarea);
                }
            }
        }

        setHrefForSendingEmail(
            document.getElementById('delayEmail'),
            document.getElementById('summaryMailData').dataset.bcc,
            'ECMWF Products Delay (' + document.getElementById('summaryMailData').dataset.label + ')',
            document.getElementById('summaryMailData').dataset.delay);

        setHrefForSendingEmail(
            document.getElementById('productEmail'),
            document.getElementById('summaryMailData').dataset.bcc,
            'ECMWF Products (' + document.getElementById('summaryMailData').dataset.label + ')',
            document.getElementById('summaryMailData').dataset.resumed);
    </script>
</c:if>

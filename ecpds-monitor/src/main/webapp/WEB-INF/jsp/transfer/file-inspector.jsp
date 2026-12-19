<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="modal fade" id="gribInspector" tabindex="-1" aria-labelledby="gribInspectorTitle" aria-hidden="true">
  <div class="modal-dialog modal-dialog-centered modal-xl modal-dialog-scrollable"><div class="modal-content">
    <div class="modal-header"><h2 id="gribInspectorTitle" class="modal-title fs-5"><i class="bi bi-eye me-2 text-primary" aria-hidden="true"></i>File inspector <span id="gribInspectorFormat" class="badge bg-body-tertiary text-body border ms-1"></span></h2><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body">
      <p id="gribInspectorName" class="fw-semibold text-break"></p>
      <div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-3 small" role="note"><i class="bi bi-exclamation-triangle-fill flex-shrink-0 mt-1" aria-hidden="true"></i><span><strong>Best-effort overview:</strong> Results may be incomplete or inaccurate and do not validate or decode all content. This inspector does not replace the authoritative tools of each format.</span></div>
      <div class="d-flex flex-wrap align-items-center gap-2 mb-3">
        <p class="small text-muted mb-0">Inspection uses your normal file access.<span id="gribInspectorCsvNotice" hidden> CSV may show cell values.</span> The file may change during inspection or between scans; the inspector checks for changes but cannot guarantee a fixed copy.</p>
        <button type="button" class="btn btn-sm btn-outline-secondary" data-inspector-guide><i class="bi bi-book me-1" aria-hidden="true"></i>Inspector Guide</button>
      </div>
      <p id="gribInspectorStatus" role="status" aria-live="polite" tabindex="-1"></p>
      <div id="gribInspectorSummary" class="border rounded-3 bg-body-tertiary p-3 mb-3" aria-label="Scan summary"></div>
      <button id="gribInspectorCancel" type="button" class="btn btn-sm btn-outline-secondary mb-3" hidden>Cancel inspection</button>
      <div id="gribInspectorNavigation" class="border rounded-3 p-3 mb-3" hidden>
        <form id="gribInspectorJump" class="d-flex flex-wrap gap-2 align-items-center">
          <label id="gribInspectorNumberLabel" for="gribInspectorMessage" class="small fw-semibold">Message number</label>
          <input id="gribInspectorMessage" class="form-control form-control-sm" style="width:9rem" type="number" min="1" step="1" value="1" required>
          <button type="submit" class="btn btn-sm btn-primary">Go</button>
          <button id="gribInspectorPrevious" type="button" class="btn btn-sm btn-outline-secondary">Previous</button>
          <button id="gribInspectorNext" type="button" class="btn btn-sm btn-outline-secondary">Next</button>
        </form>
        <p id="gribInspectorPage" class="small text-muted mt-2 mb-0" role="status"></p>
        <p class="small text-muted mt-1 mb-0">One item is shown at a time. Up to 25 are cached; navigating beyond them starts a new scan. Ordinary files may change.</p>
      </div>
      <ol id="gribInspectorResults" class="list-unstyled"></ol>
    </div>
  </div></div>
</div>
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/file-inspection-formats.js?v=2"></script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/grib-inspector.js?v=2"></script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/inspector-guide.js?v=2"></script>
<script>window.ecpdsMapViewerConfig = { openlayers: '<c:out value='${pageContext.request.contextPath}'/>/openlayer', basemap: '<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/world-110m.json' };</script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/map-viewer.js?v=2"></script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/js/file-inspector-monitor.js?v=3"></script>

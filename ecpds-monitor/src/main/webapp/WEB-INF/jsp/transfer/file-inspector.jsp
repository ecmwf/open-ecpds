<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<div class="modal fade" id="inspectorGuide" tabindex="-1" aria-labelledby="inspectorGuideTitle" aria-hidden="true">
  <div class="modal-dialog modal-dialog-centered modal-lg modal-dialog-scrollable"><div class="modal-content">
    <div class="modal-header"><h2 class="modal-title fs-5" id="inspectorGuideTitle">Inspector Guide</h2><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body px-4 pb-4">
      <div class="mb-3">
        <p class="mb-2">Use the eye beside a supported transfer to inspect it on the server. The page receives inspection results rather than the whole file; CSV results include a bounded preview of cell values.</p>
        <div class="d-flex flex-wrap gap-2" role="group" aria-label="Inspector guide highlights">
          <span class="badge bg-primary bg-opacity-10 text-primary border border-primary border-opacity-25 fw-normal"><i class="bi bi-hdd-network me-1" aria-hidden="true"></i>Server-side inspection</span>
          <span class="badge bg-secondary bg-opacity-10 text-body border fw-normal"><i class="bi bi-card-list me-1" aria-hidden="true"></i>Bounded results</span>
          <span class="badge bg-success bg-opacity-10 text-success border border-success border-opacity-25 fw-normal"><i class="bi bi-download me-1" aria-hidden="true"></i>Downloads remain available</span>
        </div>
      </div>
      <div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-3 small" role="note">
        <i class="bi bi-exclamation-triangle-fill flex-shrink-0 mt-1" aria-hidden="true"></i>
        <span><strong>Best-effort overview:</strong> Results may be incomplete or inaccurate and do not validate or decode all content. This inspector does not replace authoritative format-specific tools such as ecCodes for GRIB.</span>
      </div>
      <div class="row g-3 mb-3">
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-primary border-opacity-25">
          <div class="card-header py-2 bg-primary bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-grid-3x3-gap-fill text-primary" aria-hidden="true"></i><strong class="small">GRIB</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">GRIB1 / GRIB2</span></div>
          <div class="card-body small"><p class="mb-0">Framing and selected field metadata.</p></div>
        </div></div>
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-info border-opacity-25">
          <div class="card-header py-2 bg-info bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-database-fill text-info" aria-hidden="true"></i><strong class="small">NetCDF</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">Classic / HDF5</span></div>
          <div class="card-body small"><p class="mb-2">Classic headers and NetCDF-4/HDF5 groups, dimensions, attributes and variables.</p><span class="badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start">Some metadata may be partial</span></div>
        </div></div>
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-warning border-opacity-25">
          <div class="card-header py-2 bg-warning bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-list-ol text-warning" aria-hidden="true"></i><strong class="small">BUFR</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">Editions 3 / 4</span></div>
          <div class="card-body small"><p class="mb-2">Framing and identification.</p><span class="badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start">Partial: no descriptor or observation decoding</span></div>
        </div></div>
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-success border-opacity-25">
          <div class="card-header py-2 bg-success bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-file-earmark-spreadsheet-fill text-success" aria-hidden="true"></i><strong class="small">CSV</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">UTF-8</span></div>
          <div class="card-body small"><p class="mb-2">Delimited rows with bounded cell previews and sample-based delimiter detection.</p><span class="badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start">Ambiguous delimiters yield partial results</span></div>
        </div></div>
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-danger border-opacity-25">
          <div class="card-header py-2 bg-danger bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-image-fill text-danger" aria-hidden="true"></i><strong class="small">Images</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">PNG / JPEG</span></div>
          <div class="card-body small"><p class="mb-2">Structure and dimensions; pixels and EXIF are not decoded.</p><span class="badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start">Animated PNG is partial</span></div>
        </div></div>
        <div class="col-md-6 col-lg-4"><div class="card h-100 border-secondary border-opacity-25">
          <div class="card-header py-2 bg-secondary bg-opacity-10 d-flex align-items-center gap-2"><i class="bi bi-film text-secondary" aria-hidden="true"></i><strong class="small">Video</strong><span class="badge bg-body-tertiary text-body border fw-normal ms-auto">MP4 family</span></div>
          <div class="card-body small"><p class="mb-2">Compatible container and track metadata; samples are not decoded and frame rate is an estimate.</p><span class="badge bg-warning bg-opacity-10 text-warning-emphasis border border-warning border-opacity-25 fw-normal text-wrap text-start">Fragmented files are partial</span></div>
        </div></div>
      </div>
      <div class="row g-3">
        <div class="col-md-6"><div class="card h-100"><div class="card-header py-2 bg-body-tertiary"><strong class="small"><i class="bi bi-search me-1 text-primary" aria-hidden="true"></i>Navigate results</strong></div><div class="card-body small"><p class="mb-2">Select a record or message with the number control. The summary groups reported identities; choose a group to filter the searchable table.</p><span class="badge bg-body-tertiary text-body border fw-normal text-wrap text-start">Beyond cached items, another scan starts</span></div></div></div>
        <div class="col-md-6"><div class="card h-100"><div class="card-header py-2 bg-body-tertiary"><strong class="small"><i class="bi bi-info-circle me-1 text-primary" aria-hidden="true"></i>Understand status</strong></div><div class="card-body small"><p class="mb-0">Complete means the scanner finished its supported inspection, not that the whole file or every data value is valid. Partial, unsupported and invalid results are reported explicitly.</p></div></div></div>
        <div class="col-12"><div class="alert alert-secondary d-flex align-items-start gap-2 py-2 px-3 mb-0 small" role="note"><i class="bi bi-shield-exclamation flex-shrink-0 mt-1" aria-hidden="true"></i><span>Inspection requires normal file access. Metadata may contain sensitive information, including location or device details. Ordinary files can change.</span></div></div>
      </div>
    </div>
  </div></div>
</div>
<div class="modal fade" id="gribInspector" tabindex="-1" aria-labelledby="gribInspectorTitle" aria-hidden="true">
  <div class="modal-dialog modal-dialog-centered modal-xl modal-dialog-scrollable"><div class="modal-content">
    <div class="modal-header"><h2 id="gribInspectorTitle" class="modal-title fs-5"><i class="bi bi-eye me-2 text-primary" aria-hidden="true"></i>File inspector <span id="gribInspectorFormat" class="badge bg-body-tertiary text-body border ms-1"></span></h2><button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>
    <div class="modal-body">
      <p id="gribInspectorName" class="fw-semibold text-break"></p>
      <div class="alert alert-warning d-flex align-items-start gap-2 py-2 px-3 mb-3 small" role="note"><i class="bi bi-exclamation-triangle-fill flex-shrink-0 mt-1" aria-hidden="true"></i><span><strong>Best-effort overview:</strong> Results may be incomplete or inaccurate and do not validate or decode all content. This inspector does not replace authoritative format-specific tools such as ecCodes for GRIB.</span></div>
      <div class="d-flex flex-wrap align-items-center gap-2 mb-3">
        <p class="small text-muted mb-0">Inspection uses your normal file access.<span id="gribInspectorCsvNotice" hidden> CSV may show cell values.</span> The file may change during inspection or between scans; the inspector checks for changes but cannot guarantee a fixed copy.</p>
        <button type="button" class="btn btn-sm btn-outline-secondary" data-bs-target="#inspectorGuide" data-bs-toggle="modal"><i class="bi bi-book me-1" aria-hidden="true"></i>Inspector Guide</button>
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
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/file-inspection-formats.js"></script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/inspector-assets/grib-inspector.js"></script>
<script src="<c:out value='${pageContext.request.contextPath}'/>/js/file-inspector-monitor.js"></script>

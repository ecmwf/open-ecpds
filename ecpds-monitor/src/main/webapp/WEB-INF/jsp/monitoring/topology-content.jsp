<%@ page session="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<style>
#topoHeader{display:flex;align-items:center;justify-content:space-between;gap:.75rem;flex-wrap:wrap;margin-bottom:.65rem;padding-bottom:.6rem;border-bottom:1px solid var(--bs-border-color);}
#topoHeader .title-group{display:flex;align-items:center;gap:.6rem;}
#topoHeader .actions-group{display:flex;align-items:center;gap:.5rem;}
#topoHeader .title-group i{font-size:1.4rem;}
#topoHeader .title-text{font-size:1.05rem;font-weight:600;line-height:1.15;}
#topoHeader .title-text .btn{font-size:.75rem;margin-left:.35rem;vertical-align:1px;}
#topoHeader .subtitle{font-size:.76rem;color:var(--bs-secondary-color,#6c757d);}
.topo-icon-btn{display:inline-flex;align-items:center;justify-content:center;width:30px;height:30px;padding:0;border:none;border-radius:6px;background:transparent;color:var(--bs-secondary-color,#6c757d);font-size:1rem;line-height:1;transition:background .15s ease,color .15s ease;}
.topo-icon-btn i{display:inline-flex;align-items:center;justify-content:center;width:100%;height:100%;}
.topo-icon-btn:hover{background:var(--bs-tertiary-bg,#f1f3f5);color:var(--bs-body-color,#212529);}
.topo-icon-btn:focus{outline:none;box-shadow:0 0 0 .15rem rgba(13,202,240,.35);}
.topo-icon-btn:disabled{opacity:.35;cursor:not-allowed;}
.topo-icon-btn:disabled:hover{background:transparent;color:var(--bs-secondary-color,#6c757d);}
/* Small dot shown on the Filter button whenever the current filter hides at least one component type/group,
   so it's obvious at a glance that the diagram isn't showing everything. */
#topoFilterBtn{position:relative;}
#topoFilterBtn.topo-filter-active::after{content:"";position:absolute;top:4px;right:4px;width:7px;height:7px;border-radius:50%;background:#dc3545;}
#topoFilterGroupList .form-check{margin-bottom:.25rem;}
#topoFilterGroupList .dot{display:inline-block;width:8px;height:8px;border-radius:50%;margin-right:5px;}
/* On narrow (phone) screens the 4 icon buttons (Refresh now / Fit all / Reset layout / Fullscreen) don't fit
   next to the refresh-interval pills and end up overlapping/hidden off the right edge. Collapse them into a
   "..." dropdown menu below that breakpoint instead (same idea as the destination page's mobile actions menu). */
#topoActionsToggle{display:none;}
@media (max-width:700px){
    #topoIconBar,#topoIconBarSep{display:none !important;}
    #topoActionsToggle{display:inline-block;}
    /* actions-group normally shrinks to fit its (now much shorter) visible content, leaving "ms-auto" on the
       toggle with no spare room to push into - force it to fill the wrapped row so the toggle actually lands
       flush against the right edge instead of right after the refresh-interval pills. */
    #topoHeader .actions-group{width:100%;}
}
#topoContainer{position:relative;width:100%;height:70vh;min-height:420px;border-radius:10px;overflow:hidden;box-shadow:0 2px 10px rgba(0,0,0,.15);background:var(--bs-tertiary-bg,#f8f9fa);border:1px solid var(--bs-border-color);}
#topoCy{position:absolute;inset:0;width:100%;height:100%;}
#topoLegend{position:absolute;left:10px;top:10px;z-index:10;background:var(--bs-body-bg);color:var(--bs-body-color);border:1px solid var(--bs-border-color);border-radius:8px;padding:.5rem .75rem;font-size:.76rem;line-height:1.55;box-shadow:0 2px 8px rgba(0,0,0,.12);}
#topoLegend .dot{display:inline-block;width:9px;height:9px;border-radius:50%;margin-right:6px;}
/* On narrow (phone) screens, collapse the legend to a small toggle pill (mirrors the same pattern used on
   globe.jsp) so it doesn't cover a large part of the diagram. Desktop/tablet keep the legend always visible. */
#topoLegendToggleBtn{display:none;}
@media (max-width:700px){
    #topoLegendToggleBtn{display:flex;align-items:center;justify-content:center;gap:.35rem;height:36px;padding:0 .85rem;border-radius:18px;background:var(--bs-body-bg);color:var(--bs-body-color);border:1px solid var(--bs-border-color);box-shadow:0 4px 14px rgba(0,0,0,.18);font-size:.76rem;font-weight:600;cursor:pointer;position:absolute;left:10px;top:10px;z-index:10;}
    #topoLegendToggleBtn i{font-size:.95rem;}
    #topoLegend{display:none;}
    #topoLegend.topo-legend-open{display:block;top:56px;}
}
#topoDetailPanel{position:absolute;right:10px;top:10px;z-index:10;width:280px;max-width:80vw;max-height:calc(100% - 20px);overflow-y:auto;background:var(--bs-body-bg);color:var(--bs-body-color);border:1px solid var(--bs-border-color);border-radius:8px;padding:.75rem 1rem;font-size:.82rem;display:none;box-shadow:0 4px 16px rgba(0,0,0,.2);}
#topoDetailPanel h6{color:#0d6efd;margin-bottom:.4rem;}
#topoDetailPanel .close-btn{position:absolute;top:6px;right:8px;cursor:pointer;color:var(--bs-secondary-color,#6c757d);}
#topoDetailPanel dl{margin:0;}
#topoDetailPanel dt{color:var(--bs-secondary-color,#6c757d);font-weight:400;}
#topoDetailPanel dd{margin-bottom:.35rem;word-break:break-all;}
#topoEmptyState{position:absolute;inset:0;display:none;align-items:center;justify-content:center;flex-direction:column;gap:.5rem;color:var(--bs-secondary-color,#6c757d);font-size:.9rem;text-align:center;padding:2rem;}
#topoEmptyState i{font-size:2rem;}
</style>

<div id="topoHeader" data-topology-url="<c:out value="${pageContext.request.contextPath}"/>/do/monitoring/topology/data">
    <div class="title-group">
        <i class="bi bi-diagram-3 text-info"></i>
        <div>
            <div class="title-text">
                <c:out value='<%=System.getProperty("monitor.nickName")%>' default="null"/> System Topology
                <button class="btn btn-link btn-sm text-muted p-0 align-baseline" type="button"
                    data-bs-toggle="collapse" data-bs-target="#topoInfoCollapse"
                    aria-expanded="false" title="About this page">
                  <i class="bi bi-info-circle"></i>
                </button>
            </div>
            <div class="subtitle" id="topoSubtitle">Loading...</div>
        </div>
    </div>
    <div class="actions-group">
        <div class="d-flex align-items-center gap-1" id="topoRefreshPills" title="Auto-refresh interval">
            <i class="bi bi-arrow-repeat text-muted me-1" style="font-size:.85rem;"></i>
            <a href="#" class="date-pill topo-refresh-pill" data-value="15">15s</a>
            <a href="#" class="date-pill topo-refresh-pill" data-value="30">30s</a>
            <a href="#" class="date-pill topo-refresh-pill" data-value="60">1m</a>
            <a href="#" class="date-pill topo-refresh-pill" data-value="300">5m</a>
            <a href="#" class="date-pill topo-refresh-pill" data-value="0">Off</a>
        </div>
        <span class="text-muted" id="topoIconBarSep" style="font-size:0.75rem;">|</span>
        <div class="d-flex align-items-center gap-1" id="topoIconBar">
        <button class="topo-icon-btn" id="topoRefreshBtn" title="Refresh now"><i class="bi bi-arrow-clockwise"></i></button>
        <button class="topo-icon-btn" id="topoFitAllBtn" title="Zoom out to see all Data Movers"><i class="bi bi-arrows-angle-expand"></i></button>
        <button class="topo-icon-btn" id="topoResetLayoutBtn" title="Reset layout (undo manual rearranging)"><i class="bi bi-diagram-2"></i></button>
        <button class="topo-icon-btn" id="topoFullscreenBtn" title="Toggle fullscreen"><i class="bi bi-arrows-fullscreen"></i></button>
        </div>
        <div class="d-flex align-items-center gap-2 ms-auto" id="topoTrailingActions">
        <div class="dropdown" id="topoActionsToggle">
            <button class="btn btn-sm btn-outline-secondary dropdown-toggle" type="button" id="topoActionsBtn"
                    data-bs-toggle="dropdown" data-bs-auto-close="outside" aria-expanded="false" title="Actions">
                <i class="bi bi-three-dots"></i>
            </button>
            <ul class="dropdown-menu dropdown-menu-end" id="topoActionsMenu" aria-labelledby="topoActionsBtn"></ul>
        </div>
        <span class="text-muted" style="font-size:0.75rem;">|</span>
        <div class="dropdown" id="topoFilterToggle">
            <button class="topo-icon-btn" type="button" id="topoFilterBtn"
                    data-bs-toggle="dropdown" data-bs-auto-close="outside" aria-expanded="false"
                    title="Filter which components are shown">
                <i class="bi bi-funnel"></i>
            </button>
            <div class="dropdown-menu p-3" id="topoFilterMenu" style="min-width:230px;" aria-labelledby="topoFilterBtn">
                <div class="fw-semibold mb-2" style="font-size:.8rem;">Show components</div>
                <div class="form-check mb-1">
                    <input class="form-check-input" type="checkbox" id="topoFilterMaster">
                    <label class="form-check-label" for="topoFilterMaster" style="font-size:.82rem;">Master Server</label>
                </div>
                <div class="form-check mb-1">
                    <input class="form-check-input" type="checkbox" id="topoFilterMonitors">
                    <label class="form-check-label" for="topoFilterMonitors" style="font-size:.82rem;">Monitor(s)</label>
                </div>
                <div class="form-check mb-1">
                    <input class="form-check-input" type="checkbox" id="topoFilterDatabase">
                    <label class="form-check-label" for="topoFilterDatabase" style="font-size:.82rem;">Database</label>
                </div>
                <div class="form-check mb-2">
                    <input class="form-check-input" type="checkbox" id="topoFilterMovers">
                    <label class="form-check-label" for="topoFilterMovers" style="font-size:.82rem;">Data Movers</label>
                </div>
                <div id="topoFilterGroupsWrap" class="ms-3 ps-2 border-start">
                    <div class="d-flex align-items-center justify-content-between mb-1">
                        <span class="text-muted" style="font-size:.72rem;">Transfer Groups</span>
                        <span>
                            <a href="#" id="topoFilterGroupsAll" style="font-size:.7rem;">All</a> /
                            <a href="#" id="topoFilterGroupsNone" style="font-size:.7rem;">None</a>
                        </span>
                    </div>
                    <div id="topoFilterGroupList" style="max-height:160px;overflow-y:auto;"></div>
                </div>
                <hr class="my-2">
                <button type="button" class="btn btn-sm btn-outline-secondary w-100" id="topoFilterResetBtn">Reset filter</button>
            </div>
        </div>
        </div>
    </div>
</div>

<div class="collapse mb-3" id="topoInfoCollapse">
    <div class="ecpds-help-panel">
        <p>
            <strong>System Topology</strong> is a live diagram of every OpenECPDS component this Monitor knows
            about: the <strong>Master Server</strong> (the central coordinator), every <strong>Data Mover</strong>
            (the machines that actually move the data), the <strong>database</strong> the Master relies on, and
            this <strong>Monitor</strong> itself (the web UI you are using right now). Components are grouped into
            dashed boxes by machine/host, so you can see at a glance which components share a physical (or
            virtual/container) machine and which run on separate ones — this depends entirely on how your specific
            deployment is laid out, and can be anything from "everything on one box" to fully distributed.
        </p>
        <ul class="mb-2">
            <li><strong>Boxes</strong> group components running on the same host; components in separate boxes run
                on different machines.</li>
            <li><strong>Arrows</strong> show the direction of the control connection between two components (e.g.
                Master&nbsp;&rarr;&nbsp;Database, Master&nbsp;&rarr;&nbsp;Data&nbsp;Mover).</li>
            <li>For the Master, Monitor, and each connected Data Mover, the <strong>ports</strong> shown are every
                network plugin/protocol currently loaded in that JVM (e.g. <code>ecproxy</code>, <code>ftp</code>,
                <code>http</code>) together with its listening port and live status.</li>
            <li>A Data Mover shown <strong>greyed out with a dashed border</strong> is currently reporting as
                <strong>down</strong> (its most recent availability check failed, or it is disabled in its
                configuration) — the rest of the diagram keeps working normally around it.</li>
            <li>A Data Mover's ring color reflects its <strong>TransferGroup</strong> - Data Movers sharing the
                same group get the same ring color, making it easy to spot which ones back the same group.</li>
            <li>Click any node to see its full details (host, ports, status) in the panel on the right.</li>
            <li>When optional SNMP location collection is configured, a shortened physical location appears on each
                mapped system. Click it for the full text, collection status and verification time.
                A <strong>stale</strong> value is last-known information, not a successful current verification.
                Location is administrator-maintained text, not discovered coordinates; it does not change host grouping.</li>
            <li>Drag any box to rearrange the diagram to your liking - your layout is remembered on this browser
                between visits, including after navigating away and coming back.</li>
            <li>The <strong>15s/30s/1m/5m/Off</strong> pills control how often the diagram refreshes itself
                automatically (remembered on this browser between visits); use the
                <i class="bi bi-arrow-clockwise"></i> button to refresh immediately regardless, and the
                <i class="bi bi-arrows-fullscreen"></i> button to expand it to fullscreen.</li>
        </ul>
        <p class="mb-0 text-muted small">
            Note: every connected Monitor instance is shown (there can be more than one for HA/scale-out setups), not
            just the one serving the current page. A Data Mover's per-plugin ports are only available while it is
            actively connected to the Master; if it currently isn't, only its single registration host/port is shown
            instead. Database reachability is inferred from the fact the Master answered this request at all, not
            from a separate live probe.
        </p>
    </div>
</div>

<div id="topoContainer">
    <div id="topoCy"></div>
    <div id="topoEmptyState">
        <i class="bi bi-diagram-3"></i>
        <div id="topoEmptyStateMessage">No topology data available yet.</div>
    </div>
    <div id="topoLegend">
        <div><span class="dot" style="background:#0d6efd;"></span>Master Server</div>
        <div><span class="dot" style="background:#0dcaf0;"></span>Monitor (this UI)</div>
        <div><span class="dot" style="background:#6f42c1;"></span>Database</div>
        <div><span class="dot" style="background:#198754;"></span>Data Mover (up)</div>
        <div><span class="dot" style="background:#adb5bd;"></span>Data Mover (down)</div>
    </div>
    <button type="button" id="topoLegendToggleBtn" title="Show the legend">
        <i class="bi bi-info-circle"></i><span id="topoLegendToggleLabel">Legend</span>
    </button>
    <div id="topoDetailPanel">
        <span class="close-btn" onclick="document.getElementById('topoDetailPanel').style.display='none';">&times;</span>
        <h6 id="topoDetailTitle">Details</h6>
        <dl id="topoDetailBody"></dl>
    </div>
</div>

<script src="<c:out value="${pageContext.request.contextPath}"/>/cytoscape/cytoscape.min.js"></script>
<script>
(function () {
    "use strict";

    var cy = null;
    var refreshTimer = null;
    var selectedDetailId = null;

    var topoContainerEl = document.getElementById("topoContainer");

    function resizeTopoContainer() {
        if (document.fullscreenElement === topoContainerEl) {
            // The Fullscreen API already makes the element fill the whole screen; do not fight it.
            topoContainerEl.style.height = "";
            if (cy) { cy.resize(); }
            return;
        }
        var top = topoContainerEl.getBoundingClientRect().top;
        var footerEl = document.getElementById("bottomfooter");
        var footerHeight = footerEl ? footerEl.getBoundingClientRect().height : 44;
        var breathingRoom = 16;
        var available = window.innerHeight - top - footerHeight - breathingRoom;
        topoContainerEl.style.height = Math.max(420, available) + "px";
        if (cy) { cy.resize(); }
    }
    // Deliberately not called immediately at parse-time - see the identical rationale in globe.jsp: this early in
    // the page load, surrounding chrome/fonts/the fixed footer haven't settled into their final layout yet, and
    // this content is nested inside "#contentDiv" (kept "display:none" behind a loading overlay by layout.jsp until
    // its own "load" handler reveals it) - so a naive "load" listener here would run *before* "#contentDiv" is
    // actually shown, measuring a hidden (zero-size) container. Instead we keep the CSS default (70vh/min 420px)
    // as the first paint, and poll (via requestAnimationFrame) until the container truly has a non-zero size
    // before computing the accurate pixel height, so there is no visible resize flash either way.
    function waitUntilVisibleThenResizeTopo(attemptsLeft) {
        if (topoContainerEl.getBoundingClientRect().height > 0) {
            resizeTopoContainer();
            return;
        }
        if (attemptsLeft <= 0) {
            return;
        }
        requestAnimationFrame(function() { waitUntilVisibleThenResizeTopo(attemptsLeft - 1); });
    }
    window.addEventListener("load", function() { waitUntilVisibleThenResizeTopo(120); });
    window.addEventListener("resize", resizeTopoContainer);
    document.addEventListener("fullscreenchange", resizeTopoContainer);
    // Expanding/collapsing the "About this page" info card above shifts everything below it (including this
    // container's own top offset), so it needs the same re-measure as an actual window resize - both at the start
    // and the end of the Bootstrap collapse animation, since the container's "top" keeps changing throughout it.
    var topoInfoCollapseEl = document.getElementById("topoInfoCollapse");
    if (topoInfoCollapseEl) {
        ["show.bs.collapse", "hide.bs.collapse", "shown.bs.collapse", "hidden.bs.collapse"].forEach(function (evt) {
            topoInfoCollapseEl.addEventListener(evt, resizeTopoContainer);
        });
    }

    function isDarkTheme() {
        return document.documentElement.getAttribute("data-bs-theme") === "dark";
    }

    // Two hand-picked palettes (not literal CSS var() strings, since Cytoscape paints to a <canvas> and its style
    // values must be resolved colors, not CSS custom properties) matching the same dark/light glass look already
    // established for the other overlay panels on the Live Earth page.
    function palette() {
        return isDarkTheme() ? {
            master: "#3399ff", monitor: "#22d3ee", database: "#a78bfa", moverUp: "#2fb872", moverDown: "#5b6470",
            text: "#eee", edge: "#6b7684", hostBorder: "rgba(255,255,255,.25)", hostBg: "rgba(255,255,255,.03)"
        } : {
            master: "#0d6efd", monitor: "#0dcaf0", database: "#6f42c1", moverUp: "#198754", moverDown: "#adb5bd",
            text: "#1b1f24", edge: "#8a94a6", hostBorder: "rgba(0,0,0,.2)", hostBg: "rgba(0,0,0,.02)"
        };
    }

    function buildStyle() {
        var pal = palette();
        return [
            { selector: "node[kind='host']", style: {
                "shape": "round-rectangle", "background-color": pal.hostBg, "border-width": 1,
                "border-style": "dashed", "border-color": pal.hostBorder, "label": "data(label)",
                "text-valign": "top", "text-halign": "center", "text-margin-y": -6,
                "font-size": 11, "font-weight": 600, "color": pal.text, "padding": "22px"
            } },
            { selector: "node[kind!='host']", style: {
                "shape": "round-rectangle", "width": 118, "height": "data(boxHeight)", "label": "data(label)",
                "text-valign": "center", "text-halign": "center", "text-wrap": "wrap", "text-max-width": 108,
                "font-size": 10.5, "font-weight": 600, "color": "#fff", "border-width": 2, "border-color": "#fff"
            } },
            { selector: "node[kind='master']", style: { "background-color": pal.master } },
            { selector: "node[kind='monitor']", style: { "background-color": pal.monitor } },
            { selector: "node[kind='database']", style: { "background-color": pal.database, "shape": "round-hexagon" } },
            // Data Mover boxes list one "plugin:port" entry per running plugin (ecproxy, ftp, http, ...), so the
            // ports line's length varies per-server and a fixed height clips it on movers running several
            // plugins. Cytoscape's own "label" auto-sizing keyword would grow the box to fit, but its dimensions
            // are resolved lazily (on the next render pass) rather than synchronously when the node is added -
            // an edge connected to a node whose "label" size hasn't resolved yet renders against a stale (zero)
            // bounding box and looks like a missing arrow until something else dirties that node (e.g. dragging
            // it). "boxHeight" is a plain number computed synchronously in buildElements() (see
            // estimateLabelLines()) - like node position, it's available immediately, so edges route correctly
            // from the very first render instead of only after a manual nudge.
            { selector: "node[kind='mover']", style: { "height": "data(boxHeight)" } },
            { selector: "node[kind='mover'][up]", style: { "background-color": pal.moverUp } },
            { selector: "node[kind='mover'][!up]", style: {
                "background-color": pal.moverDown, "border-style": "dashed", "text-opacity": 0.85
            } },
            // Colors the ring around each Data Mover node by its TransferGroup (data(groupColor) is a hex string
            // computed per-group in JS - see groupColorFor()), so movers sharing the same TransferGroup are
            // visually identifiable at a glance regardless of where they end up in the layout.
            { selector: "node[kind='mover'][groupColor]", style: {
                "border-width": 4, "border-color": "data(groupColor)"
            } },
            { selector: "edge", style: {
                "curve-style": "bezier", "width": 2, "line-color": pal.edge, "target-arrow-color": pal.edge,
                "target-arrow-shape": "triangle", "arrow-scale": 1, "label": "data(label)", "font-size": 9,
                "color": pal.text, "text-background-color": isDarkTheme() ? "#1b1f24" : "#fff",
                "text-background-opacity": 0.85, "text-background-padding": 2
            } },
            { selector: "edge[down]", style: { "line-style": "dashed", "line-color": pal.moverDown,
                "target-arrow-color": pal.moverDown } }
        ];
    }

    function shortHost(h) {
        if (!h) { return "unknown"; }
        return h.length > 22 ? h.substring(0, 20) + "\u2026" : h;
    }

    function pluginPortsLabel(p) {
        if (p.ports && p.ports.length) { return p.ports.join("/"); }
        return p.port != null ? String(p.port) : "";
    }

    function pluginSummary(plugins) {
        if (!plugins || !plugins.length) { return ""; }
        return plugins.map(function (p) {
            var ports = pluginPortsLabel(p);
            return p.ref + (ports ? (":" + ports) : "");
        }).join(", ");
    }

    function locationLabel(info) {
        var location = info && info.physicalLocation;
        if (!location || !location.value) { return ""; }
        var chars = Array.from(location.value);
        var shortValue = chars.length > 32 ? chars.slice(0, 31).join("") + "\u2026" : location.value;
        return "\n" + shortValue + (location.stale ? " (stale)" : "");
    }

    function systemHeight(base, info) {
        if (!info.physicalLocation || !info.physicalLocation.value) { return base; }
        // Reserve room for long unbroken tokens as well as ordinary words, without resizing existing plain nodes.
        var lines = locationLabel(info).slice(1).split("\n").reduce(function (count, line) {
            return count + Math.ceil(Array.from(line).length / CHARS_PER_LINE);
        }, 0);
        return base + lines * 14;
    }

    // Rough estimate of how many lines a Cytoscape "text-wrap:wrap" label will render as, so a mover box's
    // height can be sized to fit *before* the node is added (see the comment on node[kind='mover'] in
    // buildStyle()) instead of relying on Cytoscape's own lazy "label"-size resolution, which isn't ready in
    // time for edges connected to a freshly-added node. Doesn't need to be pixel-exact - only to never
    // undercount, since Cytoscape will still wrap/clip the actual text to fit the real "text-max-width".
    var CHARS_PER_LINE = 15;
    function estimateLabelLines(label) {
        var totalLines = 0;
        label.split("\n").forEach(function (segment) {
            if (!segment) { totalLines += 1; return; }
            var lineLen = 0;
            var lines = 1;
            segment.split(" ").forEach(function (word) {
                var addLen = (lineLen ? 1 : 0) + word.length;
                if (lineLen > 0 && lineLen + addLen > CHARS_PER_LINE) {
                    lines += 1;
                    lineLen = word.length;
                } else {
                    lineLen += addLen;
                }
            });
            totalLines += lines;
        });
        return totalLines;
    }

    // Fixed, high-contrast palette cycled deterministically by TransferGroup name (via a simple string hash), so
    // the same group always gets the same color across refreshes/reloads without needing any server-side mapping.
    var GROUP_COLOR_PALETTE = [
        "#e6194b", "#3cb44b", "#ffe119", "#4363d8", "#f58231", "#911eb4",
        "#46f0f0", "#f032e6", "#bcf60c", "#fabebe", "#008080", "#e6beff",
        "#9a6324", "#800000", "#aaffc3", "#808000", "#ffd8b1", "#000075"
    ];

    var groupColorCache = {};
    function groupColorFor(groupName) {
        if (!groupName) { return null; }
        if (groupColorCache[groupName]) { return groupColorCache[groupName]; }
        var hash = 0;
        for (var i = 0; i < groupName.length; i++) {
            hash = (hash * 31 + groupName.charCodeAt(i)) >>> 0;
        }
        var color = GROUP_COLOR_PALETTE[hash % GROUP_COLOR_PALETTE.length];
        groupColorCache[groupName] = color;
        return color;
    }

    function buildElements(data) {
        var nodes = [];
        var edges = [];
        var hostIds = {};

        function hostNodeId(host) {
            var id = "host:" + (host || "unknown");
            if (!hostIds[id]) {
                hostIds[id] = true;
                nodes.push({ data: { id: id, kind: "host", label: shortHost(host) } });
            }
            return id;
        }

        var master = data.master || {};
        var database = data.database || {};
        var monitors = data.monitors || [];
        var movers = data.movers || [];

        var masterHostId = hostNodeId(master.host);
        var masterLabel = "Master Server\n" + pluginSummary(master.plugins);
        nodes.push({ data: {
            id: "master", kind: "master", parent: masterHostId,
            label: masterLabel + locationLabel(master),
            boxHeight: systemHeight(48, master),
            details: JSON.stringify(master)
        } });

        var dbHostId = hostNodeId(database.host);
        var dbLabel = "Database" + (database.port ? ("\n:" + database.port) : "");
        nodes.push({ data: {
            id: "database", kind: "database", parent: dbHostId, label: dbLabel + locationLabel(database),
            boxHeight: systemHeight(48, database),
            details: JSON.stringify(database)
        } });
        edges.push({ data: {
            id: "e-master-db", source: "master", target: "database",
            label: database.port ? ("JDBC:" + database.port) : "JDBC"
        } });

        monitors.forEach(function (monitor, idx) {
            var monitorHostId = hostNodeId(monitor.host);
            var nodeId = monitors.length > 1 ? ("monitor:" + (monitor.name || idx)) : "monitor";
            var monitorLabel = "Monitor Server\n" + pluginSummary(monitor.plugins);
            nodes.push({ data: {
                id: nodeId, kind: "monitor", parent: monitorHostId,
                label: monitorLabel + locationLabel(monitor),
                boxHeight: systemHeight(48, monitor),
                details: JSON.stringify(monitor)
            } });
            edges.push({ data: { id: "e-monitor-master-" + idx, source: nodeId, target: "master", label: "RMI" } });
        });

        movers.forEach(function (mover, idx) {
            var moverHostId = hostNodeId(mover.host);
            var nodeId = "mover:" + mover.name;
            var up = !!mover.up;
            var portsLabel = mover.plugins && mover.plugins.length
                ? pluginSummary(mover.plugins)
                : (mover.port ? ("ecproxy:" + mover.port) : "");
            var moverLabel = "Data Mover\n" + mover.name + (portsLabel ? ("\n" + portsLabel) : "");
            // Base height (58) is the original fixed box size, already comfortable for the common 3-line case
            // (Data Mover / name / ports) - only grow it when the ports line wraps past that.
            var moverLines = estimateLabelLines(moverLabel);
            var moverData = {
                id: nodeId, kind: "mover", parent: moverHostId, up: up,
                transferGroup: mover.transferGroup || "",
                label: moverLabel + locationLabel(mover),
                boxHeight: systemHeight(Math.max(58, 58 + (moverLines - 3) * 14), mover),
                details: JSON.stringify(mover)
            };
            var groupColor = groupColorFor(mover.transferGroup);
            if (groupColor) { moverData.groupColor = groupColor; }
            nodes.push({ data: moverData });
            edges.push({ data: {
                id: "e-master-mover-" + idx, source: "master", target: nodeId,
                label: mover.port ? ("ecproxy:" + mover.port) : "", down: !up
            } });
            if (mover.rmiConnected) {
                edges.push({ data: { id: "e-mover-master-" + idx, source: nodeId, target: "master", label: "RMI" } });
            }
        });

        return nodes.concat(edges);
    }

    function showDetail(node) {
        selectedDetailId = node.id();
        var details;
        try { details = JSON.parse(node.data("details") || "{}"); } catch (e) { details = {}; }
        var kind = node.data("kind");
        var title = { master: "Master Server", monitor: "Monitor Server", database: "Database", mover: "Data Mover" }[kind]
            || "Details";
        var subName = details.name || details.nickName;
        document.getElementById("topoDetailTitle").textContent = title + (subName ? (" \u2014 " + subName) : "");
        var body = document.getElementById("topoDetailBody");
        body.innerHTML = "";
        function addRow(label, value) {
            var dt = document.createElement("dt"); dt.textContent = label;
            var dd = document.createElement("dd"); dd.textContent = value;
            body.appendChild(dt); body.appendChild(dd);
        }
        if (details.host) { addRow("Host", details.host); }
        if (details.port) { addRow("Port", String(details.port)); }
        function addLocation(location, prefix) {
            if (!location) { return; }
            addRow(prefix + "Physical location", location.value || (location.status === "NOT_CONFIGURED"
                ? "Not configured in SNMP" : "Location unavailable"));
            addRow(prefix + "Location status", (location.stale && location.value ? "Stale \u2014 " : "")
                + (location.statusLabel || location.status) + " (SNMP sysLocation)");
            if (location.lastSuccess) { addRow(prefix + "Last verified", location.lastSuccess); }
            if (location.lastAttempt) { addRow(prefix + "Last attempt", location.lastAttempt); }
        }
        if (kind !== "database" || !details.nodes || details.nodes.length <= 1) {
            addLocation(details.physicalLocation, "");
        }
        if (kind === "mover") {
            if (details.transferGroup) { addRow("Transfer Group", details.transferGroup); }
            addRow("Enabled", details.active ? "Yes" : "No");
            addRow("Status", details.up ? "Up" : "Down");
        }
        if (kind === "database") {
            addRow("Reachable", details.up ? "Yes" : "No");
            if (details.nodes && details.nodes.length > 1) {
                addRow("Cluster nodes", details.nodes.map(function (n) {
                    return n.host + (n.port ? (":" + n.port) : "");
                }).join(", "));
                details.nodes.forEach(function (n) {
                    addLocation(n.physicalLocation, n.host + (n.port ? ":" + n.port : "") + " \u2014 ");
                });
            }
        }
        if (details.plugins && details.plugins.length) {
            details.plugins.forEach(function (p) {
                var ports = pluginPortsLabel(p);
                addRow((p.name || p.ref) + " plugin", (ports ? ("port " + ports + ", ") : "") + (p.status || "unknown"));
            });
        }
        document.getElementById("topoDetailPanel").style.display = "block";
    }

    // Which component types/Transfer Groups are currently shown (see the Filter dropdown in the toolbar), remembered
    // across page visits/reloads the same way node positions and the refresh interval already are. "groups: null"
    // means "all groups" (the default) - it's only materialized into an explicit array once the user actually
    // unchecks one, so any Transfer Group added later is included automatically rather than silently hidden.
    var FILTERS_STORAGE_KEY = "topoFilters";
    var DEFAULT_FILTERS = { master: true, monitors: true, database: true, movers: true, groups: null };

    function loadFilters() {
        try {
            var saved = JSON.parse(localStorage.getItem(FILTERS_STORAGE_KEY));
            if (saved && typeof saved === "object") {
                return {
                    master: saved.master !== false,
                    monitors: saved.monitors !== false,
                    database: saved.database !== false,
                    movers: saved.movers !== false,
                    groups: Array.isArray(saved.groups) ? saved.groups : null
                };
            }
        } catch (e) {
            // Storage unavailable/corrupt - fall through to defaults.
        }
        return { master: true, monitors: true, database: true, movers: true, groups: null };
    }

    var topoFilters = loadFilters();

    function saveFilters() {
        try {
            localStorage.setItem(FILTERS_STORAGE_KEY, JSON.stringify(topoFilters));
        } catch (e) {
            // Storage full/unavailable - the filter simply won't be remembered next time.
        }
    }

    // Removes nodes/edges hidden by the current filter from a just-built element list: Master/Monitor(s)/Database
    // are dropped wholesale per their checkbox, Data Movers additionally per the Transfer Group checklist, any edge
    // referencing a now-missing node is dropped along with it (this is how, e.g., unchecking Master Server also
    // removes the Master<->Mover arrows without any extra bookkeeping), and any "host" compound box left with no
    // remaining visible child is dropped too so it doesn't show up as an empty outline.
    function applyFilters(elements) {
        var nodesById = {};
        elements.forEach(function (el) { if (!el.data.source) { nodesById[el.data.id] = el; } });
        function isVisible(el) {
            var kind = el.data.kind;
            if (kind === "master") { return topoFilters.master; }
            if (kind === "monitor") { return topoFilters.monitors; }
            if (kind === "database") { return topoFilters.database; }
            if (kind === "mover") {
                if (!topoFilters.movers) { return false; }
                return !topoFilters.groups || topoFilters.groups.indexOf(el.data.transferGroup || "") !== -1;
            }
            return true; // "host" - decided below, once we know whether any child of it survives
        }
        var excludedIds = {};
        Object.keys(nodesById).forEach(function (id) {
            var el = nodesById[id];
            if (el.data.kind !== "host" && !isVisible(el)) { excludedIds[id] = true; }
        });
        var hostHasVisibleChild = {};
        Object.keys(nodesById).forEach(function (id) {
            var el = nodesById[id];
            if (el.data.kind && el.data.kind !== "host" && el.data.parent && !excludedIds[id]) {
                hostHasVisibleChild[el.data.parent] = true;
            }
        });
        Object.keys(nodesById).forEach(function (id) {
            var el = nodesById[id];
            if (el.data.kind === "host" && !hostHasVisibleChild[id]) { excludedIds[id] = true; }
        });
        return elements.filter(function (el) {
            return el.data.source
                ? !excludedIds[el.data.source] && !excludedIds[el.data.target]
                : !excludedIds[el.data.id];
        });
    }

    // Distinct Transfer Group names currently reported by the Movers (blank/ungrouped movers are represented by "").
    function currentGroupNames(data) {
        var seen = {};
        var names = [];
        (data.movers || []).forEach(function (m) {
            var g = m.transferGroup || "";
            if (!seen[g]) { seen[g] = true; names.push(g); }
        });
        names.sort(function (a, b) { return a.localeCompare(b); });
        return names;
    }

    // Rebuilds the Transfer Group checklist inside the Filter dropdown from the latest data (cheap - only a
    // handful of groups typically exist - so it's simply redone on every render() rather than diffed).
    function rebuildGroupFilterList(data) {
        var container = document.getElementById("topoFilterGroupList");
        var names = currentGroupNames(data);
        container.innerHTML = "";
        names.forEach(function (g) {
            var included = !topoFilters.groups || topoFilters.groups.indexOf(g) !== -1;
            var domId = "topoFilterGroup-" + (g ? g.replace(/[^a-zA-Z0-9_-]/g, "_") : "none");
            var wrap = document.createElement("div");
            wrap.className = "form-check";
            wrap.innerHTML = '<input class="form-check-input" type="checkbox" id="' + domId + '"' + (included ? " checked" : "") + '>'
                + '<label class="form-check-label" for="' + domId + '" style="font-size:.78rem;">'
                + '<span class="dot" style="background:' + (groupColorFor(g) || "#6c757d") + ';"></span>'
                + (g || "(No group)") + "</label>";
            container.appendChild(wrap);
            wrap.querySelector("input").addEventListener("change", function () {
                if (topoFilters.groups === null) { topoFilters.groups = names.slice(); }
                var idx = topoFilters.groups.indexOf(g);
                if (this.checked && idx === -1) { topoFilters.groups.push(g); }
                if (!this.checked && idx !== -1) { topoFilters.groups.splice(idx, 1); }
                if (names.every(function (n) { return topoFilters.groups.indexOf(n) !== -1; })) {
                    topoFilters.groups = null; // every known group checked again -> back to "all" (auto-includes future groups)
                }
                saveFilters();
                syncFilterUiState();
                render(lastRenderData, false);
            });
        });
    }

    // Reflects the current topoFilters state onto the checkboxes/badge, without triggering their change handlers.
    function syncFilterUiState() {
        document.getElementById("topoFilterMaster").checked = topoFilters.master;
        document.getElementById("topoFilterMonitors").checked = topoFilters.monitors;
        document.getElementById("topoFilterDatabase").checked = topoFilters.database;
        document.getElementById("topoFilterMovers").checked = topoFilters.movers;
        var groupsWrap = document.getElementById("topoFilterGroupsWrap");
        groupsWrap.style.opacity = topoFilters.movers ? "1" : ".5";
        groupsWrap.querySelectorAll("input").forEach(function (cb) { cb.disabled = !topoFilters.movers; });
        var isDefault = topoFilters.master && topoFilters.monitors && topoFilters.database && topoFilters.movers
            && topoFilters.groups === null;
        document.getElementById("topoFilterBtn").classList.toggle("topo-filter-active", !isDefault);
    }

    // Node positions the user has manually dragged, remembered across page visits/reloads (same pattern as
    // REFRESH_STORAGE_KEY below) - keyed by node id, storing raw Cytoscape model coordinates. Since the diagram is
    // always re-fit (scaled/panned) to the container after being laid out, coordinates remain a faithful relative
    // arrangement even if the browser window size differs from when they were saved.
    var NODE_POSITIONS_STORAGE_KEY = "topoNodePositions";

    function loadSavedPositions() {
        try {
            return JSON.parse(localStorage.getItem(NODE_POSITIONS_STORAGE_KEY)) || {};
        } catch (e) {
            return {};
        }
    }

    function saveAllPositions() {
        if (!cy) { return; }
        var saved = loadSavedPositions();
        cy.nodes("[kind!='host']").forEach(function (node) {
            var pos = node.position();
            saved[node.id()] = { x: pos.x, y: pos.y };
        });
        try {
            localStorage.setItem(NODE_POSITIONS_STORAGE_KEY, JSON.stringify(saved));
        } catch (e) {
            // Storage full/unavailable - the rearrangement simply won't be remembered next time.
        }
    }

    // Raw JSON from the last successful /do/monitoring/topology/data fetch, kept around purely so the
    // "Reset layout" toolbar button (see resetLayout()) can rebuild the diagram on demand without waiting for
    // the next auto-refresh tick.
    var lastRenderData = null;

    // Discards any manually-dragged positions (both this browser's saved ones and whatever the user just dragged
    // in the current view) and re-lays the diagram out from scratch using computeDefaultPositions() - i.e. Master/
    // Monitor/Database/Data-Mover-by-TransferGroup, exactly as a brand new visit to this page would look.
    function resetLayout() {
        try {
            localStorage.removeItem(NODE_POSITIONS_STORAGE_KEY);
        } catch (e) {
            // Storage unavailable - nothing was saved anyway, so there's nothing to clear.
        }
        if (!cy || !lastRenderData) { return; }
        topoFittedAll = false;
        render(lastRenderData, true);
    }

    // Default first-time layout (used only for a node id that has no saved position yet): Master Server top-center,
    // Database top-right, Monitor Server(s) top-left, and Data Movers below. A Monitor sharing a host with a Data
    // Mover or the Master is grouped with it instead (same host = same box), so in practice this only places a
    // Monitor top-left when it runs on its own dedicated host - i.e. it isn't "external" to anything else.
    // Data Movers are arranged in vertical columns by TransferGroup (one column per group, movers of that group
    // stacked top-to-bottom within it), with the group columns themselves laid out left-to-right below the Master
    // Server - rather than one long horizontal row - so the diagram stays as narrow/scannable as possible even with
    // many movers, and every mover in a given group (already colour-coded via groupColorFor()) is visually grouped
    // together too.
    function computeDefaultPositions(nodes) {
        var childrenByHost = {};
        nodes.forEach(function (n) {
            if (n.data.kind && n.data.kind !== "host" && n.data.parent) {
                (childrenByHost[n.data.parent] = childrenByHost[n.data.parent] || []).push(n);
            }
        });
        var BUCKET_RANK = { master: 0, database: 1, mover: 2, monitor: 3 };
        var BUCKET_NAME = { master: "top-center", database: "top-right", mover: "bottom", monitor: "top-left" };
        var hostsByBucket = { "top-left": [], "top-center": [], "top-right": [], bottom: [] };
        Object.keys(childrenByHost).forEach(function (hostId) {
            var bestKind = "monitor";
            var bestRank = 99;
            childrenByHost[hostId].forEach(function (n) {
                var rank = BUCKET_RANK[n.data.kind];
                if (rank !== undefined && rank < bestRank) { bestRank = rank; bestKind = n.data.kind; }
            });
            hostsByBucket[BUCKET_NAME[bestKind]].push(hostId);
        });

        function groupOf(hostId) {
            var mover = childrenByHost[hostId].filter(function (n) { return n.data.kind === "mover"; })[0];
            return (mover && mover.data.transferGroup) || "";
        }
        hostsByBucket.bottom.sort(function (a, b) {
            return groupOf(a).localeCompare(groupOf(b)) || a.localeCompare(b);
        });

        var BUCKET_BASE_X = { "top-left": 60, "top-center": 640, "top-right": 1200 };
        // Monitor(s) top-left and the Database top-right sit a bit *above* the Master Server itself (lower Y),
        // rather than all three sharing the same row - so the Master reads as the visually central/anchor node,
        // flanked by (and slightly below) the other two rather than lined up flatly alongside them.
        var BUCKET_Y = { "top-left": 40, "top-center": 110, "top-right": 40 };
        var HOST_SPACING_X = 260;
        var CHILD_SPACING_Y = 90;

        var positions = {};
        ["top-left", "top-center", "top-right"].forEach(function (bucket) {
            hostsByBucket[bucket].forEach(function (hostId, hostIdx) {
                var x = BUCKET_BASE_X[bucket] + hostIdx * HOST_SPACING_X;
                var y = BUCKET_Y[bucket];
                var previousHeight = 0;
                childrenByHost[hostId].forEach(function (n, childIdx) {
                    if (childIdx) {
                        y += Math.max(CHILD_SPACING_Y, (previousHeight + n.data.boxHeight) / 2 + 20);
                    }
                    positions[n.data.id] = { x: x, y: y };
                    previousHeight = n.data.boxHeight;
                });
            });
        });

        // Bottom bucket (Data Movers): one column per TransferGroup, hosts of that group stacked vertically within
        // it (hostsByBucket.bottom is already sorted group-then-host, so column order follows group name order,
        // blank/ungrouped movers first). A running per-group Y cursor (rather than a uniform "row index * spacing")
        // correctly accounts for hosts that have more than one child stacked inside them (e.g. a Monitor co-located
        // with a Data Mover on the same host). The vertical spacing here is deliberately larger than
        // CHILD_SPACING_Y above: each Data Mover sits inside its own "host" box (dashed border, DNS name label
        // floating just above it via text-valign:top/text-margin-y), which needs more headroom than a bare node
        // does or the label of one mover collides with the box of the mover stacked right above it.
        var BOTTOM_BASE_X = 60;
        var BOTTOM_BASE_Y = 440;
        var GROUP_SPACING_X = 260;
        var MOVER_SPACING_Y = 150;
        var groupColumnIndex = {};
        var groupYCursor = {};
        hostsByBucket.bottom.forEach(function (hostId) {
            var g = groupOf(hostId);
            if (!(g in groupColumnIndex)) {
                groupColumnIndex[g] = Object.keys(groupColumnIndex).length;
                groupYCursor[g] = BOTTOM_BASE_Y;
            }
            var x = BOTTOM_BASE_X + groupColumnIndex[g] * GROUP_SPACING_X;
            childrenByHost[hostId].forEach(function (n) {
                positions[n.data.id] = { x: x, y: groupYCursor[g] };
                groupYCursor[g] += Math.max(MOVER_SPACING_Y, n.data.boxHeight + 92);
            });
        });
        return positions;
    }

    function initCy() {
        cy = cytoscape({
            container: document.getElementById("topoCy"),
            style: buildStyle(),
            layout: { name: "grid" },
            wheelSensitivity: 0.2
        });
        cy.on("tap", "node[kind!='host']", function (evt) { showDetail(evt.target); });
        // Persist manual rearrangement (dragging a node, or a whole host box which drags its children with it) so
        // it survives navigating away and back, or reloading the page.
        cy.on("dragfree", "node", function () { saveAllPositions(); });
    }

    function elementIdSignature(elements) {
        // Used to detect whether the topology's shape (which nodes/edges exist) changed between
        // refreshes, as opposed to just data (status/labels) changing on the same nodes/edges.
        return elements.map(function (el) { return el.data.id; }).sort().join("|");
    }

    // See the "fit: true" -> fitTopRow() switch below: which host boxes belong to the "bottom" (Data Mover) row
    // is decided the same way as in computeDefaultPositions() - any host that has a Data Mover child is a Data
    // Mover host, regardless of whether a Monitor also happens to share that same host.
    var topoFittedAll = false;

    function computeBottomHostIds() {
        var ids = {};
        cy.nodes("[kind='mover']").forEach(function (n) {
            var parent = n.data("parent");
            if (parent) { ids[parent] = true; }
        });
        return ids;
    }

    function fitTopRow() {
        var bottomHostIds = computeBottomHostIds();
        var topRow = cy.nodes().filter(function (n) {
            var hostId = n.data("kind") === "host" ? n.id() : n.data("parent");
            return !(hostId && bottomHostIds[hostId]);
        });
        if (topRow.length && topRow.length < cy.nodes().length) {
            cy.fit(topRow, 40);
            // Don't let a lone Master box (few/no other top-row elements) zoom in ridiculously far either.
            if (cy.zoom() > 1.3) { cy.zoom(1.3); }
            alignTopRow(topRow);
        } else {
            cy.fit(cy.elements(), 30);
        }
    }

    // cy.fit()/cy.center() place their target elements dead-centre of the viewport - fine when the target *is*
    // the whole diagram, but here it wastes roughly half of any leftover width/height as pure empty margin above
    // and to the left of the top row, instead of using the whole container to preview the Data Mover groups that
    // extend further down (and to the right, one column per TransferGroup) below/beside it. Anchor the top row's
    // own top-left corner near the container's top-left corner (small fixed padding) instead.
    function alignTopRow(topRow) {
        var PADDING = 40;
        var zoom = cy.zoom();
        var bb = topRow.boundingBox();
        var pan = cy.pan();
        var renderedLeft = bb.x1 * zoom + pan.x;
        var renderedTop = bb.y1 * zoom + pan.y;
        cy.pan({ x: pan.x + (PADDING - renderedLeft), y: pan.y + (PADDING - renderedTop) });
    }

    function fitAll() {
        cy.fit(cy.elements(), 30);
    }

    // "Fit all"/"zoom back" only make sense when there's at least one Data Mover currently on the diagram -
    // otherwise the "top row" *is* the whole diagram, and toggling between the two view modes does nothing.
    // Disable the button in that case (e.g. the Filter dropdown has Data Movers unchecked), and snap the toggle
    // itself back to its default "zoom out" state/icon so it isn't left showing "zoom back" for a view that no
    // longer exists.
    function updateFitAllBtnState(hasVisibleMovers) {
        var btn = document.getElementById("topoFitAllBtn");
        btn.disabled = !hasVisibleMovers;
        if (!hasVisibleMovers) {
            topoFittedAll = false;
            btn.querySelector("i").className = "bi bi-arrows-angle-expand";
            btn.title = "No Data Movers shown - adjust the Filter to zoom out";
        } else {
            btn.title = topoFittedAll ? "Zoom back to Master/Monitor/Database" : "Zoom out to see all Data Movers";
        }
    }

    function render(data, forceDefault) {
        var hasAny = data && (data.master || (data.movers && data.movers.length));
        if (!hasAny) {
            document.getElementById("topoEmptyStateMessage").textContent = "No topology data available yet.";
            document.getElementById("topoEmptyState").style.display = "flex";
            return;
        }
        lastRenderData = data;
        if (!cy) { initCy(); }
        cy.style(buildStyle());
        rebuildGroupFilterList(data);

        var moverCount = (data.movers || []).length;
        var upCount = (data.movers || []).filter(function (m) { return m.up; }).length;
        document.getElementById("topoSubtitle").textContent = moverCount
            ? (upCount + "/" + moverCount + " Data Movers up")
            : "No Data Movers registered";

        var elements = applyFilters(buildElements(data));
        updateFitAllBtnState(elements.some(function (el) { return !el.data.source && el.data.kind === "mover"; }));
        if (!elements.length) {
            // Every component type/Transfer Group is currently unchecked in the Filter dropdown: nothing to lay
            // out, so clear the canvas and show a distinct message rather than the generic "no data" one.
            if (cy) { cy.elements().remove(); }
            cy.scratch("_topoSignature", null);
            document.getElementById("topoEmptyStateMessage").textContent = "No components match the current filter.";
            document.getElementById("topoEmptyState").style.display = "flex";
            return;
        }
        document.getElementById("topoEmptyState").style.display = "none";

        var signature = elementIdSignature(elements);
        // forceDefault (see resetLayout()) always takes the "rebuild from scratch" branch below, even when the
        // shape hasn't changed, so a manual "Reset layout" request also works when nothing else about the
        // topology changed since the last refresh.
        var sameShape = !forceDefault && cy.scratch("_topoSignature") === signature && cy.elements().length > 0;

        if (sameShape) {
            // Same components/hosts as last time: update each element's data/classes in place so
            // positions are preserved - avoids reshuffling the force-directed layout (and the
            // resulting crossed/overlapping edges) on every periodic auto-refresh.
            elements.forEach(function (el) {
                var ele = cy.getElementById(el.data.id);
                if (ele.length) { ele.data(el.data); }
            });
        } else {
            var savedPositions = forceDefault ? {} : loadSavedPositions();
            var defaultPositions = computeDefaultPositions(elements.filter(function (el) { return !el.data.source; }));
            elements.forEach(function (el) {
                if (el.data.source) { return; } // edge, not a node
                var pos = savedPositions[el.data.id] || defaultPositions[el.data.id];
                if (pos) { el.position = { x: pos.x, y: pos.y }; }
            });
            cy.elements().remove();
            cy.add(elements);
            cy.layout({ name: "preset" }).run();
            // Was "fit: true" (fit the *whole* diagram into the viewport) - but with lots of Data Movers that
            // squeezes the Master/Monitor/Database boxes down to an unreadably tiny size just so all the movers
            // fit too. Zoom to the top row instead (see fitTopRow()) so those boxes stay legible on first paint;
            // the movers laid out below simply extend past the bottom of the viewport, reachable by dragging/
            // scrolling (standard Cytoscape panning, already enabled) - "Fit all" in the toolbar undoes this.
            topoFittedAll = false;
            fitTopRow();
        }
        cy.scratch("_topoSignature", signature);
        if (selectedDetailId) {
            var selected = cy.getElementById(selectedDetailId);
            if (selected.length && document.getElementById("topoDetailPanel").style.display !== "none") {
                showDetail(selected);
            } else if (!selected.length) {
                document.getElementById("topoDetailPanel").style.display = "none";
                selectedDetailId = null;
            }
        }
    }

    function refresh(manual) {
        fetch(document.getElementById("topoHeader").dataset.topologyUrl, { cache: "no-store" })
            .then(function (resp) {
                if (!resp.ok) { throw new Error("HTTP " + resp.status); }
                // A logged-out/expired session is served the HTML login page (still HTTP 200) instead of JSON, so
                // detect that here and surface a clear "please reload/login" message instead of retrying forever.
                var contentType = resp.headers.get("content-type") || "";
                if (contentType.indexOf("json") === -1) {
                    throw new Error("SESSION_EXPIRED");
                }
                return resp.json();
            })
            .then(function (data) {
                render(data);
            })
            .catch(function (err) {
                console.error("Failed to load system topology", err);
                var sessionExpired = err && err.message === "SESSION_EXPIRED";
                if (sessionExpired && refreshTimer) {
                    // No point polling further until the user logs back in - stop burning requests.
                    clearInterval(refreshTimer);
                    refreshTimer = null;
                }
                document.getElementById("topoSubtitle").textContent = sessionExpired
                    ? "Session expired - please reload the page to log in again"
                    : "Failed to load topology - will retry";
            });
    }

    document.getElementById("topoRefreshBtn").addEventListener("click", function () { refresh(true); });
    document.getElementById("topoFitAllBtn").addEventListener("click", function () {
        if (!cy) { return; }
        topoFittedAll = !topoFittedAll;
        var icon = this.querySelector("i");
        if (topoFittedAll) {
            fitAll();
            icon.className = "bi bi-arrows-angle-contract";
            this.title = "Zoom back to Master/Monitor/Database";
        } else {
            fitTopRow();
            icon.className = "bi bi-arrows-angle-expand";
            this.title = "Zoom out to see all Data Movers";
        }
    });
    document.getElementById("topoResetLayoutBtn").addEventListener("click", function () {
        resetLayout();
        // Also restore this toolbar button's own icon/label back to its "top row" default, since resetLayout()
        // always re-fits to the top row (see resetLayout()/topoFittedAll = false above).
        var fitAllBtn = document.getElementById("topoFitAllBtn");
        fitAllBtn.querySelector("i").className = "bi bi-arrows-angle-expand";
        fitAllBtn.title = "Zoom out to see all Data Movers";
    });
    // Filter dropdown: Master/Monitors/Database/Movers checkboxes (the Transfer Group checklist itself is wired
    // per-checkbox inside rebuildGroupFilterList(), since it's rebuilt from the data on every render()).
    [["topoFilterMaster", "master"], ["topoFilterMonitors", "monitors"], ["topoFilterDatabase", "database"],
        ["topoFilterMovers", "movers"]].forEach(function (pair) {
        document.getElementById(pair[0]).addEventListener("change", function () {
            topoFilters[pair[1]] = this.checked;
            saveFilters();
            syncFilterUiState();
            if (lastRenderData) { render(lastRenderData, false); }
        });
    });
    document.getElementById("topoFilterGroupsAll").addEventListener("click", function (evt) {
        evt.preventDefault();
        topoFilters.groups = null;
        saveFilters();
        syncFilterUiState();
        rebuildGroupFilterList(lastRenderData || {});
        if (lastRenderData) { render(lastRenderData, false); }
    });
    document.getElementById("topoFilterGroupsNone").addEventListener("click", function (evt) {
        evt.preventDefault();
        topoFilters.groups = [];
        saveFilters();
        syncFilterUiState();
        rebuildGroupFilterList(lastRenderData || {});
        if (lastRenderData) { render(lastRenderData, false); }
    });
    document.getElementById("topoFilterResetBtn").addEventListener("click", function () {
        topoFilters = { master: true, monitors: true, database: true, movers: true, groups: null };
        saveFilters();
        syncFilterUiState();
        rebuildGroupFilterList(lastRenderData || {});
        if (lastRenderData) { render(lastRenderData, false); }
    });
    syncFilterUiState();
    document.getElementById("topoFullscreenBtn").addEventListener("click", function () {
        var el = document.getElementById("topoContainer");
        if (!document.fullscreenElement) {
            (el.requestFullscreen || el.webkitRequestFullscreen || function () {}).call(el);
        } else {
            (document.exitFullscreen || document.webkitExitFullscreen || function () {}).call(document);
        }
    });
    // Many mobile browsers (most notably iOS Safari) don't implement the Fullscreen API for arbitrary elements
    // at all (only <video> supports it there), so the button above silently does nothing on those devices. Feature
    // -detect support up front and hide the button entirely when it wouldn't work, rather than leave a dead control
    // around - it's then also automatically left out of the mobile "..." actions menu (see rebuildTopoActionsMenu()
    // below, which skips any icon-bar button that isn't visible).
    (function () {
        var docEl = document.documentElement;
        var fullscreenSupported = !!(document.fullscreenEnabled || document.webkitFullscreenEnabled) &&
            !!(docEl.requestFullscreen || docEl.webkitRequestFullscreen);
        if (!fullscreenSupported) {
            document.getElementById("topoFullscreenBtn").style.display = "none";
        }
    }());
    document.addEventListener("fullscreenchange", function () {
        if (cy) { cy.resize(); topoFittedAll ? fitAll() : fitTopRow(); }
    });

    new MutationObserver(function () { if (cy) { cy.style(buildStyle()); } }).observe(document.documentElement, {
        attributes: true, attributeFilter: ["data-bs-theme"]
    });

    // Auto-refresh interval: purely client-side (no page reload, just re-fetching the JSON feed), remembered in
    // localStorage like other per-user UI preferences in this app (e.g. "monHeaderCols" on /do/monitoring).
    var REFRESH_STORAGE_KEY = "topoRefreshSeconds";
    var DEFAULT_REFRESH_SECONDS = 30;

    function applyRefreshInterval(seconds) {
        if (refreshTimer) { clearInterval(refreshTimer); refreshTimer = null; }
        if (seconds > 0) { refreshTimer = setInterval(function () { refresh(false); }, seconds * 1000); }
        document.querySelectorAll(".topo-refresh-pill").forEach(function (pill) {
            pill.classList.toggle("active", parseInt(pill.dataset.value, 10) === seconds);
        });
        localStorage.setItem(REFRESH_STORAGE_KEY, String(seconds));
    }

    document.querySelectorAll(".topo-refresh-pill").forEach(function (pill) {
        pill.addEventListener("click", function (evt) {
            evt.preventDefault();
            applyRefreshInterval(parseInt(pill.dataset.value, 10));
        });
    });

    var savedRefreshSeconds = parseInt(localStorage.getItem(REFRESH_STORAGE_KEY), 10);
    if (isNaN(savedRefreshSeconds)) { savedRefreshSeconds = DEFAULT_REFRESH_SECONDS; }

    refresh(false);
    applyRefreshInterval(savedRefreshSeconds);
    // Phone-only legend toggle (see the "@media (max-width:700px)" rules above): the legend defaults to hidden
    // below that breakpoint via CSS alone, replaced by this small pill - so it never covers a large chunk of the
    // diagram on a small device unless the user explicitly asks to see it.
    var topoLegendPanel = document.getElementById("topoLegend");
    var topoLegendToggleBtn = document.getElementById("topoLegendToggleBtn");
    var topoLegendToggleIcon = topoLegendToggleBtn.querySelector("i");
    var topoLegendToggleLabel = document.getElementById("topoLegendToggleLabel");
    topoLegendToggleBtn.addEventListener("click", function () {
        var isOpen = topoLegendPanel.classList.toggle("topo-legend-open");
        topoLegendToggleIcon.className = isOpen ? "bi bi-x-lg" : "bi bi-info-circle";
        topoLegendToggleLabel.textContent = isOpen ? "Hide" : "Legend";
        topoLegendToggleBtn.title = isOpen ? "Hide the legend" : "Show the legend";
    });

    // Mobile "..." actions menu (see the "@media (max-width:700px)" rule above): mirrors the icon-bar buttons
    // (Refresh now / Fit all / Reset layout / Fullscreen) so they stay reachable on phones, where the bar itself
    // is hidden because it doesn't fit next to the refresh-interval pills. Rebuilt every time the menu is opened
    // so it always reflects the live icon/title of each button (e.g. the Fit-all button toggles between
    // "Zoom out to see all Data Movers" and "Zoom back to Master/Monitor/Database").
    var topoActionsMenuEl = document.getElementById("topoActionsMenu");
    var topoActionsToggleEl = document.getElementById("topoActionsToggle");
    function rebuildTopoActionsMenu() {
        topoActionsMenuEl.innerHTML = "";
        Array.from(document.getElementById("topoIconBar").querySelectorAll("button.topo-icon-btn")).forEach(function (btn) {
            if (btn.style.display === "none") { return; }
            var li = document.createElement("li");
            var item = document.createElement("a");
            item.href = "#";
            item.className = "dropdown-item d-flex align-items-center gap-2" + (btn.disabled ? " disabled" : "");
            item.title = btn.title;
            var icon = btn.querySelector("i");
            item.innerHTML = (icon ? '<i class="' + icon.className + '"></i>' : "") + "<span>" + btn.title + "</span>";
            item.addEventListener("click", function (evt) {
                evt.preventDefault();
                if (!btn.disabled) { btn.click(); }
            });
            li.appendChild(item);
            topoActionsMenuEl.appendChild(li);
        });
    }
    topoActionsToggleEl.addEventListener("show.bs.dropdown", rebuildTopoActionsMenu);

    window.addEventListener("beforeunload", function () { if (refreshTimer) { clearInterval(refreshTimer); } });
}());
</script>

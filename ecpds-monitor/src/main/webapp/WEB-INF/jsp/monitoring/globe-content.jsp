<%@ page session="true" contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="nav" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<link rel="stylesheet" href="<c:out value="${pageContext.request.contextPath}"/>/cesium/Widgets/widgets.css" />
<style>
#globeHeader{display:flex;align-items:center;justify-content:space-between;gap:.75rem;flex-wrap:wrap;margin-bottom:.65rem;padding-bottom:.6rem;border-bottom:1px solid var(--bs-border-color);}
#globeHeader .title-group{display:flex;align-items:center;gap:.6rem;}
#globeActions{display:flex;align-items:center;gap:.5rem;}
#globeContainer:fullscreen #globeActions{position:absolute;top:10px;right:10px;z-index:30;max-width:calc(100% - 20px);flex-wrap:wrap;justify-content:flex-end;padding:.4rem;border-radius:8px;background:var(--bs-body-bg);box-shadow:0 2px 10px rgba(0,0,0,.25);}
#globeContainer:fullscreen #globeLegend,#globeContainer:fullscreen #globeLegendToggleBtn,#globeContainer:fullscreen #globeRightPanels{top:calc(var(--globe-toolbar-height,44px) + 20px);}
.globe-icon-btn{display:inline-flex;align-items:center;justify-content:center;width:30px;height:30px;padding:0;border:none;border-radius:6px;background:transparent;color:var(--bs-secondary-color,#6c757d);font-size:1rem;line-height:1;transition:background .15s ease,color .15s ease;}
.globe-icon-btn i{display:inline-flex;align-items:center;justify-content:center;width:100%;height:100%;}
.globe-icon-btn:hover{background:var(--bs-tertiary-bg,#f1f3f5);color:var(--bs-body-color,#212529);}
.globe-icon-btn:focus{outline:none;box-shadow:0 0 0 .15rem rgba(13,202,240,.35);}
.globe-icon-btn.active{color:#0dcaf0;background:rgba(13,202,240,.12);}
.globe-icon-btn[hidden]{display:none!important;}
.globe-icon-btn:disabled{opacity:.45;cursor:not-allowed;}
#globeStatusBadge{display:inline-flex;align-items:center;gap:.4rem;height:30px;padding:0 .7rem;border-radius:8px;font-size:.72rem;font-weight:600;line-height:1;letter-spacing:.01em;}
#globeStatusBadge::before{content:"";width:7px;height:7px;border-radius:50%;background:currentColor;opacity:.9;}
.globe-badge-connected{background:rgba(25,135,84,.15);color:#198754;}
.globe-badge-connecting{background:rgba(153,116,4,.15);color:#997404;}
.globe-badge-disconnected{background:rgba(220,53,69,.15);color:#dc3545;}
#globeHeader .title-group i{font-size:1.4rem;}
#globeHeader .title-text{font-size:1.05rem;font-weight:600;line-height:1.15;}
#globeHeader .title-text .btn{font-size:.75rem;margin-left:.35rem;vertical-align:1px;}
#globeHeader .subtitle{font-size:.76rem;color:var(--bs-secondary-color,#6c757d);}
#globeContainer{position:relative;width:100%;height:70vh;min-height:420px;border-radius:10px;overflow:hidden;box-shadow:0 2px 10px rgba(0,0,0,.15);}
#globeLegend{position:absolute;left:10px;top:10px;z-index:10;background:rgba(20,25,30,.72);color:#eee;border-radius:8px;padding:.5rem .75rem;font-size:.78rem;line-height:1.5;backdrop-filter:blur(2px);}
#globeLegend .dot{display:inline-block;width:9px;height:9px;border-radius:50%;margin-right:5px;}
/* The legend can be hidden with its close button and brought back with this pill (kept visible only while hidden). */
#globeLegendToggleBtn{display:flex;align-items:center;justify-content:center;gap:.35rem;height:36px;padding:0 .85rem;border-radius:18px;background:rgba(20,25,30,.86);color:#9fd6ff;border:1px solid rgba(255,255,255,.12);box-shadow:0 4px 14px rgba(0,0,0,.35);font-size:.76rem;font-weight:600;cursor:pointer;position:absolute;left:10px;top:10px;z-index:10;}
#globeLegendToggleBtn i{font-size:.95rem;}
.globe-panel-close{box-sizing:border-box;min-width:0!important;width:20px!important;height:20px!important;padding:0!important;margin:0!important;line-height:18px;text-align:center;border:0!important;border-radius:50%!important;background:transparent!important;box-shadow:none!important;color:inherit!important;opacity:.6;cursor:pointer;font-size:.9rem;z-index:2;position:absolute;top:4px;right:4px;}
#globeBottomRightPanels>#globeStatsPanel{position:relative;}
#globeStatsPanel .globe-panel-close{top:2px;right:2px;}
.globe-panel-close:hover{opacity:1;background:rgba(128,128,128,.3)!important;}
/* On phones the legend and KPI panel are moved out of the globe (see movePanelsForViewport()) and stacked below it,
   always visible, so they never cover the globe; their hide buttons and pills are not needed there. */
#globePhonePanels{display:none;}
@media (max-width:700px){
    #globePhonePanels{display:flex;flex-direction:column;gap:10px;margin-top:10px;}
    #globePhonePanels>.globe-phone-panel{position:static!important;display:block!important;width:100%!important;max-width:100%!important;max-height:none!important;box-sizing:border-box;margin:0;}
    #globePhonePanels .globe-panel-close{display:none!important;}
    #globeContainer #globeLegendToggleBtn,#globeContainer #globeStatsToggleBtn{display:none!important;}
}
#globeLegendToggleBtn.globe-toggle-hidden,#globeStatsToggleBtn.globe-toggle-hidden{display:none;}
#globeLegend.globe-collapsed,#globeStatsPanel.globe-collapsed{display:none;}
[data-bs-theme=light] #globeLegendToggleBtn{background:#f6f8fa;color:#0969da;border-color:rgba(0,0,0,.08);box-shadow:0 4px 14px rgba(0,0,0,.18);}
#globeBottomRightPanels{position:absolute;right:10px;bottom:10px;z-index:10;display:flex;flex-direction:column;align-items:flex-end;gap:10px;max-height:calc(100% - 20px);pointer-events:none;}
#globeBottomRightPanels>div,#globeBottomRightPanels>button{pointer-events:auto;position:static;}
#globeStatsPanel{width:436px;max-width:min(436px,92vw);padding-right:1.7rem!important;box-sizing:border-box;max-height:calc(100% - 20px);overflow:auto;background:linear-gradient(160deg,rgba(22,27,34,.9),rgba(14,18,24,.86));color:#eee;border:1px solid rgba(255,255,255,.07);border-radius:12px;padding:.7rem;font-size:.74rem;line-height:1.3;backdrop-filter:blur(6px);box-shadow:0 8px 28px rgba(0,0,0,.4);}
.globe-stats-row{display:grid;grid-template-columns:repeat(4,1fr);gap:.5rem;}
.globe-stats-row+.globe-stats-row{margin-top:.5rem;}
@media (max-width: 480px){.globe-stats-row{grid-template-columns:repeat(2,1fr);}}
.globe-stat-tile{display:flex;flex-direction:column;align-items:center;background:rgba(255,255,255,.045);border:1px solid rgba(255,255,255,.05);border-radius:10px;padding:.5rem .25rem .55rem;min-height:92px;box-sizing:border-box;text-align:center;}
.globe-stat-graphic{flex:1 1 auto;min-height:0;width:100%;display:flex;align-items:center;justify-content:center;}
.globe-stat-tile i{font-size:1.3rem;color:#38bdf8;}
.globe-stat-text{display:flex;flex-direction:column;align-items:center;line-height:1.15;max-width:100%;}
.globe-stat-value{font-size:.9rem;font-weight:700;font-variant-numeric:tabular-nums;color:#fff;overflow-wrap:break-word;max-width:100%;}
.globe-stat-label{font-size:.62rem;color:#9aa5b1;text-transform:uppercase;letter-spacing:.02em;margin-top:1px;white-space:nowrap;}
.globe-stat-gauge .globe-gauge-svg{width:58px;height:34px;filter:drop-shadow(0 0 3px rgba(56,189,248,.35));}
.globe-gauge-arc-bg{fill:none;stroke:rgba(255,255,255,.14);stroke-width:9;stroke-linecap:round;}
.globe-gauge-arc{fill:none;stroke:#38bdf8;stroke-width:9;stroke-linecap:round;transition:stroke-dashoffset .8s ease,stroke .8s ease;}
/* On narrow (phone) screens the KPI panel at ~92vw width would otherwise sit on top of and hide almost the entire
   globe. #globeStatsToggleBtn stays hidden and unused above the breakpoint (desktop/tablet keep today's
   always-visible panel, unchanged) and only appears below it, replacing the panel with a small pill the user taps
   to show/hide the KPIs on demand - so on a phone it is always either "see the globe" or "see the KPIs", never both
   fighting for the same space. */
#globeStatsToggleBtn{display:flex;align-items:center;justify-content:center;gap:.35rem;height:36px;padding:0 .85rem;border-radius:18px;background:rgba(20,25,30,.86);color:#9fd6ff;border:1px solid rgba(255,255,255,.12);box-shadow:0 4px 14px rgba(0,0,0,.35);font-size:.76rem;font-weight:600;cursor:pointer;}
#globeStatsToggleBtn i{font-size:.95rem;}
[data-bs-theme=light] #globeStatsToggleBtn{background:#f6f8fa;color:#0969da;border-color:rgba(0,0,0,.08);box-shadow:0 4px 14px rgba(0,0,0,.18);}
#globeRightPanels{position:absolute;right:10px;top:10px;z-index:10;display:flex;flex-direction:column;align-items:flex-end;gap:10px;max-height:calc(100% - 20px);pointer-events:none;}
#globeRightPanels>div{pointer-events:auto;position:static;}
#globeInfoPanel{position:absolute;right:0;top:0;bottom:0;width:340px;max-width:100%;z-index:25;background:rgba(20,25,30,.96);color:#eee;padding:1rem;font-size:.82rem;display:none;overflow:auto;box-sizing:border-box;box-shadow:0 4px 16px rgba(0,0,0,.35);}
@media(min-width:701px){
    #globeContainer:fullscreen #globeInfoPanel{top:calc(var(--globe-toolbar-height,44px) + 20px);}
}
#globeContainer.globe-details-open #cesiumContainer{width:calc(100% - 340px)!important;}
#globeContainer.globe-details-open #globeRightPanels,#globeContainer.globe-details-open #globeBottomRightPanels{right:350px;}
#globeHostChoices{display:flex;flex-direction:column;gap:.35rem;margin-bottom:.75rem;}
#globeHostChoices button{text-align:left;white-space:normal;overflow-wrap:anywhere;}
#globeHostChoices button{border-color:var(--host-marker-color);color:var(--host-marker-color);}
#globeHostChoices button:hover,#globeHostChoices button.active{background:var(--host-marker-color);border-color:var(--host-marker-color);color:var(--host-marker-text);}
.globe-details-header{display:flex;align-items:center;justify-content:space-between;gap:.5rem;margin-bottom:.75rem;}
@media(max-width:700px){
    #globeInfoPanel{top:auto;left:0;width:100%;height:45%;border-radius:10px 10px 0 0;}
    #globeContainer.globe-details-open #cesiumContainer{width:100%!important;height:55%!important;}
    #globeContainer.globe-details-open #globeRightPanels{right:10px;max-height:calc(55% - 20px);overflow:auto;}
    #globeContainer.globe-details-open #globeBottomRightPanels{right:10px;bottom:calc(45% + 10px);max-height:calc(55% - 20px);}
}
#globeInfoPanel h6{color:#9fd6ff;margin-bottom:.4rem;}
#globeInfoPanel .close-btn{position:static;flex:0 0 auto;cursor:pointer;color:inherit;}
#globeInfoPanel dl{margin:0;}
#globeInfoPanel dt{color:#aaa;font-weight:400;}
#globeInfoPanel dd{margin-bottom:.35rem;word-break:break-all;}
#globeHoverTooltip{position:absolute;z-index:20;background:rgba(20,25,30,.92);color:#eee;border-radius:5px;padding:.3rem .55rem;font-size:.76rem;line-height:1.2;display:none;pointer-events:none;box-shadow:0 2px 8px rgba(0,0,0,.35);white-space:nowrap;}
#globeOriginWarning{max-width:min(230px,55vw);background:rgba(20,25,30,.86);color:#eee;border-radius:8px;padding:.5rem .7rem;font-size:.76rem;line-height:1.35;display:none;box-shadow:0 4px 16px rgba(0,0,0,.35);}
#globeOriginWarning i{margin-right:.35rem;color:#997404;}
#globeOriginWarningDetail{color:#aaa;font-size:.9em;margin-top:.15rem;word-break:break-word;}
#globeOriginWarning a{color:#9fd6ff;}
#globeCountryTable{max-width:min(280px,70vw);max-height:42%;overflow:auto;background:rgba(20,25,30,.86);color:#eee;border-radius:8px;padding:.5rem .7rem;font-size:.76rem;line-height:1.4;display:none;box-shadow:0 4px 16px rgba(0,0,0,.35);}
.globe-country-table-title{font-weight:600;color:#9fd6ff;margin-bottom:.3rem;}
#globeCountryTable table{width:100%;border-collapse:collapse;}
#globeCountryTable th{color:#9fd6ff;text-align:left;font-weight:600;padding:0 6px 4px 0;position:sticky;top:0;background:rgba(20,25,30,.86);}
#globeCountryTable td{padding:2px 6px 2px 0;white-space:nowrap;}
#globeCountryTable td.country-name{max-width:130px;overflow:hidden;text-overflow:ellipsis;}
.country-flag{font-size:1.15rem;cursor:default;}
.country-flyto-btn{margin-left:6px;cursor:pointer;color:#9fd6ff;font-size:.85rem;}
.country-flyto-btn:hover{color:#fff;}
.globe-muted-text{color:#bbb;}

/* All the floating overlay panels above default to a dark glass look, since they sit on top of the globe/space
   imagery which is dark regardless of page theme. That works fine while the page itself is in dark mode, but reads
   as an odd mismatch in the (default) light theme, so give them a light/day glass variant that follows the same
   "[data-bs-theme=light] #id{...}" pattern already used elsewhere in this app (see layout.jsp/ecpds.css) - the
   combined id+attribute selector naturally wins over the plain id rules above without needing !important. Elements
   whose color is instead set dynamically inline by JS (the active gauge arc / battery fill, both re-colored per
   reading via semantic thresholds) are intentionally left alone since those semantic colors already read fine on
   either background.  */
[data-bs-theme=light] #globeLegend{background:#f6f8fa;color:#1b1f24;box-shadow:0 2px 8px rgba(0,0,0,.18);}
[data-bs-theme=light] #globeStatsPanel{background:linear-gradient(160deg,#ffffff,#eef1f4);color:#1b1f24;border-color:rgba(0,0,0,.08);box-shadow:0 8px 24px rgba(0,0,0,.18);}
[data-bs-theme=light] .globe-stat-tile{background:rgba(0,0,0,.035);border-color:rgba(0,0,0,.07);}
[data-bs-theme=light] .globe-stat-value{color:#1b1f24;}
[data-bs-theme=light] .globe-stat-label{color:#57606a;}
[data-bs-theme=light] .globe-gauge-arc-bg{stroke:rgba(0,0,0,.12);}
[data-bs-theme=light] #globeInfoPanel{background:#f6f8fa;color:#1b1f24;box-shadow:0 4px 14px rgba(0,0,0,.18);}
[data-bs-theme=light] #globeInfoPanel h6{color:#0969da;}
[data-bs-theme=light] #globeInfoPanel dt{color:#57606a;}
[data-bs-theme=light] #globeInfoPanel .close-btn{color:#57606a;}
[data-bs-theme=light] #globeHoverTooltip{background:#f6f8fa;color:#1b1f24;box-shadow:0 2px 8px rgba(0,0,0,.18);}
[data-bs-theme=light] #globeOriginWarning{background:#f6f8fa;color:#1b1f24;box-shadow:0 4px 14px rgba(0,0,0,.18);}
[data-bs-theme=light] #globeOriginWarning i{color:#997404;}
[data-bs-theme=light] #globeOriginWarningDetail{color:#57606a;}
[data-bs-theme=light] #globeOriginWarning a{color:#0969da;}
[data-bs-theme=light] #globeCountryTable{background:#f6f8fa;color:#1b1f24;box-shadow:0 4px 14px rgba(0,0,0,.18);}
[data-bs-theme=light] .globe-country-table-title{color:#0969da;}
[data-bs-theme=light] #globeCountryTable th{color:#0969da;background:#f6f8fa;}
[data-bs-theme=light] .country-flyto-btn{color:#0969da;}
[data-bs-theme=light] .country-flyto-btn:hover{color:#000;}
[data-bs-theme=light] .globe-muted-text{color:#57606a;}
</style>

<div id="globeHeader">
    <div class="title-group">
        <i class="bi bi-globe2 text-info"></i>
        <div>
            <div class="title-text">
                <c:out value='<%=System.getProperty("monitor.nickName")%>' default="null"/> Live Earth
                <button class="btn btn-link btn-sm text-muted p-0 align-baseline" type="button"
                    data-bs-toggle="collapse" data-bs-target="#globeInfoCollapse"
                    aria-expanded="false" title="About this page">
                  <i class="bi bi-info-circle"></i>
                </button>
            </div>
            <div class="subtitle" id="globeSubtitle">Connecting...</div>
        </div>
    </div>
    <div class="actions-group" id="globeActions">
        <span class="globe-badge-connecting" id="globeStatusBadge">Connecting...</span>
        <div class="dropdown d-inline-block">
            <button type="button" id="globeViewModeBtn" class="globe-icon-btn" title="Group arcs by host or country"
                    data-bs-toggle="dropdown" data-bs-auto-close="outside" aria-expanded="false">
                <i class="bi bi-diagram-3"></i>
            </button>
            <ul class="dropdown-menu dropdown-menu-end p-2" style="min-width:180px;" aria-labelledby="globeViewModeBtn">
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input" type="radio" name="globeViewModeRadio" id="globeViewModeHost" value="host">
                        <label class="form-check-label" for="globeViewModeHost" style="font-size:.85rem;">Per host</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-0">
                        <input class="form-check-input" type="radio" name="globeViewModeRadio" id="globeViewModeCountry" value="country">
                        <label class="form-check-label" for="globeViewModeCountry" style="font-size:.85rem;">Per country</label>
                    </div>
                </li>
            </ul>
        </div>
        <div class="dropdown d-inline-block">
            <button type="button" id="globeHostTypeBtn" class="globe-icon-btn" title="Filter by Transfer Host type"
                    data-bs-toggle="dropdown" data-bs-auto-close="outside" aria-expanded="false">
                <i class="bi bi-arrow-left-right"></i>
            </button>
            <ul class="dropdown-menu dropdown-menu-end p-2" style="min-width:190px;" aria-labelledby="globeHostTypeBtn" id="globeHostTypeList">
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeDissemination" value="Dissemination">
                        <label class="form-check-label" for="globeHostTypeDissemination" style="font-size:.85rem;">Dissemination</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeAcquisition" value="Acquisition">
                        <label class="form-check-label" for="globeHostTypeAcquisition" style="font-size:.85rem;">Acquisition</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeReplication" value="Replication">
                        <label class="form-check-label" for="globeHostTypeReplication" style="font-size:.85rem;">Replication</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeSource" value="Source">
                        <label class="form-check-label" for="globeHostTypeSource" style="font-size:.85rem;">Source</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-1">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeBackup" value="Backup">
                        <label class="form-check-label" for="globeHostTypeBackup" style="font-size:.85rem;">Backup</label>
                    </div>
                </li>
                <li>
                    <div class="form-check mb-0">
                        <input class="form-check-input globe-host-type-check" type="checkbox" id="globeHostTypeProxy" value="Proxy">
                        <label class="form-check-label" for="globeHostTypeProxy" style="font-size:.85rem;">Proxy</label>
                    </div>
                </li>
            </ul>
        </div>
        <div class="dropdown d-inline-block">
            <button type="button" id="globeLabelsBtn" class="globe-icon-btn" title="Toggle country/town names"
                    data-bs-toggle="dropdown" data-bs-auto-close="outside" aria-expanded="false">
                <i class="bi bi-tag"></i>
            </button>
            <ul class="dropdown-menu dropdown-menu-end p-2" style="min-width:180px;" aria-labelledby="globeLabelsBtn">
                <li>
                    <div class="form-check form-switch mb-1">
                        <input class="form-check-input" type="checkbox" role="switch" id="globeCountryLabelsToggle">
                        <label class="form-check-label" for="globeCountryLabelsToggle" style="font-size:.85rem;">Country names</label>
                    </div>
                </li>
                <li>
                    <div class="form-check form-switch mb-0">
                        <input class="form-check-input" type="checkbox" role="switch" id="globeCityLabelsToggle">
                        <label class="form-check-label" for="globeCityLabelsToggle" style="font-size:.85rem;">Town names</label>
                    </div>
                </li>
            </ul>
        </div>
        <button type="button" id="globeWeatherToggle" class="globe-icon-btn" aria-pressed="false"
            aria-label="Network Weather overlay" title="Network Weather overlay - waiting for collection state">
            <i class="bi bi-cloud-lightning-rain" aria-hidden="true"></i>
        </button>
        <button type="button" id="globeTourBtn" class="globe-icon-btn" disabled aria-pressed="false"
            aria-label="Start globe flyover" title="Waiting for flyover locations">
            <i class="bi bi-airplane" aria-hidden="true"></i>
        </button>
        <button type="button" id="globeRecenterBtn" class="globe-icon-btn" title="Re-center on OpenECPDS location">
            <i class="bi bi-crosshair"></i>
        </button>
        <button type="button" id="globeMapModeBtn" class="globe-icon-btn" title="Switch to flat map view">
            <i class="bi bi-map"></i>
        </button>
        <button type="button" id="globeFullscreenBtn" class="globe-icon-btn" title="Toggle full screen">
            <i class="bi bi-arrows-fullscreen"></i>
        </button>
    </div>
</div>

<div class="collapse mb-3" id="globeInfoCollapse">
  <div class="ecpds-help-panel">
    <strong class="d-block mb-1">About the Live Earth page</strong>
    <p class="mb-2">
        This page visualises, in real time over a 3D globe (or a flat 2D map, see below), the traffic flowing between this
        <c:out value='<%=System.getProperty("monitor.nickName")%>' default="null"/> installation and the Transfer Hosts/Destinations it exchanges
        data with (via the DataMovers' Dissemination and Acquisition transfers), plus the overall activity of the
        Data Portal (the FTP/HTTP/SFTP/S3/WebDAV interface used directly by Incoming Users). Everything on the globe
        and in the panels below updates live over a WebSocket feed refreshed every few seconds - no page reload
        needed.
    </p>
    <ul class="mb-2 ps-3">
        <li><strong>Arcs and points</strong> &mdash; an arc is drawn between a Transfer Host and either the origin
        marker (this installation's own location) or a Continental Mover, with the arrow pointing in the direction
        data is flowing: origin &rarr; host for Dissemination (data pushed out), host &rarr; origin for Acquisition
        (data pulled in). A Destination associated with a Proxy-type Host has its files replicated from the local
        Data Movers to a Continental Mover first (origin &rarr; Continental Mover, shown under the <strong>Proxy</strong>
        filter) and is then disseminated from that Continental Mover when possible, falling back to a local Data
        Mover otherwise (Continental Mover &rarr; target Host, shown under <strong>Dissemination</strong>). Every
        enabled Proxy Host gets its Continental Mover's own persistent marker regardless of current traffic, even
        while not currently connected (shown dimmed in that case, see the legend);
        Backup/Replication/Source Hosts only ever show transiently, as an arc, while actually in use (and only when
        resolvable to a location outside the local network). Colours follow the legend shown in the top-left corner of the
        globe.</li>
        <li><strong>Per host / per country</strong> groups arcs; the <strong>Host Type filter</strong> (top-right,
        arrows icon) lets you show/hide any combination of Dissemination, Acquisition, Replication, Source, Backup
        and Proxy.</li>
        <li><strong>Labels</strong> toggles country/town name overlays; the map icon switches between the 3D globe
        and a flat 2D map (same arcs and markers, just reprojected); the fullscreen button expands the view to
        fill the whole browser window, with the same action icons available at the top right.</li>
        <li><strong>Flyover</strong> &mdash; the airplane icon starts a camera tour in 3D Earth mode, moving between
        locations with active transfers. When there is no activity, it visits the central location and configured
        Proxy Hosts in random order. At least two distinct resolved locations are needed. Click the stop icon,
        press Escape or interact with the globe to stop; switching to map mode also stops the tour.</li>
        <li><strong>Cloud sites</strong> &mdash; hosts located in a public cloud are outlined in the provider's colour
        and, when grouped in a cluster, tagged with its label: <strong>AWS</strong> (Amazon AWS, orange),
        <strong>GCS</strong> (Google Cloud, green) or <strong>AZ</strong> (Microsoft Azure, blue).
        Mixed-provider clusters have equal coloured ring segments, one per provider, not proportional to host counts.
        Hover to list the providers; click to select a host and see its provider in the details. The provider is
        also shown in the host details panel and in the hover tooltip. Country markers use the same segmented
        rings and list all represented cloud providers in their details.</li>
        <li><strong>Network Weather</strong> &mdash; when collection is active, the
        <i class="bi bi-cloud-lightning-rain"></i> icon shows recent delivery and retrieval conditions for the paths you are
        allowed to see (highlighted = on). Gray or missing evidence means no coverage, not a healthy path. The icon
        is hidden when collection is confirmed disabled or suspended. If the weather request fails, the icon
        remains available to show the error. An unresolved/internal Host address prevents its halo, not the icon
        or the permitted evidence table.</li>
    </ul>
    <strong class="d-block mb-1">Data Portal Activity panel (bottom-right)</strong>
    <ul class="mb-0 ps-3">
        <li><strong>Transfers</strong> &mdash; number of Dissemination/Acquisition transfers currently active
        (matches the current Direction filter).</li>
        <li><strong>Hosts</strong> &mdash; number of distinct Transfer Hosts with at least one active transfer.</li>
        <li><strong>Throughput</strong> &mdash; combined instantaneous transfer rate across all currently active
        Dissemination/Acquisition transfers. Data Portal traffic is not included; see <strong>Data in / Data out</strong>.</li>
        <li><strong>Recent movements</strong> &mdash; completed/failed transfers, including short transfers between
        polls, appear briefly in green/red. They do not count as active traffic. Repeated snapshots and filter changes
        do not restart their 2.5-second display interval. Replication/Backup/Proxy pushes currently show only
        their completion/failure, not live progress. Event delivery retries transient failures but is not durable history.</li>
        <li><strong>24h total</strong> &mdash; recorded bytes moved over the last 24 hours,
        summed across the selected Host Types (Dissemination, Acquisition, Replication, Source, Backup and Proxy).
        Data Portal uploads/downloads are separate. Movers continuously count application-stream bytes,
        including retries and partial attempts, even when nobody views this page; no force-enabled setting is needed.
        Background checkpoints/delivery run every 10 seconds by default. A crash can lose bytes since the last
        successful local checkpoint. Protocol overhead, TCP retransmissions and handler-based transfers are excluded;
        optimized modules report bytes consumed/emitted, not confirmed remote receipt.
        The minute-bucket window needs 24 hours of continuous collection to fill.
        Keep mover clocks synchronized and checkpoint files on persistent storage.</li>
        <li><strong>Sessions</strong> &mdash; number of Incoming Users currently connected to the Data Portal (FTP/
        HTTP/SFTP/S3/WebDAV), across every DataMover.</li>
        <li><strong>Data in / Data out</strong> &mdash; combined instantaneous upload/download rate of every open
        Data Portal session, across every DataMover.</li>
        <li><strong>Storage</strong> &mdash; cumulative disk usage across all DataMovers: the space used and the total
        capacity of every DataMover volume are added up and shown as a percentage (hover the tile for the exact
        used/total figures).</li>
    </ul>
  </div>
</div>

<div id="globeContainer" data-context-path="<c:out value="${pageContext.request.contextPath}"/>">
    <div id="cesiumContainer" style="width:100%;height:100%;"></div>
    <div id="globeHoverTooltip"></div>
    <div id="globeLegend">
        <button type="button" class="globe-panel-close" id="globeLegendClose" title="Hide the legend" aria-label="Hide the legend">&times;</button>
        <div><span class="dot" style="background:#38bdf8;"></span>Active transfer</div>
        <div><span class="dot" style="background:#22c55e;"></span>Completed</div>
        <div><span class="dot" style="background:#ef4444;"></span>Failed / retransmitting</div>
        <div><span class="dot" style="background:#ffd166;"></span>OpenECPDS location</div>
        <div><span class="dot" style="background:#a78bfa;"></span>Continental Mover (connected)</div>
        <div><span class="dot" style="background:#a78bfa;opacity:.35;"></span>Continental Mover (not connected)</div>
        <div class="globe-muted-text" style="margin-top:.25rem;">Cloud site (outline colour)</div>
        <div class="globe-muted-text" style="max-width:180px;">Mixed clusters: one equal ring segment per provider</div>
        <div><span class="dot" style="background:transparent;box-shadow:0 0 0 2px #ff9900;"></span><b>AWS</b> Amazon AWS</div>
        <div><span class="dot" style="background:transparent;box-shadow:0 0 0 2px #34a853;"></span><b>GCS</b> Google Cloud</div>
        <div><span class="dot" style="background:transparent;box-shadow:0 0 0 2px #0078d4;"></span><b>AZ</b> Microsoft Azure</div>
        <div class="globe-muted-text" style="margin-top:.25rem;max-width:160px;">Arrows point in the direction data is flowing</div>
        <div id="globeUnresolvedNote" class="globe-muted-text" style="display:none;margin-top:.35rem;max-width:160px;font-size:.72rem;line-height:1.3;">
            <i class="bi bi-exclamation-triangle" style="color:#d9a441;margin-right:.3rem;"></i><span id="globeUnresolvedNoteText"></span>
        </div>
    </div>
    <button type="button" id="globeLegendToggleBtn" title="Show/hide the legend">
        <i class="bi bi-info-circle"></i><span id="globeLegendToggleLabel">Legend</span>
    </button>
        <div id="globeInfoPanel" role="region" aria-label="Selected host details">
            <div class="globe-details-header">
                <span class="fw-semibold">Host details</span>
                <button type="button" class="close-btn btn btn-sm" id="globeInfoClose" aria-label="Close host details">&times;</button>
            </div>
            <div id="globeHostChoices"></div>
            <h6 id="globeInfoTitle">Transfer</h6>
            <dl id="globeInfoBody"></dl>
        </div>
    <div id="globeRightPanels">
        <div id="globeCountryTable">
            <div class="globe-country-table-title">Transfers by country</div>
            <table>
                <thead><tr><th>Country</th><th>Active</th><th>Throughput</th></tr></thead>
                <tbody id="globeCountryTableBody"></tbody>
            </table>
        </div>
    </div>
    <div id="globeBottomRightPanels">
    <div id="globeOriginWarning">
        <i class="bi bi-exclamation-triangle-fill"></i><strong>OpenECPDS location not configured.</strong>
        <div id="globeOriginWarningDetail"></div>
        <nav:authorizedLink basePathKey="admin.basepath" href="/origin">Configure &rarr;</nav:authorizedLink>
    </div>
    <div id="globeStatsPanel">
        <button type="button" class="globe-panel-close" id="globeStatsClose" title="Hide the KPI panel" aria-label="Hide the KPI panel">&times;</button>
        <div class="globe-stats-row">
            <div class="globe-stat-tile" title="Dissemination/Acquisition transfers currently active (matches the Direction filter)">
                <div class="globe-stat-graphic"><i class="bi bi-arrow-left-right"></i></div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiTransfers">0</span>
                    <span class="globe-stat-label">Transfers</span>
                </div>
            </div>
            <div class="globe-stat-tile" title="Distinct Transfer Hosts with at least one active transfer">
                <div class="globe-stat-graphic"><i class="bi bi-hdd-network"></i></div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiHosts">0</span>
                    <span class="globe-stat-label">Hosts</span>
                </div>
            </div>
            <div class="globe-stat-tile globe-stat-gauge" title="Combined instantaneous rate of the active Dissemination/Acquisition transfers (matches the Direction filter); excludes Data Portal traffic, see Data in / Data out">
                <div class="globe-stat-graphic">
                    <svg class="globe-gauge-svg" viewBox="0 0 120 68">
                        <path class="globe-gauge-arc-bg" d="M10,62 A50,50 0 0 1 110,62"></path>
                        <path class="globe-gauge-arc" id="gaugeArc" d="M10,62 A50,50 0 0 1 110,62"></path>
                    </svg>
                </div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiThroughput">0 bps</span>
                    <span class="globe-stat-label">Throughput</span>
                </div>
            </div>
            <div class="globe-stat-tile" title="Recorded 24h bytes across selected Host Types; excludes Data Portal traffic">
                <div class="globe-stat-graphic"><i class="bi bi-hdd-stack"></i></div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiBytes">0 B</span>
                    <span class="globe-stat-label">24h total</span>
                </div>
            </div>
        </div>
        <div class="globe-stats-row">
            <div class="globe-stat-tile" title="Incoming Users currently connected to the Data Portal (FTP/HTTP/SFTP/S3/WebDAV), across every DataMover">
                <div class="globe-stat-graphic"><i class="bi bi-people-fill"></i></div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiSessions">0</span>
                    <span class="globe-stat-label">Sessions</span>
                </div>
            </div>
            <div class="globe-stat-tile globe-stat-gauge" title="Combined instantaneous upload rate of every open Data Portal session, across every DataMover">
                <div class="globe-stat-graphic">
                    <svg class="globe-gauge-svg" viewBox="0 0 120 68">
                        <path class="globe-gauge-arc-bg" d="M10,62 A50,50 0 0 1 110,62"></path>
                        <path class="globe-gauge-arc" id="gaugeArcIn" d="M10,62 A50,50 0 0 1 110,62"></path>
                    </svg>
                </div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiDataIn">0 bps</span>
                    <span class="globe-stat-label">Data in</span>
                </div>
            </div>
            <div class="globe-stat-tile globe-stat-gauge" title="Combined instantaneous download rate of every open Data Portal session, across every DataMover">
                <div class="globe-stat-graphic">
                    <svg class="globe-gauge-svg" viewBox="0 0 120 68">
                        <path class="globe-gauge-arc-bg" d="M10,62 A50,50 0 0 1 110,62"></path>
                        <path class="globe-gauge-arc" id="gaugeArcOut" d="M10,62 A50,50 0 0 1 110,62"></path>
                    </svg>
                </div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiDataOut">0 bps</span>
                    <span class="globe-stat-label">Data out</span>
                </div>
            </div>
            <div class="globe-stat-tile globe-stat-gauge" id="storageTile">
                <div class="globe-stat-graphic">
                    <svg class="globe-gauge-svg" viewBox="0 0 120 68">
                        <path class="globe-gauge-arc-bg" d="M10,62 A50,50 0 0 1 110,62"></path>
                        <path class="globe-gauge-arc" id="gaugeArcStorage" d="M10,62 A50,50 0 0 1 110,62"></path>
                    </svg>
                </div>
                <div class="globe-stat-text">
                    <span class="globe-stat-value" id="kpiStoragePct">0%</span>
                    <span class="globe-stat-label">Storage</span>
                </div>
            </div>
        </div>
    </div>
    <button type="button" id="globeStatsToggleBtn" title="Show/hide the KPI panel">
        <i class="bi bi-graph-up"></i><span id="globeStatsToggleLabel">KPIs</span>
    </button>
    </div>
</div>
<div id="globePhonePanels"></div>
<section class="card mt-2" id="globeWeatherPanel" aria-label="Network Weather evidence" hidden>
    <div class="card-body">
        <p id="globeWeatherStatus" role="status"></p>
        <div id="globeWeatherEvidence" hidden>
        <label for="globeWeatherSearch" class="form-label">Filter permitted weather paths</label>
        <input type="search" class="form-control form-control-sm mb-2" id="globeWeatherSearch">
        <div class="table-responsive"><table class="table table-sm">
            <thead><tr><th>Source</th><th>Host / method</th><th>Evidence</th><th>Success / failure / cancelled / unknown</th>
                <th>Sendings with sockets</th><th>Mean socket RTT</th><th>Last observed</th><th>Latest diagnostic</th></tr></thead>
            <tbody id="globeWeatherRows"></tbody>
        </table></div>
        <p class="small mb-0">Failures include application and storage errors, not just connectivity.
            Missing samples or coordinates mean unavailable coverage. Halos locate configured hosts, not faulty regions.
            Collection and probes do not depend on opening this panel.</p>
        </div>
    </div>
</section>

<script src="<c:out value="${pageContext.request.contextPath}"/>/cesium/Cesium.js"></script>
<script src="<c:out value="${pageContext.request.contextPath}"/>/js/network-weather.js?v=20261021a"></script>
<script src="<c:out value="${pageContext.request.contextPath}"/>/js/globe-tour.js"></script>
<script>
(async function () {
    "use strict";

    // Sizes the globe container to fill exactly the remaining viewport height below it (rather than a hardcoded
    // "calc(100vh - Npx)" guess, which would need constant recalibration whenever the surrounding page chrome
    // changes), so there is never a leftover blank gap - nor an overflow requiring page scroll - beneath it. Kept
    // effortlessly correct across page zoom levels, browser chrome, and any future header/breadcrumb changes.
    //
    // The page also has a fixed, always-on-top "#bottomfooter" bar (see ecpds.css's "clears the fixed bottomfooter"
    // padding on #contentDiv) which does not push page content up the way a normal in-flow footer would, so its
    // height has to be subtracted here explicitly too - otherwise the container would be sized as if it could use
    // the full viewport height, and its bottom portion would end up rendered underneath that fixed footer.
    var globeContainerEl = document.getElementById("globeContainer");
    var contextPath = globeContainerEl.dataset.contextPath;
    function resizeGlobeContainer() {
        if (document.fullscreenElement === globeContainerEl) {
            // The Fullscreen API already makes the element fill the whole screen; do not fight it.
            globeContainerEl.style.height = "";
            return;
        }
        var top = globeContainerEl.getBoundingClientRect().top;
        var footerEl = document.getElementById("bottomfooter");
        var footerHeight = footerEl ? footerEl.getBoundingClientRect().height : 44;
        var breathingRoom = 16;
        var available = window.innerHeight - top - footerHeight - breathingRoom;
        globeContainerEl.style.height = Math.max(420, available) + "px";
        // Re-measure the country table's height cap (see adjustCountryTableMaxHeight() below) any time the overall
        // layout is re-measured too (load, resize, fullscreen toggle, "About this page" collapse) - it depends on
        // the on-screen position of two other corner panels, which any of those events can shift.
        adjustCountryTableMaxHeight();
    }
    // Deliberately not called immediately at parse-time: this early in the page load, surrounding chrome/fonts/
    // images (and the fixed footer) haven't settled into their final layout yet, so an immediate measurement would
    // be wrong - briefly sizing the container too tall and letting its bottom peek out from under the fixed footer
    // until the corrected size kicked in on "load". Instead we simply keep the CSS default (70vh/min 420px, see
    // "#globeContainer" above) as the very first paint, which already looks reasonable, and only replace it once
    // with an accurate pixel height after everything has truly finished loading - so there is no visible resize
    // flash at all.
    //
    // Note this page's own inline script (this one) runs and registers below *before* the outer layout.jsp's
    // closing script does, because this content is nested inside "#contentDiv" - and that outer script is what
    // reveals "#contentDiv" (kept "display:none" behind a loading overlay until then) via a jQuery "load" handler.
    // Multiple listeners on the same event fire in registration order, so naively also listening for "load" here
    // would run *before* "#contentDiv" is actually shown, measuring a hidden (zero-size) container and computing a
    // bogus height. Instead, poll on animation frames until the container genuinely has real layout (non-zero
    // rect), which is agnostic to whichever mechanism/timing reveals it.
    function waitUntilVisibleThenResize(attemptsLeft) {
        if (globeContainerEl.getBoundingClientRect().height > 0) {
            resizeGlobeContainer();
            return;
        }
        if (attemptsLeft <= 0) {
            return;
        }
        requestAnimationFrame(function() { waitUntilVisibleThenResize(attemptsLeft - 1); });
    }
    window.addEventListener("load", function() { waitUntilVisibleThenResize(120); });
    window.addEventListener("resize", resizeGlobeContainer);
    document.addEventListener("fullscreenchange", resizeGlobeContainer);

    // The "Transfers by country" table (top-right, see "#globeCountryTable" above) and the KPI panel (bottom-right,
    // see "#globeStatsPanel") live in two independent absolutely-positioned corner stacks with no layout awareness
    // of each other, so a long country list (CSS "max-height:42%" of its own column) can visually run right down
    // into - or under - the KPI card below it once there are enough countries with active transfers. Rather than
    // guessing a fixed height that would either waste space (few countries) or still overlap (many countries, or a
    // taller KPI panel/warning banner pushing it down), measure both stacks' actual on-screen position and cap the
    // table so its own bottom always stops a small gap above wherever the KPI stack currently begins.
    function adjustCountryTableMaxHeight() {
        var table = document.getElementById("globeCountryTable");
        var bottomPanels = document.getElementById("globeBottomRightPanels");
        if (!table || !bottomPanels) {
            return;
        }
        var tableTop = table.getBoundingClientRect().top;
        var bottomPanelsTop = bottomPanels.getBoundingClientRect().top;
        var gap = 14;
        var available = bottomPanelsTop - tableTop - gap;
        // Ignore nonsensical measurements (e.g. the table not laid out/visible yet) and fall back to the CSS
        // default (42%) rather than collapsing the table to near-nothing.
        table.style.maxHeight = available > 80 ? available + "px" : "";
    }
    // Expanding/collapsing the "About this page" info card above shifts everything below it (including this
    // container's own top offset), so it needs the same re-measure as an actual window resize - both at the start
    // and the end of the Bootstrap collapse animation, since the container's "top" keeps changing throughout it.
    var globeInfoCollapseEl = document.getElementById("globeInfoCollapse");
    if (globeInfoCollapseEl) {
        ["show.bs.collapse", "hide.bs.collapse", "shown.bs.collapse", "hidden.bs.collapse"].forEach(function (evt) {
            globeInfoCollapseEl.addEventListener(evt, resizeGlobeContainer);
        });
    }

    // Whether the scene is shown as a 3D globe (the default) or morphed to a flat 2D map - both are natively
    // supported by Cesium's Scene (morphTo2D()/morphTo3D()), reprojecting the very same primitives (arcs, host/
    // proxy markers, labels) with no separate rendering code needed. Persisted across reloads like the view/
    // direction/label preferences declared further below. Declared up here (rather than alongside those) so it is
    // already assigned before the initial-load morph applied right after the viewer is created below.
    var SCENE_MODE_PREF_KEY = "globeSceneMode";
    var sceneMode = localStorage.getItem(SCENE_MODE_PREF_KEY) === "2D" ? "2D" : "3D";

    // No Cesium Ion token: use the low-resolution offline "Natural Earth II" imagery bundled with Cesium so the
    // globe works fully self-hosted, with no external network dependency and no Ion account required.
    Cesium.Ion.defaultAccessToken = undefined;

    // TileMapServiceImageryProvider (like most other providers) must be created asynchronously via fromUrl(): the
    // constructor alone never fetches the tileset's tilemapresource.xml, leaving the globe with no imagery at all
    // (just the default flat-blue ellipsoid material).
    //
    // A higher-resolution imagery layer ("NaturalEarthHR") may be available if the Master/Monitor server has
    // finished provisioning it in the background (see GlobeImageryProvisioner) - it looks noticeably sharper once
    // zoomed into a country/region. It is never bundled/guaranteed present though (built lazily at runtime, and
    // only once internet access is available), so its presence is checked with a quick, short-timeout HEAD request
    // first (rather than handing it straight to fromUrl(), whose own error handling/retry behaviour can be slow to
    // fail and could delay the globe's very first render) and it is only used if that check succeeds; otherwise -
    // instantly, with no waiting - the always-present, low-resolution "Natural Earth II" imagery bundled with
    // Cesium is used instead.
    async function checkHrImageryAvailable() {
        const controller = new AbortController();
        const timeout = setTimeout(function () { controller.abort(); }, 2000);
        try {
            const url = Cesium.buildModuleUrl("Assets/Textures/NaturalEarthHR/tilemapresource.xml");
            const response = await fetch(url, { method: "HEAD", signal: controller.signal });
            return response.ok;
        } catch (e) {
            return false;
        } finally {
            clearTimeout(timeout);
        }
    }

    var baseImageryProvider;
    if (await checkHrImageryAvailable()) {
        try {
            baseImageryProvider = await Cesium.TileMapServiceImageryProvider.fromUrl(
                Cesium.buildModuleUrl("Assets/Textures/NaturalEarthHR")
            );
        } catch (e) {
            baseImageryProvider = undefined;
        }
    }
    if (!baseImageryProvider) {
        baseImageryProvider = await Cesium.TileMapServiceImageryProvider.fromUrl(
            Cesium.buildModuleUrl("Assets/Textures/NaturalEarthII")
        );
    }

    var viewer = new Cesium.Viewer("cesiumContainer", {
        baseLayer: new Cesium.ImageryLayer(baseImageryProvider),
        baseLayerPicker: false,
        geocoder: false,
        homeButton: false,
        sceneModePicker: false,
        navigationHelpButton: false,
        animation: false,
        timeline: false,
        infoBox: false,
        selectionIndicator: false,
        fullscreenButton: false
    });
    viewer.scene.skyAtmosphere.show = true;

    // Makes the globe itself look like night when the page's own dark theme is selected. Real per-pixel sun
    // lighting (Cesium shades the hemisphere facing away from the sun, based on the actual current date/time) is
    // what genuinely produces a convincing day/night terminator here, so this does not need a separate offline
    // "night lights" imagery layer (Cesium doesn't bundle one, and this page deliberately avoids any imagery that
    // would require internet access) - just that shader-level lighting switched on, plus a bit of extra dimming/
    // desaturation and a darker atmospheric glow so the unlit hemisphere reads clearly darker rather than merely
    // "shaded". The light theme keeps the previous fully-lit, flat look untouched.
    var globeImageryLayer = viewer.imageryLayers.get(0);
    function applyThemeToGlobeVisuals() {
        var isDark = document.documentElement.getAttribute("data-bs-theme") === "dark";
        viewer.scene.globe.enableLighting = isDark;
        globeImageryLayer.brightness = isDark ? 0.55 : 1.0;
        globeImageryLayer.contrast = isDark ? 1.1 : 1.0;
        globeImageryLayer.saturation = isDark ? 0.8 : 1.0;
        viewer.scene.skyAtmosphere.brightnessShift = isDark ? -0.4 : 0.0;
        viewer.scene.skyAtmosphere.hueShift = isDark ? -0.05 : 0.0;
    }
    applyThemeToGlobeVisuals();
    // Lets toggling the theme (via the header's sun/moon button) re-tint the globe live, with no page reload -
    // mirrors the same "[data-bs-theme] MutationObserver" pattern already used by the other chart pages.
    new MutationObserver(applyThemeToGlobeVisuals)
        .observe(document.documentElement, { attributes: true, attributeFilter: ["data-bs-theme"] });

    // Apply the persisted 2D/3D preference up front, with a zero-second (instant) morph so the very first render
    // already shows the right mode instead of briefly flashing the 3D globe first. See the globeMapModeBtn wiring
    // further below for the interactive toggle.
    if (sceneMode === "2D") {
        viewer.scene.morphTo2D(0);
    }

    var points = viewer.scene.primitives.add(new Cesium.PointPrimitiveCollection());
    var countryMarkers = viewer.scene.primitives.add(new Cesium.BillboardCollection());
    var arcs = viewer.scene.primitives.add(new Cesium.PolylineCollection());

    var STATUS_COLOR = {
        ACTIVE: Cesium.Color.fromCssColorString("#38bdf8"),
        DONE: Cesium.Color.fromCssColorString("#22c55e"),
        FAILED: Cesium.Color.fromCssColorString("#ef4444")
    };
    var ORIGIN_COLOR = Cesium.Color.fromCssColorString("#ffd166");
    var PROXY_HOST_COLOR = Cesium.Color.fromCssColorString("#a78bfa");
    // Hosts certainly served by a public cloud get a provider-coloured ring (the fill keeps the transfer status).
    var CLOUD_INFO = {
        aws: { name: "Amazon AWS", short: "AWS", css: "#ff9900" },
        gcs: { name: "Google Cloud", short: "GCS", css: "#34a853" },
        azure: { name: "Microsoft Azure", short: "AZ", css: "#0078d4" }
    };
    function cloudRing(cloud) {
        return cloud && CLOUD_INFO[cloud] ? Cesium.Color.fromCssColorString(CLOUD_INFO[cloud].css) : null;
    }
    function cloudName(cloud) {
        return cloud && CLOUD_INFO[cloud] ? CLOUD_INFO[cloud].name : "";
    }
    function transferClouds(transferMap) {
        var present = new Set(Object.keys(transferMap).map(function(key) { return transferMap[key].cloud; }));
        return Object.keys(CLOUD_INFO).filter(function(provider) { return present.has(provider); });
    }
    var TERMINAL_FADE_MS = 2500;
    var terminalEvents = Object.create(null);
    var terminalRefreshTimer = null;

    function transferEventKey(sample) {
        return sample.eventKey || JSON.stringify([sample.transferId, sample.mover, sample.destination,
            sample.host, sample.direction, sample.hostType, sample.attemptId]);
    }

    // Remember expiry while the server repeats an event; polling/filter changes must not restart its fade.
    function visibleTransferSamples(samples, now) {
        samples.forEach(function (sample) {
            if (sample.status === "ACTIVE") return;
            var key = transferEventKey(sample);
            if (terminalEvents[key] === undefined) terminalEvents[key] = now + TERMINAL_FADE_MS;
        });
        Object.keys(terminalEvents).forEach(function (key) {
            if (now - terminalEvents[key] >= 60000) delete terminalEvents[key];
        });
        var keys = Object.keys(terminalEvents);
        if (keys.length > 20000) {
            keys.sort(function (a, b) { return terminalEvents[a] - terminalEvents[b]; });
            keys.slice(0, keys.length - 20000).forEach(function (key) { delete terminalEvents[key]; });
        }
        return samples.filter(function (sample) {
            return sample.status === "ACTIVE" || terminalEvents[transferEventKey(sample)] > now;
        });
    }
    var ORIGIN_PIXEL_SIZE = 12;
    var MOVER_PIXEL_SIZE = 10;

    var origin = null; // {lat, lon}
    var originPoint = null;
    // hostName -> { arc, point, lat, lon, transfers: {eventKey: sample}, status, removeTimeout, pulsePhase }
    var hosts = Object.create(null);
    // countryCode -> { arc, point, lat, lon, hostCount, transfers: {eventKey: sample}, agg, removeTimeout, pulsePhase }
    // - only populated/rendered while viewMode === "country" (see setViewMode()).
    var countries = Object.create(null);
    // moverName -> { point, lat, lon, removeTimeout } - one entry per Continental Mover (a Data Mover reached only
    // via a Proxy-type Host, physically located elsewhere - see the "proxyHosts" snapshot field/applySnapshot())
    // currently reported active by the server, never for ordinary, directly-connected local Data Movers. Present
    // regardless of current traffic; removed (with a fade) only once the server stops reporting it.
    var movers = Object.create(null);

    // Whether arcs/markers are grouped per target Host ("host", the default - one arc per Host) or per resolved
    // destination country ("country" - one aggregated arc per country, plus a small breakdown table), the latter
    // being a much less cluttered "broad view" once there are many hundreds/thousands of concurrent transfers to
    // many different Hosts. Persisted across reloads via localStorage, like the label toggles below.
    var VIEW_MODE_PREF_KEY = "globeViewMode";
    var viewMode = localStorage.getItem(VIEW_MODE_PREF_KEY) === "country" ? "country" : "host";

    // Which Transfer Host type(s) to monitor - Dissemination/Acquisition/Replication/Source/Backup/Proxy. Filters
    // the raw sample list (see applySnapshot()) before any arc/marker grouping or KPI counting happens, so every
    // part of the page (arcs, country table, KPI cards) consistently reflects only the selected type(s).
    // Replaces the older, coarser "Dissemination/Acquisition/Both" direction toggle - several of those types
    // (Replication/Backup/Proxy) all push data the same way a Dissemination Host does, so a plain push/pull split
    // could no longer tell them apart. Persisted across reloads via localStorage, like viewMode above.
    var ALL_HOST_TYPES = ["Dissemination", "Acquisition", "Replication", "Source", "Backup", "Proxy"];
    var HOST_TYPE_FILTER_PREF_KEY = "globeHostTypeFilter";
    var selectedHostTypes = (function () {
        try {
            var saved = JSON.parse(localStorage.getItem(HOST_TYPE_FILTER_PREF_KEY));
            if (Array.isArray(saved) && saved.length) {
                return new Set(saved.filter(function (t) { return ALL_HOST_TYPES.indexOf(t) !== -1; }));
            }
        } catch (e) {
            // Not set yet, or corrupted - fall through to the default (everything shown).
        }
        return new Set(ALL_HOST_TYPES);
    })();

    // Best-effort Host type for a sample that predates this field (e.g. a DataMover not yet upgraded) - falls back
    // to the coarser direction it already carries, so it still lands in either the Dissemination or Acquisition
    // checkbox's bucket instead of being silently dropped by the filter.
    function sampleHostType(s) {
        return s.hostType || ((s.direction || "DISSEMINATION") === "ACQUISITION" ? "Acquisition" : "Dissemination");
    }

    // Optional country/city name labels, provisioned lazily/in the background by GlobeLabelsProvisioner (see
    // globeImageryProvider fallback above for the same rationale) - fetched once, best-effort, and simply skipped
    // if not yet available (e.g. first run with no internet access yet at startup): the globe remains fully usable
    // without them, just less easy to orient on. Country and town names are toggled independently (see
    // globeCountryLabelsToggle/globeCityLabelsToggle below) and remembered across page reloads via localStorage.
    var COUNTRY_LABELS_PREF_KEY = "globeCountryLabelsVisible";
    var weatherLayer = viewer.scene.primitives.add(new Cesium.PointPrimitiveCollection());
    var weatherRows = [];
    function renderWeather(rows, message) {
        weatherRows = rows;
        weatherLayer.removeAll();
        var panel = document.getElementById("globeWeatherPanel");
        var weatherToggle = document.getElementById("globeWeatherToggle");
        panel.hidden = weatherToggle.hidden || weatherToggle.getAttribute("aria-pressed") !== "true";
        document.getElementById("globeWeatherEvidence").hidden = rows.length === 0;
        document.getElementById("globeWeatherStatus").textContent = message;
        var body = document.getElementById("globeWeatherRows");
        body.replaceChildren();
        var search = document.getElementById("globeWeatherSearch").value.toLowerCase();
        rows.filter(function (p) {
            return selectedHostTypes.has(p.leg === "ACQUISITION" ? "Acquisition" : "Dissemination") &&
                (p.source + " " + p.hostId + " " + p.protocol + " " + p.leg).toLowerCase().indexOf(search) !== -1;
        }).forEach(function (p) {
            var observed = p.successes + p.failures + p.cancellations + p.unknown;
            var tr = document.createElement("tr");
            var activity = p.leg === "ACQUISITION" ? "Retrieval" : "Delivery";
            [p.source, p.hostId + " / " + p.protocol + " / " + p.leg,
                !observed ? "No recent evidence" : p.failures ? activity + " trouble observed" : activity + " activity observed",
                p.successes + " / " + p.failures + " / " + p.cancellations + " / " + p.unknown,
                p.sockets, p.rttMs == null ? "Unavailable" : p.rttMs.toFixed(2) + " ms",
                p.lastObserved ? new Date(p.lastObserved).toLocaleString() : "Unavailable",
                p.probedAt ? p.probeMode + ": " + p.probeOutcome + " (" + new Date(p.probedAt).toLocaleString() + ")" :
                    "No approved diagnostic result"].forEach(function (text) {
                var td = document.createElement("td");
                td.textContent = text;
                tr.appendChild(td);
            });
            body.appendChild(tr);
            if (Number.isFinite(p.latitude) && Number.isFinite(p.longitude)) {
                weatherLayer.add({position: Cesium.Cartesian3.fromDegrees(p.longitude, p.latitude),
                    pixelSize: 28, color: (p.failures ? Cesium.Color.ORANGE : Cesium.Color.GRAY).withAlpha(0.25),
                    outlineColor: p.failures ? Cesium.Color.ORANGE : Cesium.Color.GRAY, outlineWidth: 2});
            }
        });
        viewer.scene.requestRender();
    }
    var weatherControl = createNetworkWeather({toggle: document.getElementById("globeWeatherToggle"),
        storage: localStorage, fetch: function(url, options) { return window.fetch(contextPath + url, options); }, render: renderWeather});
    document.getElementById("globeWeatherSearch").addEventListener("input", function () {
        renderWeather(weatherRows, document.getElementById("globeWeatherStatus").textContent);
    });
    window.addEventListener("pagehide", function () { weatherControl.close(); });
    var CITY_LABELS_PREF_KEY = "globeCityLabelsVisible";
    var countryLabelsVisible = localStorage.getItem(COUNTRY_LABELS_PREF_KEY) === "true"; // hidden by default
    var cityLabelsVisible = localStorage.getItem(CITY_LABELS_PREF_KEY) === "true"; // hidden by default
    var countryLabelCollection = null;
    var cityLabelCollection = null;

    function setCountryLabelsVisible(visible) {
        countryLabelsVisible = visible;
        localStorage.setItem(COUNTRY_LABELS_PREF_KEY, String(visible));
        if (countryLabelCollection) {
            countryLabelCollection.show = visible;
        }
        var toggle = document.getElementById("globeCountryLabelsToggle");
        if (toggle) {
            toggle.checked = visible;
        }
        updateLabelsBtnState();
    }

    function setCityLabelsVisible(visible) {
        cityLabelsVisible = visible;
        localStorage.setItem(CITY_LABELS_PREF_KEY, String(visible));
        if (cityLabelCollection) {
            cityLabelCollection.show = visible;
        }
        var toggle = document.getElementById("globeCityLabelsToggle");
        if (toggle) {
            toggle.checked = visible;
        }
        updateLabelsBtnState();
    }

    // The main tag button just reflects whether either kind of name is currently shown, so it still gives an
    // at-a-glance "something is on" indicator without needing its own separate on/off state.
    function updateLabelsBtnState() {
        var btn = document.getElementById("globeLabelsBtn");
        var anyVisible = countryLabelsVisible || cityLabelsVisible;
        btn.classList.toggle("active", anyVisible);
    }
    document.getElementById("globeCountryLabelsToggle").addEventListener("change", function () {
        setCountryLabelsVisible(this.checked);
    });
    document.getElementById("globeCityLabelsToggle").addEventListener("change", function () {
        setCityLabelsVisible(this.checked);
    });
    setCountryLabelsVisible(countryLabelsVisible);
    setCityLabelsVisible(cityLabelsVisible);

    // View-mode dropdown wiring (see setViewMode() further below for the actual behaviour). The button itself is
    // marked "active" whenever "Per country" is selected, mirroring updateLabelsBtnState()'s pattern above.
    document.getElementById("globeViewModeHost").addEventListener("change", function () {
        if (this.checked) {
            setViewMode("host");
            document.getElementById("globeViewModeBtn").classList.remove("active");
        }
    });
    document.getElementById("globeViewModeCountry").addEventListener("change", function () {
        if (this.checked) {
            setViewMode("country");
            document.getElementById("globeViewModeBtn").classList.add("active");
        }
    });
    document.getElementById(viewMode === "country" ? "globeViewModeCountry" : "globeViewModeHost").checked = true;
    document.getElementById("globeViewModeBtn").classList.toggle("active", viewMode === "country");

    // Host Type filter dropdown wiring (see setHostTypeFilter() further below). The button is marked "active"
    // whenever at least one type is unchecked (i.e. something is currently hidden).
    function updateHostTypeBtnState() {
        document.getElementById("globeHostTypeBtn").classList.toggle("active", selectedHostTypes.size < ALL_HOST_TYPES.length);
    }
    ALL_HOST_TYPES.forEach(function (type) {
        var checkbox = document.getElementById("globeHostType" + type);
        checkbox.checked = selectedHostTypes.has(type);
        checkbox.addEventListener("change", function () {
            setHostTypeFilter(type, this.checked);
        });
    });
    updateHostTypeBtnState();
    document.getElementById("globeCountryTable").style.display = viewMode === "country" ? "block" : "none";

    // Renders a name as a small rounded "pill" (plain text on a translucent rounded-rect background, optionally
    // with a border) into an offscreen canvas, used as a Billboard image - Cesium's built-in Label background is a
    // plain rectangle with no corner radius, so a custom canvas is needed to get an actual pill shape. Drawn at 2x
    // scale (supersampled) for crisp text, then displayed at normal size via the billboard's scale property.
    function createPillCanvas(text, font, textColor, bgColor, borderColor) {
        var supersample = 2;
        var paddingX = 7;
        var paddingY = 3;
        var borderWidth = borderColor ? 1.2 : 0;
        var measure = document.createElement("canvas").getContext("2d");
        measure.font = font;
        var textWidth = measure.measureText(text).width;
        var fontSizePx = parseInt(font, 10) || 12;
        var textHeight = fontSizePx * 1.25;
        var width = textWidth + paddingX * 2;
        var height = textHeight + paddingY * 2;
        var radius = height / 2;
        var canvas = document.createElement("canvas");
        canvas.width = Math.ceil(width * supersample);
        canvas.height = Math.ceil(height * supersample);
        var ctx = canvas.getContext("2d");
        ctx.scale(supersample, supersample);
        var inset = borderWidth / 2;
        ctx.beginPath();
        ctx.moveTo(radius, inset);
        ctx.lineTo(width - radius, inset);
        ctx.arcTo(width - inset, inset, width - inset, radius, radius);
        ctx.lineTo(width - inset, height - radius);
        ctx.arcTo(width - inset, height - inset, width - radius, height - inset, radius);
        ctx.lineTo(radius, height - inset);
        ctx.arcTo(inset, height - inset, inset, height - radius, radius);
        ctx.lineTo(inset, radius);
        ctx.arcTo(inset, inset, radius, inset, radius);
        ctx.closePath();
        ctx.fillStyle = bgColor;
        ctx.fill();
        if (borderColor) {
            ctx.strokeStyle = borderColor;
            ctx.lineWidth = borderWidth;
            ctx.stroke();
        }
        ctx.fillStyle = textColor;
        ctx.font = font;
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(text, width / 2, height / 2 + 1);
        return { canvas: canvas, scale: 1 / supersample };
    }

    (async function loadLabels() {
        try {
            var response = await fetch(Cesium.buildModuleUrl("Assets/Data/GlobeLabels/labels.json"));
            if (!response.ok) {
                return;
            }
            var data = await response.json();
            countryLabelCollection = viewer.scene.primitives.add(new Cesium.BillboardCollection());
            countryLabelCollection.show = countryLabelsVisible;
            cityLabelCollection = viewer.scene.primitives.add(new Cesium.BillboardCollection());
            cityLabelCollection.show = cityLabelsVisible;
            // Countries get a bolder, bordered, uppercase pill; cities a smaller, plain one - so the two kinds of
            // labels remain easy to tell apart at a glance instead of just differing in font size.
            var COUNTRY_FONT = "bold 10px Arial, Helvetica, sans-serif";
            var CITY_FONT = "12px Arial, Helvetica, sans-serif";
            var COUNTRY_BACKGROUND = "rgba(37,29,10,0.78)";
            var COUNTRY_BORDER = "rgba(255,209,102,0.85)";
            var CITY_BACKGROUND = "rgba(20,25,30,0.72)";
            (data.countries || []).forEach(function (c) {
                var pill = createPillCanvas(c.name.toUpperCase(), COUNTRY_FONT, "#ffd166", COUNTRY_BACKGROUND, COUNTRY_BORDER);
                countryLabelCollection.add({
                    position: Cesium.Cartesian3.fromDegrees(c.lon, c.lat),
                    image: pill.canvas,
                    scale: pill.scale,
                    verticalOrigin: Cesium.VerticalOrigin.CENTER,
                    horizontalOrigin: Cesium.HorizontalOrigin.CENTER,
                    // Countries only join in once zoomed in a bit past the default whole-globe view (~1.2e7m), so
                    // the initial view is uncluttered; city names then join in even later, once zoomed in
                    // further still (see below).
                    distanceDisplayCondition: new Cesium.DistanceDisplayCondition(0, 8e6)
                });
            });
            // Cities only start appearing once the view is noticeably closer than where country names join in
            // above, so the reveal order is: default view (nothing) -> countries -> largest cities -> progressively
            // smaller/less populated ones as it zooms in further - the same technique used by most web map providers.
            var places = (data.places || []).slice().sort(function (a, b) { return (b.pop || 0) - (a.pop || 0); });
            places.forEach(function (p, index) {
                var farDistance = index < 30 ? 5e6 : index < 100 ? 2.5e6 : 1e6;
                var pill = createPillCanvas(p.name, CITY_FONT, "#e2e8f0", CITY_BACKGROUND);
                cityLabelCollection.add({
                    position: Cesium.Cartesian3.fromDegrees(p.lon, p.lat),
                    image: pill.canvas,
                    scale: pill.scale,
                    verticalOrigin: Cesium.VerticalOrigin.TOP,
                    horizontalOrigin: Cesium.HorizontalOrigin.CENTER,
                    pixelOffset: new Cesium.Cartesian2(0, 4),
                    distanceDisplayCondition: new Cesium.DistanceDisplayCondition(0, farDistance)
                });
            });
        } catch (e) {
            // Not ready yet (or transient network error) - the globe remains fully usable without labels.
        }
    })();

    // Total bytes transferred over the last rolling 24h, maintained server-side by the MasterServer (see
    // LiveTransferRegistry#getBytesLast24h()) and pushed with every "snapshot" message, so every open globe page -
    // and every reconnect - shows the exact same, always-on figure rather than a per-connection counter. The
    // Dissemination/Acquisition-only variants are still sent by the server (bucketed by push/pull direction, not
    // by the finer Host Type the globe now filters by) but are no longer surfaced as a separate KPI - see
    // currentBytesLast24h().
    var bytesLast24h = 0;
    var bytesLast24hDissemination = 0;
    var bytesLast24hAcquisition = 0;
    var bytesLast24hByType = null;

    // Data Portal (IncomingUser FTP/HTTP/SFTP/S3/WebDAV) activity, maintained server-side by
    // DataPortalActivityRegistry and pushed with every "snapshot" message: current open session count, plus a live
    // 5-second rolling bytes/sec rate in each direction (not a cumulative total, unlike bytesLast24h above).
    var dataPortalSessions = 0;
    var dataPortalBytesInPerSecond = 0;
    var dataPortalBytesOutPerSecond = 0;

    // Aggregate used/total bytes across every volume of every DataMover, maintained server-side by
    // ManagementInterface#getMoverVolumeUsage() (a cheap, periodically-refreshed cache, no live DataMover RMI calls),
    // pushed with every "snapshot" message and used to drive the "Mover storage used" progress bar.
    var moverStorageUsedBytes = 0;
    var moverStorageTotalBytes = 0;

    // The raw sample list from the most recent "snapshot" message (every Host type), kept so toggling the Host
    // Type filter (see setHostTypeFilter()) can redraw instantly without waiting for the next poll.
    var rawSamples = [];

    // The "proxyHosts" list from the most recent "snapshot" message, kept for the same reason as rawSamples above -
    // so setViewMode()/setHostTypeFilter() can redraw Continental Mover markers instantly too, instead of them
    // briefly disappearing (or not reappearing) until the next poll.
    var lastProxyHosts = [];

    // The Host-Type-filtered sample list (see applySnapshot()), used everywhere else (KPI cards, arc/marker
    // grouping, country table) so the whole page consistently reflects only the currently selected Host type(s),
    // independent of whether the MasterServer's own origin location or any target Host's geolocation has been
    // resolved yet (geolocation is only needed to actually place a marker/arc on the globe, not to count activity).
    var lastSamples = [];

    // Auto-scaling gauge ceiling for the throughput speed-meter: grows immediately to cover new peaks, then
    // decays slowly back down so the gauge stays meaningful/readable as activity drops rather than staying
    // pinned at a peak seen minutes ago.
    var gaugeMax = 1e6; // starts at 1 Mbps
    var gaugeArcLength = null;

    // Per-gauge state (ceiling + cached arc length) for the two new Data Portal in/out speed-meters, keyed by SVG
    // element id, so the same generic updateGauge() logic below can drive all three gauges without duplication.
    var gaugeState = Object.create(null);

    function niceCeil(value) {
        if (value <= 0) {
            return 1;
        }
        var exp = Math.floor(Math.log10(value));
        var base = Math.pow(10, exp);
        var mult = value / base;
        var niceMult = mult <= 1 ? 1 : mult <= 2 ? 2 : mult <= 5 ? 5 : 10;
        return niceMult * base;
    }

    function updateGauge(rateBitsPerSecond) {
        var arc = document.getElementById("gaugeArc");
        if (gaugeArcLength === null) {
            gaugeArcLength = arc.getTotalLength();
            arc.style.strokeDasharray = gaugeArcLength;
            arc.style.strokeDashoffset = gaugeArcLength;
        }
        if (rateBitsPerSecond > gaugeMax) {
            gaugeMax = niceCeil(rateBitsPerSecond);
        } else if (rateBitsPerSecond < gaugeMax * 0.3) {
            // Slowly relax the ceiling back down when throughput has dropped well below it.
            gaugeMax = Math.max(niceCeil(rateBitsPerSecond * 1.5), 1e6);
        }
        var pct = Cesium.Math.clamp(rateBitsPerSecond / gaugeMax, 0, 1);
        arc.style.strokeDashoffset = gaugeArcLength * (1 - pct);
        arc.style.stroke = pct < 0.6 ? "#38bdf8" : pct < 0.85 ? "#ffd166" : "#ef4444";
    }

    // Generic version of updateGauge() above, used for any additional gauge identified by its SVG element id (the
    // original updateGauge()/gaugeMax/gaugeArcLength are left untouched to avoid disturbing the existing
    // "Combined throughput" gauge's behaviour/state).
    function updateGaugeById(arcId, rateBitsPerSecond) {
        var state = gaugeState[arcId];
        if (!state) {
            state = { max: 1e6, arcLength: null };
            gaugeState[arcId] = state;
        }
        var arc = document.getElementById(arcId);
        if (!arc) {
            return;
        }
        if (state.arcLength === null) {
            state.arcLength = arc.getTotalLength();
            arc.style.strokeDasharray = state.arcLength;
            arc.style.strokeDashoffset = state.arcLength;
        }
        if (rateBitsPerSecond > state.max) {
            state.max = niceCeil(rateBitsPerSecond);
        } else if (rateBitsPerSecond < state.max * 0.3) {
            state.max = Math.max(niceCeil(rateBitsPerSecond * 1.5), 1e6);
        }
        var pct = Cesium.Math.clamp(rateBitsPerSecond / state.max, 0, 1);
        arc.style.strokeDashoffset = state.arcLength * (1 - pct);
        arc.style.stroke = pct < 0.6 ? "#38bdf8" : pct < 0.85 ? "#ffd166" : "#ef4444";
    }

    // Percentage-based sibling of updateGaugeById() above, for gauges that already have a fixed, known 0-100 range
    // (e.g. storage used) rather than an open-ended rate needing the auto-scaling "niceCeil" ceiling logic - reuses
    // the same arc element/visual language (and the same 75%/90% amber/red thresholds already used elsewhere on
    // this page for absolute capacity, as opposed to the 60%/85%-of-ceiling thresholds used for rate gauges) so it
    // reads as just another member of the same gauge family rather than a one-off widget.
    var percentGaugeArcLength = Object.create(null);
    function updatePercentGaugeById(arcId, pct) {
        var arc = document.getElementById(arcId);
        if (!arc) {
            return;
        }
        if (percentGaugeArcLength[arcId] === undefined) {
            percentGaugeArcLength[arcId] = arc.getTotalLength();
            arc.style.strokeDasharray = percentGaugeArcLength[arcId];
        }
        var clamped = Cesium.Math.clamp(pct / 100, 0, 1);
        arc.style.strokeDashoffset = percentGaugeArcLength[arcId] * (1 - clamped);
        arc.style.stroke = pct < 75 ? "#38bdf8" : pct < 90 ? "#ffd166" : "#ef4444";
    }

    // Drives the "Data Portal Activity" KPI row (open sessions, data in/out gauges, storage gauge), all fields of
    // which come straight from the server-pushed "snapshot" message rather than from lastSamples, so this is called
    // directly from the WebSocket onmessage handler rather than from updateKpis().
    function updateDataPortalKpis() {
        document.getElementById("kpiSessions").textContent = dataPortalSessions.toLocaleString();
        var bpsIn = dataPortalBytesInPerSecond * 8;
        var bpsOut = dataPortalBytesOutPerSecond * 8;
        document.getElementById("kpiDataIn").textContent = formatRate(bpsIn);
        document.getElementById("kpiDataOut").textContent = formatRate(bpsOut);
        updateGaugeById("gaugeArcIn", bpsIn);
        updateGaugeById("gaugeArcOut", bpsOut);

        var pct = moverStorageTotalBytes > 0
            ? Cesium.Math.clamp((moverStorageUsedBytes / moverStorageTotalBytes) * 100, 0, 100)
            : 0;
        var pctRounded = Math.round(pct * 10) / 10;
        document.getElementById("kpiStoragePct").textContent = pctRounded + "%";
        updatePercentGaugeById("gaugeArcStorage", pct);
        document.getElementById("storageTile").title = "Cumulative storage across all DataMovers: " + formatBytes(moverStorageUsedBytes) +
            " used of " + formatBytes(moverStorageTotalBytes) + " total (" + pctRounded + "%)";
    }

    // Never show the old unfiltered total as if it matched selected Host Types.
    function currentBytesLast24h() {
        if (!bytesLast24hByType) return null;
        var total = 0;
        selectedHostTypes.forEach(function(type) { total += bytesLast24hByType[type] || 0; });
        return total;
    }

    // Counts straight from the last Host-Type-filtered sample list (see lastSamples above), not from the `hosts`
    // map used for marker placement, so these figures stay accurate even while the origin and/or target Host
    // locations are not (yet) resolved.
    function updateKpis() {
        var activeHostNames = Object.create(null);
        var transferCount = 0;
        var totalRate = 0;
        lastSamples.forEach(function (s) {
            if (s.status !== "ACTIVE") {
                return;
            }
            transferCount++;
            totalRate += (s.rateBitsPerSecond || 0);
            if (s.host) {
                activeHostNames[s.host] = true;
            }
        });
        document.getElementById("kpiTransfers").textContent = transferCount;
        document.getElementById("kpiHosts").textContent = Object.keys(activeHostNames).length;
        document.getElementById("kpiThroughput").textContent = formatRate(totalRate);
        var selectedBytes = currentBytesLast24h();
        document.getElementById("kpiBytes").textContent = selectedBytes === null ? "N/A" : formatBytes(selectedBytes);
        updateGauge(totalRate);
        document.getElementById("globeSubtitle").textContent = "Live data - updates automatically";
    }


    function setStatus(state, label) {
        var badge = document.getElementById("globeStatusBadge");
        badge.className = "globe-badge-" + state;
        badge.textContent = label;
        if (state !== "connected") {
            document.getElementById("globeSubtitle").textContent =
                state === "connecting" ? "Connecting..." : "Connection lost - retrying...";
        }
    }

    function rateWidth(bps) {
        if (!bps || bps <= 0) {
            return 1.5;
        }
        // Logarithmic scale: ~1 Mbps -> thin, ~1 Gbps -> thick.
        var mbps = bps / 1e6;
        return Cesium.Math.clamp(1.5 + Math.log10(1 + mbps) * 2.2, 1.5, 10);
    }

    // Builds the material used for every arc: a "PolylineArrow" fabric, so the arrowhead at the polyline's end
    // gives every arc a visible sense of direction (see directionalArcPositions()) - Dissemination arcs point
    // towards the destination Host (data pushed out), Acquisition arcs point back towards the origin/Proxy Host
    // (data pulled in), simply depending on which end of the (reversible) positions array each was built to end at.
    function arcMaterial(color) {
        return Cesium.Material.fromType("PolylineArrow", { color: color.withAlpha(0.85) });
    }

    // Builds a set of positions following the geodesic (great-circle) path between two points, lofted into a
    // parabolic arc above the surface, so that transfers spanning long distances (e.g. Europe <-> US) are rendered
    // as a curved 3D arc rather than a straight line cutting through the globe.
    // trimStartMeters/trimEndMeters (both optional, in world-space meters) shorten the visible arc at either end,
    // so it can be made to start/end at the edge of a marker circle instead of poking out from underneath its
    // center - see pixelRadiusToMeters()/retrimArc() below, which compute those distances from each marker's
    // on-screen pixel size.
    function arcPositions(lon1, lat1, lon2, lat2, trimStartMeters, trimEndMeters) {
        var start = Cesium.Cartographic.fromDegrees(lon1, lat1);
        var end = Cesium.Cartographic.fromDegrees(lon2, lat2);
        var geodesic = new Cesium.EllipsoidGeodesic(start, end);
        var totalDistance = geodesic.surfaceDistance;
        if (!totalDistance || !isFinite(totalDistance)) {
            return [Cesium.Cartesian3.fromDegrees(lon1, lat1), Cesium.Cartesian3.fromDegrees(lon2, lat2)];
        }
        // Taller arcs for longer distances, capped so short hops don't look flat and very long ones don't look
        // excessive.
        var maxHeight = Cesium.Math.clamp(totalDistance * 0.12, 15000, 900000);
        var segments = Cesium.Math.clamp(Math.round(totalDistance / 100000), 16, 128);
        // Each trim is capped at 40% of the total distance so a very short arc (or an unusually large marker)
        // never fully collapses; if the two trims would overlap, fall back to no trimming at all rather than
        // drawing a degenerate/reversed arc.
        var startFraction = Cesium.Math.clamp((trimStartMeters || 0) / totalDistance, 0, 0.4);
        var endFraction = 1 - Cesium.Math.clamp((trimEndMeters || 0) / totalDistance, 0, 0.4);
        if (endFraction <= startFraction) {
            startFraction = 0;
            endFraction = 1;
        }
        var positions = [];
        for (var i = 0; i <= segments; i++) {
            var fraction = startFraction + (endFraction - startFraction) * (i / segments);
            var carto = geodesic.interpolateUsingFraction(fraction);
            var height = Math.sin(Math.PI * fraction) * maxHeight;
            positions.push(Cesium.Cartesian3.fromRadians(carto.longitude, carto.latitude, height));
        }
        return positions;
    }

    // Converts a marker's on-screen pixel diameter to an approximate world-space distance (meters) at its current
    // position/zoom level, so arcs can be trimmed to visually start/end at the edge of a marker circle rather than
    // its center (which otherwise looks like the arc is erupting from the middle of a differently-coloured dot).
    function pixelRadiusToMeters(lat, lon, pixelDiameter) {
        var cart = Cesium.Cartesian3.fromDegrees(lon, lat);
        var metersPerPixel = viewer.camera.getPixelSize(
            new Cesium.BoundingSphere(cart, 0), viewer.scene.drawingBufferWidth, viewer.scene.drawingBufferHeight);
        if (!metersPerPixel || !isFinite(metersPerPixel)) {
            return 0;
        }
        return (pixelDiameter / 2) * metersPerPixel;
    }

    // Builds the (trimmed) arc positions between a marker's origin (the MasterServer/Continental Mover location, stored
    // as {lat, lon, pixelSize}) and its destination Host (lat/lon, destPixelSize), oriented so the arrowhead (see
    // "PolylineArrow" material in upsertHost()/upsertCountry()) always points in the actual direction data is
    // flowing: origin -> Host for Dissemination (data pushed out), Host -> origin for Acquisition (data pulled
    // in), simply by swapping which endpoint the positions array starts/ends at.
    function directionalArcPositions(arcOrigin, destLat, destLon, destPixelSize, isAcquisition) {
        var trimOrigin = pixelRadiusToMeters(arcOrigin.lat, arcOrigin.lon, arcOrigin.pixelSize);
        var trimDest = pixelRadiusToMeters(destLat, destLon, destPixelSize);
        return isAcquisition
            ? arcPositions(destLon, destLat, arcOrigin.lon, arcOrigin.lat, trimDest, trimOrigin)
            : arcPositions(arcOrigin.lon, arcOrigin.lat, destLon, destLat, trimOrigin, trimDest);
    }

    // Recomputes one arc's trimmed positions from its stored raw endpoints/marker sizes - used both right after
    // creation and whenever the camera moves/zooms enough to change the pixel-to-meters ratio (see
    // refreshArcTrims()), so the visual gap at each end keeps tracking the marker's on-screen size correctly.
    function retrimArc(entry) {
        if (!entry.arc || !entry.arcOrigin) {
            return;
        }
        entry.arc.positions = directionalArcPositions(entry.arcOrigin, entry.lat, entry.lon, entry.destPixelSize,
            entry.isAcquisition);
    }

    // Re-trims every currently-rendered arc (host or country view) - bound to the camera's `changed` event below,
    // rather than every single postRender frame, since the pixel-to-meters ratio only meaningfully changes while
    // the user is actively panning/zooming.
    function refreshArcTrims() {
        Object.keys(hosts).forEach(function (name) { retrimArc(hosts[name]); });
        Object.keys(countries).forEach(function (code) { retrimArc(countries[code]); });
    }
    viewer.camera.percentageChanged = 0.05;
    viewer.camera.changed.addEventListener(refreshArcTrims);

    // Resolves an ISO country code (as returned by GeoIP, e.g. "US", "IT") to its display name via the browser's
    // built-in Intl.DisplayNames, so the country table/labels don't need a bundled name lookup table of their own.
    // Falls back to the raw code itself if Intl.DisplayNames is unavailable (very old browsers) or the code is
    // unrecognised.
    var countryNameFormatter = (typeof Intl !== "undefined" && Intl.DisplayNames)
        ? new Intl.DisplayNames(["en"], { type: "region" }) : null;
    function countryDisplayName(code) {
        if (!code) {
            return "Unknown";
        }
        if (countryNameFormatter) {
            try {
                return countryNameFormatter.of(code) || code;
            } catch (e) {
                return code;
            }
        }
        return code;
    }

    // Converts an ISO alpha-2 country code (e.g. "US") to its flag emoji by mapping each letter to the matching
    // Unicode "Regional Indicator Symbol" (U+1F1E6 = 'A'); most platforms/browsers render the resulting pair as a
    // single flag glyph. Falls back to the raw code (as text) for non-alpha2 values (e.g. "Unknown").
    function countryFlagEmoji(code) {
        if (!code || code.length !== 2 || !/^[A-Za-z]{2}$/.test(code)) {
            return null;
        }
        var upper = code.toUpperCase();
        var base = 0x1F1E6 - 65; // 'A'.charCodeAt(0) === 65
        return String.fromCodePoint(upper.charCodeAt(0) + base, upper.charCodeAt(1) + base);
    }

    function setOrigin(lat, lon) {
        var firstTime = !originPoint;
        origin = { lat: lat, lon: lon };
        if (originPoint) {
            points.remove(originPoint);
        }
        originPoint = points.add({
            position: Cesium.Cartesian3.fromDegrees(lon, lat),
            pixelSize: ORIGIN_PIXEL_SIZE,
            color: ORIGIN_COLOR,
            outlineColor: Cesium.Color.WHITE,
            outlineWidth: 2
        });
        if (firstTime && !(globeTour && globeTour.running())) {
            viewer.camera.flyTo({
                destination: Cesium.Cartesian3.fromDegrees(lon, lat, 12000000)
            });
        }
    }

    // Shows/hides the "location not configured" banner, and applies the origin marker once resolved. Called from
    // both the initial "hello" message and every recurring "snapshot" (so a client whose page is already open picks
    // up the origin as soon as it becomes resolvable server-side, without needing to reconnect). The banner cannot
    // be dismissed by the user - it is meant to stay visible for as long as the location genuinely isn't resolved.
    function applyOrigin(msg) {
        if (msg.originResolved && msg.originLat !== undefined && msg.originLon !== undefined) {
            if (!origin || origin.lat !== msg.originLat || origin.lon !== msg.originLon) {
                setOrigin(msg.originLat, msg.originLon);
            }
            document.getElementById("globeOriginWarning").style.display = "none";
        } else if (msg.originResolved === false) {
            document.getElementById("globeOriginWarningDetail").textContent = msg.originHost || "";
            document.getElementById("globeOriginWarning").style.display = "block";
        }
        // The origin warning banner sits above the KPI panel in the same bottom-right stack, so showing/hiding it
        // shifts that stack's top edge - re-measure the country table cap (see adjustCountryTableMaxHeight()) so it
        // stays accurate even if a poll message toggles this banner while "Per country" is already selected.
        adjustCountryTableMaxHeight();
    }

    function removeHost(name) {
        var h = hosts[name];
        if (!h) {
            return;
        }
        if (h.removeTimeout) {
            clearTimeout(h.removeTimeout);
        }
        if (h.arc) {
            arcs.remove(h.arc);
        }
        if (h.point) {
            var mover = movers[name];
            if (h.mergedWithMover && mover && mover.point === h.point) {
                // This point is shared with a still-present Continental Mover marker (see upsertHost()) - restore
                // its normal, idle appearance instead of removing it outright, since the mover itself persists
                // independently of this one transfer ending.
                mover.point.pixelSize = MOVER_PIXEL_SIZE;
                mover.point.color = moverColor(mover.connected);
                mover.point.outlineColor = moverOutlineColor(mover.connected);
                delete mover.point.hostName;
            } else {
                points.remove(h.point);
            }
        }
        delete hosts[name];
        updateKpis();
    }

    function removeMover(name) {
        var m = movers[name];
        if (!m) {
            return;
        }
        if (m.removeTimeout) {
            clearTimeout(m.removeTimeout);
        }
        var h = hosts[name];
        if (m.point && !(h && h.mergedWithMover && h.point === m.point)) {
            points.remove(m.point);
        }
        // If a Host entry is still actively sharing this point (an in-progress transfer to this now-disabled Proxy
        // Host), leave the point itself alone - removeHost() will correctly dispose of it once that transfer ends,
        // since movers[name] will no longer exist by then.
        delete movers[name];
    }

    // Adds/updates the marker for one enabled Proxy Host, i.e. its Continental Mover. Unlike Hosts, no arc is drawn
    // from the marker itself (the arc to the target Host is drawn by upsertHost, starting from this same location
    // via aggregateHost's arcOrigin) - this is purely the "here is where this Continental Mover is" marker. Kept on
    // the globe for as long as its Proxy Host stays enabled (see applySnapshot()'s byMover/removeTimeout handling
    // below) - not tied to whether it currently has any traffic, or even to whether it is currently connected:
    // "connected" only dims the marker (see moverColor()) rather than hiding it, so a configured Continental Mover
    // that happens to be temporarily offline is still visible as "known but not currently reachable".
    function moverColor(connected) {
        return connected ? PROXY_HOST_COLOR : PROXY_HOST_COLOR.withAlpha(0.35);
    }
    function moverOutlineColor(connected) {
        return connected ? Cesium.Color.WHITE : Cesium.Color.WHITE.withAlpha(0.35);
    }
    function upsertMover(name, lat, lon, connected, nickname) {
        var existing = movers[name];
        if (existing && existing.removeTimeout) {
            clearTimeout(existing.removeTimeout);
            existing.removeTimeout = null;
        }
        if (!existing) {
            var point = points.add({
                position: Cesium.Cartesian3.fromDegrees(lon, lat),
                pixelSize: MOVER_PIXEL_SIZE,
                color: moverColor(connected),
                outlineColor: moverOutlineColor(connected),
                outlineWidth: 2
            });
            point.moverName = name;
            movers[name] = { point: point, lat: lat, lon: lon, connected: connected, removeTimeout: null };
        } else {
            if (existing.lat !== lat || existing.lon !== lon) {
                existing.lat = lat;
                existing.lon = lon;
                existing.point.position = Cesium.Cartesian3.fromDegrees(lon, lat);
            }
            if (existing.connected !== connected) {
                existing.connected = connected;
                existing.point.color = moverColor(connected);
                existing.point.outlineColor = moverOutlineColor(connected);
            }
        }
        movers[name].label = nickname && nickname.trim() ? nickname.trim() + " (" + name + ")" : name;
    }

    // Aggregates every transfer currently reported for one Host (or, in country view, every transfer to every
    // Host within one country) into the counters the marker/arc/panel need.
    function aggregateTransfers(transferMap) {
        var agg = { activeCount: 0, totalRate: 0, totalBytes: 0, protocols: {}, hasActive: false, hasFailed: false, maxDuration: 0, arcOrigin: null, isAcquisition: false };
        Object.keys(transferMap).forEach(function (id) {
            var s = transferMap[id];
            if (s.status === "ACTIVE") {
                agg.activeCount++;
                agg.hasActive = true;
                agg.totalRate += (s.rateBitsPerSecond || 0);
            } else if (s.status === "FAILED") {
                agg.hasFailed = true;
            }
            agg.totalBytes += (s.bytesSent || 0);
            agg.maxDuration = Math.max(agg.maxDuration, s.duration || 0);
            if (s.protocol) {
                agg.protocols[s.protocol] = true;
            }
            if (s.direction === "ACQUISITION") {
                agg.isAcquisition = true;
            }
            // If this transfer was relayed through a Proxy Host, draw the arc from that Proxy Host's own
            // location instead of the MasterServer's, so the globe reflects where the data actually left from.
            if (!agg.arcOrigin && s.isProxyHost && s.moverLat !== undefined && s.moverLon !== undefined) {
                agg.arcOrigin = { lat: s.moverLat, lon: s.moverLon };
            }
        });
        agg.protocols = Object.keys(agg.protocols);
        return agg;
    }

    function hostColor(agg) {
        if (agg.hasFailed) return STATUS_COLOR.FAILED;
        if (agg.hasActive) return STATUS_COLOR.ACTIVE;
        return STATUS_COLOR.DONE;
    }

    function upsertHost(name, lat, lon, label, transferMap, cloud) {
        if (!origin) {
            return;
        }
        var agg = aggregateTransfers(transferMap);
        var color = hostColor(agg);
        var existing = hosts[name];
        if (existing && existing.removeTimeout) {
            clearTimeout(existing.removeTimeout);
        }
        var destPixelSize = Cesium.Math.clamp(8 + agg.activeCount * 1.5, 8, 20);
        // A replication/backup push TO a Proxy Host has that Proxy Host itself as its target "Host" - i.e. this
        // name is simultaneously a Continental Mover marker (movers[name]) and a transfer's own target marker, at
        // the exact same real-world location (not a coincidence - same Host record). Rather than layer a second,
        // competing point on top of the mover's own (which used to make the mover's identity/hover name vanish for
        // as long as the transfer was active - see removeHost()'s matching restore logic), reuse the mover's own
        // point and recolour it to reflect the transfer instead.
        var mover = movers[name];
        var point;
        if (mover) {
            if (existing && existing.point && existing.point !== mover.point) {
                points.remove(existing.point);
            }
            point = mover.point;
            point.pixelSize = destPixelSize;
            point.color = color;
            point.outlineColor = cloudRing(cloud) || Cesium.Color.WHITE;
            point.outlineWidth = cloud ? 3 : 1;
            point.hostName = name;
        } else {
            if (existing && existing.point) {
                points.remove(existing.point);
            }
            point = points.add({
                position: Cesium.Cartesian3.fromDegrees(lon, lat),
                pixelSize: destPixelSize,
                color: color,
                outlineColor: cloudRing(cloud) || Cesium.Color.WHITE,
                outlineWidth: cloud ? 3 : 1
            });
            point.hostName = name;
        }
        if (existing && existing.arc) {
            arcs.remove(existing.arc);
        }
        var arcOrigin = agg.arcOrigin || origin;
        var originPixelSize = agg.arcOrigin ? MOVER_PIXEL_SIZE : ORIGIN_PIXEL_SIZE;
        var positions = directionalArcPositions({ lat: arcOrigin.lat, lon: arcOrigin.lon, pixelSize: originPixelSize },
            lat, lon, destPixelSize, agg.isAcquisition);
        var arc = arcs.add({
            positions: positions,
            width: rateWidth(agg.totalRate),
            material: arcMaterial(color)
        });
        var entry = {
            arc: arc, point: point, lat: lat, lon: lon, label: label || name, cloud: cloud || "", transfers: transferMap, agg: agg,
            arcOrigin: { lat: arcOrigin.lat, lon: arcOrigin.lon, pixelSize: originPixelSize },
            destPixelSize: destPixelSize, isAcquisition: agg.isAcquisition, mergedWithMover: !!mover,
            removeTimeout: null, pulsePhase: existing ? existing.pulsePhase : Math.random() * Math.PI * 2
        };
        hosts[name] = entry;
        updateKpis();
    }

    function removeCountry(code) {
        var c = countries[code];
        if (!c) {
            return;
        }
        if (c.removeTimeout) {
            clearTimeout(c.removeTimeout);
        }
        if (c.arc) {
            arcs.remove(c.arc);
        }
        if (c.point) {
            countryMarkers.remove(c.point);
        }
        delete countries[code];
    }

    // Removes every currently-rendered per-Host arc/marker without touching the `hosts` bookkeeping map itself
    // (used when switching away from "Per host" view, and defensively on every snapshot applied in "Per country"
    // view, so both sets of primitives are never shown on the globe at the same time).
    function clearAllHostEntities() {
        Object.keys(hosts).forEach(function (name) { removeHost(name); });
    }

    // Same as clearAllHostEntities(), but for the per-country arcs/markers.
    function clearAllCountryEntities() {
        Object.keys(countries).forEach(function (code) { removeCountry(code); });
    }

    // Adds/updates the single aggregated arc/marker for one destination country - one arc summarising every
    // transfer currently going to any Host resolved to that country, so the globe stays readable even with
    // hundreds/thousands of individual Hosts (see viewMode).
    function upsertCountry(code, lat, lon, hostCount, transferMap, cloud) {
        if (!origin) {
            return;
        }
        var agg = aggregateTransfers(transferMap);
        var color = hostColor(agg);
        var existing = countries[code];
        if (existing && existing.removeTimeout) {
            clearTimeout(existing.removeTimeout);
        }
        if (existing) {
            if (existing.arc) arcs.remove(existing.arc);
            if (existing.point) countryMarkers.remove(existing.point);
        }
        var arcOrigin = agg.arcOrigin || origin;
        var originPixelSize = agg.arcOrigin ? MOVER_PIXEL_SIZE : ORIGIN_PIXEL_SIZE;
        var destPixelSize = Cesium.Math.clamp(10 + agg.activeCount * 1.2, 10, 26);
        var positions = directionalArcPositions({ lat: arcOrigin.lat, lon: arcOrigin.lon, pixelSize: originPixelSize },
            lat, lon, destPixelSize, agg.isAcquisition);
        var arc = arcs.add({
            positions: positions,
            width: rateWidth(agg.totalRate),
            material: arcMaterial(color)
        });
        var clouds = transferClouds(transferMap);
        var image = clusterImage(hostCount, color.toCssColorString(), clouds);
        var point = countryMarkers.add({
            position: Cesium.Cartesian3.fromDegrees(lon, lat),
            image: image, width: image.width / 2, height: image.height / 2,
            color: Cesium.Color.WHITE
        });
        point.countryCode = code;
        var entry = {
            arc: arc, point: point, lat: lat, lon: lon, hostCount: hostCount, cloud: cloud || "", clouds: clouds, transfers: transferMap, agg: agg,
            arcOrigin: { lat: arcOrigin.lat, lon: arcOrigin.lon, pixelSize: originPixelSize },
            destPixelSize: destPixelSize, isAcquisition: agg.isAcquisition,
            removeTimeout: null, pulsePhase: existing ? existing.pulsePhase : Math.random() * Math.PI * 2
        };
        countries[code] = entry;
        updateKpis();
    }

    // Subtle pulsing on arcs/markers with at least one active transfer, so activity reads as "alive" rather
    // than static lines even when nothing else changes between two snapshots.
    viewer.scene.postRender.addEventListener(function () {
        var t = Date.now() / 1000;
        Object.keys(hosts).forEach(function (name) {
            var h = hosts[name];
            if (h.agg.hasActive && h.arc && h.arc.material && h.arc.material.uniforms) {
                h.arc.material.uniforms.color.alpha = 0.55 + 0.35 * Math.sin(t * 2.2 + h.pulsePhase);
            }
        });
        Object.keys(countries).forEach(function (code) {
            var c = countries[code];
            if (c.agg.hasActive && c.arc && c.arc.material && c.arc.material.uniforms) {
                c.arc.material.uniforms.color.alpha = 0.55 + 0.35 * Math.sin(t * 2.2 + c.pulsePhase);
            }
        });
    });

    // Groups the flat sample list from a "snapshot" message by target Host (skipping ones whose
    // geolocation could not be resolved) for marker/arc placement, then reconciles the current marker/arc set
    // against it. The KPI cards are updated separately (see updateKpis()), straight from the raw, ungrouped
    // sample list, so they stay accurate even for samples that get skipped here.
    //
    // Also always groups the same samples by resolved destination country (see byCountry below), regardless of the
    // current viewMode, so that: (a) the country breakdown table is always current, and (b) switching viewMode
    // in-between two polls (see setViewMode()) can redraw instantly from the last snapshot without waiting for the
    // next one. Only the grouping matching the current viewMode is actually turned into Cesium arcs/markers - the
    // other one's Cesium primitives (if any are still left over from before a mode switch) are defensively cleared
    // on every call.
    function applySnapshot(samples, proxyHosts) {
        rawSamples = samples;
        lastProxyHosts = proxyHosts || [];
        var now = Date.now();
        var visibleSamples = visibleTransferSamples(samples, now);
        if (terminalRefreshTimer) clearTimeout(terminalRefreshTimer);
        terminalRefreshTimer = null;
        var nextExpiry = Infinity;
        Object.keys(terminalEvents).forEach(function (key) {
            if (terminalEvents[key] > now) nextExpiry = Math.min(nextExpiry, terminalEvents[key]);
        });
        if (nextExpiry !== Infinity) {
            terminalRefreshTimer = setTimeout(function () {
                terminalRefreshTimer = null;
                applySnapshot(rawSamples, lastProxyHosts);
            }, nextExpiry - now);
        }
        lastSamples = selectedHostTypes.size === ALL_HOST_TYPES.length ? visibleSamples : visibleSamples.filter(function (s) {
            return selectedHostTypes.has(sampleHostType(s));
        });
        updateTourButton();
        var byHost = Object.create(null);
        // Continental Mover markers come straight from the server's independent "proxyHosts" list (every one
        // currently enabled Proxy Host), not from transfer samples - so a Continental Mover with zero current
        // traffic, or even one that is not currently connected at all, still gets a persistent marker (dimmed
        // while not connected, see upsertMover()) instead of only appearing while it happens to be relaying data.
        // Per-transfer sample fields (sample.isProxyHost/moverLat/moverLon) are still used below by
        // aggregateTransfers() to draw an active transfer's arc starting from the Continental Mover rather than
        // the MasterServer's own location - that is unrelated to whether a marker exists for it.
        var byMover = Object.create(null);
        (proxyHosts || []).forEach(function (p) {
            if (p && p.name && typeof p.lat === "number" && typeof p.lon === "number") {
                byMover[p.name] = { lat: p.lat, lon: p.lon, connected: !!p.connected, nickname: p.nickname };
            }
        });
        var byCountry = Object.create(null);
        var unresolvedActiveCount = 0;
        lastSamples.forEach(function (sample) {
            if (sample.hostLat === undefined || sample.hostLon === undefined || !sample.host) {
                if (sample.status === "ACTIVE") {
                    unresolvedActiveCount++;
                }
                return; // can't place a marker without a resolved location.
            }
            var group = byHost[sample.host];
            if (!group) {
                group = byHost[sample.host] = { lat: sample.hostLat, lon: sample.hostLon, label: sample.hostLabel, cloud: sample.cloud || "", transfers: Object.create(null) };
            }
            group.transfers[transferEventKey(sample)] = sample;
            if (sample.hostCountry) {
                var cGroup = byCountry[sample.hostCountry];
                if (!cGroup) {
                    cGroup = byCountry[sample.hostCountry] = { latSum: 0, lonSum: 0, hosts: Object.create(null), transfers: Object.create(null), cloud: sample.cloud || "" };
                }
                if (cGroup.cloud !== (sample.cloud || "")) {
                    cGroup.cloud = "";
                }
                if (!cGroup.hosts[sample.host]) {
                    cGroup.hosts[sample.host] = true;
                    cGroup.latSum += sample.hostLat;
                    cGroup.lonSum += sample.hostLon;
                }
                cGroup.transfers[transferEventKey(sample)] = sample;
            }
        });
        // Drawn before host/country markers below. For the common case of an unrelated Host coincidentally
        // GeoIP-resolving near a Continental Mover, this ordering alone used to be the only mitigation (whichever
        // point is added to the shared "points" collection last wins the depth tie). The one case that is NOT a
        // coincidence - a replication/backup push whose target Host IS this same Proxy Host - is instead handled by
        // upsertHost() reusing this exact point object rather than layering a second one on top of it (see its own
        // comment), so this ordering only still matters as a fallback for genuine GeoIP coincidences.
        Object.keys(byMover).forEach(function (name) {
            var m = byMover[name];
            upsertMover(name, m.lat, m.lon, m.connected, m.nickname);
        });
        // A Continental Mover only disappears from the globe once its Proxy Host is disabled/deleted - not merely
        // because it currently has no traffic, and not merely because it is not currently connected (it still
        // shows, dimmed - see upsertMover()) - and even then fades out the same way a Host marker does, rather
        // than vanishing abruptly.
        Object.keys(movers).forEach(function (name) {
            if (!byMover[name] && !movers[name].removeTimeout) {
                movers[name].removeTimeout = setTimeout(function () { removeMover(name); }, TERMINAL_FADE_MS);
            }
        });
        if (viewMode === "host") {
            clearAllCountryEntities();
            Object.keys(byHost).forEach(function (name) {
                var g = byHost[name];
                upsertHost(name, g.lat, g.lon, g.label, g.transfers, g.cloud);
            });
            // Any Host marker still on the globe but absent from this snapshot (and not already fading out from a
            // previous terminal-only snapshot) is stale - drop it immediately.
            Object.keys(hosts).forEach(function (name) {
                if (!byHost[name] && !hosts[name].removeTimeout) {
                    removeHost(name);
                }
            });
        } else {
            clearAllHostEntities();
            Object.keys(byCountry).forEach(function (code) {
                var g = byCountry[code];
                var hostCount = Object.keys(g.hosts).length;
                upsertCountry(code, g.latSum / hostCount, g.lonSum / hostCount, hostCount, g.transfers, g.cloud);
            });
            Object.keys(countries).forEach(function (code) {
                if (!byCountry[code] && !countries[code].removeTimeout) {
                    removeCountry(code);
                }
            });
        }
        updateCountryTable(byCountry);
        updateUnresolvedNote(unresolvedActiveCount);
        updateKpis();
    }

    // Shows a small, subtle note in the legend when one or more currently ACTIVE transfers cannot be drawn on the
    // globe because their Host's address could not be geolocated (no GeoIP match and no `[GeoIP]` `forced.*`
    // override configured) - these are still counted in the KPI cards above (see updateKpis()), just not visible
    // as an arc/marker, so without this note their absence could otherwise look like a discrepancy.
    function updateUnresolvedNote(count) {
        var note = document.getElementById("globeUnresolvedNote");
        if (!note) {
            return;
        }
        if (count > 0) {
            document.getElementById("globeUnresolvedNoteText").textContent =
                count + " active transfer" + (count === 1 ? "" : "s") + " not shown (host location unresolved)";
            note.style.display = "block";
        } else {
            note.style.display = "none";
        }
    }

    // Renders the small "transmissions per country" breakdown table (shown only in "Per country" view, see
    // setViewMode()), sorted by active transfer count so the busiest countries are always at the top.
    function updateCountryTable(byCountry) {
        var tbody = document.getElementById("globeCountryTableBody");
        if (!tbody) {
            return;
        }
        var rows = Object.keys(byCountry).map(function (code) {
            var agg = aggregateTransfers(byCountry[code].transfers);
            var hostCount = Object.keys(byCountry[code].hosts).length;
            return {
                code: code,
                hostCount: hostCount,
                agg: agg,
                lat: byCountry[code].latSum / hostCount,
                lon: byCountry[code].lonSum / hostCount
            };
        });
        rows.sort(function (a, b) { return b.agg.activeCount - a.agg.activeCount || b.agg.totalRate - a.agg.totalRate; });
        if (rows.length === 0) {
            tbody.innerHTML = "<tr><td colspan=\"3\" class=\"globe-muted-text\">No active transfers</td></tr>";
            return;
        }
        tbody.innerHTML = rows.map(function (r) {
            var name = countryDisplayName(r.code);
            var flag = countryFlagEmoji(r.code);
            var flagHtml = flag
                ? "<span class=\"country-flag\" title=\"" + name + "\">" + flag + "</span>"
                : "<span title=\"" + name + "\">" + name + "</span>";
            var cell = flagHtml +
                "<i class=\"bi bi-crosshair country-flyto-btn\" title=\"Fly to " + name + "\" data-lat=\"" + r.lat +
                "\" data-lon=\"" + r.lon + "\"></i>";
            return "<tr><td class=\"country-name\">" + cell + "</td><td>" + r.agg.activeCount + "</td><td>" +
                formatRate(r.agg.totalRate) + "</td></tr>";
        }).join("");
    }

    // Switches between "Per host" and "Per country" grouping, redrawing immediately from the last received
    // snapshot (rather than waiting up to POLL_PERIOD_SECONDS for the next one) so the switch feels instant.
    function setViewMode(mode) {
        if (mode !== "host" && mode !== "country") {
            return;
        }
        viewMode = mode;
        localStorage.setItem(VIEW_MODE_PREF_KEY, mode);
        document.getElementById("globeCountryTable").style.display = mode === "country" ? "block" : "none";
        if (mode === "country") {
            // Only meaningful once the table is actually visible/laid out; re-measure now rather than waiting for
            // the next resize event so the cap is already correct on the very first frame it's shown.
            adjustCountryTableMaxHeight();
        }
        applySnapshot(rawSamples, lastProxyHosts);
    }

    // Toggles one Host type on/off in the filter, redrawing immediately from the last received (unfiltered)
    // snapshot so the switch feels instant. Refuses to uncheck the last remaining type (an empty filter would just
    // show a blank globe with no way to tell why) - the checkbox is reverted instead.
    function setHostTypeFilter(type, checked) {
        if (!checked && selectedHostTypes.size <= 1 && selectedHostTypes.has(type)) {
            document.getElementById("globeHostType" + type).checked = true;
            return;
        }
        if (checked) {
            selectedHostTypes.add(type);
        } else {
            selectedHostTypes.delete(type);
        }
        localStorage.setItem(HOST_TYPE_FILTER_PREF_KEY, JSON.stringify(Array.from(selectedHostTypes)));
        updateHostTypeBtnState();
        applySnapshot(rawSamples, lastProxyHosts);
        renderWeather(weatherRows,document.getElementById("globeWeatherStatus").textContent);
    }

    function formatBytes(n) {
        if (!n && n !== 0) return "-";
        var units = ["B", "KB", "MB", "GB", "TB"];
        var i = 0;
        while (n >= 1024 && i < units.length - 1) { n /= 1024; i++; }
        return n.toFixed(n < 10 && i > 0 ? 1 : 0) + " " + units[i];
    }

    function formatRate(bps) {
        if (!bps || bps <= 0) return "-";
        var units = ["bps", "Kbps", "Mbps", "Gbps"];
        var i = 0;
        while (bps >= 1000 && i < units.length - 1) { bps /= 1000; i++; }
        return bps.toFixed(1) + " " + units[i];
    }

    // Renders the shared info-panel body (used for both a single Host and an aggregated country) from an
    // already-computed agg (see aggregateTransfers()) and its underlying transfer samples.
    function renderInfoPanel(title, agg, transfers, detailsHtml) {
        var titleEl = document.getElementById("globeInfoTitle");
        titleEl.textContent = title;
        titleEl.hidden = document.getElementById("globeHostChoices").children.length > 0;
        var body = document.getElementById("globeInfoBody");
        var html = detailsHtml || "";
        html +=
            "<dt>Active transfers</dt><dd>" + agg.activeCount + "</dd>" +
            "<dt>Protocol(s)</dt><dd>" + (agg.protocols.join(", ") || "-") + "</dd>" +
            "<dt>Total throughput</dt><dd>" + formatRate(agg.totalRate) + "</dd>" +
            "<dt>Total transferred</dt><dd>" + formatBytes(agg.totalBytes) + "</dd>" +
            "<dt>Longest duration</dt><dd>" + Math.round(agg.maxDuration / 1000) + " s</dd>";
        html += "<dt>Per-transfer</dt><dd><table style=\"width:100%;font-size:.76rem;\"><thead><tr>" +
            "<th>Mover</th><th>Proto</th><th>Rate</th><th>Bytes</th><th>Status</th></tr></thead><tbody>";
        transfers.forEach(function (s) {
            html += "<tr><td>" + (s.mover || "-") + "</td><td>" + (s.protocol || "-") + "</td><td>" +
                formatRate(s.rateBitsPerSecond) + "</td><td>" + formatBytes(s.bytesSent) + "</td><td>" +
                (s.status || "-") + "</td></tr>";
        });
        html += "</tbody></table></dd>";
        body.innerHTML = html;
        document.getElementById("globeInfoPanel").style.display = "block";
        globeContainerEl.classList.add("globe-details-open");
        viewer.resize();
        adjustCountryTableMaxHeight();
    }

    document.getElementById("globeInfoClose").addEventListener("click", function() {
        document.getElementById("globeInfoPanel").style.display = "none";
        globeContainerEl.classList.remove("globe-details-open");
        viewer.resize();
        adjustCountryTableMaxHeight();
    });

    function showHostChoices(members) {
        var choices = document.getElementById("globeHostChoices");
        choices.replaceChildren();
        members.forEach(function(member) {
            var entry = member.proxy ? movers[member.name] : hosts[member.name];
            if (!entry) return;
            var button = document.createElement("button");
            button.type = "button";
            button.className = "btn btn-sm btn-outline-info";
            var markerColor = entry.point.color;
            button.style.setProperty("--host-marker-color", markerColor.toCssColorString());
            var luminance = 0.2126 * markerColor.red + 0.7152 * markerColor.green + 0.0722 * markerColor.blue;
            button.style.setProperty("--host-marker-text", luminance > 0.5 ? "#000000" : "#ffffff");
            button.setAttribute("aria-pressed", "false");
            var hostCloud = hosts[member.name] && hosts[member.name].cloud;
            button.textContent = (entry.label || member.name) + (member.proxy ? " - Proxy Host" : " - Target Host")
                + (CLOUD_INFO[hostCloud] ? " - " + CLOUD_INFO[hostCloud].short : "");
            button.addEventListener("click", function() {
                Array.from(choices.children).forEach(function(choice) {
                    var selected = choice === button;
                    choice.classList.toggle("active", selected);
                    choice.setAttribute("aria-pressed", String(selected));
                });
                if (member.proxy) showMoverInfoPanel(member.name);
                else showInfoPanel(member.name);
            });
            choices.appendChild(button);
        });
        if (choices.firstElementChild) choices.firstElementChild.click();
    }

    var clusterMarkers = viewer.scene.primitives.add(new Cesium.BillboardCollection());
    var clusterImages = Object.create(null);
    function clusterImage(count, color, clouds) {
        var cloud = clouds.length === 1 ? clouds[0] : "";
        var key = count + ":" + color + ":" + clouds.join(",");
        if (clusterImages[key]) return clusterImages[key];
        var size = Math.max(30, 18 + String(count).length * 9);
        var canvas = document.createElement("canvas");
        canvas.width = canvas.height = size * 2;
        var context = canvas.getContext("2d");
        context.scale(2, 2);
        context.beginPath();
        context.arc(size / 2, size / 2, size / 2 - 2, 0, Math.PI * 2);
        context.fillStyle = color;
        context.fill();
        if (clouds.length) {
            context.lineWidth = 4;
            clouds.forEach(function(provider, index) {
                var start = -Math.PI / 2 + index * Math.PI * 2 / clouds.length;
                context.beginPath();
                context.arc(size / 2, size / 2, size / 2 - 2, start, start + Math.PI * 2 / clouds.length);
                context.strokeStyle = CLOUD_INFO[provider].css;
                context.stroke();
            });
        } else {
            context.strokeStyle = "#ffffff";
            context.lineWidth = 2;
            context.stroke();
        }
        context.font = "bold 13px sans-serif";
        context.textAlign = "center";
        context.textBaseline = "middle";
        context.fillStyle = "#000000";
        context.fillText(String(count), size / 2, cloud && CLOUD_INFO[cloud] ? size / 2 - 3 : size / 2);
        if (cloud && CLOUD_INFO[cloud]) {
            context.font = "bold 8px sans-serif";
            context.fillText(CLOUD_INFO[cloud].short, size / 2, size / 2 + 8);
        }
        clusterImages[key] = canvas;
        return canvas;
    }
    var lastClusterUpdate = 0;
    var clusterSignature = "";
    var clusteredPoints = [];
    // Group by screen distance, not geographic distance: zooming separates nearby
    // locations while truly co-located hosts remain selectable in the details pane.
    viewer.scene.postRender.addEventListener(function() {
        var now = performance.now();
        if (now - lastClusterUpdate < 250) return;
        lastClusterUpdate = now;
        var members = [];
        Object.keys(movers).forEach(function(name) {
            members.push({name:name, proxy:true, point:movers[name].point});
        });
        Object.keys(hosts).forEach(function(name) {
            if (!movers[name]) members.push({name:name, proxy:false, point:hosts[name].point});
        });
        var occluder = new Cesium.EllipsoidalOccluder(viewer.scene.globe.ellipsoid, viewer.camera.positionWC);
        var visible = members.filter(function(member) {
            if (viewer.scene.mode === Cesium.SceneMode.SCENE3D && !occluder.isPointVisible(member.point.position)) return false;
            var screen = Cesium.SceneTransforms.worldToWindowCoordinates(viewer.scene, member.point.position);
            if (!screen || screen.x < 0 || screen.y < 0 || screen.x > viewer.canvas.clientWidth || screen.y > viewer.canvas.clientHeight) return false;
            member.screen = screen;
            return true;
        });
        var signature = visible.map(function(member) {
            return member.name + ":" + member.proxy + ":" + Math.round(member.screen.x)
                + ":" + Math.round(member.screen.y) + ":" + member.point.color.toCssColorString()
                + ":" + ((hosts[member.name] || {}).cloud || "");
        }).join("|");
        // Snapshot updates can replace primitives without changing their screen positions.
        var samePoints = visible.length === clusteredPoints.length
            && visible.every(function(member, i) { return member.point === clusteredPoints[i]; });
        if (signature === clusterSignature && samePoints) return;
        clusterSignature = signature;
        clusteredPoints = visible.map(function(member) { return member.point; });
        members.forEach(function(member) { member.point.show = true; });
        clusterMarkers.removeAll();
        var remaining = new Set(visible);
        visible.forEach(function(seed) {
            if (!remaining.delete(seed)) return;
            var group = [seed];
            for (var i = 0; i < group.length; i++) {
                remaining.forEach(function(candidate) {
                    var dx = candidate.screen.x - group[i].screen.x;
                    var dy = candidate.screen.y - group[i].screen.y;
                    if (dx * dx + dy * dy <= 28 * 28) {
                        remaining.delete(candidate);
                        group.push(candidate);
                    }
                });
            }
            if (group.length < 2) return;
            group.forEach(function(member) { member.point.show = false; });
            var hasFailed = group.some(function(member) {
                return hosts[member.name] && hosts[member.name].agg.hasFailed;
            });
            var hasActive = group.some(function(member) {
                return hosts[member.name] && hosts[member.name].agg.hasActive;
            });
            var hasConnectedProxy = group.some(function(member) {
                return member.proxy && movers[member.name].connected;
            });
            var allProxy = group.every(function(member) { return member.proxy; });
            var color = hasFailed ? STATUS_COLOR.FAILED : hasActive ? STATUS_COLOR.ACTIVE
                : allProxy ? PROXY_HOST_COLOR : STATUS_COLOR.DONE;
            var clusterClouds = Object.keys(CLOUD_INFO).filter(function(provider) {
                return group.some(function(member) {
                    return hosts[member.name] && hosts[member.name].cloud === provider;
                });
            });
            var image = clusterImage(group.length, color.toCssColorString(), clusterClouds);
            clusterMarkers.add({
                position:seed.point.position,
                id:{hostCluster:group, clouds:clusterClouds},
                image:image, width:image.width / 2, height:image.height / 2,
                color:Cesium.Color.WHITE.withAlpha(allProxy && !hasActive && !hasFailed && !hasConnectedProxy ? 0.35 : 1),
                horizontalOrigin:Cesium.HorizontalOrigin.CENTER,
                verticalOrigin:Cesium.VerticalOrigin.CENTER
            });
        });
    });

    function showMoverInfoPanel(moverName) {
        var mover = movers[moverName];
        if (!mover) {
            return;
        }
        var host = hosts[moverName];
        var transfers = host ? Object.keys(host.transfers).map(function (id) { return host.transfers[id]; }) : [];
        var transferMap = host ? host.transfers : Object.create(null);
        var agg = host ? host.agg : aggregateTransfers(transferMap);
        var details = "<dt>Proxy Host</dt><dd>Enabled</dd>" +
            "<dt>Continental Mover</dt><dd>" + (mover.connected ? "Connected" : "Not connected") + "</dd>";
        renderInfoPanel(mover.label + " (Proxy Host)", agg, transfers, details);
    }

    function showInfoPanel(hostName) {
        var h = hosts[hostName];
        if (!h) {
            return;
        }
        var samples = Object.keys(h.transfers).map(function (id) { return h.transfers[id]; });
        var destination = samples[0] && samples[0].destination;
        renderInfoPanel((h.label || hostName) + (destination ? " (" + destination + ")" : ""), h.agg, samples,
            h.cloud ? "<dt>Provider</dt><dd>" + cloudName(h.cloud) + "</dd>" : undefined);
        if (destination) {
            var label = document.createElement("dt");
            label.textContent = "Destination";
            var value = document.createElement("dd");
            value.textContent = destination;
            document.getElementById("globeInfoBody").prepend(label, value);
        }
    }

    function showCountryInfoPanel(code) {
        var c = countries[code];
        if (!c) {
            return;
        }
        var samples = Object.keys(c.transfers).map(function (id) { return c.transfers[id]; });
        var title = countryDisplayName(code) + " (" + c.hostCount + " host" + (c.hostCount === 1 ? "" : "s") + ")";
        renderInfoPanel(title, c.agg, samples,
            c.clouds.length ? "<dt>Cloud providers</dt><dd>" + c.clouds.map(cloudName).join(", ") + "</dd>" : undefined);
    }

    // scene.pick() of a primitive added via a *Collection (PointPrimitiveCollection, in our case "points") does NOT
    // return that primitive directly - it returns a wrapper {primitive, collection, id}, with the actual
    // PointPrimitive (and whichever custom "hostName"/"moverName"/"countryCode" property we attached to it in
    // upsertHost()/upsertMover()/upsertCountry()) nested at .primitive. Reading those properties straight off the
    // picked result itself (as earlier versions of this code did) always finds them undefined - confirmed via a
    // DevTools console dump during a live debugging session, which showed exactly this {primitive, collection, id}
    // shape with all three custom properties undefined on the wrapper.
    function pickedPrimitive(picked) {
        if (Cesium.defined(picked) && picked.id && picked.id.hostCluster) return picked.id;
        return Cesium.defined(picked) && Cesium.defined(picked.primitive) ? picked.primitive : undefined;
    }

    var handler = new Cesium.ScreenSpaceEventHandler(viewer.scene.canvas);
    handler.setInputAction(function (movement) {
        // Keep every identity selectable when picks overlap, including mixed Proxy/Target groups.
        var picked = viewer.scene.drillPick(movement.position);
        var primitive;
        var selectedHosts = [];
        var selectedNames = new Set();
        for (var i = 0; i < picked.length; i++) {
            var candidate = pickedPrimitive(picked[i]);
            if (Cesium.defined(candidate) && candidate.hostCluster) {
                showHostChoices(candidate.hostCluster);
                return;
            }
            if (Cesium.defined(candidate) && Cesium.defined(candidate.moverName)) {
                if (!selectedNames.has(candidate.moverName)) {
                    selectedNames.add(candidate.moverName);
                    selectedHosts.push({name:candidate.moverName, proxy:true});
                }
            } else if (Cesium.defined(candidate) && Cesium.defined(candidate.hostName)) {
                if (!selectedNames.has(candidate.hostName)) {
                    selectedNames.add(candidate.hostName);
                    selectedHosts.push({name:candidate.hostName, proxy:false});
                }
            }
            if (!Cesium.defined(primitive) && Cesium.defined(candidate)
                    && (Cesium.defined(candidate.hostName) || Cesium.defined(candidate.countryCode))) {
                primitive = candidate;
            }
        }
        if (selectedHosts.length) {
            showHostChoices(selectedHosts);
        } else if (Cesium.defined(primitive) && Cesium.defined(primitive.countryCode)) {
            document.getElementById("globeHostChoices").replaceChildren();
            showCountryInfoPanel(primitive.countryCode);
        }
    }, Cesium.ScreenSpaceEventType.LEFT_CLICK);

    // Hover tooltip for Continental Mover markers, naming which mover a given marker is - these otherwise all look
    // like identical purple dots, so there's no other way to tell them apart at a glance (unlike Host markers,
    // which open a click info panel already).
    var hoverTooltip = document.getElementById("globeHoverTooltip");
    handler.setInputAction(function (movement) {
        var primitive = pickedPrimitive(viewer.scene.pick(movement.endPosition));
        if (Cesium.defined(primitive) && primitive.hostCluster) {
            hoverTooltip.textContent = primitive.hostCluster.length + " hosts"
                + (primitive.clouds.length ? " - " + primitive.clouds.map(function(provider) {
                    return CLOUD_INFO[provider].short;
                }).join(" / ") : "") + " - click to select";
            hoverTooltip.style.left = (movement.endPosition.x + 14) + "px";
            hoverTooltip.style.top = (movement.endPosition.y + 10) + "px";
            hoverTooltip.style.display = "block";
            viewer.scene.canvas.style.cursor = "pointer";
        } else if (Cesium.defined(primitive) && Cesium.defined(primitive.moverName)) {
            var m = movers[primitive.moverName];
            var mergedHost = hosts[primitive.moverName];
            var suffix = m && !m.connected ? " (not connected)" : (mergedHost ? " - transfer in progress" : "");
            hoverTooltip.textContent = (m ? m.label : primitive.moverName) + suffix;
            hoverTooltip.style.left = (movement.endPosition.x + 14) + "px";
            hoverTooltip.style.top = (movement.endPosition.y + 10) + "px";
            hoverTooltip.style.display = "block";
            viewer.scene.canvas.style.cursor = "pointer";
        } else if (Cesium.defined(primitive) && (Cesium.defined(primitive.hostName) || Cesium.defined(primitive.countryCode))
                && ((hosts[primitive.hostName] || countries[primitive.countryCode] || {}).cloud
                    || ((countries[primitive.countryCode] || {}).clouds || []).length)) {
            var cloudEntry = hosts[primitive.hostName] || countries[primitive.countryCode];
            hoverTooltip.textContent = cloudEntry.clouds ? cloudEntry.clouds.map(cloudName).join(" / ") : cloudName(cloudEntry.cloud);
            hoverTooltip.style.left = (movement.endPosition.x + 14) + "px";
            hoverTooltip.style.top = (movement.endPosition.y + 10) + "px";
            hoverTooltip.style.display = "block";
            viewer.scene.canvas.style.cursor = "pointer";
        } else {
            hoverTooltip.style.display = "none";
            viewer.scene.canvas.style.cursor = Cesium.defined(primitive)
                && (Cesium.defined(primitive.hostName) || Cesium.defined(primitive.countryCode)) ? "pointer" : "default";
        }
    }, Cesium.ScreenSpaceEventType.MOUSE_MOVE);

    // ------------------------------------------------------------------
    // WebSocket connection with auto-reconnect (exponential backoff)
    // ------------------------------------------------------------------
    var reconnectDelay = 1000;
    var ws = null;

    function connect() {
        setStatus("connecting", "Connecting...");
        var proto = location.protocol === "https:" ? "wss:" : "ws:";
        ws = new WebSocket(proto + "//" + location.host + contextPath + "/ws/globe");
        ws.onopen = function () {
            reconnectDelay = 1000;
            setStatus("connected", "Live");
        };
        ws.onclose = function () {
            setStatus("disconnected", "Disconnected - retrying...");
            setTimeout(connect, reconnectDelay);
            reconnectDelay = Math.min(reconnectDelay * 2, 30000);
        };
        ws.onerror = function () {
            ws.close();
        };
        ws.onmessage = function (evt) {
            var msg;
            try {
                msg = JSON.parse(evt.data);
            } catch (e) {
                return;
            }
            if (msg.type === "hello") {
                applyOrigin(msg);
            } else if (msg.type === "snapshot") {
                if (typeof msg.bytes24h === "number") {
                    bytesLast24h = msg.bytes24h;
                }
                bytesLast24hByType = msg.bytes24hByType || null;
                if (typeof msg.bytes24hDissemination === "number") {
                    bytesLast24hDissemination = msg.bytes24hDissemination;
                }
                if (typeof msg.bytes24hAcquisition === "number") {
                    bytesLast24hAcquisition = msg.bytes24hAcquisition;
                }
                if (typeof msg.dataPortalSessions === "number") {
                    dataPortalSessions = msg.dataPortalSessions;
                }
                if (typeof msg.dataPortalBytesInPerSecond === "number") {
                    dataPortalBytesInPerSecond = msg.dataPortalBytesInPerSecond;
                }
                if (typeof msg.dataPortalBytesOutPerSecond === "number") {
                    dataPortalBytesOutPerSecond = msg.dataPortalBytesOutPerSecond;
                }
                if (typeof msg.moverStorageUsedBytes === "number") {
                    moverStorageUsedBytes = msg.moverStorageUsedBytes;
                }
                if (typeof msg.moverStorageTotalBytes === "number") {
                    moverStorageTotalBytes = msg.moverStorageTotalBytes;
                }
                applyOrigin(msg);
                applySnapshot(msg.transfers || [], msg.proxyHosts || []);
                updateDataPortalKpis();
            }
        };
    }

    connect();

    // The globe page never issues any other HTTP request after the initial page load (all live data flows over the
    // WebSocket above), so - unlike every other page in the application - simply leaving it open does not reset the
    // HttpSession's inactivity timer, and the user's login can silently expire while they are actively watching the
    // globe. Periodically pinging a tiny authenticated no-op endpoint keeps the session alive without ever reloading
    // the page (which would otherwise reset the Cesium view/camera).
    var SESSION_KEEPALIVE_PERIOD_MS = 5 * 60 * 1000;
    setInterval(function () {
        fetch(contextPath + "/do/monitoring/globe/keepalive", { method: "GET", credentials: "same-origin" }).catch(function () {});
    }, SESSION_KEEPALIVE_PERIOD_MS);

    var tourBtn = document.getElementById("globeTourBtn");
    function tourLocations() {
        return GlobeTour.locations(lastSamples, origin, lastProxyHosts);
    }
    function updateTourButton() {
        if (!tourBtn) return;
        var running = globeTour && globeTour.running();
        var enabled = sceneMode === "3D" && viewer.scene.mode === Cesium.SceneMode.SCENE3D;
        var enough = tourLocations().length >= 2;
        if (running && (!enabled || !enough)) {
            globeTour.stop();
            return;
        }
        tourBtn.disabled = !enabled || !enough;
        tourBtn.classList.toggle("active", !!running);
        tourBtn.setAttribute("aria-pressed", String(!!running));
        tourBtn.querySelector("i").className = running ? "bi bi-stop-circle-fill" : "bi bi-airplane";
        tourBtn.title = running ? "Stop globe flyover (Escape)"
            : !enabled ? "Flyover is available in 3D Earth mode"
            : !enough ? "Flyover needs at least two distinct resolved locations" : "Start globe flyover";
        tourBtn.setAttribute("aria-label", tourBtn.title);
    }
    var globeTour = GlobeTour.create({
        locations: tourLocations,
        enabled: function () {
            return sceneMode === "3D" && viewer.scene.mode === Cesium.SceneMode.SCENE3D && !document.hidden;
        },
        fly: function (point, complete, cancel) {
            viewer.camera.flyTo({
                destination: Cesium.Cartesian3.fromDegrees(point.lon, point.lat, 4000000),
                orientation: {heading: 0, pitch: -Cesium.Math.PI_OVER_TWO, roll: 0},
                duration: 6,
                complete: complete,
                cancel: cancel
            });
        },
        cancel: function () { viewer.camera.cancelFlight(); },
        changed: updateTourButton
    });
    tourBtn.addEventListener("click", function () {
        if (globeTour.running()) globeTour.stop();
        else globeTour.start();
    });
    viewer.scene.canvas.addEventListener("pointerdown", globeTour.stop);
    viewer.scene.canvas.addEventListener("wheel", globeTour.stop, {passive: true});
    document.addEventListener("keydown", function (event) {
        if (event.key === "Escape" || viewer.scene.canvas === document.activeElement) globeTour.stop();
    });
    document.addEventListener("visibilitychange", function () {
        if (document.hidden) globeTour.stop();
    });
    window.addEventListener("pagehide", globeTour.stop);
    viewer.scene.morphStart.addEventListener(globeTour.stop);
    viewer.scene.morphComplete.addEventListener(updateTourButton);
    updateTourButton();

    var recenterBtn = document.getElementById("globeRecenterBtn");
    recenterBtn.addEventListener("click", function () {
        globeTour.stop();
        if (!origin) {
            return;
        }
        viewer.camera.flyTo({
            destination: Cesium.Cartesian3.fromDegrees(origin.lon, origin.lat, 12000000)
        });
    });

    // Delegated click handler for the per-row "fly to" icons in the country table (rows are re-rendered on every
    // snapshot, so a static per-row listener would need to be re-attached each time - delegation avoids that).
    document.getElementById("globeCountryTableBody").addEventListener("click", function (evt) {
        var btn = evt.target.closest(".country-flyto-btn");
        if (!btn) {
            return;
        }
        globeTour.stop();
        var lat = parseFloat(btn.getAttribute("data-lat"));
        var lon = parseFloat(btn.getAttribute("data-lon"));
        if (isNaN(lat) || isNaN(lon)) {
            return;
        }
        viewer.camera.flyTo({
            destination: Cesium.Cartesian3.fromDegrees(lon, lat, 4000000)
        });
    });

    var mapModeBtn = document.getElementById("globeMapModeBtn");
    var mapModeIcon = mapModeBtn.querySelector("i");
    function applyMapModeButtonState() {
        mapModeIcon.className = sceneMode === "2D" ? "bi bi-globe2" : "bi bi-map";
        mapModeBtn.title = sceneMode === "2D" ? "Switch to 3D globe view" : "Switch to flat map view";
        mapModeBtn.classList.toggle("active", sceneMode === "2D");
    }
    applyMapModeButtonState();
    mapModeBtn.addEventListener("click", function () {
        globeTour.stop();
        sceneMode = sceneMode === "2D" ? "3D" : "2D";
        localStorage.setItem(SCENE_MODE_PREF_KEY, sceneMode);
        if (sceneMode === "2D") {
            viewer.scene.morphTo2D(1.0);
        } else {
            viewer.scene.morphTo3D(1.0);
        }
        applyMapModeButtonState();
    });

    var fullscreenBtn = document.getElementById("globeFullscreenBtn");
    var fullscreenIcon = fullscreenBtn.querySelector("i");
    var globeActions = document.getElementById("globeActions");
    var actionsPlaceholder = document.createComment("Live Earth actions");
    globeActions.before(actionsPlaceholder);
    function measureFullscreenActions() {
        globeContainerEl.style.setProperty("--globe-toolbar-height", globeActions.offsetHeight + "px");
    }
    new ResizeObserver(measureFullscreenActions).observe(globeActions);
    fullscreenBtn.addEventListener("click", function () {
        if (!document.fullscreenElement) {
            document.getElementById("globeContainer").requestFullscreen();
        } else {
            document.exitFullscreen();
        }
    });
    document.addEventListener("fullscreenchange", function () {
        var isFullscreen = !!document.fullscreenElement;
        if (document.fullscreenElement === globeContainerEl) globeContainerEl.appendChild(globeActions);
        else actionsPlaceholder.after(globeActions);
        measureFullscreenActions();
        fullscreenIcon.className = isFullscreen ? "bi bi-fullscreen-exit" : "bi bi-arrows-fullscreen";
        fullscreenBtn.title = isFullscreen ? "Exit full screen" : "Toggle full screen";
    });
    // Many mobile browsers (most notably iOS Safari) don't implement the Fullscreen API for arbitrary elements at
    // all (only <video> supports it there), so the button above would silently do nothing on those devices. Feature
    // -detect support up front and hide the button entirely when it wouldn't work, rather than leave a dead control
    // around.
    (function () {
        var docEl = document.documentElement;
        var fullscreenSupported = !!(document.fullscreenEnabled || document.webkitFullscreenEnabled) &&
            !!(docEl.requestFullscreen || docEl.webkitRequestFullscreen);
        if (!fullscreenSupported) {
            fullscreenBtn.style.display = "none";
        }
    }());

    // KPI panel and legend can be hidden on any screen size. They are shown by default and the user's choice is
    // remembered. On phones they are shown below the globe instead (see movePanelsForViewport()), ignoring this.
    function setupCollapsible(panel, btn, closeBtn, prefKey, onChange) {
        var saved = null;
        try { saved = localStorage.getItem(prefKey); } catch (e) {}
        var open = saved !== "closed";
        function apply() {
            panel.classList.toggle("globe-collapsed", !open);
            btn.classList.toggle("globe-toggle-hidden", open);
            if (onChange) onChange();
        }
        function toggle() {
            open = !open;
            try { localStorage.setItem(prefKey, open ? "open" : "closed"); } catch (e) {}
            apply();
        }
        btn.addEventListener("click", toggle);
        closeBtn.addEventListener("click", toggle);
        apply();
    }
    setupCollapsible(document.getElementById("globeStatsPanel"), document.getElementById("globeStatsToggleBtn"),
        document.getElementById("globeStatsClose"), "globeStatsPanelState", adjustCountryTableMaxHeight);
    setupCollapsible(document.getElementById("globeLegend"), document.getElementById("globeLegendToggleBtn"),
        document.getElementById("globeLegendClose"), "globeLegendState", null);

    // On phones, stack the legend and KPI panel below the globe instead of overlaying it; move them back inside the
    // globe container on wider screens.
    var phoneQuery = window.matchMedia("(max-width:700px)");
    var phoneHost = document.getElementById("globePhonePanels");
    var statsHome = document.getElementById("globeStatsPanel").parentNode;
    function legendPanel() { return document.getElementById("globeLegend"); }
    function movePanelsForViewport() {
        var legend = legendPanel(), stats = document.getElementById("globeStatsPanel");
        if (phoneQuery.matches) {
            [legend, stats].forEach(function (p) { p.classList.add("globe-phone-panel"); phoneHost.appendChild(p); });
        } else {
            [legend, stats].forEach(function (p) { p.classList.remove("globe-phone-panel"); });
            document.getElementById("globeContainer").insertBefore(legend, document.getElementById("globeLegendToggleBtn"));
            statsHome.insertBefore(stats, document.getElementById("globeStatsToggleBtn"));
        }
        adjustCountryTableMaxHeight();
        if (typeof resizeGlobeContainer === "function") resizeGlobeContainer();
    }
    if (phoneQuery.addEventListener) phoneQuery.addEventListener("change", movePanelsForViewport);
    else phoneQuery.addListener(movePanelsForViewport);
    movePanelsForViewport();
}());
</script>

/*
 * Map viewer of the Data Portal and of the Monitor: shows on a map the geographic extent that the Inspector finds in a
 * file.
 *
 * The viewer reads the same server inspection records as the Inspector and draws the extents they contain over a
 * self-hosted basemap (Natural Earth, public domain). No external tile service is contacted and no data value of the
 * file is displayed. It builds its own modal, so a page only has to load this script. The locations of OpenLayers and
 * of the basemap default to those of the Data Portal; another page sets window.ecpdsMapViewerConfig = { openlayers,
 * basemap } before loading it. open() takes the download link of a file (Data Portal); openSource() takes a function
 * that fetches the inspection records (Monitor).
 */
(function() {
  'use strict';
  var config = window.ecpdsMapViewerConfig || {};
  var panel = document.getElementById('mapViewer');
  if (!panel) {
    panel = document.createElement('div');
    panel.className = 'modal fade';
    panel.id = 'mapViewer';
    panel.tabIndex = -1;
    panel.setAttribute('aria-labelledby', 'mapViewerTitle');
    panel.setAttribute('aria-hidden', 'true');
    panel.innerHTML = '<div class="modal-dialog modal-dialog-centered modal-xl modal-dialog-scrollable"><div class="modal-content">' +
      '<div class="modal-header"><h2 id="mapViewerTitle" class="modal-title fs-5"><i class="bi bi-map me-2 text-primary" ' +
      'aria-hidden="true"></i>Map viewer <span id="mapViewerFormat" class="badge bg-body-tertiary text-body border ms-1"></span></h2>' +
      '<button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button></div>' +
      '<div class="modal-body"><p class="small text-muted mb-2"><strong id="mapViewerName" class="text-body"></strong></p>' +
      '<p id="mapViewerStatus" class="small mb-2" role="status" aria-live="polite"></p>' +
      '<div id="mapViewerMap" class="border rounded w-100" style="height:55vh;min-height:320px" role="img" ' +
      'aria-label="Map showing the geographic extent of the file"></div>' +
      '<ul id="mapViewerList" class="list-unstyled small mt-2 mb-1"></ul>' +
      '<ul id="mapViewerNotes" class="small text-muted ps-3 mb-1" hidden></ul>' +
      '<p class="small text-muted mb-0">The map shows the extent of the file as reported by the Inspector, from its metadata ' +
      'or from its latitude and longitude values. For a GeoJSON file the geometries are also drawn from the file, and for a GeoTIFF in EPSG:4326 or EPSG:3857 a low-resolution picture of the raster is drawn on the map. Apart from that it is not a preview of the data. Basemap: Natural Earth (public domain).</p>' +
      '</div></div></div>';
    document.body.appendChild(panel);
  }
  var statusLine = document.getElementById('mapViewerStatus');
  var mapElement = document.getElementById('mapViewerMap');
  var list = document.getElementById('mapViewerList');
  var notes = document.getElementById('mapViewerNotes');
  var BASEMAP = config.basemap || '/geo/world-110m.json';
  var OPENLAYERS = config.openlayers || '/openlayer';
  var RESPONSE_LIMIT = 4 * 1024 * 1024;
  var MAX_SHAPES = 500;
  var MAX_LISTED = 25;
  var GEOMETRY_BYTES = 2 * 1024 * 1024;
  var MAX_FEATURES = 5000;
  var MAX_VERTICES = 300000;
  var olLoading = null, basemapLoading = null, basemap = null;
  var map = null, source = null, controller = null, token = 0, palette = null;

  function text(tag, value, className) {
    var element = document.createElement(tag);
    if (className) element.className = className;
    element.textContent = value;
    return element;
  }
  function number(value) {
    if (value === null || value === undefined || value === '') return null;
    var n = typeof value === 'number' ? value : Number(String(value).trim());
    return isFinite(n) ? n : null;
  }
  function loadScript(src) {
    return new Promise(function(resolve, reject) {
      var script = document.createElement('script');
      var timer = setTimeout(function() { script.remove(); reject(new Error('timeout')); }, 15000);
      script.onload = function() { clearTimeout(timer); resolve(); };
      script.onerror = function() { clearTimeout(timer); script.remove(); reject(new Error('unavailable')); };
      script.src = src;
      document.head.appendChild(script);
    });
  }
  function loadOpenLayers() {
    if (window.ol) return Promise.resolve();
    if (!olLoading) {
      olLoading = new Promise(function(resolve, reject) {
        var link = document.createElement('link');
        link.rel = 'stylesheet';
        link.href = OPENLAYERS + '/ol.css?v=1';
        document.head.appendChild(link);
        loadScript(OPENLAYERS + '/ol.js?v=1').then(resolve, reject);
      }).catch(function(error) { olLoading = null; throw error; });
    }
    return olLoading;
  }
  function loadBasemap() {
    if (basemap) return Promise.resolve(basemap);
    if (!basemapLoading) {
      basemapLoading = fetch(BASEMAP, { credentials: 'same-origin' }).then(function(response) {
        if (!response.ok) throw new Error('basemap unavailable');
        return response.json();
      }).then(function(json) { basemap = json; return json; })
        .catch(function(error) { basemapLoading = null; throw error; });
    }
    return basemapLoading;
  }

  /* The route of the server inspector for a download link (same mapping as the Inspector). */
  function endpoint(url, scanner) {
    var target = new URL(url, location.href);
    if (target.origin !== location.origin) throw new Error('Unsupported download path');
    var match = target.pathname.match(/^(.*\/home\/[^/]+\/)(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/file\/(.+)$/) ||
      target.pathname.match(/^(.*\/ecpds\/)data\/list\/(.+?)\/*$/);
    if (!match) throw new Error('Unsupported download path');
    var path = decodeURIComponent(match[2]), bytes = new TextEncoder().encode(path), binary = '';
    for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
    var encoded = btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    return new URL(match[1] + 'inspect/' + encodeURIComponent(scanner) + '/' + encoded, target);
  }

  /* Reads the inspection records of a file from its download link: { messages, complete, reason }. */
  function records(url, scanner, signal) {
    var request = endpoint(url, scanner);
    request.searchParams.set('from', '1');
    request.searchParams.set('count', '64');
    return readRecords(function(abort) {
      return fetch(request.href, { credentials: 'same-origin', cache: 'no-store', redirect: 'error',
        signal: abort, headers: { Accept: 'application/x-ndjson' } });
    }, signal);
  }
  /* Reads the inspection records returned by fetcher(signal), a function giving the fetch response. */
  async function readRecords(fetcher, signal) {
    var response = await fetcher(signal);
    if (response.status === 401 || response.status === 403) throw new Error('Not authorized for this session.');
    if (response.status === 404 || response.status === 501) throw new Error('The file or server scanner is unavailable.');
    if (response.status === 429) throw new Error('The server inspector is busy. Try again later.');
    if (!response.ok || !response.body) throw new Error('Inspection response unavailable.');
    var reader = response.body.getReader(), decoder = new TextDecoder('utf-8', { fatal: true });
    var pending = '', received = 0, result = { messages: [], complete: false, reason: '' };
    function consume(line) {
      if (!line.trim()) return;
      var event = JSON.parse(line);
      if (!event || typeof event !== 'object' || Array.isArray(event)) throw new Error('Invalid inspection record.');
      if (event.type === 'message') result.messages.push(event);
      else if (event.type === 'complete' || event.type === 'error') {
        result.complete = event.type === 'complete' && event.status === 'complete';
        result.reason = typeof event.message === 'string' ? event.message : (event.reason || '');
        result.code = event.code;
      }
    }
    for (;;) {
      var chunk = await reader.read();
      received += chunk.value ? chunk.value.length : 0;
      if (received > RESPONSE_LIMIT) { await reader.cancel().catch(function() {}); throw new Error('Inspection result too large.'); }
      pending += chunk.done ? decoder.decode() : decoder.decode(chunk.value, { stream: true });
      var newline;
      while ((newline = pending.indexOf('\n')) !== -1) { consume(pending.slice(0, newline)); pending = pending.slice(newline + 1); }
      if (chunk.done) { consume(pending); break; }
    }
    return result;
  }

  /* ---- Extents ---- */

  function code(value) {
    var text = String(value === undefined || value === null ? '' : value).toUpperCase();
    if (/CRS84|CRS:84/.test(text)) return 4326;
    var match = text.match(/(\d{4,6})\s*$/);
    return match ? Number(match[1]) : null;
  }
  function mercator(x, y) {
    var r = 6378137;
    return [x / r * 180 / Math.PI, (2 * Math.atan(Math.exp(y / r)) - Math.PI / 2) * 180 / Math.PI];
  }
  /* UTM zone of an EPSG code: WGS 84 (326xx, 327xx), ETRS89 (258xx) and NAD83 (269xx); null for anything else. */
  function utmZone(epsg) {
    if (epsg >= 32601 && epsg <= 32660) return { zone: epsg - 32600, north: true };
    if (epsg >= 32701 && epsg <= 32760) return { zone: epsg - 32700, north: false };
    if (epsg >= 25828 && epsg <= 25838) return { zone: epsg - 25800, north: true };
    if (epsg >= 26901 && epsg <= 26923) return { zone: epsg - 26900, north: true };
    return null;
  }
  /* Inverse transverse Mercator (Snyder, WGS 84): UTM easting/northing in metres to [longitude, latitude] degrees. */
  function utmToLonLat(zone, north, x, y) {
    var a = 6378137, f = 1 / 298.257223563, k0 = 0.9996, e2 = f * (2 - f), ep2 = e2 / (1 - e2);
    x -= 500000;
    if (!north) y -= 10000000;
    var mu = (y / k0) / (a * (1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256));
    var e1 = (1 - Math.sqrt(1 - e2)) / (1 + Math.sqrt(1 - e2));
    var phi = mu + (3 * e1 / 2 - 27 * Math.pow(e1, 3) / 32) * Math.sin(2 * mu) +
      (21 * e1 * e1 / 16 - 55 * Math.pow(e1, 4) / 32) * Math.sin(4 * mu) +
      (151 * Math.pow(e1, 3) / 96) * Math.sin(6 * mu) + (1097 * Math.pow(e1, 4) / 512) * Math.sin(8 * mu);
    var sin = Math.sin(phi), cos = Math.cos(phi), tan = Math.tan(phi);
    var n1 = a / Math.sqrt(1 - e2 * sin * sin), t1 = tan * tan, c1 = ep2 * cos * cos;
    var r1 = a * (1 - e2) / Math.pow(1 - e2 * sin * sin, 1.5), d = x / (n1 * k0);
    var lat = phi - (n1 * tan / r1) * (d * d / 2 - (5 + 3 * t1 + 10 * c1 - 4 * c1 * c1 - 9 * ep2) * Math.pow(d, 4) / 24 +
      (61 + 90 * t1 + 298 * c1 + 45 * t1 * t1 - 252 * ep2 - 3 * c1 * c1) * Math.pow(d, 6) / 720);
    var lon = (d - (1 + 2 * t1 + c1) * Math.pow(d, 3) / 6 +
      (5 - 2 * c1 + 28 * t1 - 3 * c1 * c1 + 8 * ep2 + 24 * t1 * t1) * Math.pow(d, 5) / 120) / cos;
    return [zone * 6 - 183 + lon * 180 / Math.PI, lat * 180 / Math.PI];
  }
  /* [minX, minY, maxX, maxY] in the CRS 'epsg' to [west, south, east, north] degrees; null when it cannot be placed. */
  function toLonLat(box, epsg) {
    if (!box || box.some(function(v) { return v === null; })) return null;
    if (epsg === 3857 || epsg === 900913) {
      var a = mercator(box[0], box[1]), b = mercator(box[2], box[3]);
      return validate([a[0], a[1], b[0], b[1]]);
    }
    var utm = utmZone(epsg);
    if (utm) {
      if (box[0] < 0 || box[2] > 1000000 || box[1] > box[3] || box[0] > box[2]) return null;
      var west = Infinity, east = -Infinity, south = Infinity, north = -Infinity;
      [box[0], (box[0] + box[2]) / 2, box[2]].forEach(function(x) {
        [box[1], (box[1] + box[3]) / 2, box[3]].forEach(function(y) {
          var p = utmToLonLat(utm.zone, utm.north, x, y);
          west = Math.min(west, p[0]); east = Math.max(east, p[0]);
          south = Math.min(south, p[1]); north = Math.max(north, p[1]);
        });
      });
      return validate([west, south, east, north]);
    }
    if (epsg === null || epsg === 4326 || epsg === 4258 || epsg === 4269 || epsg === 4283) return validate(box);
    return null;
  }
  function validate(box) {
    if (box.some(function(v) { return !isFinite(v); })) return null;
    if (box[1] < -90.0001 || box[3] > 90.0001 || box[1] > box[3]) return null;
    if (box[0] < -180.0001 || box[2] > 361) return null;
    // A grid of 0 to 360 degrees padded by half a cell ends a little past 360.
    if (box[2] > 360) box = [box[0], box[1], 360, box[3]];
    // Rounding noise such as 180.00000000000006 is clamped to the edge of the map.
    return [Math.max(-180, box[0]), Math.max(-90, box[1]), box[2] > 180 && box[2] <= 180.0001 ? 180 : box[2], Math.min(90, box[3])];
  }
  function parseBox(value) {
    var box = null;
    if (Array.isArray(value)) box = value.length >= 4 ? value.slice(0, 4).map(number) : null;
    else if (typeof value === 'string') {
      var parts = value.split(',');
      box = parts.length >= 4 ? parts.slice(0, 4).map(number) : null;
    } else if (value && typeof value === 'object') {
      if ('minX' in value) box = [number(value.minX), number(value.minY), number(value.maxX), number(value.maxY)];
      else if ('xmin' in value) box = [number(value.xmin), number(value.ymin), number(value.xmax), number(value.ymax)];
    }
    return box && box.every(function(v) { return v !== null; }) ? box : null;
  }

  /* Returns { shapes: [{ label, box:[w,s,e,n], kind }], notes: [string] } from the records of a file. */
  function number(value) {
    if (value === null || value === undefined || value === '') return null;
    var n = Number(value);
    return isFinite(n) ? n : null;
  }
  /* The extent the Inspector computed from the latitude and longitude variables: { box, cells } or null. */
  function coordinateExtent(found) {
    if (!found || typeof found.extent !== 'string') return null;
    var box = validate(found.extent.split(',').map(Number));
    return box ? { box: box, cells: found.basis === 'cell edges' } : null;
  }
  /* Global attributes as { name: first value }, from a NetCDF attribute list or a Zarr attribute object. */
  function attributeValues(attributes) {
    var out = {};
    if (Array.isArray(attributes)) attributes.forEach(function(a) {
      if (!a || !a.name) return;
      if (Array.isArray(a.values) && a.values.length) out[String(a.name).toLowerCase()] = a.values[0];
      else if (typeof a.value === 'string') out[String(a.name).toLowerCase()] = a.value;
    });
    else if (attributes && typeof attributes === 'object') Object.keys(attributes).forEach(function(k) {
      var v = attributes[k]; out[k.toLowerCase()] = Array.isArray(v) ? v[0] : v;
    });
    return out;
  }
  /* Extent declared with the ACDD (geospatial_*) or older (westernmost_longitude...) global attributes. */
  function acdd(a) {
    var names = [['geospatial_lon_min', 'geospatial_lat_min', 'geospatial_lon_max', 'geospatial_lat_max'],
      ['westernmost_longitude', 'southernmost_latitude', 'easternmost_longitude', 'northernmost_latitude']];
    for (var i = 0; i < names.length; i++) {
      var box = names[i].map(function(n) { return number(a[n]); });
      if (box.every(function(v) { return v !== null; })) {
        var placed = validate(box);
        if (placed) return placed;
      }
    }
    return null;
  }
  function extract(scanner, messages) {
    var shapes = [], notes = [];
    function add(label, box, kind) { if (box) shapes.push({ label: label, box: box, kind: kind }); }
    var seenNoExtent = 0, seenGrids = {}, drawable = false;
    messages.forEach(function(message) {
      var metadata = message.metadata || {};
      if (scanner === 'grib') {
        (message.fields || []).forEach(function(field) {
          var raw = field.raw || {}, key = raw['_grid.extent'];
          if (!key || seenGrids[key]) return;
          seenGrids[key] = true;
          var box = validate(key.split(',').map(Number));
          add((raw['_grid.kind'] || 'Grid') + (raw['_grid.size'] ? ' ' + raw['_grid.size'] : ''), box, 'extent');
        });
        return;
      }
      if (scanner === 'geojson') {
        var crs = metadata.crs ? code(metadata.crs) : null;
        if (metadata.coordinatesOutsideWgs84Range === 'true' && !metadata.crs)
          notes.push('Some coordinates are outside the longitude/latitude range: the CRS is unknown, so they cannot be placed.');
        var computed = toLonLat(parseBox(metadata.computedBbox), crs);
        drawable = (crs === null || crs === 4326) && metadata.coordinatesOutsideWgs84Range !== 'true';
        if (computed) add('Extent of all geometries', computed, 'extent');
        else if (metadata.computedBbox) notes.push('The extent uses a coordinate system that cannot be placed on this map' +
          (metadata.crs ? ' (' + metadata.crs + ').' : '.'));
        var declared = toLonLat(parseBox(metadata.declaredBbox), crs);
        if (declared && (!computed || declared.join() !== computed.join())) add('Declared bbox', declared, 'declared');
        (Array.isArray(message.preview) ? message.preview : []).forEach(function(entry, i) {
          add('Feature ' + (i + 1) + (entry.type ? ' (' + entry.type + ')' : ''), toLonLat(parseBox(entry.bbox), crs), 'feature');
        });
      } else if (scanner === 'tiff') {
        var geo = metadata.geo;
        if (!geo) { notes.push('The image has no georeferencing.'); return; }
        var box = parseBox(geo.lonLatBbox);
        var native = box ? null : toLonLat(parseBox(geo.bbox), code(geo.crs));
        if (box) add('Image extent', validate(box), 'extent');
        else if (native) add('Image extent', native, 'extent');
        else if (geo.modelType === 'geographic' || code(geo.crs) === 4326)
          notes.push('The image extent is outside the valid longitude/latitude range, so it cannot be placed on the map.');
        else notes.push('The image uses ' + (geo.crs || 'a coordinate system') +
          ', which cannot be placed on this map without reprojection.');
      } else if (scanner === 'geopackage') {
        (message.fields || []).forEach(function(field) {
          var layer = field.metadata || {};
          var extent = parseBox(layer.extent);
          if (!extent) return;
          var label = layer.tableName || layer.identifier || 'Layer';
          var epsg = layer.crs && layer.crs.label ? code(layer.crs.label) : code(layer.srsId);
          var box = toLonLat(extent, epsg);
          if (box) add(label, box, 'extent');
          else notes.push('Layer ' + label + ' uses ' + (layer.crs && layer.crs.label ? layer.crs.label :
            'EPSG:' + layer.srsId) + ', which cannot be placed on this map without reprojection.');
        });
      } else if (scanner === 'netcdf' || scanner === 'zarr') {
        var found = acdd(attributeValues(metadata.attributes));
        var computed = coordinateExtent(metadata.coordinateExtent);
        if (found) add('Declared geospatial extent', found, 'extent');
        else if (computed) add(computed.cells ? 'Extent of the grid cells' : 'Range of the coordinate values', computed.box, 'extent');
        else if (!seenNoExtent++) notes.push('The file does not declare its geographic extent in its global attributes ' +
          '(geospatial_lat_min, geospatial_lat_max, geospatial_lon_min, geospatial_lon_max), and no latitude and ' +
          'longitude coordinate variables could be read.');
      } else if (scanner === 'odim') {
        var corners = ['LL', 'UL', 'UR', 'LR'].map(function(c) { return [number(metadata[c + '_lon']), number(metadata[c + '_lat'])]; });
        if (corners.every(function(c) { return c[0] !== null && c[1] !== null; })) {
          var lons = corners.map(function(c) { return c[0]; }), lats = corners.map(function(c) { return c[1]; });
          add('Bounding box of the image corners', validate([Math.min.apply(null, lons), Math.min.apply(null, lats),
            Math.max.apply(null, lons), Math.max.apply(null, lats)]), 'extent');
        }
        var lon = number(metadata.lon), lat = number(metadata.lat);
        if (lon !== null && lat !== null) add('Radar site', validate([lon, lat, lon, lat]), 'point');
      } else if (scanner === 'shapefile') {
        var raw = parseBox(metadata.bbox);
        var placed = toLonLat(raw, null);
        if (placed && Math.abs(raw[0]) <= 180.0001 && Math.abs(raw[2]) <= 180.0001) {
          add('Extent of the shapes', placed, 'extent');
          notes.push('The projection file (.prj) is not read: coordinates are assumed to be longitude/latitude.');
        } else if (raw) notes.push('The coordinates are not longitude/latitude and the projection file (.prj) is not read, ' +
          'so the extent cannot be placed on this map.');
      }
    });
    return { shapes: shapes.slice(0, MAX_SHAPES), notes: notes, drawable: drawable };
  }

  /* ---- Map ---- */

  function colors() {
    var style = getComputedStyle(mapElement);
    function read(name, fallback) { return style.getPropertyValue(name).trim() || fallback; }
    return { sea: read('--bs-secondary-bg', '#e9ecef'), land: read('--bs-body-bg', '#ffffff'),
      line: read('--bs-border-color', '#adb5bd'), accent: read('--bs-primary', '#0d6efd'),
      text: read('--bs-body-color', '#212529') };
  }
  function rectangles(box) {
    var west = box[0], south = box[1], east = box[2], north = box[3];
    if (west >= 180) { west -= 360; east -= 360; }
    if (east > 180) return [[west, south, 180, north], [-180, south, east - 360, north]];
    if (west > east) return [[west, south, 180, north], [-180, south, east, north]];
    return [[west, south, east, north]];
  }
  function geometry(box) {
    var parts = rectangles(box).map(function(r) {
      return r[0] === r[2] && r[1] === r[3] ? new ol.geom.Point([r[0], r[1]]) : new ol.geom.Polygon([[
        [r[0], r[1]], [r[2], r[1]], [r[2], r[3]], [r[0], r[3]], [r[0], r[1]]]]);
    });
    return parts.length === 1 ? parts[0] : new ol.geom.GeometryCollection(parts);
  }
  function draw(shapes) {
    palette = colors();
    if (!/^#[0-9a-f]{6}$/i.test(palette.accent)) palette.accent = '#0d6efd';
    mapElement.style.background = palette.sea;
    source = new ol.source.Vector({ wrapX: false });
    var land = new ol.layer.Vector({
      source: new ol.source.Vector({ features: new ol.format.GeoJSON().readFeatures(basemap), wrapX: false }),
      style: new ol.style.Style({ fill: new ol.style.Fill({ color: palette.land }),
        stroke: new ol.style.Stroke({ color: palette.line, width: 0.6 }) }),
      updateWhileInteracting: false, updateWhileAnimating: false });
    function styleOf(feature) {
      var kind = feature.get('kind'), dashed = kind === 'declared';
      var width = kind === 'feature' ? 1 : 2.5;
      var stroke = new ol.style.Stroke({ color: palette.accent, width: width, lineDash: dashed ? [6, 4] : undefined });
      return new ol.style.Style({ stroke: stroke,
        fill: new ol.style.Fill({ color: kind === 'extent' ? palette.accent + '26' : 'rgba(0,0,0,0)' }),
        image: new ol.style.Circle({ radius: 5, fill: new ol.style.Fill({ color: palette.accent }),
          stroke: new ol.style.Stroke({ color: palette.land, width: 1.5 }) }) });
    }
    shapes.forEach(function(shape, i) {
      var feature = new ol.Feature({ geometry: geometry(shape.box), kind: shape.kind });
      feature.setId(i);
      source.addFeature(feature);
    });
    var overlay = new ol.layer.Vector({ source: source, style: styleOf });
    var view = new ol.View({ projection: 'EPSG:4326', center: [0, 20], zoom: 1, minZoom: 0, maxZoom: 12,
      extent: [-180, -90, 180, 90], constrainOnlyCenter: true, constrainResolution: false });
    if (map) map.setTarget(null);
    map = new ol.Map({ target: mapElement, layers: [land, overlay], view: view,
      controls: ol.control.defaults.defaults({ attribution: false, rotate: false }) });
    map.updateSize();
    fitAll(shapes);
    return map;
  }
  /* Counts the positions of a GeoJSON geometry, stopping above the limit. */
  function vertices(node, limit) {
    if (!node || typeof node !== 'object') return 0;
    if (Array.isArray(node)) {
      if (node.length && typeof node[0] === 'number') return 1;
      var total = 0;
      for (var i = 0; i < node.length && total <= limit; i++) total += vertices(node[i], limit - total);
      return total;
    }
    if (node.type === 'GeometryCollection') return vertices(node.geometries, limit);
    if (node.type === 'Feature') return vertices(node.geometry, limit);
    if (node.type === 'FeatureCollection') return vertices(node.features, limit);
    return vertices(node.coordinates, limit);
  }
  /* Reads at most 'limit' bytes of a response as text. */
  async function readText(response, limit) {
    var declared = Number(response.headers.get('Content-Length'));
    if (declared > limit) return null;
    var reader = response.body.getReader(), decoder = new TextDecoder('utf-8', { fatal: true });
    var received = 0, out = '';
    for (;;) {
      var chunk = await reader.read();
      if (chunk.done) return out + decoder.decode();
      received += chunk.value.length;
      if (received > limit) { await reader.cancel().catch(function() {}); return null; }
      out += decoder.decode(chunk.value, { stream: true });
    }
  }
  /* Draws the geometries of a GeoJSON file (read from the file itself) below the extent boxes; returns a note. */
  async function drawGeometries(fetchFile, signal) {
    var response = await fetchFile(signal);
    if (!response.ok || !response.body) return 'The geometries could not be read from the file.';
    var body = await readText(response, GEOMETRY_BYTES);
    if (body === null) return 'The file is larger than ' + (GEOMETRY_BYTES / 1048576) + ' MiB: only its extent is shown.';
    var json = JSON.parse(body);
    if (!json || typeof json !== 'object') return 'The file is not a GeoJSON object.';
    if (json.type !== 'FeatureCollection' && json.type !== 'Feature') json = { type: 'Feature', geometry: json, properties: {} };
    var features = json.type === 'Feature' ? [json] : (Array.isArray(json.features) ? json.features : []);
    var kept = features.slice(0, MAX_FEATURES);
    var count = vertices({ type: 'FeatureCollection', features: kept }, MAX_VERTICES);
    if (count > MAX_VERTICES) return 'The geometries have more than ' + MAX_VERTICES + ' vertices: only the extent is shown.';
    var read = new ol.format.GeoJSON().readFeatures({ type: 'FeatureCollection', features: kept },
      { dataProjection: 'EPSG:4326', featureProjection: 'EPSG:4326' });
    read.forEach(function(feature) { feature.set('kind', 'geometry'); });
    var layer = new ol.layer.Vector({ source: new ol.source.Vector({ features: read, wrapX: false }),
      style: function() {
        return new ol.style.Style({ stroke: new ol.style.Stroke({ color: palette.accent, width: 1.5 }),
          fill: new ol.style.Fill({ color: palette.accent + '33' }),
          image: new ol.style.Circle({ radius: 3.5, fill: new ol.style.Fill({ color: palette.accent }),
            stroke: new ol.style.Stroke({ color: palette.land, width: 1 }) }) });
      }, updateWhileInteracting: false, updateWhileAnimating: false });
    if (!map) return '';
    map.getLayers().insertAt(1, layer);
    // The outlines of the features' bounding boxes are redundant once the geometries themselves are drawn.
    if (source) source.getFeatures().filter(function(f) { return f.get('kind') === 'feature'; })
      .forEach(function(f) { source.removeFeature(f); });
    return features.length > kept.length ? 'Only the first ' + MAX_FEATURES + ' of ' + features.length + ' features are drawn.'
      : read.length + ' feature' + (read.length === 1 ? '' : 's') + ' drawn from the file (up to ' + (GEOMETRY_BYTES / 1048576) + ' MiB).';
  }
  /* Draws a low-resolution picture of a GeoTIFF, made by the server from an overview of the raster; returns a note. */
  async function drawImagery(readPreview, signal) {
    var loaded = await readPreview(signal);
    var message = loaded.messages[0], preview = message && message.metadata && message.metadata.preview;
    if (!preview) return 'The raster is not drawn' + (loaded.reason ? ': ' + loaded.reason : '.');
    var box = Array.isArray(preview.bbox) ? preview.bbox.map(Number) : [];
    var geographic = preview.crs === 'EPSG:4326';
    if (box.length !== 4 || !box.every(isFinite) || box[0] >= box[2] || box[1] >= box[3] ||
        !(geographic || preview.crs === 'EPSG:3857' || preview.crs === 'EPSG:900913') ||
        typeof preview.data !== 'string' || !/^[A-Za-z0-9+/]+={0,2}$/.test(preview.data)) {
      return 'The raster picture returned by the server is not valid.';
    }
    if (!map) return '';
    var layer = new ol.layer.Image({ opacity: 0.9, source: new ol.source.ImageStatic({
      url: 'data:image/png;base64,' + preview.data, imageExtent: box, projection: geographic ? 'EPSG:4326' : 'EPSG:3857' }) });
    map.getLayers().insertAt(1, layer);
    if (geographic && box[2] > 180) { // longitudes from 0 to 360: the part beyond 180 is shown again on the western side
      map.getLayers().insertAt(1, new ol.layer.Image({ opacity: 0.9, source: new ol.source.ImageStatic({
        url: 'data:image/png;base64,' + preview.data, imageExtent: [box[0] - 360, box[1], box[2] - 360, box[3]],
        projection: 'EPSG:4326' }) }));
    }
    var full = Number(preview.imageWidth) > 0 && Number(preview.imageHeight) > 0 &&
      (preview.imageWidth !== preview.width || preview.imageHeight !== preview.height)
      ? ', sampled from the ' + preview.imageWidth + '\u00d7' + preview.imageHeight + ' image' : '';
    var note = 'Low-resolution picture of the raster (' + preview.width + '\u00d7' + preview.height + ' pixels' + full + ').';
    if (Array.isArray(preview.stretch)) {
      note += ' The values ' + preview.stretch.map(function(v) { return Math.round(v * 1000) / 1000; }).join(' to ') +
        ' are stretched to the colour range.';
    }
    return note;
  }
  function fitBox(box) {
    if (!map) return;
    var rects = rectangles(box), view = map.getView();
    var extent = rects.reduce(function(acc, r) {
      return acc ? ol.extent.extend(acc, r) : r.slice();
    }, null);
    if (extent[0] === extent[2] && extent[1] === extent[3]) {
      view.animate({ center: [extent[0], extent[1]], zoom: 6, duration: 200 });
    } else {
      view.fit(extent, { padding: [30, 30, 30, 30], maxZoom: 9, duration: 200, size: map.getSize() });
    }
  }
  function fitAll(shapes) {
    var main = shapes.filter(function(s) { return s.kind === 'extent'; });
    var chosen = main.length ? main : shapes;
    if (!map) return;
    if (!chosen.length) { map.getView().fit([-180, -90, 180, 90], { size: map.getSize(), padding: [10, 10, 10, 10] }); return; }
    var box = chosen.reduce(function(acc, s) {
      var r = rectangles(s.box).reduce(function(a, x) { return a ? ol.extent.extend(a, x) : x.slice(); }, null);
      return acc ? ol.extent.extend(acc, r) : r;
    }, null);
    fitBox(box);
  }
  function describe(shape) {
    function f(v) { return (Math.round(v * 1000) / 1000).toString(); }
    return 'W ' + f(shape.box[0]) + '°, S ' + f(shape.box[1]) + '°, E ' + f(shape.box[2]) + '°, N ' + f(shape.box[3]) + '°';
  }
  function show(result) {
    list.replaceChildren();
    notes.replaceChildren();
    result.notes.forEach(function(note) { notes.appendChild(text('li', note)); });
    notes.hidden = !result.notes.length;
    result.shapes.slice(0, MAX_LISTED).forEach(function(shape) {
      var item = document.createElement('li');
      var button = text('button', '', 'btn btn-sm btn-link text-start p-1');
      button.type = 'button';
      button.appendChild(text('span', shape.label, 'fw-semibold'));
      button.appendChild(text('span', ' ' + describe(shape), 'text-muted small ms-2'));
      button.addEventListener('click', function() { fitBox(shape.box); });
      item.appendChild(button);
      list.appendChild(item);
    });
    if (result.shapes.length > MAX_LISTED)
      list.appendChild(text('li', '\u2026 and ' + (result.shapes.length - MAX_LISTED) + ' more drawn on the map', 'text-muted small p-1'));
  }

  function cancel() {
    token++;
    if (controller) controller.abort();
    controller = null;
  }
  panel.addEventListener('hide.bs.modal', cancel);
  panel.addEventListener('hidden.bs.modal', function() {
    if (map) { map.setTarget(null); map = null; }
    source = null;
    list.replaceChildren();
  });

  /* Opens the viewer for one file; 'download' is the link of the file in the listing, 'trigger' the button to give the
     focus back to when the viewer is closed. */
  function open(download, name, scanner, label, trigger) {
    return run(function(abort) { return records(download, scanner, abort); }, name, scanner, label, trigger, {
      file: function(abort) { return fetch(download, { credentials: 'same-origin', cache: 'no-store', redirect: 'error', signal: abort }); },
      preview: function(abort) { return records(download, 'tiffpreview', abort); } });
  }
  /* Opens the viewer for a file whose records are given by fetcher(signal), the fetch response of the inspection;
     content.file(signal) may give the fetch response of the file itself, to draw its geometries, and
     content.preview(signal) the inspection records of the picture of a raster. */
  function openSource(fetcher, name, scanner, label, trigger, content) {
    return run(function(abort) { return readRecords(fetcher, abort); }, name, scanner, label, trigger, content);
  }
  async function run(read, name, scanner, label, trigger, content) {
    cancel();
    if (trigger) {
      panel.addEventListener('hidden.bs.modal', function() { if (trigger.isConnected) trigger.focus(); }, { once: true });
    }
    if (!panel.classList.contains('show')) bootstrap.Modal.getOrCreateInstance(panel).show(trigger);
    var mine = token;
    controller = new AbortController();
    var signal = controller.signal;
    list.replaceChildren();
    notes.replaceChildren();
    notes.hidden = true;
    document.getElementById('mapViewerName').textContent = name;
    document.getElementById('mapViewerFormat').textContent = label;
    statusLine.textContent = 'Reading the file extent\u2026';
    try {
      var loaded = await Promise.all([loadOpenLayers(), loadBasemap(), read(signal)]);
      if (mine !== token) return;
      var result = extract(scanner, loaded[2].messages);
      await new Promise(function(resolve) {
        if (panel.classList.contains('show')) resolve(); else panel.addEventListener('shown.bs.modal', resolve, { once: true });
      });
      if (mine !== token) return;
      draw(result.shapes);
      show(result);
      var partial = !loaded[2].complete;
      statusLine.textContent = result.shapes.length
        ? (partial ? 'PARTIAL: ' : '') + result.shapes.length + ' extent' + (result.shapes.length === 1 ? '' : 's') +
          ' shown' + (partial ? '; the scan of the file was incomplete.' : '.')
        : 'No extent can be placed on the map.' + (partial && loaded[2].reason ? ' ' + loaded[2].reason : '');
      var drawing = scanner === 'geojson' && result.drawable && content && content.file ? content.file
        : scanner === 'tiff' && content && content.preview ? content.preview : null;
      if (drawing && result.shapes.length) {
        try {
          var note = await (scanner === 'tiff' ? drawImagery : drawGeometries)(drawing, signal);
          if (mine !== token) return;
          if (note) { notes.appendChild(text('li', note)); notes.hidden = false; }
        } catch (error) {
          if (mine !== token || (error && error.name === 'AbortError')) return;
          notes.appendChild(text('li', 'The ' + (scanner === 'tiff' ? 'raster' : 'geometries') + ' could not be drawn: ' +
            (error && error.message ? error.message : 'unreadable file') + '.'));
          notes.hidden = false;
        }
      }
    } catch (error) {
      if (mine !== token || (error && error.name === 'AbortError')) return;
      statusLine.textContent = 'UNAVAILABLE: ' + (error && error.message ? error.message : 'The map could not be shown.') +
        ' Downloads remain available.';
    }
  }
  window.ecpdsMapViewer = { open: open, openSource: openSource, cancel: cancel, extract: extract, toLonLat: toLonLat, utmToLonLat: utmToLonLat, records: records, readRecords: readRecords, endpoint: endpoint };
}());

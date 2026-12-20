// SPDX-License-Identifier: Apache-2.0
(function() {
  'use strict';
  // The families group the formats in the Inspector Guide; "values" tells the user that sample values or text can be
  // shown. Order matters: the first format matching an extension wins.
  var families = [
    { id: 'science', label: 'Meteorological and scientific data' },
    { id: 'tables', label: 'Tables and columnar data' },
    { id: 'data', label: 'Structured text' },
    { id: 'geo', label: 'Geospatial' },
    { id: 'media', label: 'Images and video' },
    { id: 'archives', label: 'Archives and compression' },
    { id: 'documents', label: 'Documents' }
  ];
  var formats = [
    { id: 'grib', family: 'science', label: 'GRIB', unit: 'message', extensions: ['grib', 'grib1', 'grib2', 'grb', 'grb1', 'grb2'], map: true },
    { id: 'bufr', family: 'science', label: 'BUFR', unit: 'message', extensions: ['bufr'] },
    { id: 'odim', family: 'science', label: 'ODIM radar', unit: 'record', extensions: ['h5', 'hdf5', 'hdf'], namePattern: /(odim|pvol|cvol|radar)/i, map: true },
    { id: 'netcdf', family: 'science', label: 'NetCDF', unit: 'record', extensions: ['nc', 'nc4', 'cdf', 'h5', 'hdf5'], map: true },
    { id: 'zarr', family: 'science', label: 'Zarr', unit: 'record', extensions: [], directoryExtensions: ['zarr'],
      names: ['.zgroup', '.zarray', '.zattrs', '.zmetadata', 'zarr.json'], values: true, map: true },
    { id: 'csv', family: 'tables', label: 'CSV', unit: 'record', extensions: ['csv', 'tsv'], values: true },
    { id: 'parquet', family: 'tables', label: 'Parquet', unit: 'record', extensions: ['parquet'], values: true },
    { id: 'orc', family: 'tables', label: 'ORC', unit: 'record', extensions: ['orc'], values: true },
    { id: 'avro', family: 'tables', label: 'Avro', unit: 'record', extensions: ['avro'] },
    { id: 'arrow', family: 'tables', label: 'Arrow', unit: 'record', extensions: ['arrow', 'arrow_file', 'feather', 'arrows'] },
    { id: 'sqlite', family: 'tables', label: 'SQLite', unit: 'record', extensions: ['sqlite', 'sqlite3'], values: true },
    { id: 'json', family: 'data', label: 'JSON', unit: 'record', extensions: ['json', 'jsonl', 'ndjson'], values: true },
    { id: 'geojson', family: 'geo', label: 'GeoJSON', unit: 'record', extensions: ['geojson'], values: true, map: true },
    { id: 'xml', family: 'data', label: 'XML', unit: 'record', extensions: ['xml', 'xsd', 'gml', 'kml', 'gpx'], values: true },
    { id: 'tiff', family: 'geo', label: 'GeoTIFF', unit: 'record', extensions: ['tif', 'tiff'], map: true },
    { id: 'geopackage', family: 'geo', label: 'GeoPackage', unit: 'record', extensions: ['gpkg'], values: true, map: true },
    { id: 'shapefile', family: 'geo', label: 'Shapefile', unit: 'record', extensions: ['shp'], map: true },
    { id: 'image', family: 'media', label: 'Image', unit: 'record', extensions: ['png', 'jpg', 'jpeg'] },
    { id: 'jp2', family: 'media', label: 'JPEG 2000', unit: 'record', extensions: ['jp2', 'j2k', 'jpf', 'jpx'] },
    { id: 'video', family: 'media', label: 'Video', unit: 'record', extensions: ['mp4', 'm4v', 'mov', '3gp', '3g2'] },
    { id: 'zip', family: 'archives', label: 'ZIP', unit: 'record', extensions: ['zip', 'jar'] },
    { id: 'tar', family: 'archives', label: 'TAR', unit: 'record', extensions: ['tar'] },
    { id: 'gzip', family: 'archives', label: 'GZIP', unit: 'record', extensions: ['gz', 'tgz'] },
    { id: 'bzip2', family: 'archives', label: 'BZIP2', unit: 'record', extensions: ['bz2'] },
    { id: 'xz', family: 'archives', label: 'XZ', unit: 'record', extensions: ['xz'] },
    { id: 'zstd', family: 'archives', label: 'Zstandard', unit: 'record', extensions: ['zst', 'zstd'] },
    { id: 'pdf', family: 'documents', label: 'PDF', unit: 'record', extensions: ['pdf'], values: true },
    { id: 'office', family: 'documents', label: 'Office', unit: 'record', extensions: ['docx', 'xlsx', 'pptx', 'odt', 'ods', 'odp'], values: true }
  ];
  function extensionOf(name) {
    var match = /\.([a-z0-9]+)$/i.exec(name);
    return match ? match[1].toLowerCase() : null;
  }
  window.ecpdsInspectionFormats = {
    families: families,
    all: function() { return formats.slice(); },
    get: function(id) { return formats.find(function(format) { return format.id === id; }); },
    // A file identified by its extension (and, when the format asks for it, by a name pattern).
    forName: function(name) {
      var extension = extensionOf(name);
      if (!extension) return null;
      return formats.find(function(format) {
        return format.extensions.includes(extension) && (!format.namePattern || format.namePattern.test(name));
      }) || null;
    },
    // A directory that is a multi-file object, e.g. a Zarr store (name.zarr).
    forDirectory: function(name) {
      var extension = extensionOf(name.replace(/\/+$/, ''));
      if (!extension) return null;
      return formats.find(function(format) {
        return format.directoryExtensions && format.directoryExtensions.includes(extension);
      }) || null;
    },
    // A metadata file inside a multi-file object, e.g. .zattrs or zarr.json of a Zarr store.
    forStoreFile: function(name) {
      return formats.find(function(format) { return format.names && format.names.includes(name); }) || null;
    }
  };
}());

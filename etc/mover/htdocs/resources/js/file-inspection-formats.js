// SPDX-License-Identifier: Apache-2.0
(function() {
  'use strict';
  var formats = [
    { id: 'grib', label: 'GRIB', unit: 'message', extensions: ['grib', 'grib1', 'grib2', 'grb', 'grb1', 'grb2'] },
    { id: 'netcdf', label: 'NetCDF', unit: 'record', extensions: ['nc', 'nc4', 'cdf', 'h5', 'hdf5'] },
    { id: 'bufr', label: 'BUFR', unit: 'message', extensions: ['bufr'] },
    { id: 'csv', label: 'CSV', unit: 'record', extensions: ['csv', 'tsv'] },
    { id: 'image', label: 'Image', unit: 'record', extensions: ['png', 'jpg', 'jpeg'] },
    { id: 'video', label: 'Video', unit: 'record', extensions: ['mp4', 'm4v', 'mov', '3gp', '3g2'] }
  ];
  window.ecpdsInspectionFormats = {
    get: function(id) { return formats.find(function(format) { return format.id === id; }); },
    forName: function(name) {
      var match = /\.([a-z0-9]+)$/i.exec(name);
      if (!match) return null;
      var extension = match[1].toLowerCase();
      return formats.find(function(format) { return format.extensions.includes(extension); }) || null;
    }
  };
}());

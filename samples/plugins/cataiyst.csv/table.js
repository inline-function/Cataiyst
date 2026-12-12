// A plugin view script: `text` is the file, `target` is its path, `name` is the file name.
// The last expression is what the view shows.
var rows = text.trim().split('\n').map(function (line) {
  return line.split(',');
});
var widths = [];
rows.forEach(function (row) {
  row.forEach(function (cell, i) {
    widths[i] = Math.max(widths[i] || 0, cell.length);
  });
});
var out = rows.map(function (row) {
  return row.map(function (cell, i) {
    var pad = '';
    for (var n = cell.length; n < widths[i]; n++) pad += ' ';
    return cell + pad;
  }).join(' | ');
}).join('\n');
out;
// The bindings a command receives: `target` is the active file, `text` its content when the
// manifest asked for workspace:read. The last expression is the notice the shell shows.
var lines = text ? text.split('\n').length : 0;
'target=' + (target || '(无)') + ' · ' + lines + ' 行 · ' + (text ? text.length : 0) + ' 字符';
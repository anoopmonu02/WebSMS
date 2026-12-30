/* Result Processing: what still blocks processing, and the processed results of one grade. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('rsApp');
  if (!app) { return; }
  var h = XS.h, icon = XS.icon;
  var base = app.dataset.base;
  var actions = document.getElementById('rsActions');
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var data, table = null, section = '', only = '';


  function load() {
    return XS.request(base + '/data' + query).then(function (d) { data = d; draw(); })
        .catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }

  function process(button) {
    if (data.processed && !window.confirm('Process again? The earlier results of this grade are replaced.'
        + (data.publishedAt ? ' They are also removed from the parent app until you publish again.' : ''))) { return; }
    button.disabled = true;
    button.replaceChildren(h('span.spinner-border.spinner-border-sm'), ' Processing\u2026');
    XS.post(base + '/process' + query).then(function (r) { toastr.success(r.message); return load(); })
        .catch(function (e) { toastr.error(e.message); draw(); });
  }

  function publish(button, on) {
    if (!window.confirm(on ? 'Publish these results? Parents can see them in the app and get a notification.'
        : 'Unpublish? Parents will no longer see these results in the app.')) { return; }
    button.disabled = true;
    XS.post(base + (on ? '/publish' : '/unpublish') + query).then(function (r) { toastr.success(r.message); return load(); })
        .catch(function (e) { toastr.error(e.message); draw(); });
  }

  function draw() {
    if (table) { table.destroy(); table = null; }
    actions.replaceChildren();
    if (!data.hasSetup) {
      app.replaceChildren(h('div.alert.alert-info', {}, 'This grade has no exam setup yet. Save its Grade Exam Setup first.'));
      return;
    }
    var blocked = data.blockers.length > 0;
    if (XS.can('edit')) {
      var fresh = data.processed && !data.outOfDate;
      var button = h(fresh ? 'button.btn.btn-primary' : 'button.btn.btn-success', { type: 'button', disabled: blocked,
        title: blocked ? 'See what is still pending below' : null, onclick: function () { process(button); } },
          icon(data.processed ? 'bi-arrow-repeat' : 'bi-play-fill'), data.processed ? ' Process again' : ' Process results');
      actions.appendChild(button);
    }
    if (data.processed && XS.can('publish')) {
      var on = !data.publishedAt;
      var publishButton = h(on ? 'button.btn.btn-success' : 'button.btn.btn-outline-danger', { type: 'button',
        disabled: on && (blocked || data.outOfDate), onclick: function () { publish(publishButton, on); } },
          icon(on ? 'bi-send-fill' : 'bi-eye-slash-fill'), on ? ' Publish to parent app' : ' Unpublish');
      actions.appendChild(publishButton);
    }
    var parts = [h('div.rs-status', {}, icon(data.processed ? 'bi-check-circle-fill' : 'bi-hourglass-split'),
        data.processed ? 'Processed on ' + data.processedAt + ' by ' + data.processedBy + '.' : 'Not processed yet.',
        !data.processed ? '' : data.publishedAt ? ' Published to the parent app on ' + data.publishedAt + ' by ' + data.publishedBy + '.'
            : ' Not published: parents cannot see it yet.')];
    if (blocked) {
      parts.push(h('div.alert.alert-warning', {}, h('strong', {}, 'Before results can be processed:'),
          h('ul.mb-0', {}, data.blockers.slice(0, 30).map(function (b) { return h('li', {}, b); })),
          data.blockers.length > 30 ? h('div', {}, 'and ' + (data.blockers.length - 30) + ' more.') : null));
    }
    if (data.outOfDate) {
      parts.push(h('div.alert.alert-danger', {}, 'Marks, students or the grade setup changed after these results were processed. Process them again before using them.'));
    }
    if (data.notCounted) {
      parts.push(h('div.small.text-muted.mb-2', {}, data.notCounted + ' student(s) have no result: not eligible or no longer in this grade, with no marks.'));
    }
    if (data.processed) { parts.push(stats(), card()); }
    app.replaceChildren.apply(app, parts);
    if (data.processed) { buildTable(); }
  }

  function stats() {
    var count = function (r) { return data.students.filter(function (s) { return s.result === r; }).length; };
    var passed = count('PASS'), total = data.students.length;
    var tiles = [['Students', total, 'bi-people-fill', '#2563eb'], ['Passed', passed, 'bi-check-circle-fill', '#16a34a'],
      ['Failed', count('FAIL'), 'bi-x-circle-fill', '#dc2626'], ['Absent', count('ABSENT'), 'bi-person-dash-fill', '#d97706'],
      ['Pass percentage', total ? (passed * 100 / total).toFixed(2) + '%' : '\u2014', 'bi-percent', '#7c3aed']];
    return h('div.stat-tile-row', {}, tiles.map(function (t) {
      return h('div.stat-tile', {},
          h('div.stat-tile-icon', { style: 'background:' + t[3] + '1a;color:' + t[3] }, icon(t[2])),
          h('div', {}, h('div.stat-tile-val', {}, t[1]), h('div.stat-tile-lbl', {}, t[0])));
    }));
  }

  /* Filters above, then the table with search, export and paging as on the other list pages. */
  function card() {
    var names = {};
    data.students.forEach(function (s) { names[s.section] = true; });
    return h('div.mb-4', {},
        h('div.xs-filters', {},
            XS.select('form-select', section, [['', 'All sections']].concat(Object.keys(names).sort().map(function (n) {
              return [n, 'Section ' + n];
            })), function (v) { section = v; refill(); }, { 'aria-label': 'Section' }),
            XS.select('form-select', only, [['', 'All students'], ['PASS', 'Passed'], ['FAIL', 'Failed'],
              ['ABSENT', 'Absent'], ['RANK', 'Rank holders']], function (v) { only = v; refill(); }, { 'aria-label': 'Result' })),
        h('table.table.table-bordered.table-striped.table-hover.table-sm', { id: 'rs-list', style: 'width:100%' }, h('thead', {}, h('tr', {},
            columns().map(function (c) {
              return h('th', {}, c.title, c.note ? [' ', h('small', {}, c.note)] : null);
            })))));
  }

  function number(v) { return v === null || v === undefined ? '' : String(Number(v)); }
  function escape(v) {
    return String(v === null || v === undefined ? '' : v).replace(/[&<>"']/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; });
  }
  function resultName(r) { return r === 'PASS' ? 'Pass' : r === 'FAIL' ? 'Fail' : 'Absent'; }
  function subjectOf(s, column) {
    return s.subjects.filter(function (y) { return y.classSubjectId === column.classSubjectId; })[0];
  }

  /* text: what is searched and exported; html: what is shown; sort: what the column is ordered by. */
  function columns() {
    var plain = function (title, get, extra) {
      return Object.assign({ title: title, text: get, html: function (s) { return escape(get(s)); }, sort: get }, extra || {});
    };
    var list = [
      plain('Roll No', function (s) { return s.rollNo; }),
      plain('Student', function (s) { return s.name; }),
      plain('Father Name', function (s) { return s.fatherName; }),
      plain('S.R. No', function (s) { return s.srNo; }, { hidden: true }),
      plain('Section', function (s) { return s.section; })
    ];
    data.columns.forEach(function (c) {
      var text = function (s) {
        var x = subjectOf(s, c);
        if (!x) { return '\u2014'; }
        if (x.graded) { return x.grade || '\u2014'; }
        return x.absent ? 'AB' : number(x.obtained) + (x.passed ? '' : ' F');
      };
      list.push({ title: c.name, note: c.graded ? 'grade' : c.counted ? null : 'not in total', text: text,
        sort: function (s) {
          var x = subjectOf(s, c);
          return c.graded ? text(s) : !x || x.absent ? -1 : Number(x.obtained);
        },
        html: function (s) {
          var x = subjectOf(s, c);
          if (!x || x.graded) { return escape(text(s)); }
          var papers = x.papers.map(function (p) { return p.label + ': ' + (p.absent ? 'AB' : number(p.obtained)) + ' / ' + number(p.max); }).join(', ');
          return '<span class="' + (x.passed ? '' : 'rs-fail') + '" title="' + escape(papers) + '">' + escape(text(s)) + '</span>';
        } });
    });
    list.push(
      plain('Total', function (s) { return number(s.total) + ' / ' + number(s.max); }, { sort: function (s) { return Number(s.total); } }),
      plain('%', function (s) { return Number(s.percent).toFixed(2); }, { sort: function (s) { return Number(s.percent); } }),
      plain('Result', function (s) { return resultName(s.result); }, { html: function (s) {
        var kind = s.result === 'PASS' ? 'text-bg-success' : s.result === 'FAIL' ? 'text-bg-danger' : 'text-bg-secondary';
        return '<span class="badge ' + kind + '">' + resultName(s.result) + '</span>';
      } }),
      plain('Division', function (s) { return s.division || '\u2014'; }),
      plain('Rank', function (s) { return s.rank || '\u2014'; }, { sort: function (s) { return s.rank || 99999; } }));
    return list;
  }

  function visible() {
    return data.students.filter(function (s) {
      return (!section || s.section === section) && (!only || (only === 'RANK' ? s.rank : s.result === only));
    });
  }

  function refill() {
    var list = columns();
    table.clear().rows.add(visible());
    table.order([only === 'RANK' ? list.length - 1 : 0, 'asc']).draw();
  }

  function selected(name) {
    var box = document.querySelector('#xsPicker select[name="' + name + '"]');
    return box && box.selectedIndex > 0 ? box.options[box.selectedIndex].text : '';
  }

  function buildTable() {
    var list = columns();
    var title = 'Results - ' + selected('exam').replace(/\s*\(.*\)$/, '') + ' - Grade ' + selected('grade') + ' - ' + selected('medium');
    /* The file gets the plain value, and text is never read as a spreadsheet formula. */
    function exported(value, row, column) {
      var text = list[column].text(table.row(row).data());
      text = text === null || text === undefined ? '' : String(text);
      return /^[=+\-@\t\r]/.test(text) ? '\'' + text : text;
    }
    function button(type, color, iconClass, name, extra) {
      return Object.assign({ extend: type, className: color, title: title, titleAttr: name, text: '<i class="bi ' + iconClass + '"></i>',
        exportOptions: { columns: list.map(function (c, i) { return i; }), format: { body: exported } } }, extra || {});
    }
    table = window.jQuery('#rs-list').DataTable({
      data: visible(),
      scrollX: true,
      autoWidth: false,
      order: [[only === 'RANK' ? list.length - 1 : 0, 'asc']],
      pageLength: 25,
      lengthMenu: [[5, 10, 25, 50, 100, -1], [5, 10, 25, 50, 100, 'All']],
      layout: { top1Start: { buttons: { dom: { button: { className: 'btn' } }, buttons: [
        button('excelHtml5', 'btn-success', 'bi-file-excel-fill', 'Excel'),
        button('csvHtml5', 'btn-info', 'bi-filetype-csv', 'CSV'),
        button('pdfHtml5', 'btn-danger', 'bi-file-pdf-fill', 'PDF', { orientation: 'landscape', pageSize: list.length > 16 ? 'A3' : 'A4' })
      ] } } },
      columns: list.map(function (c) {
        return { data: null, render: function (s, type) {
          return type === 'display' ? c.html(s) : type === 'sort' ? c.sort(s) : c.text(s);
        } };
      })
    });
  }

  load();
});

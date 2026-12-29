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

  /* A photo that cannot be loaded leaves the initials behind it showing. */
  app.addEventListener('error', function (e) { if (e.target.tagName === 'IMG') { e.target.remove(); } }, true);

  function load() {
    return XS.request(base + '/data' + query).then(function (d) { data = d; draw(); })
        .catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }

  function process(button) {
    if (data.processed && !window.confirm('Process again? The earlier results of this grade are replaced.')) { return; }
    button.disabled = true;
    button.replaceChildren(h('span.spinner-border.spinner-border-sm'), ' Processing\u2026');
    XS.post(base + '/process' + query).then(function (r) { toastr.success(r.message); return load(); })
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
      var button = h(fresh ? 'button.btn.btn-outline-primary' : 'button.btn-cta', { type: 'button', disabled: blocked,
        title: blocked ? 'See what is still pending below' : null, onclick: function () { process(button); } },
          icon(data.processed ? 'bi-arrow-repeat' : 'bi-play-fill'), data.processed ? ' Process again' : ' Process results');
      actions.appendChild(button);
    }
    var parts = [h('div.rs-status', {}, icon(data.processed ? 'bi-check-circle-fill' : 'bi-hourglass-split'),
        data.processed ? 'Processed on ' + data.processedAt + ' by ' + data.processedBy + '.' : 'Not processed yet.')];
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

  /* Search, filters, export, table and page footer in one card, like the other list pages. */
  function card() {
    var names = {};
    data.students.forEach(function (s) { names[s.section] = true; });
    return h('div.list-table-card.mb-3', {},
        h('div.config-list-toolbar.list-page-toolbar.rs-toolbar', {},
            h('div.config-search-wrap', {}, icon('bi-search'), h('input.form-control.form-control-sm', { type: 'text',
              id: 'rsSearch', placeholder: 'Search by name, roll no, SR no\u2026', 'aria-label': 'Search' })),
            XS.select('form-select.form-select-sm', section, [['', 'All sections']].concat(Object.keys(names).sort().map(function (n) {
              return [n, 'Section ' + n];
            })), function (v) { section = v; refill(); }, { 'aria-label': 'Section' }),
            XS.select('form-select.form-select-sm', only, [['', 'All students'], ['PASS', 'Passed'], ['FAIL', 'Failed'],
              ['ABSENT', 'Absent'], ['RANK', 'Rank holders']], function (v) { only = v; refill(); }, { 'aria-label': 'Result' }),
            h('div.list-export-slot', { id: 'rsExport' })),
        h('table.table.table-sm.list-table', { id: 'rs-list', style: 'width:100%' }, h('thead', {}, h('tr', {},
            columns().map(function (c) {
              return h(c.left ? 'th.rs-left' : 'th', {}, c.title, c.note ? [' ', h('small', {}, c.note)] : null);
            })))),
        h('div.list-table-footer', {},
            h('div.list-footer-left', {},
                h('label.list-length-label', {}, 'Rows per page', h('select.list-length-select', { id: 'rsLength' },
                    [5, 10, 25, 50, 100].map(function (n) { return h('option', { value: n, selected: n === 25 }, n); }))),
                h('span.list-page-info', { id: 'rsInfo' })),
            h('div.list-pagination', { id: 'rsPages' })));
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
      plain('Student', function (s) { return s.name; }, { left: true, html: studentCell }),
      plain('Father Name', function (s) { return s.fatherName; }, { hidden: true }),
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

  function studentCell(s) {
    return XS.student(s.studentId, s.name, s.fatherName, data.photos[s.studentId]).outerHTML;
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
    table = initListDataTable({
      tableSelector: '#rs-list', searchInputSelector: '#rsSearch', exportSlotSelector: '#rsExport',
      lengthSelectSelector: '#rsLength', pageInfoSelector: '#rsInfo', paginationSelector: '#rsPages',
      itemLabel: 'students',
      exportTitle: 'Results - ' + selected('exam').replace(/\s*\(.*\)$/, '') + ' - Grade ' + selected('grade') + ' - ' + selected('medium'),
      exportColumns: list.map(function (c, i) { return i; }),
      pdfOrientation: 'landscape',
      pdfPageSize: list.length > 16 ? 'A3' : 'A4',
      /* The file gets the plain value, and text is never read as a spreadsheet formula. */
      exportBodyFormat: function (cell, row, column) {
        var value = list[column].text(table.row(row).data());
        value = value === null || value === undefined ? '' : String(value);
        return /^[=+\-@\t\r]/.test(value) ? '\'' + value : value;
      },
      dtOptions: {
        data: visible(),
        scrollX: true,
        autoWidth: false,
        order: [[only === 'RANK' ? list.length - 1 : 0, 'asc']],
        columns: list.map(function (c) {
          return { data: null, visible: !c.hidden, className: c.left ? 'rs-left' : '', render: function (s, type) {
            return type === 'display' ? c.html(s) : type === 'sort' ? c.sort(s) : c.text(s);
          } };
        })
      }
    });
    /* The exports cover every row; the shared print button would print only the page on screen. */
    var print = document.querySelector('#rsExport button[title="Print"]');
    if (print) { print.remove(); }
  }

  load();
});

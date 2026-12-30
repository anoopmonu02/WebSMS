/* Marks Entry: progress of every subject and section, and the grid of one sheet. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('mkApp');
  if (!app) { return; }
  var h = XS.h, icon = XS.icon;
  var base = app.dataset.base;
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var overview, sheet = null, open = null, inputs = [], saved = {}, fromExcel = false, problems = [];
  var statusEl, reasonEl, problemEl;
  var progressEl = h('div'), sheetEl = h('div');

  function dirty() { return inputs.filter(function (i) { return i.value.trim() !== saved[i.dataset.cell]; }); }
  window.addEventListener('beforeunload', function (e) { if (dirty().length) { e.preventDefault(); e.returnValue = ''; } });
  function mayLeave() { return !dirty().length || window.confirm('Leave this sheet without saving your changes?'); }
  function sheetQuery() { return query + '&subject=' + open.subject + '&section=' + open.section; }
  function fail(e) { toastr.error(e.message); }

  /* ── Progress table ─────────────────────────────────────────────────── */

  function loadOverview() {
    return XS.request(base + '/overview' + query).then(function (d) { overview = d; drawOverview(); });
  }
  function drawOverview() {
    if (!overview.hasSetup) {
      progressEl.replaceChildren(h('div.alert.alert-info', {}, 'This grade has no exam setup yet. Save its Grade Exam Setup first.'));
      return;
    }
    if (!overview.sections.length) {
      progressEl.replaceChildren(h('div.alert.alert-info', {}, 'No student of this grade has an exam roll number yet. Generate them in Roll Numbers & Eligibility first.'));
      return;
    }
    var rows = overview.subjects.map(function (s) {
      return h('tr', {}, h('td', {}, h('strong', {}, s.name), s.optional ? h('span.badge.text-bg-light.ms-2', {}, 'Optional') : null),
          s.cells.map(function (c) {
            var kind = c.status === 'SUBMITTED' ? 'btn-success' : c.status === 'DRAFT' ? 'btn-outline-warning' : 'btn-outline-secondary';
            var active = open && open.subject === s.id && open.section === c.sectionId;
            var label = c.status === 'SUBMITTED' ? 'Submitted' : c.done + ' of ' + c.students;
            return h('td.text-center', {}, h('button.btn.mk-cell.' + kind + (active ? '.mk-active' : ''), {
              type: 'button', 'aria-label': s.name + ', section ' + sectionName(c.sectionId) + ': ' + label,
              onclick: function () { if (mayLeave()) { openSheet(s.id, c.sectionId); } } }, label));
          }));
    });
    progressEl.replaceChildren(
        overview.withoutRollNo ? h('div.alert.alert-warning', {}, overview.withoutRollNo + ' student(s) have no exam roll number and are not listed. Number them in Roll Numbers & Eligibility.') : '',
        h('div.table-responsive.mb-3', {}, h('table.table.table-bordered.table-sm.mk-progress.bg-white', {},
            h('thead', {}, h('tr', {}, h('th', {}, 'Subject'), overview.sections.map(function (s) { return h('th.text-center', {}, 'Section ' + s.name); }))),
            h('tbody', {}, rows))));
  }
  function sectionName(id) {
    return (overview.sections.filter(function (s) { return s.id === id; })[0] || {}).name;
  }

  /* ── One sheet ──────────────────────────────────────────────────────── */

  function openSheet(subject, section) {
    open = { subject: subject, section: section };
    inputs = []; problems = []; fromExcel = false;
    sheetEl.replaceChildren(h('div.xs-loading', {}, h('span.spinner-border.spinner-border-sm.me-2'), 'Loading\u2026'));
    drawOverview();
    XS.request(base + '/sheet' + sheetQuery()).then(function (d) { sheet = d; drawSheet(); })
        .catch(function (e) { sheetEl.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }
  function reload() { return loadOverview().then(function () { openSheet(open.subject, open.section); }); }

  /* The same rules as the server, so a wrong cell shows while typing. */
  function wrong(column, value) {
    var v = value.trim();
    if (!v || /^(ab|absent)$/i.test(v)) { return ''; }
    if (column.grades) {
      return column.grades.some(function (g) { return g.toLowerCase() === v.toLowerCase(); }) ? '' : 'Use one of ' + column.grades.join(', ') + ', or AB.';
    }
    if (!/^\d{1,4}(\.\d{1,2})?$/.test(v)) { return 'Enter a number, or AB.'; }
    if (Number(v) > column.max) { return 'More than the maximum of ' + column.max + '.'; }
    var steps = Number(v) / (column.halfMarks ? 0.5 : 1);
    return steps === Math.floor(steps) ? '' : (column.halfMarks ? 'Only whole or half marks.' : 'Only whole marks.');
  }
  function paint(input) {
    var column = sheet.columns[input.dataset.col];
    var message = wrong(column, input.value);
    var changed = input.value.trim() !== saved[input.dataset.cell];
    input.classList.toggle('mk-bad', !!message);
    input.classList.toggle('mk-changed', !message && changed);
    input.classList.toggle('mk-absent', /^(ab|absent)$/i.test(input.value.trim()));
    input.title = message;
  }
  /* The student's total, shown when a subject has more than one marks box. */
  function totalColumns() {
    var marksOnly = sheet.columns.filter(function (c) { return !c.grades; });
    return marksOnly.length > 1 ? marksOnly : null;
  }
  function addUp(tr) {
    var cell = tr.querySelector('.mk-total');
    if (!cell) { return; }
    var sum = 0, filled = 0, absent = 0, bad = false;
    Array.prototype.forEach.call(tr.querySelectorAll('.mk-input'), function (input) {
      var column = sheet.columns[input.dataset.col], v = input.value.trim();
      if (column.grades || !v) { return; }
      filled++;
      if (/^(ab|absent)$/i.test(v)) { absent++; } else if (wrong(column, v)) { bad = true; } else { sum += Number(v); }
    });
    cell.textContent = bad ? '\u2014' : !filled ? '' : absent === filled ? 'AB' : String(Math.round(sum * 100) / 100);
  }
  function status() {
    var bad = inputs.filter(function (i) { return i.classList.contains('mk-bad'); }).length;
    var count = dirty().length;
    statusEl.textContent = (count ? count + ' unsaved cell(s)' : 'No unsaved changes') + (bad ? ' \u00b7 ' + bad + ' wrong' : '');
  }
  /* Absent from a paper means absent from all its questions. */
  function spreadAbsent(input) {
    var paper = sheet.columns[input.dataset.col].paper;
    var absent = /^(ab|absent)$/i.test(input.value.trim());
    Array.prototype.forEach.call(input.closest('tr').querySelectorAll('.mk-input'), function (other) {
      if (other === input || sheet.columns[other.dataset.col].paper !== paper) { return; }
      var wasAbsent = /^(ab|absent)$/i.test(other.value.trim());
      if (absent) { other.value = 'AB'; } else if (wasAbsent && input.value.trim()) { other.value = ''; }
      paint(other);
    });
  }
  function move(input, down, right) {
    var col = Number(input.dataset.col) + right;
    /* Up and down follow the rows on screen, so a searched list still moves to the next visible student. */
    var tr = input.closest('tr');
    if (down) { tr = down > 0 ? tr.nextElementSibling : tr.previousElementSibling; }
    var next = tr && tr.querySelector('.mk-input[data-col="' + col + '"]');
    if (next) { next.focus(); next.select(); }
  }

  function cell(student, r, column, c, locked) {
    var key = student.studentId + '|' + column.key;
    var value = student.values[column.key] || '';
    saved[key] = value;
    var input = h('input.form-control.mk-input', {
      value: value, maxlength: '20', autocomplete: 'off', disabled: locked,
      inputmode: column.grades ? 'text' : 'decimal', 'aria-label': student.name + ', ' + column.label });
    input.dataset.row = r; input.dataset.col = c; input.dataset.cell = key;
    input.addEventListener('input', function () { paint(input); addUp(input.closest('tr')); status(); });
    input.addEventListener('change', function () {
      var v = input.value.trim();
      if (/^(a|ab|absent)$/i.test(v) && !(column.grades && column.grades.indexOf('A') !== -1 && /^a$/i.test(v))) { input.value = 'AB'; }
      paint(input); spreadAbsent(input); addUp(input.closest('tr')); status();
    });
    input.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' || e.key === 'ArrowDown') { e.preventDefault(); move(input, 1, 0); }
      else if (e.key === 'ArrowUp') { e.preventDefault(); move(input, -1, 0); }
      else if (e.key === 'ArrowRight' && input.selectionStart === input.value.length) { move(input, 0, 1); }
      else if (e.key === 'ArrowLeft' && input.selectionEnd === 0) { move(input, 0, -1); }
    });
    inputs.push(input);
    return h('td.text-center', {}, input);
  }

  /* The filled sheet shows what is saved, not what is still being typed. */
  function printHref() {
    var link = document.querySelector('#xsAccess [data-can="print"]');
    return link ? link.dataset.href + query + '&subject=' + sheet.subjectId
        + '&section=' + encodeURIComponent(sheet.section) : null;
  }

  function drawSheet() {
    var locked = !XS.can('edit') || sheet.status === 'SUBMITTED';
    inputs = []; saved = {};
    var totals = totalColumns();
    var rows = sheet.rows.map(function (student, r) {
      var tr = h('tr', {}, h('td', {}, student.rollNo), h('td', {}, student.srNo),
          h('td', {}, student.name, student.flag ? h('span.badge.text-bg-warning.ms-1', {}, student.flag) : null),
          h('td', {}, student.fatherName),
          sheet.columns.map(function (column, c) { return cell(student, r, column, c, locked); }),
          totals ? h('td.text-center.mk-total', {}) : null);
      addUp(tr);
      return tr;
    });
    var head = h('tr', {}, h('th', {}, 'Roll No'), h('th', {}, 'S.R. No'), h('th', {}, 'Student'), h('th', {}, 'Father Name'),
        sheet.columns.map(function (c) {
          return h('th.text-center', {}, c.label, h('small', {}, c.grades ? c.grades.join(' / ') : 'out of ' + c.max));
        }),
        totals ? h('th.text-center', {}, 'Total', h('small', {}, 'out of ' + totals.reduce(function (sum, c) { return sum + Number(c.max); }, 0))) : null);

    statusEl = h('span.small.text-muted.mk-grow');
    var submitted = sheet.status === 'SUBMITTED';
    var file = h('input.d-none', { type: 'file', accept: '.xlsx' });
    file.addEventListener('change', function () { upload(file); });
    var needsReason = !locked && sheet.started;
    reasonEl = needsReason ? h('input.form-control.mb-2', { maxlength: '255',
      placeholder: 'Reason for changing saved marks (needed after marks were once submitted)', 'aria-label': 'Reason for change' }) : null;
    problemEl = h('div');

    sheetEl.replaceChildren(
        h('div.d-flex.align-items-center.gap-2.mb-2', {}, h('h2.h5.mb-0', {}, sheet.subject + ' \u00b7 Section ' + sheet.section),
            h('span.badge.' + (submitted ? 'text-bg-success' : sheet.started ? 'text-bg-warning' : 'text-bg-secondary'), {},
                submitted ? 'Submitted' : sheet.started ? 'Draft' : 'Not started')),
        submitted ? h('div.alert.alert-success.py-2', {}, icon('bi-lock'), ' Submitted by ' + sheet.submittedBy + ' on ' + sheet.submittedAt + '.') : '',
        sheet.withoutChoice ? h('div.alert.alert-warning.py-2', {}, sheet.withoutChoice + ' student(s) of this section have not chosen in this optional group, so they are not listed. Set it in Optional Subject Choice.') : '',
        problemEl,
        h('div.mk-toolbar', {}, statusEl,
            h('a.btn.btn-info', { href: base + '/excel' + sheetQuery() }, icon('bi-download'), ' Download Excel'),
            locked ? null : h('button.btn.btn-info', { type: 'button', onclick: function () { file.click(); } }, icon('bi-upload'), ' Upload Excel'), file,
            h('button.btn.btn-secondary', { type: 'button', onclick: history }, icon('bi-clock-history'), ' History'),
            printHref() && sheet.started ? h('a.btn.btn-secondary', { href: printHref(), target: '_blank', rel: 'noopener' },
                icon('bi-printer'), ' Blank Sheet') : null,
            submitted && sheet.canUnlock ? h('button.btn.btn-danger', { type: 'button', onclick: unlock }, icon('bi-unlock'), ' Unlock') : null,
            locked ? null : h('button.btn.btn-primary', { type: 'button', onclick: save }, icon('bi-save2-fill'), ' Save'),
            locked ? null : h('button.btn.btn-success', { type: 'button', onclick: submit }, icon('bi-lock'), ' Submit')),
        reasonEl || '',
        sheet.rows.length ? h('div.mk-sheet', {}, h('table.table.table-bordered.table-striped.table-hover.table-sm.align-middle.mk-grid', { style: 'width:100%' }, h('thead', {}, head), h('tbody', {}, rows)))
            : h('div.alert.alert-light.border', {}, 'No student of this section takes this subject.'),
        h('div', { id: 'mkHistory' }));
    /* Search box as on the other list pages. No paging or sorting: the whole sheet is typed in one go. */
    var grid = sheetEl.querySelector('table.mk-grid');
    if (grid && window.jQuery && window.jQuery.fn.DataTable) {
      window.jQuery(grid).DataTable({ paging: false, ordering: false, info: false, autoWidth: false });
    }
    status();
  }

  /* ── Actions ────────────────────────────────────────────────────────── */

  function save() {
    if (inputs.some(function (i) { return i.classList.contains('mk-bad'); })) { toastr.error('Correct the red cells first.'); return; }
    var changed = dirty();
    if (!changed.length) { toastr.info('Nothing to save.'); return; }
    var rows = {};
    changed.forEach(function (i) {
      var parts = i.dataset.cell.split('|');
      (rows[parts[0]] = rows[parts[0]] || {})[parts[1]] = i.value.trim();
    });
    XS.post(base + '/save' + sheetQuery(), {
      version: sheet.version, reason: reasonEl ? reasonEl.value : '', fromExcel: fromExcel,
      rows: Object.keys(rows).map(function (id) { return { studentId: Number(id), values: rows[id] }; })
    }).then(function (d) { toastr.success(d.message); inputs = []; return reload(); }).catch(fail);
  }
  function submit() {
    if (dirty().length) { toastr.error('Save your changes first.'); return; }
    if (!window.confirm('Submit these marks? They will be locked and only an admin can unlock them.')) { return; }
    XS.post(base + '/submit' + sheetQuery(), { version: sheet.version })
        .then(function (d) { toastr.success(d.message); return reload(); }).catch(fail);
  }
  function unlock() {
    var reason = window.prompt('Why are these marks being unlocked?');
    if (reason === null) { return; }
    XS.post(base + '/unlock' + sheetQuery(), { reason: reason })
        .then(function (d) { toastr.success(d.message); return reload(); }).catch(fail);
  }
  /* The file only fills the grid; Save is still needed. */
  function upload(file) {
    if (!file.files.length) { return; }
    var form = new FormData();
    form.append('file', file.files[0]);
    file.value = '';
    XS.request(base + '/excel' + sheetQuery(), { method: 'POST', body: form }).then(function (d) {
      var filled = 0;
      d.rows.forEach(function (row) {
        Object.keys(row.values).forEach(function (key) {
          var input = inputs.filter(function (i) { return i.dataset.cell === row.studentId + '|' + key; })[0];
          if (!input) { return; }
          var value = row.values[key];
          input.value = /^(ab|absent)$/i.test(value) ? 'AB' : value;
          paint(input);
          if (input.value !== saved[input.dataset.cell]) { filled++; }
        });
      });
      fromExcel = true;
      var bad = inputs.filter(function (i) { return i.classList.contains('mk-bad'); }).length;
      var lines = d.problems.slice(0, 10);
      if (bad) { lines.unshift(bad + ' cell(s) are wrong and shown in red. Correct them here.'); }
      problemEl.replaceChildren(h('div.alert.py-2.' + (lines.length ? 'alert-warning' : 'alert-info'), {},
          h('div', {}, h('strong', {}, filled + ' cell(s) filled from Excel. Nothing is saved yet: check them and press Save.')),
          lines.map(function (p) { return h('div', {}, p); })));
      status();
    }).catch(fail);
  }
  function history() {
    var box = document.getElementById('mkHistory');
    XS.request(base + '/history' + sheetQuery()).then(function (list) {
      box.replaceChildren(h('h3.h6.mt-3', {}, 'History'),
          list.length ? h('div.table-responsive', {}, h('table.table.table-bordered.table-striped.table-sm.bg-white', {},
              h('thead', {}, h('tr', {}, ['When', 'By', 'Student', 'Paper', 'Was', 'Now', 'Reason'].map(function (t) { return h('th', {}, t); }))),
              h('tbody', {}, list.map(function (l) {
                return h('tr', {}, h('td', {}, l.when), h('td', {}, l.who), h('td', {}, l.student || '\u2014'),
                    h('td', {}, l.item, l.source === 'EXCEL' ? h('span.badge.text-bg-light.ms-1', {}, 'Excel') : null),
                    h('td', {}, l.from), h('td', {}, l.to), h('td', {}, l.reason || ''));
              })))) : h('p.small.text-muted', {}, 'No changes yet. The first save is not listed; every change after it is.'));
      box.scrollIntoView({ block: 'nearest' });
    }).catch(fail);
  }

  app.replaceChildren(progressEl, sheetEl);
  loadOverview().catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
});

/* Roll Numbers & Eligibility of one grade for one exam. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('rnApp');
  if (!app) { return; }
  var h = XS.h, select = XS.select, icon = XS.icon;
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var base = app.dataset.base;
  var data, dues = null, month = '', changed = new Set(), search = '', bodyEl, countEl, table = null, page = 0, length = 25;
  var ORDER = { SECTION_SR_NO: 'section, then S.R. No', SECTION_NAME: 'section, then name' };

  window.addEventListener('beforeunload', function (e) { if (changed.size) { e.preventDefault(); e.returnValue = ''; } });

  function load() {
    XS.request(base + '/data' + query).then(function (d) {
      data = d; changed = new Set();
      draw();
      loadDues();
    }).catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }
  /* Dues come second, so the list is on screen while they are being worked out. */
  function loadDues() {
    dues = null;
    XS.request(base + '/dues?grade=' + app.dataset.grade + '&medium=' + app.dataset.medium + (month ? '&month=' + month : ''))
        .then(function (d) { dues = d; month = d.monthId ? String(d.monthId) : ''; draw(); })
        .catch(function (e) { dues = { months: [], amounts: {}, problem: e.message }; draw(); });
  }

  function money(id) {
    if (!dues) { return h('span.text-muted', {}, '\u2026'); }
    var amount = Number(dues.amounts[id] || 0);
    if (!(id in dues.amounts)) { return h('span.text-muted', {}, '\u2014'); }
    return h(amount > 0 ? 'strong.text-danger' : 'span.text-muted', {}, '\u20b9' + amount.toLocaleString('en-IN'));
  }
  function summary() {
    var stopped = data.rows.filter(function (r) { return !r.eligible; }).length;
    countEl.replaceChildren(document.createTextNode(data.rows.length + ' numbered \u00b7 ' + stopped + ' not eligible'
        + (data.waiting.length ? ' \u00b7 ' + data.waiting.length + ' without a number' : '')),
        h('small', {}, changed.size ? 'Unsaved changes' : 'No unsaved changes'));
  }

  function row(r) {
    var numbered = r.rollNo !== null;
    var note = h('input.form-control', { value: r.note || '', maxlength: '255', placeholder: r.eligible ? 'Note (optional)' : 'Reason', 'aria-label': 'Note for ' + r.name, disabled: !XS.can('edit') });
    note.addEventListener('input', function () { r.note = note.value; changed.add(r.studentId); summary(); });
    var box = h('input.form-check-input', { type: 'checkbox', role: 'switch', checked: r.eligible, 'aria-label': r.name + ' may sit the exam', disabled: !XS.can('edit') });
    var label = h('span.small', {}, r.eligible ? 'Yes' : 'No');
    var tr = h('tr' + (r.eligible ? '' : '.xs-stopped'), {},
        h('td.xs-roll', {}, numbered ? r.rollNo : '\u2014'),
        h('td', {}, r.name, r.left ? h('span.badge.bg-warning.text-dark.ms-1', {}, 'No longer in this grade') : null),
        h('td', {}, r.fatherName),
        h('td', {}, r.section),
        h('td', {}, r.srNo),
        h('td', {}, money(r.studentId)),
        numbered ? h('td', {}, h('div.form-check.form-switch.d-flex.gap-2.align-items-center', {}, box, label)) : h('td'),
        numbered ? h('td', {}, note) : h('td.small.text-muted', {}, 'Waiting for a roll number'));
    box.addEventListener('change', function () {
      r.eligible = box.checked;
      changed.add(r.studentId);
      label.textContent = r.eligible ? 'Yes' : 'No';
      note.placeholder = r.eligible ? 'Note (optional)' : 'Reason';
      if (!r.eligible && !note.value && dues && Number(dues.amounts[r.studentId]) > 0) {
        note.value = 'Fee due \u20b9' + Number(dues.amounts[r.studentId]).toLocaleString('en-IN');
        r.note = note.value;
      }
      tr.classList.toggle('xs-stopped', !r.eligible);
      summary();
    });
    return tr;
  }

  function rows() {
    bodyEl.replaceChildren.apply(bodyEl, data.rows.concat(data.waiting).map(row));
  }

  /* Search, sorting and paging as on the other list pages. Page and search survive a redraw. */
  function enhance() {
    var $ = window.jQuery;
    if (!$ || !$.fn.DataTable || !bodyEl.rows.length) { return; }
    table = $(bodyEl.parentNode).DataTable({
      pageLength: length, lengthMenu: [[10, 25, 50, 100, -1], [10, 25, 50, 100, 'All']],
      order: [], autoWidth: false, search: { search: search },
      columnDefs: [{ orderable: false, targets: [6, 7] }]
    });
    table.page(page).draw('page');
  }
  function forget() {
    if (!table) { return; }
    search = table.search(); page = table.page(); length = table.page.len();
    table.destroy(); table = null;
  }

  function act(button, path, done) {
    if (changed.size) { toastr.info('Save your eligibility changes first.'); return; }
    button.disabled = true;
    XS.post(base + path + query).then(function (r) { toastr.success(r.message, done); load(); })
        .catch(function (e) { button.disabled = false; toastr.error(e.message, 'Not done'); });
  }

  function save(button) {
    if (!changed.size) { toastr.info('Nothing has changed.'); return; }
    var list = data.rows.filter(function (r) { return changed.has(r.studentId); })
        .map(function (r) { return { studentId: r.studentId, eligible: r.eligible, note: r.note }; });
    button.disabled = true;
    XS.post(base + '/eligibility' + query, { students: list }).then(function (r) { toastr.success(r.message, 'Saved'); load(); })
        .catch(function (e) { button.disabled = false; toastr.error(e.message, 'Not saved'); });
  }

  function toolbar() {
    var actions = [];
    if (XS.can('edit')) {
      var generate = h('button.btn.' + (data.rows.length ? 'btn-danger' : 'btn-success'), { type: 'button', disabled: !data.hasSetup },
          icon('bi-list-ol'), data.rows.length ? ' Number again' : ' Generate roll numbers');
      generate.addEventListener('click', function () {
        if (!data.rows.length) { act(generate, '/generate', 'Done'); return; }
        if (window.confirm('Number this grade again? Every student gets a new roll number and admit cards already printed will no longer match. Eligibility marks are kept.')) {
          act(generate, '/generate', 'Done');
        }
      });
      actions.push(generate);
      if (data.rows.length && data.waiting.length) {
        var fresh = h('button.btn.btn-primary', { type: 'button' }, icon('bi-person-plus'), ' Number new students (' + data.waiting.length + ')');
        fresh.addEventListener('click', function () { act(fresh, '/number-new', 'Done'); });
        actions.push(fresh);
      }
    }
    if (data.rows.length) {
      actions.push(h('a.btn.btn-info', { href: base + '/print' + query, target: '_blank', rel: 'noopener' }, icon('bi-printer'), ' Print roll list'));
    }
    return actions;
  }

  function draw() {
    var y = window.scrollY;
    forget();
    var notices = [];
    if (!data.hasSetup) {
      notices.push(h('div.alert.alert-info', {}, 'Save the ', h('a', { href: base.replace(/rolls$/, 'setup') + query }, 'Grade Exam Setup'), ' of this grade first. It holds the first roll number.'));
    }
    if (dues && dues.problem) { notices.push(h('div.alert.alert-warning', {}, dues.problem)); }
    var filters = dues && dues.months.length ? h('div.xs-filters', {}, h('label.xs-inline', {}, 'Dues up to',
        select('form-select', month, dues.months.map(function (m) { return [String(m.id), m.name]; }),
            function (v) { month = v; loadDues(); draw(); }))) : null;
    bodyEl = h('tbody', {});
    countEl = h('div.xs-summary', { 'aria-live': 'polite' });
    var saveButton = h('button.btn.btn-primary', { type: 'button' }, icon('bi-save2-fill'), ' Save eligibility');
    saveButton.addEventListener('click', function () { save(saveButton); });
    var hint = data.hasSetup ? 'Starts at ' + data.rollNoStart + ', numbered by ' + ORDER[data.order] + '.' : null;
    var tableBox = data.rows.length + data.waiting.length
        ? h('div.table-responsive', {}, h('table.table.table-bordered.table-striped.table-hover.table-sm.align-middle', { style: 'width:100%' },
            h('thead', {}, h('tr', {}, ['Roll no.', 'Student', 'Father Name', 'Section', 'S.R. No.', 'Fee due', 'May sit', 'Note'].map(function (t) { return h('th', {}, t); }))),
            bodyEl))
        : h('p.xs-empty', {}, 'This grade has no active students in this session.');
    app.replaceChildren.apply(app, notices.concat([
        h('div.mb-4', {},
            h('div.card-header.d-flex.justify-content-between.align-items-center.flex-wrap.gap-2', {}, h('span.fs-5', {}, 'Students'), h('div.d-flex.gap-2.flex-wrap', {}, toolbar())),
            h('hr.mt-2', {}),
            hint ? h('div.form-text.mb-2', {}, hint) : null,
            h('div', {}, filters, tableBox)),
        h('div.xs-bar', {}, countEl, XS.can('edit') && data.rows.length ? saveButton : h('span'))]));
    rows();
    enhance();
    summary();
    window.scrollTo(0, y);
  }

  load();
});

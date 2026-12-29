/* Roll Numbers & Eligibility of one grade for one exam. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('rnApp');
  if (!app) { return; }
  var h = XS.h, select = XS.select, icon = XS.icon;
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var base = app.dataset.base;
  var data, dues = null, month = '', changed = new Set(), search = '', bodyEl, countEl;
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
    var note = h('input.form-control.form-control-sm', { value: r.note || '', maxlength: '255', placeholder: r.eligible ? 'Note (optional)' : 'Reason', 'aria-label': 'Note for ' + r.name, disabled: !XS.can('edit') });
    note.addEventListener('input', function () { r.note = note.value; changed.add(r.studentId); summary(); });
    var box = h('input.form-check-input', { type: 'checkbox', role: 'switch', checked: r.eligible, 'aria-label': r.name + ' may sit the exam', disabled: !XS.can('edit') });
    var label = h('span.small', {}, r.eligible ? 'Yes' : 'No');
    var tr = h('tr' + (r.eligible ? '' : '.xs-stopped'), {},
        h('td.xs-roll', {}, numbered ? r.rollNo : '\u2014'),
        h('td', {}, XS.student(r.studentId, r.name, r.fatherName, r.photo),
            r.left ? h('span.badge.bg-warning.text-dark', {}, 'No longer in this grade') : null),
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
    var text = search.toLowerCase();
    var list = data.rows.concat(data.waiting).filter(function (r) {
      return !text || (r.name + ' ' + r.fatherName + ' ' + r.srNo + ' ' + (r.rollNo || '')).toLowerCase().indexOf(text) !== -1;
    });
    bodyEl.replaceChildren.apply(bodyEl, list.map(row));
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
      var generate = h('button.btn.btn-sm.' + (data.rows.length ? 'btn-outline-danger' : 'btn-primary'), { type: 'button', disabled: !data.hasSetup },
          icon('bi-list-ol'), data.rows.length ? ' Number again' : ' Generate roll numbers');
      generate.addEventListener('click', function () {
        if (!data.rows.length) { act(generate, '/generate', 'Done'); return; }
        SG.confirm({ title: 'Number this grade again?', message: 'Every student of this grade gets a new roll number. Admit cards already printed will no longer match. Eligibility marks are kept.', tone: 'danger', confirmText: 'Number again' })
            .then(function (ok) { if (ok) { act(generate, '/generate', 'Done'); } });
      });
      actions.push(generate);
      if (data.rows.length && data.waiting.length) {
        var fresh = h('button.btn.btn-sm.btn-primary', { type: 'button' }, icon('bi-person-plus'), ' Number new students (' + data.waiting.length + ')');
        fresh.addEventListener('click', function () { act(fresh, '/number-new', 'Done'); });
        actions.push(fresh);
      }
    }
    if (data.rows.length) {
      actions.push(h('a.btn.btn-sm.btn-light.border', { href: base + '/print' + query, target: '_blank', rel: 'noopener' }, icon('bi-printer'), ' Print roll list'));
    }
    return actions;
  }

  function draw() {
    var y = window.scrollY;
    var notices = [];
    if (!data.hasSetup) {
      notices.push(h('div.alert.alert-info', {}, 'Save the ', h('a', { href: base.replace(/rolls$/, 'setup') + query }, 'Grade Exam Setup'), ' of this grade first. It holds the first roll number.'));
    }
    if (dues && dues.problem) { notices.push(h('div.alert.alert-warning', {}, dues.problem)); }
    var searchBox = h('input.form-control.form-control-sm', { type: 'search', placeholder: 'Search roll no., name or S.R. No.', value: search, 'aria-label': 'Search students' });
    searchBox.addEventListener('input', function () { search = searchBox.value; rows(); });
    var filters = h('div.xs-filters', {}, searchBox,
        dues && dues.months.length ? h('label.xs-inline', {}, 'Dues up to',
            select('form-select.form-select-sm', month, dues.months.map(function (m) { return [String(m.id), m.name]; }),
                function (v) { month = v; loadDues(); draw(); })) : null);
    bodyEl = h('tbody', {});
    countEl = h('div.xs-summary', { 'aria-live': 'polite' });
    var saveButton = h('button.btn.btn-primary', { type: 'button' }, icon('bi-check-lg'), ' Save eligibility');
    saveButton.addEventListener('click', function () { save(saveButton); });
    var hint = data.hasSetup ? 'Starts at ' + data.rollNoStart + ', numbered by ' + ORDER[data.order] + '.' : null;
    var table = data.rows.length + data.waiting.length
        ? h('div.xs-scroll', {}, h('table.xs-table.xs-list', {},
            h('thead', {}, h('tr', {}, ['Roll no.', 'Student', 'Section', 'S.R. No.', 'Fee due', 'May sit', 'Note'].map(function (t) { return h('th', {}, t); }))),
            bodyEl))
        : h('p.xs-empty', {}, 'This grade has no active students in this session.');
    app.replaceChildren.apply(app, notices.concat([
        h('div.xs-card', {},
            h('div.xs-card-head', {}, h('h2', {}, 'Students', hint ? h('small', {}, hint) : null), h('div.d-flex.gap-2.flex-wrap', {}, toolbar())),
            h('div.xs-card-body', {}, filters, table)),
        h('div.xs-bar', {}, countEl, XS.can('edit') && data.rows.length ? saveButton : h('span'))]));
    rows();
    summary();
    window.scrollTo(0, y);
  }

  load();
});

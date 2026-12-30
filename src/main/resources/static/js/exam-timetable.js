/* Exam timetable of one grade, with the option to give the same papers to other grades. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('ttApp');
  if (!app) { return; }
  var h = XS.h, select = XS.select, icon = XS.icon;
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var base = app.dataset.base;
  var data, rows, apply = {}, dirty = false;
  window.addEventListener('beforeunload', function (e) { if (dirty) { e.preventDefault(); e.returnValue = ''; } });

  function load() {
    XS.request(base + '/data' + query).then(function (d) {
      data = d; rows = d.rows; apply = {}; dirty = false;
      draw();
    }).catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }

  /* Row delete in the same solid red button as the other screens. */
  function removeButton(title, onclick) {
    return h('button.btn.btn-danger', { type: 'button', title: title, 'aria-label': title, onclick: onclick }, icon('bi-trash3-fill'));
  }

  function input(row, prop, type, label, attrs) {
    var el = h('input.form-control', Object.assign({ type: type, value: row[prop] || '', 'aria-label': label }, attrs || {}));
    el.addEventListener('input', function () { row[prop] = el.value; dirty = true; });
    el.addEventListener('change', function () { row[prop] = el.value; dirty = true; });
    return el;
  }

  function papersCard() {
    var taken = rows.map(function (r) { return String(r.subjectId); });
    var dates = [], times = [];
    var body = rows.map(function (r, i) {
      var date = input(r, 'date', 'text', 'Exam date', { placeholder: 'Date', autocomplete: 'off' });
      var from = input(r, 'startTime', 'text', 'Start time', { placeholder: 'From', autocomplete: 'off' });
      var to = input(r, 'endTime', 'text', 'End time', { placeholder: 'To', autocomplete: 'off' });
      dates.push(date);
      times.push(from, to);
      return h('tr', {},
          h('td', {}, select('form-select', r.subjectId,
              [['', 'Select subject']].concat(data.subjects.filter(function (s) { return s.id === r.subjectId || (s.active && taken.indexOf(String(s.id)) === -1); })
                  .map(function (s) { return [String(s.id), s.name]; })),
              function (v) { r.subjectId = XS.number(v); dirty = true; draw(); }, { 'aria-label': 'Subject' })),
          h('td', {}, date),
          h('td', {}, from),
          h('td', {}, to),
          h('td', {}, input(r, 'remarks', 'text', 'Note', { maxlength: '200', placeholder: 'e.g. Oral' })),
          h('td', { style: 'width:40px' }, removeButton('Remove row', function () { rows.splice(i, 1); dirty = true; draw(); })));
    });
    var el = h('div.mb-4', {},
        h('div.card-header.d-flex.justify-content-between.align-items-center.flex-wrap.gap-2', {}, h('span.fs-5', {}, 'Papers'),
            h('div.d-flex.gap-2', {},
                rows.length > 1 ? h('button.btn.btn-info', { type: 'button', onclick: function () {
                  var first = rows.filter(function (r) { return r.startTime && r.endTime; })[0];
                  if (!first) { toastr.info('Fill the time in one row first.'); return; }
                  rows.forEach(function (r) { r.startTime = first.startTime; r.endTime = first.endTime; });
                  dirty = true; draw();
                } }, 'Use one time for all') : null,
                h('button.btn.btn-success', { type: 'button', onclick: function () { rows.push({ subjectId: null }); draw(); } }, icon('bi-node-plus-fill'), ' Add paper'))),
        h('hr.mt-2', {}),
        h('div.form-text.mb-2', {}, 'Rows without a date and time are not saved.'),
        h('div', {}, rows.length ? h('div.xs-scroll', {}, h('table.table.table-bordered.table-striped.table-hover.table-sm.align-middle', {},
            h('thead', {}, h('tr', {}, h('th', {}, 'Subject'), h('th', {}, 'Date'), h('th', {}, 'From'), h('th', {}, 'To'), h('th', {}, 'Note'), h('th'))),
            h('tbody', {}, body)))
            : h('p.xs-empty', {}, 'No papers yet. Save the grade setup first to list its subjects here, or press "Add paper".')));
    dates.forEach(function (d) { flatpickr(d, { dateFormat: 'Y-m-d', altInput: true, altFormat: 'd M Y (D)' }); });
    times.forEach(function (t) { flatpickr(t, { enableTime: true, noCalendar: true, dateFormat: 'H:i', altInput: true, altFormat: 'h:i K', minuteIncrement: 5 }); });
    return el;
  }

  function applyCard() {
    var others = data.classes.filter(function (c) { return String(c.id) !== app.dataset.grade; });
    function set(ids, on) { ids.forEach(function (id) { if (String(id) !== app.dataset.grade) { apply[id] = on; } }); draw(); }
    return h('div.xs-card', {},
        h('div.xs-card-head', {}, h('h2', {}, 'Also apply to', h('small', {}, 'A grade gets only the subjects in its own setup. A tick shows it already has a timetable.')),
            h('div.d-flex.gap-2.flex-wrap', {},
                data.wings.map(function (w) {
                  return h('button.btn.btn-outline-primary', { type: 'button', onclick: function () { set(w.gradeIds, true); } }, 'Whole wing: ' + w.name);
                }),
                h('button.btn.btn-secondary', { type: 'button', onclick: function () { apply = {}; draw(); } }, 'Clear'))),
        h('div.xs-card-body', {}, h('div.xs-picks.mb-0', {}, others.map(function (c) {
          var box = h('input.form-check-input.m-0', { type: 'checkbox', checked: !!apply[c.id] });
          box.addEventListener('change', function () { apply[c.id] = box.checked; });
          return h('label.xs-pick', {}, box, c.name, data.filled.indexOf(c.id) !== -1 ? h('span.xs-done', { title: 'Has a timetable' }, icon('bi-check-circle-fill')) : null);
        }))));
  }

  function save(button) {
    var ids = Object.keys(apply).filter(function (id) { return apply[id]; }).map(Number);
    var replaces = ids.filter(function (id) { return data.filled.indexOf(id) !== -1; }).length;
    if (replaces && !window.confirm(replaces + ' of the ticked grades already have a timetable. Papers of the same subjects will be replaced. Continue?')) { return; }
    button.disabled = true;
    XS.post(base + '/save' + query, { rows: rows, applyGradeIds: ids }).then(function (r) {
      toastr.success(r.message, 'Saved');
      load();
    }).catch(function (e) { button.disabled = false; toastr.error(e.message, 'Not saved'); });
  }

  function draw() {
    var y = window.scrollY;
    var button = h('button.btn.btn-primary', { type: 'button' }, icon('bi-save2-fill'), ' Save timetable');
    button.addEventListener('click', function () { save(button); });
    app.replaceChildren(papersCard(), applyCard(),
        XS.can('edit') ? h('div.xs-bar', {}, h('div.xs-summary', {}, 'Papers of one grade cannot overlap', h('small', {}, 'Subjects of the same optional group may share a time.')), button) : h('div'));
    window.scrollTo(0, y);
  }

  load();
});

/* Optional Subject Choice: one dropdown per optional group for every student of the grade. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('scApp');
  if (!app) { return; }
  var h = XS.h, select = XS.select, icon = XS.icon, num = XS.number;
  var query = '?grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var base = app.dataset.base;
  var data, picked, changed, section = '', search = '', onlyMissing = false, bodyEl, countEl, stateEl;

  window.addEventListener('beforeunload', function (e) { if (changed && changed.size) { e.preventDefault(); e.returnValue = ''; } });

  function key(student, group) { return student.id + '|' + group.code; }
  function load() {
    XS.request(base + '/data' + query).then(function (d) {
      data = d; picked = {}; changed = new Set();
      d.students.forEach(function (s) {
        d.groups.forEach(function (g) {
          var mine = s.choices[g.code] || [], slots = [];
          for (var i = 0; i < g.chooseCount; i++) { slots.push(mine[i] || null); }
          picked[key(s, g)] = slots;
        });
      });
      draw();
    }).catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }

  function complete(student) {
    return data.groups.every(function (g) { return picked[key(student, g)].every(function (v) { return v !== null; }); });
  }
  function shown() {
    var text = search.toLowerCase();
    return data.students.filter(function (s) {
      return (!section || s.section === section)
          && (!text || (s.name + ' ' + s.fatherName + ' ' + s.srNo).toLowerCase().indexOf(text) !== -1)
          && (!onlyMissing || !complete(s));
    });
  }
  function status() {
    var missing = data.students.filter(function (s) { return !complete(s); }).length;
    countEl.replaceChildren(document.createTextNode(missing ? missing + ' of ' + data.students.length + ' students still to choose' : 'All ' + data.students.length + ' students have chosen'),
        h('small', {}, changed.size ? 'Unsaved changes' : 'No unsaved changes'));
    stateEl.textContent = shown().length + ' shown';
  }
  function set(student, group, slot, value) {
    picked[key(student, group)][slot] = value;
    changed.add(key(student, group));
  }

  function rows() {
    bodyEl.replaceChildren.apply(bodyEl, shown().map(function (s) {
      return h('tr', {},
          h('td', {}, s.name),
          h('td', {}, s.fatherName),
          h('td', {}, s.section),
          h('td', {}, s.srNo),
          data.groups.map(function (g) {
            return h('td', {}, picked[key(s, g)].map(function (value, slot) {
              return select('form-select' + (value === null ? '.xs-missing' : '') + (slot ? '.mt-1' : ''), value,
                  [['', 'Not chosen']].concat(g.subjects.map(function (o) { return [String(o.id), o.name]; })),
                  function (v) { set(s, g, slot, num(v)); outline(); status(); },
                  { 'aria-label': g.name + ' for ' + s.name, disabled: !XS.can('edit') });
            }));
          }));
    }));
    status();
  }
  /* Keeps the orange outline on empty boxes only. */
  function outline() {
    bodyEl.querySelectorAll('select').forEach(function (el) { el.classList.toggle('xs-missing', el.value === ''); });
  }

  function setAll(group, value) {
    var list = shown();
    if (!list.length) { toastr.info('No students are shown.'); return; }
    var id = num(value);
    var other = list.filter(function (s) { var v = picked[key(s, group)][0]; return v !== null && v !== id; }).length;
    if (!other || window.confirm(other + ' of the ' + list.length + ' students shown already have a different subject in ' + group.name + '. Change them? Nothing is saved until you press Save.')) {
      list.forEach(function (s) { set(s, group, 0, id); });
    }
    draw();
  }

  function save(button) {
    var list = [];
    changed.forEach(function (k) {
      var at = k.indexOf('|');
      list.push({ studentId: Number(k.slice(0, at)), groupCode: k.slice(at + 1), subjectIds: picked[k].filter(function (v) { return v !== null; }) });
    });
    if (!list.length) { toastr.info('Nothing has changed.'); return; }
    button.disabled = true;
    XS.post(base + '/save' + query, { choices: list }).then(function (r) {
      toastr.success(r.message, 'Saved');
      load();
    }).catch(function (e) { button.disabled = false; toastr.error(e.message, 'Not saved'); });
  }

  function draw() {
    if (!data.groups.length) {
      app.replaceChildren(h('div.alert.alert-info', {}, 'This grade has no optional groups in this session, so there is nothing to choose. Add a group in ', h('a', { href: base.replace(/choices$/, 'setup') }, 'Grade Exam Setup'), ' if students pick between subjects.'));
      return;
    }
    if (!data.students.length) {
      app.replaceChildren(h('div.alert.alert-info', {}, 'This grade has no active students in this session.'));
      return;
    }
    var sections = data.students.map(function (s) { return s.section; }).filter(function (v, i, a) { return a.indexOf(v) === i; });
    var searchBox = h('input.form-control', { type: 'search', placeholder: 'Search name, father or S.R. No.', value: search, 'aria-label': 'Search students' });
    searchBox.addEventListener('input', function () { search = searchBox.value; rows(); });
    var missingBox = h('input.form-check-input.m-0', { type: 'checkbox', checked: onlyMissing });
    missingBox.addEventListener('change', function () { onlyMissing = missingBox.checked; rows(); });
    var filters = h('div.xs-filters', {},
        select('form-select', section, [['', 'All sections']].concat(sections.map(function (s) { return [s, 'Section ' + s]; })),
            function (v) { section = v; rows(); }, { 'aria-label': 'Section' }),
        searchBox,
        h('label.xs-check.pb-0', {}, missingBox, 'Only not chosen'),
        XS.can('edit') ? data.groups.filter(function (g) { return g.chooseCount === 1; }).map(function (g) {
          return select('form-select', '', [['', 'Set all shown: ' + g.name]].concat(g.subjects.map(function (o) { return [String(o.id), o.name]; })),
              function (v) { if (v) { setAll(g, v); } }, { 'aria-label': 'Set all shown for ' + g.name });
        }) : null);
    bodyEl = h('tbody', {});
    stateEl = h('span.small.text-muted');
    countEl = h('div.xs-summary', { 'aria-live': 'polite' });
    var saveButton = h('button.btn.btn-primary', { type: 'button' }, icon('bi-save2-fill'), ' Save choices');
    saveButton.addEventListener('click', function () { save(saveButton); });
    app.replaceChildren(
        h('div.mb-4', {},
            h('div.card-header.d-flex.justify-content-between.align-items-center', {}, h('span.fs-5', {}, 'Students'), stateEl),
            h('hr.mt-2', {}),
            h('div', {}, filters, h('div.xs-scroll', {}, h('table.table.table-bordered.table-striped.table-hover.table-sm.align-middle', {},
                h('thead', {}, h('tr', {}, h('th', {}, 'Student'), h('th', {}, 'Father Name'), h('th', {}, 'Section'), h('th', {}, 'S.R. No.'),
                    data.groups.map(function (g) { return h('th', {}, g.name + (g.chooseCount > 1 ? ' (choose ' + g.chooseCount + ')' : '')); }))),
                bodyEl)))),
        h('div.xs-bar', {}, countEl, XS.can('edit') ? saveButton : null));
    rows();
  }

  load();
});

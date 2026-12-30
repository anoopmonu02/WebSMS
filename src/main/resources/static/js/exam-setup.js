/* Grade Exam Setup: one grade, one exam. The whole setup is edited here and saved in one go. */
document.addEventListener('DOMContentLoaded', function () {
  'use strict';
  var app = document.getElementById('xsApp');
  if (!app) { return; }
  var h = XS.h, select = XS.select, icon = XS.icon, num = XS.number;
  var query = '?exam=' + app.dataset.exam + '&grade=' + app.dataset.grade + '&medium=' + app.dataset.medium;
  var base = app.dataset.base;
  var lists, setup, dirty = false, saved = false, seq = 0, summaryEl;
  var folded = new WeakSet();   /* subjects shown as one summary line */

  /* Row actions in the same solid buttons the other screens use: red bin to remove, outline to move or fold. */
  function iconButton(name, title, onclick, tone) {
    return h('button.btn.' + (tone === 'danger' ? 'btn-danger' : 'btn-outline-secondary'),
        { type: 'button', title: title, 'aria-label': title, onclick: onclick }, icon(tone === 'danger' ? 'bi-trash3-fill' : name));
  }

  function key() { seq += 1; return 'k' + seq; }
  function byId(list, id) { return list.filter(function (x) { return String(x.id) === String(id); })[0]; }
  function changed() { dirty = true; refreshSummary(); }
  function redraw() { dirty = true; draw(); }
  window.addEventListener('beforeunload', function (e) { if (dirty) { e.preventDefault(); e.returnValue = ''; } });

  function load() {
    XS.request(base + '/data' + query).then(function (data) {
      lists = data; setup = data.setup; saved = data.saved; dirty = false;
      prepare();
      draw();
    }).catch(function (e) { app.replaceChildren(h('div.alert.alert-danger', {}, e.message)); });
  }
  function prepare() {
    setup.groups = setup.groups || [];
    setup.subjects = setup.subjects || [];
    setup.subjects.forEach(function (s) { s.parts = s.parts || []; });
    if (setup.subjects.length > 3) { setup.subjects.forEach(function (s) { folded.add(s); }); }
  }

  /* "Compulsory · Theory 70 + Practical 30 · pass 33" */
  function describe(s) {
    var group = setup.groups.filter(function (g) { return g.key === s.groupKey; })[0];
    var text = [s.optional ? 'Optional: ' + (group && group.name || 'unnamed group') : 'Compulsory'];
    if (hasPapers(s)) {
      text.push(s.parts.map(function (p) {
        var part = byId(lists.parts, p.partId);
        return (part ? part.name : 'Paper') + ' ' + (p.maxMarks === null ? '?' : p.maxMarks);
      }).join(' + '));
    }
    if (!isGraded(s) && s.passMarks !== null) { text.push('pass ' + s.passMarks); }
    if (isGraded(s) && s.gradeEntry === 'DIRECT') { text.push('grade typed directly'); }
    return text.join(' \u00b7 ');
  }

  /* Suggested pass marks: the grade pass percent of the maximum, rounded down. */
  function suggest(max) {
    var percent = num(setup.passPercent), m = num(max);
    return percent === null || m === null ? null : Math.floor(m * percent / 100 + 1e-9);
  }
  function total(subject) {
    return subject.parts.reduce(function (sum, p) { return Math.round((sum + (num(p.maxMarks) || 0)) * 100) / 100; }, 0);
  }
  function isGraded(s) { var m = byId(lists.subjects, s.subjectId); return !!m && m.type === 'GRADE'; }
  function hasPapers(s) { return !isGraded(s) || s.gradeEntry === 'FROM_MARKS'; }
  function newPart(used) {
    var free = lists.parts.filter(function (p) { return p.active && used.indexOf(String(p.id)) === -1; })[0];
    return { partId: free ? free.id : null, maxMarks: null, passMarks: null, entryMode: 'TOTAL', allowHalfMarks: false, components: [] };
  }
  function newSubject(id) {
    var master = byId(lists.subjects, id);
    var graded = master && master.type === 'GRADE';
    return { subjectId: id, optional: false, groupKey: null, countsInTotal: !graded, countsForResult: true, passMarks: null,
             gradeEntry: graded ? 'DIRECT' : null, gradeScaleId: null, parts: graded ? [] : [newPart([])] };
  }

  /* ── Small field builders ─────────────────────────────────────────────── */
  function field(label, control, cls) { return h('label.xs-field' + (cls ? '.' + cls : ''), {}, label, control); }
  function numberInput(obj, prop, attrs, after) {
    var el = h('input.form-control', Object.assign({ type: 'number', step: 'any', min: '0', value: obj[prop] === null || obj[prop] === undefined ? '' : obj[prop] }, attrs || {}));
    el.addEventListener('input', function () { obj[prop] = num(el.value); if (after) { after(); } changed(); });
    return el;
  }
  function check(label, obj, prop, attrs, after) {
    var box = h('input.form-check-input.m-0', Object.assign({ type: 'checkbox', checked: !!obj[prop] }, attrs || {}));
    box.addEventListener('change', function () { obj[prop] = box.checked; if (after) { after(); } changed(); });
    return h('label.xs-check', {}, box, label);
  }
  function scaleOptions(type, blank, current) {
    return [['', blank]].concat(lists.scales.filter(function (s) { return s.type === type && (s.active || s.id === current); })
        .map(function (s) { return [String(s.id), s.name]; }));
  }
  function card(title, hint, actions, body) {
    return h('div.mb-4', {},
        h('div.card-header.d-flex.justify-content-between.align-items-center.flex-wrap.gap-2', {},
            h('span.fs-5', {}, title), h('div.d-flex.gap-2.flex-wrap', {}, actions)),
        h('hr.mt-2', {}),
        hint ? h('div.form-text.mb-2', {}, hint) : null,
        h('div', {}, body));
  }
  function addButton(label, onclick) { return h('button.btn.btn-success', { type: 'button', onclick: onclick }, icon('bi-node-plus-fill'), ' ' + label); }

  /* ── Sections ─────────────────────────────────────────────────────────── */
  function settingsCard() {
    return card('Grade settings', 'Roll numbers, scales and ranks for this grade.', [copyControl()], h('div.xs-grid', {},
        field('First roll number', numberInput(setup, 'rollNoStart', { min: '1', step: '1', placeholder: 'e.g. 501' })),
        field('Roll number order', select('form-select', setup.rollNoOrder,
            [['SECTION_SR_NO', 'Section, then S.R. No.'], ['SECTION_NAME', 'Section, then name']], function (v) { setup.rollNoOrder = v; changed(); })),
        field('Grade scale', select('form-select', setup.gradeScaleId, scaleOptions('GRADE', 'None', setup.gradeScaleId),
            function (v) { setup.gradeScaleId = num(v); redraw(); })),
        field('Division scale', select('form-select', setup.divisionScaleId, scaleOptions('DIVISION', 'No division', setup.divisionScaleId),
            function (v) { setup.divisionScaleId = num(v); changed(); })),
        field('Pass percent', numberInput(setup, 'passPercent', { max: '100' })),
        field('Give ranks up to', numberInput(setup, 'rankTopN', { min: '1', step: '1', placeholder: 'No ranks' }))));
  }

  function copyControl() {
    var sources = lists.sources.filter(function (s) {
      return !(String(s.examId) === app.dataset.exam && String(s.gradeId) === app.dataset.grade && String(s.mediumId) === app.dataset.medium);
    });
    if (!XS.can('edit') || !sources.length) { return null; }
    return select('form-select', '', [['', 'Copy from another setup…']].concat(sources.map(function (s) { return [String(s.id), s.label]; })),
        function (id) {
          if (!id) { return; }
          if (setup.subjects.length && !confirm('The copied setup replaces the settings and subjects shown here. Nothing is saved until you press Save. Continue?')) {
            draw();
            return;
          }
          XS.request(base + '/copy/' + id).then(function (data) { setup = data; prepare(); redraw(); })
              .catch(function (e) { toastr.error(e.message, 'Error'); });
        }, { style: 'max-width:320px', 'aria-label': 'Copy from another setup' });
  }

  function groupsCard() {
    var body = setup.groups.length ? h('div.xs-scroll', {}, h('table.table.table-bordered.table-striped.table-sm.align-middle.mb-2', {},
        h('thead', {}, h('tr', {}, h('th', {}, 'Group name'), h('th', {}, 'Student chooses'), h('th', {}, 'Subjects in group'), h('th'))),
        h('tbody', {}, setup.groups.map(function (g) {
          var name = h('input.form-control', { value: g.name || '', maxlength: '100', placeholder: 'e.g. Urdu or Sanskrit' });
          name.addEventListener('input', function () { g.name = name.value; changed(); });
          name.addEventListener('change', draw);
          var members = setup.subjects.filter(function (s) { return s.optional && s.groupKey === g.key; })
              .map(function (s) { var m = byId(lists.subjects, s.subjectId); return m ? m.name : ''; }).join(', ');
          return h('tr', {},
              h('td', {}, name),
              h('td', { style: 'width:130px' }, numberInput(g, 'chooseCount', { min: '1', step: '1' })),
              h('td.text-muted', {}, members || 'None yet'),
              h('td', { style: 'width:40px' }, iconButton('bi-trash3', 'Remove group', function () {
                setup.groups.splice(setup.groups.indexOf(g), 1);
                setup.subjects.forEach(function (s) { if (s.groupKey === g.key) { s.optional = false; s.groupKey = null; } });
                redraw();
              }, 'danger')));
        }))))
        : h('p.xs-empty', {}, 'No optional groups. Add one only if students choose between subjects.');
    return card('Optional groups', 'A student takes the chosen number of subjects from each group.', [addButton('Add group', function () {
      setup.groups.push({ key: key(), code: null, name: '', chooseCount: 1 }); redraw();
    })], body);
  }

  function componentsBox(part) {
    var sumEl = h('span.small.text-muted');
    function sum() {
      var s = part.components.reduce(function (t, c) { return Math.round((t + (num(c.maxMarks) || 0)) * 100) / 100; }, 0);
      sumEl.textContent = 'Items add up to ' + s + ' of ' + (part.maxMarks === null ? '?' : part.maxMarks);
    }
    sum();
    return h('div.xs-items', {},
        part.components.map(function (c, i) {
          var label = h('input.form-control', { value: c.label || '', maxlength: '50', placeholder: 'e.g. Question ' + (i + 1) });
          label.addEventListener('input', function () { c.label = label.value; changed(); });
          return h('div.xs-item', {}, label, numberInput(c, 'maxMarks', { placeholder: 'Marks' }, sum),
              iconButton('bi-x-lg', 'Remove item', function () { part.components.splice(i, 1); redraw(); }, 'danger'));
        }),
        h('div.d-flex.align-items-center.gap-3', {}, addButton('Add item', function () { part.components.push({ label: '', maxMarks: null }); redraw(); }), sumEl));
  }

  function papers(subject, graded, onTotal) {
    var used = subject.parts.map(function (p) { return String(p.partId); });
    var rows = [];
    subject.parts.forEach(function (p, i) {
      var pass = graded ? null : numberInput(p, 'passMarks', { 'aria-label': 'Paper pass marks' });
      /* Keep the suggested pass marks up to date until the user types their own. */
      var max = numberInput(p, 'maxMarks', { 'aria-label': 'Maximum marks' });
      var before = p.maxMarks;
      max.addEventListener('input', function () {
        if (pass && (p.passMarks === null || p.passMarks === suggest(before))) { p.passMarks = suggest(p.maxMarks); pass.value = p.passMarks === null ? '' : p.passMarks; }
        before = p.maxMarks;
        onTotal();
      });
      rows.push(h('tr', {},
          h('td', {}, select('form-select', p.partId,
              [['', 'Select']].concat(lists.parts.filter(function (x) { return x.active || x.id === p.partId; }).map(function (x) { return [String(x.id), x.name]; })),
              function (v) { p.partId = num(v); changed(); }, { 'aria-label': 'Paper type' })),
          h('td', {}, max),
          graded ? null : h('td', {}, pass),
          /* New papers take one total. The choice stays only for a paper already set item by item, to switch it back. */
          h('td', {}, p.entryMode !== 'COMPONENTS' ? 'One total' : select('form-select', p.entryMode, [['TOTAL', 'One total'], ['COMPONENTS', 'Item by item']],
              function (v) { p.entryMode = v; if (v === 'COMPONENTS' && !p.components.length) { p.components.push({ label: '', maxMarks: null }); } redraw(); }, { 'aria-label': 'Marks entry' })),
          h('td', {}, check('Allow', p, 'allowHalfMarks')),
          h('td', { style: 'width:40px' }, iconButton('bi-trash3', 'Remove paper', function () { subject.parts.splice(i, 1); redraw(); }, 'danger'))));
      if (p.entryMode === 'COMPONENTS') { rows.push(h('tr', {}, h('td', { colspan: graded ? '5' : '6' }, componentsBox(p)))); }
    });
    return h('div', {},
        h('div.xs-scroll', {}, h('table.table.table-bordered.table-striped.table-sm.align-middle.mb-2', {},
            h('thead', {}, h('tr', {}, h('th', {}, 'Paper'), h('th', {}, 'Max marks'), graded ? null : h('th', {}, 'Pass marks'),
                h('th', {}, 'Marks entry'), h('th', {}, 'Half marks'), h('th'))),
            h('tbody', {}, rows))),
        h('div.mt-2', {}, addButton('Add paper', function () { subject.parts.push(newPart(used)); redraw(); })));
  }

  function subjectCard(s, index) {
    var master = byId(lists.subjects, s.subjectId);
    var graded = isGraded(s);
    var totalEl = h('span.xs-tag');
    var passInput = graded ? null : numberInput(s, 'passMarks', {});
    var lastTotal = total(s);
    function showTotal() { totalEl.textContent = hasPapers(s) ? 'Total ' + total(s) : 'Grade only'; }
    function onTotal() {
      var now = total(s);
      if (passInput && (s.passMarks === null || s.passMarks === suggest(lastTotal))) { s.passMarks = now ? suggest(now) : null; passInput.value = s.passMarks === null ? '' : s.passMarks; }
      lastTotal = now;
      showTotal();
      refreshSummary();
    }
    showTotal();

    var typeValue = s.optional ? 'G:' + s.groupKey : 'C';
    var typeOptions = [['C', 'Compulsory']].concat(setup.groups.map(function (g) { return ['G:' + g.key, 'Optional: ' + (g.name || 'unnamed group')]; }));
    var taken = setup.subjects.map(function (x) { return String(x.subjectId); });
    var subjectOptions = lists.subjects.filter(function (x) { return x.id === s.subjectId || (x.active && taken.indexOf(String(x.id)) === -1); })
        .map(function (x) { return [String(x.id), x.name]; });

    function move(step) { var list = setup.subjects; list.splice(index, 1); list.splice(index + step, 0, s); redraw(); }

    var options = h('div.xs-options', {},
        field('Type', select('form-select', typeValue, typeOptions, function (v) {
          s.optional = v !== 'C'; s.groupKey = s.optional ? v.slice(2) : null; redraw();
        })),
        graded ? field('Grade is entered', select('form-select', s.gradeEntry, [['DIRECT', 'Directly'], ['FROM_MARKS', 'From marks']], function (v) {
          s.gradeEntry = v; if (v === 'FROM_MARKS' && !s.parts.length) { s.parts.push(newPart([])); } redraw();
        })) : field('Subject pass marks', passInput, 'xs-narrow'),
        graded ? field('Grade scale', select('form-select', s.gradeScaleId, scaleOptions('GRADE', 'Same as grade', s.gradeScaleId),
            function (v) { s.gradeScaleId = num(v); changed(); })) : null,
        graded ? null : check('Counts in total', s, 'countsInTotal'),
        check('Affects pass / fail', s, 'countsForResult'));

    var closed = folded.has(s);
    return h('div.xs-subject' + (closed ? '.is-closed' : ''), {},
        h('div.xs-subject-head', {},
            iconButton(closed ? 'bi-chevron-right' : 'bi-chevron-down', (closed ? 'Open ' : 'Close ') + (master ? master.name : 'subject'), function () {
              if (closed) { folded.delete(s); } else { folded.add(s); }
              var was = dirty; draw(); dirty = was; refreshSummary();
            }),
            h('span.xs-num', {}, index + 1),
            select('form-select', s.subjectId, subjectOptions, function (v) {
              var fresh = newSubject(num(v));
              if (isGraded(fresh) === graded) { s.subjectId = fresh.subjectId; } else { setup.subjects[index] = Object.assign(fresh, { optional: s.optional, groupKey: s.groupKey }); }
              redraw();
            }, { 'aria-label': 'Subject' }),
            graded ? h('span.xs-tag', {}, 'Graded') : null,
            totalEl,
            closed ? h('span.xs-brief', {}, describe(s)) : null,
            h('div.xs-tools', {},
                index > 0 ? iconButton('bi-arrow-up', 'Move up', function () { move(-1); }) : null,
                index < setup.subjects.length - 1 ? iconButton('bi-arrow-down', 'Move down', function () { move(1); }) : null,
                iconButton('bi-trash3', 'Remove ' + (master ? master.name : 'subject'), function () { setup.subjects.splice(index, 1); redraw(); }, 'danger'))),
        closed ? null : h('div.xs-subject-body', {}, options, hasPapers(s) ? papers(s, graded, onTotal) : h('p.xs-empty', {}, 'No papers: the grade is typed directly.')));
  }

  function subjectsCard() {
    var panel = h('div.d-none.mb-3');
    function openPicker() {
      var taken = setup.subjects.map(function (x) { return String(x.subjectId); });
      var free = lists.subjects.filter(function (x) { return x.active && taken.indexOf(String(x.id)) === -1; });
      if (!free.length) { toastr.info('Every subject is already added. New subjects are created in Global Settings > Subjects.'); return; }
      var boxes = free.map(function (x) {
        var box = h('input.form-check-input.m-0', { type: 'checkbox', value: x.id });
        return { box: box, el: h('label.xs-pick', {}, box, x.name, x.type === 'GRADE' ? h('span.xs-done.small', {}, 'Graded') : null) };
      });
      panel.replaceChildren(
          h('div.xs-picks', {}, boxes.map(function (b) { return b.el; })),
          h('div.d-flex.gap-2', {},
              h('button.btn.btn-primary', { type: 'button', onclick: function () {
                var picked = boxes.filter(function (b) { return b.box.checked; });
                if (!picked.length) { toastr.info('Tick the subjects to add.'); return; }
                picked.forEach(function (b) { setup.subjects.push(newSubject(num(b.box.value))); });
                redraw();
              } }, 'Add ticked subjects'),
              h('button.btn.btn-info', { type: 'button', onclick: function () { panel.classList.add('d-none'); } }, 'Cancel')));
      panel.classList.remove('d-none');
    }
    var body = [panel, setup.subjects.length ? setup.subjects.map(subjectCard)
        : h('p.xs-empty', {}, 'No subjects yet. Press "Add subjects" and tick the ones this grade takes.')];
    var allClosed = setup.subjects.every(function (s) { return folded.has(s); });
    var toggle = setup.subjects.length > 1 ? h('button.btn.btn-info', { type: 'button', onclick: function () {
      setup.subjects.forEach(function (s) { if (allClosed) { folded.delete(s); } else { folded.add(s); } });
      var was = dirty; draw(); dirty = was; refreshSummary();
    } }, allClosed ? 'Open all' : 'Close all') : null;
    return card('Subjects and papers', 'Listed in the order they print.', [toggle, addButton('Add subjects', openPicker)], body);
  }

  /* "5 compulsory + choose 1 of 2 = 6 subjects · total 600" */
  function refreshSummary() {
    if (!summaryEl) { return; }
    var compulsory = setup.subjects.filter(function (s) { return !s.optional; });
    var parts = [compulsory.length + ' compulsory'];
    var count = compulsory.length;
    var marks = compulsory.reduce(function (sum, s) { return sum + (s.countsInTotal && !isGraded(s) ? total(s) : 0); }, 0);
    setup.groups.forEach(function (g) {
      var members = setup.subjects.filter(function (s) { return s.optional && s.groupKey === g.key; });
      var n = num(g.chooseCount) || 0;
      parts.push('choose ' + n + ' of ' + members.length);
      count += n;
      marks += members.filter(function (s) { return s.countsInTotal && !isGraded(s); }).map(total)
          .sort(function (a, b) { return b - a; }).slice(0, n).reduce(function (a, b) { return a + b; }, 0);
    });
    summaryEl.replaceChildren(document.createTextNode(parts.join(' + ') + ' = ' + count + ' subjects \u00b7 total ' + Math.round(marks * 100) / 100),
        h('small', {}, dirty ? 'Unsaved changes' : saved ? 'Saved' : 'Not saved yet'));
  }

  function payload() {
    return Object.assign({}, setup, { subjects: setup.subjects.map(function (s) {
      return Object.assign({}, s, { parts: hasPapers(s) ? s.parts.map(function (p) {
        return Object.assign({}, p, { components: p.entryMode === 'COMPONENTS' ? p.components : [] });
      }) : [] });
    }) });
  }

  function save(button) {
    button.disabled = true;
    XS.post(base + '/save' + query, payload()).then(function (r) {
      toastr.success(r.message, 'Saved');
      load();
    }).catch(function (e) { button.disabled = false; toastr.error(e.message, 'Not saved'); });
  }

  function bar() {
    summaryEl = h('div.xs-summary', { 'aria-live': 'polite' });
    var saveButton = h('button.btn.btn-primary', { type: 'button' }, icon('bi-save2-fill'), ' Save setup');
    saveButton.addEventListener('click', function () { save(saveButton); });
    return h('div.xs-bar', {}, summaryEl, h('div.d-flex.gap-2', {},
        saved && XS.can('delete') ? h('button.btn.btn-danger', { type: 'button', onclick: function () {
          if (!confirm('Delete this grade setup? Its subjects, papers and marks are removed. The timetable is kept.')) { return; }
          XS.post(base + '/delete' + query).then(function (r) { toastr.success(r.message, 'Deleted'); load(); })
              .catch(function (e) { toastr.error(e.message, 'Error'); });
        } }, icon('bi-trash3-fill'), ' Delete setup') : null,
        XS.can('edit') ? saveButton : null));
  }

  function draw() {
    var y = window.scrollY;
    app.replaceChildren(settingsCard(), groupsCard(), subjectsCard(), bar());
    refreshSummary();
    window.scrollTo(0, y);
  }

  load();
});

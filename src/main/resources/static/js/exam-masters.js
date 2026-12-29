/* Shared behaviour of the Examination master screens. */
(function () {
  'use strict';

  function byId(id) { return document.getElementById(id); }

  document.addEventListener('click', function (e) {
    // Open / close the "add" panel.
    if (e.target.closest('[data-toggle-add]')) {
      byId('addPanel').classList.toggle('open');
      return;
    }
    // Swap a row between view and edit.
    var btn = e.target.closest('[data-edit]');
    if (btn) {
      var editRow = byId('edit-row-' + btn.dataset.edit);
      editRow.classList.toggle('d-none');
      editRow.previousElementSibling.classList.toggle('d-none');
    }
  });

  document.addEventListener('input', function (e) {
    if (!e.target.matches('[data-search]')) { return; }
    var query = e.target.value.trim().toLowerCase();
    document.querySelectorAll('#' + e.target.dataset.search + ' > .row-view').forEach(function (row) {
      var match = row.dataset.name.indexOf(query) !== -1;
      row.classList.toggle('d-none', !match);
      var edit = row.nextElementSibling;
      if (edit && edit.classList.contains('row-edit')) { edit.classList.add('d-none'); }
    });
  });

  // Delete forms carry data-confirm with the question to ask.
  document.addEventListener('submit', function (e) {
    var form = e.target;
    if (!form.dataset.confirm) { return; }
    e.preventDefault();
    SG.confirm({ title: 'Delete?', message: form.dataset.confirm, tone: 'danger', confirmText: 'Delete' })
      .then(function (ok) { if (ok) { form.submit(); } });
  });
})();

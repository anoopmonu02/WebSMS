/* Band grid on the grade / division scale form. The server repeats every check. */
(function () {
  'use strict';
  var rows = document.getElementById('bandRows');
  var hint = document.getElementById('bandHint');
  var type = document.getElementById('scaleType');

  // Field names must run 0,1,2... so the server reads every row.
  function renumber() {
    rows.querySelectorAll('.band-row').forEach(function (row, i) {
      row.querySelectorAll('input').forEach(function (input) {
        var field = input.dataset.field || input.name.split('.').pop();
        input.name = 'bands[' + i + '].' + field;
        input.id = 'bands' + i + '.' + field;
      });
    });
  }

  function check() {
    var bands = [];
    rows.querySelectorAll('.band-row').forEach(function (row) {
      var min = row.querySelector('.band-min').value;
      var max = row.querySelector('.band-max').value;
      if (min !== '' && max !== '') { bands.push({ min: Number(min), max: Number(max) }); }
    });
    bands.sort(function (a, b) { return a.min - b.min; });
    var grade = type.value === 'GRADE';
    var message = '';
    bands.forEach(function (b, i) {
      if (message) { return; }
      if (b.min > b.max) { message = 'From % is higher than To % in one row.'; return; }
      if (i === 0) { return; }
      var previous = bands[i - 1];
      if (b.min <= previous.max) { message = 'Bands overlap around ' + b.min + '%.'; }
      else if (grade && b.min - previous.max > 1) { message = 'Gap between ' + previous.max + '% and ' + b.min + '%.'; }
    });
    if (!message && grade && bands.length && (bands[0].min !== 0 || bands[bands.length - 1].max !== 100)) {
      message = 'A grade scale must cover 0 to 100.';
    }
    hint.textContent = message;
  }

  document.getElementById('addBand').addEventListener('click', function () {
    var template = document.getElementById('bandTemplate').content;
    rows.appendChild(document.importNode(template.querySelector('.band-row'), true));
    renumber();
    rows.lastElementChild.querySelector('input').focus();
  });
  rows.addEventListener('click', function (e) {
    var remove = e.target.closest('.band-remove');
    if (!remove) { return; }
    remove.closest('.band-row').remove();
    renumber();
    check();
  });
  rows.addEventListener('input', check);
  type.addEventListener('change', check);
  check();
})();

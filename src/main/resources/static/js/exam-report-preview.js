/* Shows an exam print on the selection page itself and prints only the sheets.
   The print page is fetched and put into the frame as its own document, so the menu never prints and the
   site's rule against framing pages stays as it is. */
(function () {
  var form = document.getElementById('rpForm');
  /* Before a grade is chosen the filters are on screen but there is no preview area yet. */
  if (!form || !document.getElementById('rpPanel')) return;
  var panel = document.getElementById('rpPanel');
  var frame = document.getElementById('rpFrame');
  var printButton = document.getElementById('rpPrint');
  var message = document.getElementById('rpMessage');
  var latest = 0;
  var data = document.getElementById('rpData');
  var table = null;

  function dropTable() {
    data.classList.add('d-none');
    if (table) table.destroy();
    table = null;
    ['rpTableSlot', 'rpExport', 'rpPages'].forEach(function (id) { document.getElementById(id).textContent = ''; });
    $('#rpSearch').off('input').val('');
    $('#rpLength').off('change').val('25');
  }

  /* Prints a document from a hidden frame. */
  function printPage(copy) {
    copy.querySelectorAll('.toolbar').forEach(function (bar) { bar.remove(); });
    var old = document.getElementById('rpTablePrint');
    if (old) old.remove();
    var hidden = document.createElement('iframe');
    hidden.id = 'rpTablePrint';
    hidden.style.cssText = 'position:fixed;width:0;height:0;border:0';
    hidden.onload = function () {
      hidden.contentWindow.focus();
      hidden.contentWindow.print();
    };
    hidden.srcdoc = '<!DOCTYPE html>' + copy.documentElement.outerHTML;
    document.body.appendChild(hidden);
  }

  /* Prints the toppers alone, under the report's own heading, with every row whatever page is on screen. */
  function printToppers(page) {
    var copy = page.cloneNode(true);
    var sheet = copy.querySelector('.sheet');
    var keep = [sheet.querySelector('h1'), sheet.querySelector('.meta'), sheet.querySelector('#toppers')];
    sheet.textContent = '';
    keep.forEach(function (part) { sheet.appendChild(part); });
    printPage(copy);
  }

  /* The whole tabulation register, or the toppers of the result analysis. */
  function showTable(page) {
    var register = page.getElementById('register');
    var source = register || page.getElementById('toppersData');
    if (!source) return;
    var copy = document.importNode(source, true);
    copy.id = 'rpRows';
    copy.removeAttribute('hidden');
    copy.className = 'table table-sm list-table' + (register ? ' text-nowrap' : '');
    copy.style.width = '100%';
    document.getElementById('rpTableSlot').appendChild(copy);
    data.classList.add('rp-register');
    /* Initials chip as on the student list. Drawn by the style sheet, so it stays out of search and exports. */
    copy.querySelectorAll('.list-avatar').forEach(function (chip, i) {
      var words = chip.parentNode.querySelector('.list-name-text').textContent.trim().split(/\s+/);
      chip.setAttribute('data-initials', words.slice(0, 2).map(function (w) { return w.charAt(0); }).join('').toUpperCase());
      chip.classList.add('rp-tone' + (i % 6));
      var photo = chip.getAttribute('data-photo');
      if (!photo) return;
      var img = document.createElement('img');
      img.alt = '';
      img.loading = 'lazy';
      /* A photo that cannot be loaded leaves the initials showing. */
      img.addEventListener('error', function () { img.remove(); });
      img.src = copy.getAttribute('data-photos') + encodeURIComponent(photo);
      chip.appendChild(img);
    });
    data.classList.remove('d-none');
    var name = register ? 'Tabulation Register' : 'Toppers';
    document.getElementById('rpDataTitle').textContent = name;
    var printed = page.cloneNode(true);
    var box = document.querySelector('#xsPicker select[name="exam"]');
    var grade = document.querySelector('#xsPicker select[name="grade"]');
    var medium = document.querySelector('#xsPicker select[name="medium"]');
    table = initListDataTable({
      tableSelector: '#rpRows', searchInputSelector: '#rpSearch', exportSlotSelector: '#rpExport',
      lengthSelectSelector: '#rpLength', pageInfoSelector: '#rpInfo', paginationSelector: '#rpPages',
      itemLabel: 'students',
      exportTitle: name + ' - ' + box.options[box.selectedIndex].text.replace(/\s*\(.*\)$/, '') + ' - Grade '
          + grade.options[grade.selectedIndex].text + ' - ' + medium.options[medium.selectedIndex].text,
      /* Every column, the hidden father's name included. */
      exportColumns: ':not(.never)',
      /* The register is wide. */
      pdfOrientation: register ? 'landscape' : 'portrait',
      /* Text is never read by a spreadsheet as a formula. */
      exportBodyFormat: function (cell) {
        var holder = $('<div>').html(cell === null || cell === undefined ? '' : String(cell));
        /* From the name cell only the name goes out: no circle, photo or second line. */
        var name = holder.find('.list-name-text');
        var value = name.length ? name.text() : holder.text();
        return /^[=+\-@\t\r]/.test(value) ? '\'' + value : value;
      },
      dtOptions: { order: register ? [[2, 'asc'], [3, 'asc']] : [[0, 'asc']], scrollX: true, autoWidth: false,
        columnDefs: [{ targets: register ? 1 : 3, visible: false }] }
    });
    /* The shared print button prints only the page on screen; the register prints as its sheets, one per section. */
    var button = document.querySelector('#rpExport button[title="Print"]');
    if (button) $(button).off('click').on('click', function () {
      if (register) printPage(printed.cloneNode(true));
      else printToppers(printed);
    });
  }

  function say(text) {
    message.textContent = text;
    message.classList.toggle('d-none', !text);
  }

  function clear() {
    latest++;
    panel.classList.add('d-none');
    printButton.disabled = true;
    frame.removeAttribute('srcdoc');
    say('');
    dropTable();
  }

  /* A preview of another section or subject must not stay on screen. */
  form.addEventListener('change', clear);

  form.addEventListener('submit', function (event) {
    event.preventDefault();
    clear();
    var request = latest;
    var url = form.getAttribute('action') + '?' + new URLSearchParams(new FormData(form)).toString();
    fetch(url, { credentials: 'same-origin' }).then(function (response) {
      if (!response.ok || response.redirected) throw new Error();
      return response.text();
    }).then(function (html) {
      if (request !== latest) return;
      var page = new DOMParser().parseFromString(html, 'text/html');
      var bar = page.querySelector('.toolbar, .bar');
      /* The print pages explain problems and warnings in their top bar. */
      var warnings = Array.prototype.map.call(page.querySelectorAll('.toolbar .warn'), function (w) {
        return w.textContent.trim();
      }).join(' ');
      if (bar && !page.querySelector('.sheet, table')) {
        say(warnings || 'There is nothing to print for this choice.');
        return;
      }
      say(warnings);
      /* The register is read in the table alone, without a preview. */
      if (page.getElementById('register')) {
        showTable(page);
        return;
      }
      var untouched = page.cloneNode(true);
      var style = page.createElement('style');
      /* The toppers are in the table above; they stay on the printed sheet. */
      style.textContent = '.toolbar, .bar { display: none !important; } @media screen { .an-toppers { display: none; } }';
      page.head.appendChild(style);
      panel.classList.remove('d-none');
      showTable(untouched);
      frame.onload = function () {
        if (request === latest) printButton.disabled = false;
      };
      frame.srcdoc = '<!DOCTYPE html>' + page.documentElement.outerHTML;
    }).catch(function () {
      if (request === latest) say('The preview could not be loaded. Reload the page and try again.');
    });
  });

  printButton.addEventListener('click', function () {
    frame.contentWindow.focus();
    frame.contentWindow.print();
  });
})();

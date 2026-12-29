/* Small DOM helpers shared by the exam setup and timetable screens. */
window.XS = (function () {
  'use strict';
  /* h('input.form-control', {value: 'x', oninput: fn}, child, ...) - text is always set as text, never HTML. */
  function h(spec, attrs) {
    var parts = spec.split('.'), el = document.createElement(parts[0] || 'div');
    if (parts.length > 1) { el.className = parts.slice(1).join(' '); }
    Object.keys(attrs || {}).forEach(function (key) {
      var v = attrs[key];
      if (v === null || v === undefined || v === false) { return; }
      if (key.indexOf('on') === 0) { el.addEventListener(key.slice(2), v); }
      else if (key === 'value' || key === 'checked' || key === 'disabled') { el[key] = v; }
      else { el.setAttribute(key, v === true ? '' : v); }
    });
    for (var i = 2; i < arguments.length; i++) { add(el, arguments[i]); }
    return el;
  }
  function add(el, child) {
    if (child === null || child === undefined || child === false) { return; }
    if (Array.isArray(child)) { child.forEach(function (c) { add(el, c); }); return; }
    el.appendChild(typeof child === 'object' ? child : document.createTextNode(String(child)));
  }
  function select(cls, value, options, onchange, attrs) {
    var el = h('select.' + cls, Object.assign({ onchange: function () { onchange(el.value); } }, attrs || {}),
        options.map(function (o) { return h('option', { value: o[0] }, o[1]); }));
    el.value = value === null || value === undefined ? '' : String(value);
    return el;
  }
  function icon(name) { return h('i.bi.' + name, { 'aria-hidden': 'true' }); }
  function iconButton(name, title, onclick, cls) {
    return h('button.config-icon-btn' + (cls ? '.' + cls : ''), { type: 'button', title: title, 'aria-label': title, onclick: onclick }, icon(name));
  }
  /* The one way a student is shown: photo (or initials) in a circle, name, father's name under it. */
  var AVATAR_COLORS = ['#0ea5e9', '#7c3aed', '#d97706', '#16a34a', '#dc2626', '#0891b2'];
  function student(id, name, fatherName, photo) {
    var color = AVATAR_COLORS[id % AVATAR_COLORS.length];
    var initials = (name || '').trim().split(/\s+/).filter(Boolean).map(function (w) { return w[0]; }).slice(0, 2).join('').toUpperCase();
    var circle = h('span.xs-avatar', { style: 'background:' + color + '22;color:' + color, 'aria-hidden': 'true' }, initials);
    var folder = document.querySelector('[data-photos]');
    if (photo && folder) {
      var img = h('img', { alt: '', loading: 'lazy', src: folder.dataset.photos + encodeURIComponent(photo) });
      /* A photo that cannot be loaded leaves the initials showing. */
      img.addEventListener('error', function () { img.remove(); });
      circle.appendChild(img);
    }
    return h('div.xs-student', {}, circle, h('div', {}, h('strong', {}, name), h('small', {}, fatherName)));
  }
  function request(url, options) {
    return fetch(url, options).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (body) {
        if (!r.ok || r.redirected) { throw new Error(body.error || 'The request could not be completed.'); }
        return body;
      });
    });
  }
  function post(url, body) {
    return request(url, { method: 'POST', headers: body ? { 'Content-Type': 'application/json' } : {}, body: body ? JSON.stringify(body) : null });
  }
  function can(what) { return !!document.querySelector('#xsAccess [data-can="' + what + '"]'); }
  function number(v) { return v === '' || v === null || v === undefined || isNaN(Number(v)) ? null : Number(v); }
  /* The selector bar reloads the page once all three are chosen. */
  document.addEventListener('change', function (e) {
    var form = e.target.closest('#xsPicker');
    if (form && Array.prototype.every.call(form.querySelectorAll('select[required]'), function (s) { return s.value; })) { form.submit(); }
  });
  return { h: h, select: select, icon: icon, iconButton: iconButton, student: student, request: request, post: post, can: can, number: number };
})();

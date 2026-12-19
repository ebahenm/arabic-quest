// Persist display choices on this device, independent of account reading history.
const root = document.documentElement;
const control = id => document.getElementById(id);
const key = 'library.display.v1';

export function setupSettings(reflow, vowels) {
  let saved;
  try { saved = JSON.parse(localStorage.getItem(key)); } catch { /* Optional preference storage. */ }
  const themes = [...document.querySelectorAll('#themes button')];
  const controls = ['font', 'size', 'spacing', 'margin'];
  for (const id of controls) {
    if (saved?.[id]) control(id).value = saved[id];
  }
  if (!control('font').value) control('font').value = 'Amiri';
  control('vowels').checked = saved?.vowels !== false;

  function apply(theme) {
    if (themes.some(button => button.dataset.theme === theme)) root.dataset.theme = theme;
    for (const button of themes) {
      button.setAttribute('aria-pressed', String(button.dataset.theme === root.dataset.theme));
    }
    const values = {theme: root.dataset.theme, vowels: control('vowels').checked};
    for (const id of controls) {
      values[id] = control(id).value;
      const unit = id === 'size' ? 'px' : id === 'margin' ? '%' : '';
      root.style.setProperty('--' + id, values[id] + unit);
    }
    try { localStorage.setItem(key, JSON.stringify(values)); } catch { /* Keep temporary settings. */ }
    reflow();
  }
  for (const button of themes) button.onclick = () => apply(button.dataset.theme);
  control('settings').oninput = event => {
    if (event.target.id === 'vowels') vowels(event.target.checked);
    apply(root.dataset.theme);
  };
  apply(saved?.theme);
}

// Manage the Admin Home library editor, import preview and explicit edition review.
import * as api from '../data/library-api.js';
import {panel, element} from '../components/library-panel.js';
import {cover} from '/library/components/cover.js';

const personal = 'PRIVATE_PERSONAL_ONLY';
const licenses = ['PUBLIC_DOMAIN','OPEN_ELECTRONIC_LICENSE','WRITTEN_PERMISSION'];
const fields = ['title','author','category','introduction','licenseType','sourceUrl','editionNote'];

function validSource(value) {
  try {
    const url = new URL(value);
    return /^https?:\/\//i.test(value) && !/\s/.test(value) && !url.username && !url.password;
  } catch { return false; }
}

export function mountLibrary(home) {
  const root = panel(home);
  const get = id => root.getElementById(id);
  const select = get('edition');
  const file = get('file');
  const editor = get('editor');
  const verified = get('verified');
  let data, current, previewed, busy = false;

  function feedback(message, error = false) {
    get('status').textContent = message;
    get('status').classList.toggle('error', error);
  }

  function values() {
    const value = id => get(id).value.trim();
    return {
      metadata: {title:value('title'), author:value('author'), category:value('category'),
        introduction:value('introduction') || null},
      license: {licenseType:value('licenseType'), sourceUrl:value('sourceUrl') || null,
        editionNote:value('editionNote') || null, licenseVerifiedByAdmin:verified.checked}
    };
  }

  function sync() {
    if (!data) return;
    const {metadata,license} = values();
    const type = license.licenseType;
    const locked = current?.license.licenseType === personal;
    const published = current?.status === 'PUBLISHED';
    const dirty = fields.some(id => get(id).value.trim() !== (current?.metadata[id] ?? current?.license[id] ?? ''));
    const complete = Boolean(metadata.title && metadata.author && metadata.category && type);
    const allowed = licenses.includes(type) && validSource(license.sourceUrl) && !!license.editionNote;
    get('cover').replaceChildren(cover({
      title:metadata.title || 'عنوان الكتاب', author:metadata.author || 'اسم المؤلف',
      category:metadata.category || 'العقيدة والتأصيل', licenseType:type
    }));
    editor.disabled = busy || published;
    get('licenseType').disabled = locked;
    get('files').hidden = !!current;
    file.disabled = !data.uploadsEnabled;
    get('preview').disabled = !data.uploadsEnabled || !file.files.length;
    get('suggest').disabled = get('preview').disabled;
    get('save').textContent = current ? 'Save changes' : 'Upload & save draft';
    get('save').hidden = published;
    get('save').disabled = !complete || (current ? !dirty : !data.uploadsEnabled || !previewed);
    verified.disabled = !current || dirty || !allowed;
    get('publish').disabled = verified.disabled || !verified.checked || published;
    get('hint').textContent = published ? 'Published · this edition is read-only.'
      : type === personal ? 'Owner only. Saving this license permanently locks the edition against publication.'
      : !current || dirty ? 'Save the draft before confirming the rights to this edition.'
      : !allowed ? 'Choose a publishable license, enter an HTTP(S) source and describe the exact edition.'
      : 'Verify the source and edition before making this book available to readers.';
  }

  function choose() {
    current = data.editions.find(item => item.id === select.value);
    for (const id of fields) get(id).value = current?.metadata[id] ?? current?.license[id] ?? '';
    verified.checked = current?.license.licenseVerifiedByAdmin || false;
    file.value = '';
    clearPreview();
    feedback('');
    sync();
  }

  function clearPreview() {
    previewed = null;
    get('report').textContent = '';
    get('sample').textContent = '';
    get('sample').hidden = true;
  }

  async function refresh(selected = '') {
    data = await api.dashboard();
    get('storage').hidden = data.uploadsEnabled;
    get('storage').textContent = data.uploadsEnabled ? ''
      : 'Uploads disabled. Configure LIBRARY_S3_ENDPOINT, LIBRARY_S3_BUCKET, LIBRARY_S3_KEY and LIBRARY_S3_SECRET on the server.';
    const {total,published,personal,activeReaders} = data.counts;
    const stats = [['Total books',total],['Published',published],['Private',personal],['Active readers · 30 days',activeReaders]];
    get('stats').replaceChildren(...stats.map(([label,value]) => {
      const card = element('div', label);
      card.prepend(element('b',value));
      return card;
    }));
    const ranking = get('ranking').querySelector('ol');
    ranking.replaceChildren(...data.popular.map(row =>
      element('li', row.book + ' · ' + row.chapter + ' — ' + row.highlights, {dir:'auto'})));
    if (!data.popular.length) ranking.append(element('li','No highlights yet.'));
    select.replaceChildren(element('option','New book',{value:''}));
    for (const item of data.editions) {
      const label = item.license.licenseType === 'PRIVATE_PERSONAL_ONLY' ? 'PRIVATE' : item.status;
      select.append(element('option',label + ' · ' + item.metadata.title,{value:item.id}));
    }
    select.value = selected;
    choose();
  }

  async function run(label, action) {
    if (busy) return;
    busy = true;
    editor.disabled = select.disabled = get('refresh').disabled = true;
    feedback(label);
    try {
      feedback(await action() || '');
    } catch (error) {
      feedback(error.message, true);
    } finally {
      busy = false;
      select.disabled = get('refresh').disabled = false;
      sync();
    }
  }

  root.querySelector('details').ontoggle = event => {
    if (event.target.open && !data) run('Loading library…', () => refresh());
  };
  get('refresh').onclick = () => run('Refreshing…', () => refresh(select.value));
  select.onchange = choose;
  editor.oninput = event => {
    if (event.target !== verified) verified.checked = false;
    feedback('');
    sync();
  };
  file.onchange = () => { clearPreview(); sync(); };
  function selectedFile() {
    const picked = file.files[0];
    if (!picked) throw new Error('Choose an EPUB, HTML or Markdown file first.');
    if (picked.size > 16 * 1024 * 1024) throw new Error('Choose a file up to 16 MiB.');
    return picked;
  }

  get('suggest').onclick = () => {
    if ((get('title').value || get('introduction').value) && !confirm('Replace the current title and introduction with AI suggestions?')) return;
    run('Asking DeepSeek for suggestions…', async () => {
      const result = await api.suggest(selectedFile());
      get('title').value = result.title;
      get('introduction').value = result.introduction;
      verified.checked = false;
      return 'Suggestions added. Review the title and introduction before saving.';
    });
  };

  get('preview').onclick = () => run('Sanitizing…', async () => {
    clearPreview();
    const picked = selectedFile();
    const result = await api.preview(picked);
    get('report').textContent = result.strippedTags + ' tags removed · ' + result.chapters +
      ' chapters · ' + result.chunks + ' chunks';
    get('sample').textContent = result.sample;
    get('sample').hidden = false;
    previewed = picked;
  });
  get('save').onclick = () => run('Saving draft…', async () => {
    const book = values();
    if (book.license.licenseType === personal && current?.license.licenseType !== personal &&
        !confirm('Keep this edition permanently private to your account?')) return;
    let id = current?.id;
    if (id) await api.save(id,book);
    else {
      if (!previewed || previewed !== file.files[0]) throw new Error('Preview the selected file first.');
      id = (await api.upload(previewed,book)).id;
      clearPreview();
    }
    await refresh(id);
    return 'Draft saved.';
  });
  get('publish').onclick = () => run('Publishing…', async () => {
    if (!confirm('Publish this verified edition for readers?')) return;
    const id = current.id;
    await api.publish(id,values());
    verified.checked = false;
    await refresh(id);
    return 'Edition published.';
  });
}

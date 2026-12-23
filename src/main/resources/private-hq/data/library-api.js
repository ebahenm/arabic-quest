// Use the admin session helper for library requests and let the browser set multipart boundaries.
async function request(path = '', method = 'GET', body) {
  const options = {method, body};
  if (body && !(body instanceof FormData)) {
    options.headers = {'Content-Type': 'application/json'};
    options.body = JSON.stringify(body);
  }
  const response = await window.AdminApi.apiFetch('/api/admin/library' + path, options);
  const result = await response.json().catch(() => null);
  if (response.status === 401) throw new Error('Your session expired. Sign in again.');
  if (response.status === 413) throw new Error('Choose a file up to 16 MiB.');
  if (!response.ok) throw new Error(result?.message || result?.error || 'Library request failed.');
  return result;
}

export const dashboard = () => request();
function manuscript(path, file) {
  const form = new FormData();
  form.append('file', file);
  return request(path, 'POST', form);
}

export const preview = file => manuscript('/preview', file);
export const suggest = file => manuscript('/suggest-metadata', file);

export function upload(file, book) {
  const form = new FormData();
  form.append('file', file);
  form.append('book', new Blob([JSON.stringify(book)], {type: 'application/json'}));
  return request('/drafts', 'POST', form);
}

export const save = (id, book) => request('/drafts/' + encodeURIComponent(id), 'PUT', book);
export const publish = (id, book) => request('/drafts/' + encodeURIComponent(id) + '/publish', 'POST', book);

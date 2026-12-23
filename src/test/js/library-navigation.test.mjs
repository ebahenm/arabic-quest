// Run the real journey and admin components in isolated headless Chrome with local fixture responses.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:http';
import {existsSync} from 'node:fs';
import {readFile, mkdir, mkdtemp} from 'node:fs/promises';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';

const chrome = process.env.CHROME_BIN || (process.platform === 'win32'
    ? 'C:/Program Files/Google/Chrome/Application/chrome.exe' : '/usr/bin/google-chrome');
const resources = new URL('../../main/resources/', import.meta.url);
const assets = new Map([
    'student-journey.js', 'style.css', 'library/components/library-navigation.js',
    'library/components/library-navigation.css', 'library/components/cover.js', 'library/components/cover.css'
].map(name => ['/' + name, 'static/' + name]));
for (const name of ['pages/library-admin', 'components/library-panel', 'components/library-styles', 'data/library-api']) {
    assets.set('/admin/' + name + '.js', 'private-hq/' + name + '.js');
}

const fixture = `<!doctype html><meta charset="UTF-8">
<link rel="stylesheet" href="/style.css">
<section id="catalog-view" class="portal-container"></section>
<div id="admin"></div>
<output id="result">Loading</output>
<script>
window.apiHeaders = () => ({});
const fetchLocal = window.fetch;
window.fetch = (url, opts) => url === '/api/student/journey'
    ? Promise.resolve(Response.json({weeklyGoalEpisodes:3})) : fetchLocal(url, opts);
</script>
<script src="/student-journey.js"></script>
<script type="module">
import {mountLibrary} from '/admin/pages/library-admin.js';
const result = document.getElementById('result');
const check = (ok, reason) => { if (!ok) throw Error(reason); };
const tick = () => new Promise(resolve => setTimeout(resolve, 50));
async function run() {
    for (let i = 0; i < 30 && !document.querySelector('.wisdom-link'); i++) await tick();
    const card = document.querySelector('#catalog-view > .wisdom-link');
    check(card && card.pathname === '/library/index.html', 'library placement');
    const journey = document.getElementById('student-journey-hub');
    check(journey.querySelector('select') && !journey.contains(card), 'weekly goal');
    const icon = card.querySelector('svg');
    check(icon.querySelectorAll('path').length > 8 && !card.querySelector('image,img'), 'inline emblem');
    await tick();
    const iconBox = icon.getBoundingClientRect();
    check(iconBox.width >= 55 && iconBox.height >= 55 && iconBox.right <= card.querySelector('span').getBoundingClientRect().left, 'icon bounds');
    check(card.scrollWidth <= card.clientWidth && card.getBoundingClientRect().right <= innerWidth, 'card overflow');
    let configured = false;
    let picked;
    let draft;
    window.AdminApi = {async apiFetch(path, options) {
        if (path.endsWith('/suggest-metadata')) {
            picked = options.body.get('file');
            return Response.json({title:'الكتاب',introduction:'مقدمة الكتاب. في طلب العلم.'});
        }
        if (path.endsWith('/preview')) {
            return Response.json({sample:'مقدمة',strippedTags:0,chapters:1,chunks:1});
        }
        if (path.endsWith('/drafts')) {
            const file = options.body.get('file');
            const book = JSON.parse(await options.body.get('book').text());
            draft = {file,book};
            return Response.json({id:'draft'});
        }
        return Response.json({uploadsEnabled:configured,counts:{},popular:[],editions:[]});
    }};
    mountLibrary(document.getElementById('admin'));
    const root = document.querySelector('#library-admin').shadowRoot;
    const get = id => root.getElementById(id);
    root.querySelector('details').open = true;
    await tick();
    check(get('file').disabled && !get('storage').hidden, 'unconfigured storage');
    configured = true;
    get('refresh').click();
    await tick();
    check(!get('file').matches(':disabled') && get('storage').hidden, 'file picker');
    const upload = new DataTransfer();
    upload.items.add(new File(['مقدمة'], 'book.md'));
    get('file').files = upload.files;
    get('file').dispatchEvent(new Event('change'));
    get('suggest').click();
    await tick();
    check(picked?.name === 'book.md' && get('title').value === 'الكتاب', 'AI request');
    check(get('introduction').value.includes('مقدمة') && !get('introduction').matches(':disabled'), 'editable introduction');
    check(get('publish').disabled && !get('verified').checked && get('save').disabled, 'publication gate');
    get('author').value = 'مؤلف';
    get('category').value = 'الأدب';
    get('licenseType').value = 'PUBLIC_DOMAIN';
    get('introduction').value = 'مقدمة معدلة';
    get('preview').click();
    await tick();
    check(!get('save').matches(':disabled') && get('publish').disabled, 'preview unlocks only draft save');
    get('save').click();
    for (let i = 0; i < 30 && !draft; i++) await tick();
    check(draft?.file.name === 'book.md' && draft.book.metadata.introduction === 'مقدمة معدلة',
        'multipart draft: ' + get('status').textContent);
    check(!draft.book.license.licenseVerifiedByAdmin, 'unverified draft');
    result.textContent = 'PASS ' + innerWidth;
}
window.addEventListener('load', () => run().catch(error => result.textContent = error.message)
    .finally(() => parent.document.getElementById('result').textContent = result.textContent));
</script>`;

test('library card and upload controls at mobile and desktop widths', {skip: !existsSync(chrome)}, async t => {
    const server = createServer(async (req, res) => {
        // A frame avoids Chrome's minimum desktop window width on Windows.
        const screen = req.url.match(/^\/(360|390|430|1366)$/);
        if (screen) return res.end('<!doctype html><output id="result">Loading</output>' +
            '<iframe src="/demo" width="' + screen[1] + '" height="844"></iframe>');
        if (req.url === '/demo') return res.end(fixture);
        const name = assets.get(req.url);
        if (!name) return res.writeHead(404).end();
        res.setHeader('Content-Type', name.endsWith('.css') ? 'text/css' : 'text/javascript');
        res.end(await readFile(new URL(name, resources)));
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    t.after(() => server.close());
    await mkdir('target', {recursive:true});
    const profile = await mkdtemp(process.cwd() + '/target/library-browser-');
    for (const width of [360, 390, 430, 1366]) {
        const {stdout} = await promisify(execFile)(chrome, [
            '--headless', '--disable-background-networking', '--disable-extensions', '--no-first-run',
            '--user-data-dir=' + profile, '--window-size=' + width + ',844', '--virtual-time-budget=4000',
            '--dump-dom', 'http://127.0.0.1:' + server.address().port + '/' + width
        ], {windowsHide:true, timeout:30000});
        const status = stdout.match(/<output id="result">([^<]*)/);
        assert.equal(status?.[1], 'PASS ' + width);
        t.diagnostic('Verified ' + width + 'px');
    }
});

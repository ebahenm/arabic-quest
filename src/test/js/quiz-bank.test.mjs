// Exercise the real inbox and accordion in Chrome with isolated fixture data.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'node:http';
import {existsSync} from 'node:fs';
import {readFile, mkdir, mkdtemp} from 'node:fs/promises';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';

const chrome = process.env.CHROME_BIN || (process.platform === 'win32'
    ? 'C:/Program Files/Google/Chrome/Application/chrome.exe' : '/usr/bin/google-chrome');
const root = new URL('../../main/resources/private-hq/', import.meta.url);
const scripts = ['/pages/review-inbox.js','/components/compact-bank.js','/data/review-api.js'];

const fixture = `<!doctype html><meta charset="utf-8">
<output id="result">Loading</output>
<div id="sample" style="width:320px">
<div id="inbox"></div><p id="qbank-summary-bar"></p>
<div id="qbank-mcq-list"><div><div><button>Edit</button><button>Retire</button></div>
<p>Options and explanations</p></div></div>
</div>
<script type="module">
import {mountInbox} from '/pages/review-inbox.js';
const get = id => document.getElementById(id);
const check = (ok, reason) => { if (!ok) throw Error(reason); };
const tick = () => new Promise(resolve => setTimeout(resolve, 50));
window.AdminApi = {async apiFetch(path) {
    const next = path.endsWith('page=1');
    return Response.json({
        answers:Array.from({length: next ? 1 : 10}, (_, i) => ({
            id: next ? 11 : i, student:'Student', episode:'درس', answer:'Written response'
        })),
        unread:11, waiting:1, drafts:[{id:9, title:'Draft lesson',number:9,count:1}]
    });
}};
try {
    const host = get('inbox');
    await mountInbox(host).refresh();
    const [written,drafts] = host.querySelectorAll('.review-tabs button');
    check(written.textContent.includes('11') && drafts.textContent.includes('1'), 'counts');
    check(host.querySelectorAll('p').length === 10 && !host.textContent.includes('Draft lesson'), 'written page');
    host.lastChild.lastChild.click();
    await tick();
    check(host.querySelectorAll('p').length === 11, 'load more');
    drafts.click();
    check(host.textContent.includes('Approve Episode') && !host.textContent.includes('Written response'), 'draft tab');
    window.enhanceQuestionBankCards({readinessLabel:'Ready',questions:[
        {questionText:'سؤال طويل '.repeat(25),status:'APPROVED'}],openQuestions:[]});
    const detail = document.querySelector('.bank-detail');
    check(detail.hidden && !detail.getClientRects().length,'default collapsed');
    get('qbank-summary-bar').querySelector('button').click();
    check(!detail.hidden,'expand all');
    document.querySelector('.bank-actions button').click();
    check(detail.hidden && get('sample').scrollWidth <= 320, 'mobile row');
    get('result').textContent = 'PASS';
} catch (error) { get('result').textContent = error.message; }
</script>`;

test('inbox separates paged submissions from drafts and questions start collapsed', {skip:!existsSync(chrome)}, async t => {
    const server = createServer(async (req, res) => {
        if (req.url === '/') return res.end(fixture);
        if (!scripts.includes(req.url)) return res.writeHead(404).end();
        res.setHeader('Content-Type','text/javascript');
        res.end(await readFile(new URL(req.url.slice(1), root)));
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    t.after(() => server.close());
    await mkdir('target', {recursive:true});
    const profile = await mkdtemp(process.cwd() + '/target/quiz-browser-');
    const {stdout} = await promisify(execFile)(chrome, [
        '--headless','--disable-background-networking','--disable-extensions','--no-first-run',
        '--user-data-dir=' + profile,'--virtual-time-budget=4000','--dump-dom',
        'http://127.0.0.1:' + server.address().port + '/'
    ], {windowsHide:true,timeout:30000});
    assert.equal(stdout.match(/<output id="result">([^<]*)/)?.[1], 'PASS');
});

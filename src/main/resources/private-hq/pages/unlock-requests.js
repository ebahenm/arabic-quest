// Display a compact queue for reviewing external YouTube requests on Admin Home.
import {requests} from '../data/unlock-api.js';

function element(tag, label = '') {
    const node = document.createElement(tag);
    node.textContent = label;
    return node;
}

export function mountRequests(home) {
    if (home.querySelector('#unlock-requests')) return;
    const card = element('section');
    card.id = 'unlock-requests';
    card.className = 'card';
    const list = element('div');
    list.style.cssText = 'max-height:16rem;overflow:auto';
    const status = element('small');
    status.setAttribute('role', 'status');
    const header = row();
    header.append(element('h3', 'Unlock requests'), actionButton('Refresh'));
    card.append(header, status, list);
    home.append(card);
    let busy = false;

    function row() {
        const line = element('div');
        line.style.cssText = 'display:flex;align-items:center;gap:.6rem;flex-wrap:wrap;padding:.45rem 0';
        return line;
    }

    function actionButton(label, id, action) {
        const button = element('button', label);
        button.type = 'button';
        button.className = action === 'approve' ? 'btn btn-primary' : 'btn btn-secondary';
        button.addEventListener('click', () => load(id, action));
        return button;
    }

    async function load(id, action) {
        if (busy) return;
        busy = true;
        status.textContent = action ? 'Saving…' : 'Loading…';
        card.querySelectorAll('button').forEach(button => button.disabled = true);
        try {
            if (action) await requests(id, action);
            const pending = await requests();
            list.replaceChildren();
            status.textContent = pending.length ? 'Approval unlocks only the quiz.' : 'No pending requests.';
            for (const item of pending) {
                const line = row();
                const title = element('span', item.username + ' · ' + item.title);
                title.style.cssText = 'flex:1 1 14rem;overflow-wrap:anywhere';
                line.append(title, actionButton('Approve', item.id, 'approve'),
                    actionButton('Dismiss', item.id, 'dismiss'));
                list.append(line);
            }
        } catch (error) {
            status.textContent = error.message;
        } finally {
            card.querySelectorAll('button').forEach(button => button.disabled = false);
            busy = false;
        }
    }
    window.addEventListener('admin:tab-changed', event => {
        if (event.detail?.tabId === 'home') load();
    });
    load();
}

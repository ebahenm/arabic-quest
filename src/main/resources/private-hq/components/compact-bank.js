// Keep the existing editors and reversible retire action inside compact question rows.
export function node(tag, text = '', cls = '') {
    const el = document.createElement(tag);
    el.className = cls;
    el.textContent = text;
    return el;
}

export function button(text, click, cls = 'btn-ghost') {
    const el = node('button', text, cls);
    el.type = 'button';
    el.onclick = click;
    return el;
}

export function compactRow(card, item, index) {
    const row = node('div', '', 'bank-line');
    const title = node('bdi', item.questionText || item.promptText, 'bank-title');
    const detail = node('div', '', 'bank-detail');
    detail.hidden = true;
    const status = item.status || 'DRAFT';
    const dot = node('span', '●', 'bank-dot');
    dot.title = status[0] + status.slice(1).toLowerCase();
    dot.setAttribute('role','img');
    dot.setAttribute('aria-label', dot.title);
    dot.dataset.status = status;
    const actions = node('div', '', 'bank-actions');
    function expand(open) {
        detail.hidden = !open;
        toggle.textContent = open ? 'Collapse' : 'Expand';
        toggle.setAttribute('aria-expanded', String(open));
    }
    const toggle = button('Expand', () => expand(detail.hidden));
    expand(false);
    actions.append(toggle);
    for (const control of card.querySelectorAll('button')) {
        if (control.textContent === 'Edit') actions.append(control);
        if (control.textContent === 'Retire') {
            actions.append(button('Delete', () => {
                if (confirm('Remove this question from the active bank? It will be retained as retired.')) control.click();
            }, 'btn-danger-outline'));
            control.hidden = true;
        }
    }
    row.append(node('small', '#' + (item.questionOrder || index + 1)), title, dot, actions);
    detail.append(...card.childNodes);
    card.replaceChildren(row, detail);
    return expand;
}

export function enhance(bank) {
    const summary = document.getElementById('qbank-summary-bar');
    if (!summary) return;
    const pill = document.getElementById('gen-pill-bank');
    if (pill) {
        pill.textContent = bank.readinessLabel;
        pill.className = 'gen-status-pill ' + (bank.quizReadyForStudents ? 'gen-status-ok' : 'gen-status-warn');
    }
    const controls = [];
    for (const [id, items] of [['qbank-mcq-list', bank.questions], ['qbank-open-list', bank.openQuestions]]) {
        const list = document.getElementById(id);
        items?.forEach((item, i) => {
            const card = list?.children[i];
            if (card && !card.querySelector('.bank-line')) controls.push(compactRow(card, item, i));
        });
    }
    let open = false;
    const toggle = button('Expand all', () => {
        open = !open;
        controls.forEach(expand => expand(open));
        toggle.textContent = open ? 'Collapse all' : 'Expand all';
    });
    toggle.hidden = !controls.length;
    summary.replaceChildren(node('span', bank.readinessLabel), toggle);
}

export const styles = `
.bank-line,.bank-actions,.review-line,.review-tabs,#qbank-summary-bar{display:flex;align-items:center;gap:.55rem;flex-wrap:wrap;direction:ltr}
.bank-title{min-width:0;flex:1 1 11rem;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;line-height:1.75}
.bank-dot{color:#f8c76a}
.bank-dot[data-status=APPROVED]{color:#6ee7b7}
.bank-dot[data-status=RETIRED]{color:#94a3b8}
.bank-detail[hidden]{display:none!important}
.bank-detail{padding-top:.85rem;overflow-wrap:anywhere}
.bank-line button,.review-line button,.review-tabs button{padding:.38rem .6rem;font-size:.8rem;min-height:34px}
.review-tabs button[aria-pressed=true]{background:#adebd8;color:#0d3530}
.review-line{padding:.6rem 0;border-top:1px solid var(--border);overflow-wrap:anywhere}
.review-line bdi{flex:1 1 14rem}
.review-line p{margin:.15rem 0;width:100%;white-space:pre-wrap}
#qbank-summary-bar{justify-content:space-between}
@media(max-width:620px){.bank-actions{width:100%}.bank-title{flex-basis:50%}}
`;

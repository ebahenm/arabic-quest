// Track overlapping requests and view transitions without changing button disabled states.
(() => {
    const bar = document.createElement('div');
    bar.id = 'portal-loading';
    bar.setAttribute('role', 'progressbar');
    bar.setAttribute('aria-label', 'Loading');
    bar.hidden = true;
    document.body.append(bar);
    let count = 0;
    let action = null;
    const busy = new Map();

    function capture(event) {
        const button = event.submitter || event.target.closest('button, input[type=submit]');
        if (!button) return;
        if (busy.has(button)) {
            event.preventDefault();
            event.stopImmediatePropagation();
            return;
        }
        action = button;
        setTimeout(() => { if (action === button) action = null; }, 0);
    }
    document.addEventListener('click', capture, true);
    document.addEventListener('submit', capture, true);

    function track(promise, button) {
        count++;
        bar.hidden = false;
        if (button) {
            busy.set(button, (busy.get(button) || 0) + 1);
            button.setAttribute('aria-busy', 'true');
        }
        function finish() {
            if (--count === 0) bar.hidden = true;
            if (!button) return;
            const remaining = busy.get(button) - 1;
            if (remaining) busy.set(button, remaining);
            else {
                busy.delete(button);
                button.removeAttribute('aria-busy');
            }
        }
        promise.then(finish, finish);
    }

    const originalFetch = window.fetch.bind(window);
    window.fetch = (...args) => {
        const result = originalFetch(...args);
        track(result, action);
        return result;
    };
    if (document.startViewTransition) {
        const transition = document.startViewTransition.bind(document);
        document.startViewTransition = (...args) => {
            const result = transition(...args);
            track(result.finished, action);
            return result;
        };
    }
    window.addEventListener('pageshow', () => { bar.hidden = !count; });
    window.addEventListener('beforeunload', () => { bar.hidden = false; });
})();

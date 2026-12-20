// Exercise browser fullscreen transitions without mounting a live YouTube iframe.
import test from 'node:test';
import assert from 'node:assert/strict';
import '../../main/resources/static/components/player-fullscreen.js';

function setup() {
    const view = {};
    const events = {};
    const button = {
        setAttribute() {}, focus() {},
        addEventListener(type, handler) { events[type] = handler; }
    };
    const tip = {setAttribute() {}};
    const doc = {
        getElementById: () => view,
        createElement: () => tip,
        body: {classList: {toggle(name, value) { doc.expanded = value; }}},
        addEventListener(type, handler) { events[type] = handler; },
        exitFullscreen() { doc.fullscreenElement = null; }
    };
    PlayerFullscreen.bind(doc, button, {append() {}});
    return {doc, button, events, view, tip};
}

test('wrapper enters fullscreen, follows system exit and supports Close', async () => {
    const {view, doc, button, events} = setup();
    view.requestFullscreen = () => { doc.fullscreenElement = view; };
    await events.click();
    assert.equal(button.textContent, 'Close');
    assert.equal(doc.expanded, true);
    doc.fullscreenElement = null;
    events.fullscreenchange();
    assert.equal(button.textContent, 'Expand with captions');
    await events.click();
    await events.click();
    assert.equal(doc.fullscreenElement, null);
    assert.equal(doc.expanded, false);
});

for (const mode of ['unsupported', 'denied']) {
    test(mode + ' uses CSS, tips once and supports Escape', async () => {
        const {doc, view, events, tip} = setup();
        if (mode === 'denied') view.requestFullscreen = () => Promise.reject(Error());
        await events.click();
        assert.equal(doc.expanded, true);
        assert.match(tip.textContent, /Home Screen/);
        events.keydown({key:'Escape'});
        assert.equal(doc.expanded, false);
        await events.click();
        assert.equal(tip.hidden, true);
    });
}

test('never exits native YouTube fullscreen', () => {
    const {doc, events} = setup();
    const frame = {};
    doc.fullscreenElement = frame;
    events.fullscreenchange();
    events.keydown({key:'Escape'});
    assert.equal(doc.fullscreenElement, frame);
});

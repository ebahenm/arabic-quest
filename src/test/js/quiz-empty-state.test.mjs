// Verify forward-only student quiz navigation and the no-candidate refresh action.
import test from 'node:test';
import assert from 'node:assert/strict';
globalThis.window = {};
await import('../../main/resources/static/quiz-empty-state.js');
const {findNextReadyEpisode, renderIntoContainer} = window.QuizEmptyState;

const passed = [1, 2].map(id => ({id, passed: true, quizReady: true}));
const current = {id: 3, quizReady: false};
const next = {id: 7, passed: false, quizReady: true};

test('passed episodes 1 and 2 never appear when episode 3 has no quiz', () => {
    assert.equal(findNextReadyEpisode([...passed, current], current), null);
    assert.equal(findNextReadyEpisode([next, current], current), null);
});

test('only a later unpassed, unlocked and ready quiz is eligible', () => {
    const episodes = [...passed, current, {id:4, quizReady:true, status:'PASSED'},
        {id:5, quizReady:true, locked:true}, {id:6, quizReady:false}, next];
    assert.equal(findNextReadyEpisode(episodes, current), next);
    assert.equal(findNextReadyEpisode([current, ...passed], current), null);
});

test('no jump button when only passed quizzes are available', async () => {
    const nodes = [];
    globalThis.document = {createElement(tag) {
        const node = {tag, appendChild() {}, addEventListener(_, handler) { this.click = handler; }};
        nodes.push(node);
        return node;
    }};
    let refreshed = false;
    globalThis.fetchEpisodes = async () => { refreshed = true; };
    renderIntoContainer({appendChild() {}}, current, [...passed, current], assert.fail);
    const buttons = nodes.filter(n => n.tag === 'button');
    assert.deepEqual(buttons.map(b => b.textContent), ['Check again']);
    await buttons[0].click();
    assert.ok(refreshed);
});

test('check again reloads the same quiz even when the old watch status was stale', async () => {
    let check, requested;
    globalThis.document = {createElement() {
        return {appendChild() {}, addEventListener(_, handler) { check = handler; }};
    }};
    globalThis.currentEpisode = current;
    globalThis.fetchEpisodes = async () => {};
    globalThis.fetchQuiz = async id => { requested = id; };
    renderIntoContainer({appendChild() {}}, current, [...passed, current], assert.fail);
    await check();
    assert.equal(requested, 3);
    requested = null;
    globalThis.currentEpisode = next;
    await check();
    assert.equal(requested, null);
});

// Check latest-attempt grouping and visibility-aware polling with a deterministic timer.
import test from 'node:test';
import assert from 'node:assert/strict';
import {groupAttempts, poller, state} from '../../main/resources/private-hq/components/quiz-board-state.js';

test('a new success collapses older failures and counts once', () => {
    const groups = groupAttempts([
        {episodeId:3,status:'DONE'}, {episodeId:4,status:'DONE',stage:'NEEDS_REVIEW'},
        {episodeId:3,status:'FAILED'}, {episodeId:3,status:'FAILED'}
    ]);
    assert.deepEqual(groups.map(g => state(g.latest)), ['Ready','Review Required']);
    assert.equal(groups[0].earlier.length, 2);
});

test('poll once per five seconds only while active and visible', () => {
    const timers = new Set();
    const schedule = poller(() => {}, {
        setTimeout(fn, ms) { assert.equal(ms, 5000); timers.add(fn); return fn; },
        clearTimeout(id) { timers.delete(id); }
    });
    for (const status of ['QUEUED','RUNNING']) schedule(state({status}) === 'Active', true);
    assert.equal(timers.size, 1);
    schedule(true, false);
    assert.equal(timers.size, 0);
    schedule(true, true);
    schedule(false, true);
    assert.equal(timers.size, 0);
});

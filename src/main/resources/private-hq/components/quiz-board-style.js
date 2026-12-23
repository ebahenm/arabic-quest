// Scope responsive badges, progress and Arabic typography to the generation board.
export const styles = `
#admin-gen-board-list {container-type:inline-size; font-size:.88rem; min-width:0}
.qb-tools,.qb-row,.qb-filter,.qb-actions,.qb-progress {display:flex; align-items:center; flex-wrap:wrap; gap:.55rem; direction:ltr}
.qb-tools {justify-content:space-between; color:var(--text-muted); font-size:.8rem}
.qb-filter button,.qb-actions button,.qb-tools button {font:inherit; color:inherit; cursor:pointer; border:1px solid var(--border); background:var(--bg-subtle); border-radius:10px; padding:.5rem .75rem}
.qb-filter button {border-radius:2rem}
.qb-filter button[aria-pressed=true] {background:#bdeee0;color:#073932;border-color:#65c5aa}
.qb-filter b {margin-left:.45rem; font-variant-numeric:tabular-nums}
.qb-attempt {border:1px solid var(--border);background:var(--bg-subtle);border-radius:14px;padding:.85rem;overflow-wrap:anywhere}
.qb-row bdi {flex:1 1 12rem; min-width:0; line-height:1.6}
.qb-row small {font-weight:700; background:#153c38;color:#a7f3d0;border-radius:1rem;padding:.28rem .65rem}
.qb-row small[data-state="Failed"] {color:#fecaca;background:#582533}
.qb-row small[data-state="Review Required"] {color:#fde68a;background:#49361a}
.qb-row small[data-state="Active"] {color:#cde4ff;background:#223e66}
.qb-actions button:disabled,.qb-tools button:disabled {opacity:.55;cursor:default}
.qb-attempt summary {cursor:pointer;margin-top:.5rem}
.qb-attempt details .qb-attempt {margin-top:.55rem}
.qb-error {white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:#fda4af;margin-top:.5rem}
.qb-progress {margin-top:.75rem;font-size:.8rem}
.qb-track {flex:1 1 10rem;background:#253447;height:7px;overflow:hidden;border-radius:8px}
.qb-track i {display:block;height:100%;border-radius:inherit;background:linear-gradient(100deg,#47bdac,#c2fcdf,#47bdac);background-size:200% 100%}
@media(prefers-reduced-motion:no-preference){.qb-track i {animation:quiz-flow 2s linear infinite}}
@keyframes quiz-flow {to{background-position:-200% 0}}
@container (max-width:520px){
 .qb-row bdi {flex-basis:100%;order:-1}
 .qb-actions {width:100%}
 .qb-filter button {font-size:.79rem}
}
`;

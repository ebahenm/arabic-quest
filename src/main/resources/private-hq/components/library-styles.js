// Scope the admin library theme to its shadow root and reuse the reader's generated binding styles.
export const styles = `
@font-face{font-family:Amiri;src:url(/fonts/amiri-arabic-700.woff2) format('woff2');font-weight:700}
:host{display:block;margin-block:20px;color:#f6f3e9;font:15px/1.55 system-ui,sans-serif;min-width:0}
*{box-sizing:border-box}
[hidden]{display:none!important}
details{border:1px solid #416059;border-radius:15px;background:#132629;padding:clamp(12px,2vw,22px)}
summary{color:#f0cf8d;font-weight:650;font-size:19px;cursor:pointer}
summary span{float:right;font:700 24px/1.2 Amiri,serif}
#ranking{background:#0d1d20;padding:12px;margin-bottom:16px}
#ranking summary{font-size:14px}
li,p{overflow-wrap:anywhere}
#stats,.layout,.bar{display:flex;align-items:center;flex-wrap:wrap;gap:14px}
#stats{margin:20px 0}
#stats div{flex:1 0 115px;background:#1e393b;color:#c1dad4;padding:12px;border-radius:10px;font-size:13px}
b{display:block;font-size:26px;color:#fff}
.bar label,.fields{flex:1;min-width:0}
.bar{align-items:end;margin:16px 0}
.bar label{flex-basis:200px}
a,button,input,select,textarea{font:inherit;border-radius:8px;min-height:42px}
a,button{font-weight:600;background:#285855;color:#fff;border:none;padding:10px 14px;cursor:pointer;text-decoration:none}
#publish{color:#192b28;background:#efcb81}
:disabled{cursor:not-allowed;opacity:.62}
:focus-visible{outline:3px solid #e6c077;outline-offset:3px}
button:hover:enabled,a:hover{filter:brightness(1.18)}
input,select,textarea{display:block;width:100%;background:#0b1b20;color:#fcfbf2;border:1px solid #55726d;padding:8px;margin-top:5px}
input[type=file]{font-size:14px;max-width:100%;cursor:pointer}
input::file-selector-button{font:inherit;color:#102e2b;background:#b6e4d1;border:0;border-radius:6px;padding:9px 12px;margin-right:10px;cursor:pointer}
#suggest{background:#f0d496;color:#163230;white-space:normal}
#storage{color:#ffd695}
#introduction{resize:vertical;line-height:1.7}
label{display:block;color:#cee5e0;margin-top:10px}
.check{display:flex;flex-direction:row-reverse;justify-content:start;align-items:center;gap:10px}
input[type=checkbox]{width:20px;min-height:20px;flex:none;accent-color:#68d7ac}
fieldset{padding:0;margin:0;min-width:0;border:none}
h3{margin:0;color:#ffdb91;font-size:17px}
p{margin:10px 0;color:#c4ded6}
.layout,#files,#gate{padding-block:18px;border-top:1px solid #405954}
aside{width:185px;margin-inline:4%;text-align:center;color:#c8d8d4}
#cover{margin:0 auto 15px;width:155px}
#preview{margin-top:12px}
#sample{padding:18px;background:#fff8e8;color:#172e27;margin:0;border-radius:10px;font:22px/1.8 Amiri,serif;max-height:245px;overflow:auto;overflow-wrap:anywhere}
#hint,#storage{color:#efd394}
#status{position:sticky;bottom:10px;z-index:2;background:#193d37;padding:12px;border-radius:9px}
#status:empty{display:none}
#status.error{background:#52272a;color:#ffdbd5}
@media(max-width:680px){.layout{display:grid;grid-template-columns:minmax(0,1fr)}aside{margin:auto}summary span{font-size:19px}summary{font-size:16px}}
`;

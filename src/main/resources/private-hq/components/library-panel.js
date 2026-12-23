// Construct the library workspace with labeled native controls and text-only content.
import {styles} from './library-styles.js';

export function element(tag, text, attrs = {}) {
  const node = document.createElement(tag);
  if (text != null) node.textContent = text;
  for (const [key, value] of Object.entries(attrs)) node.setAttribute(key, value);
  return node;
}

const button = (id, text) => element('button', text, {id, type:'button'});
const field = (name, control) => {
  const label = element('label', name);
  label.append(control);
  return label;
};
const input = (id, max, type = 'text') => element('input', null, {id, type, maxlength:max, dir:'auto'});
const option = (code, title) => element('option', title, {value:code});

export function panel(home) {
  const host = element('section', null, {id:'library-admin'});
  home.append(host);
  const root = host.attachShadow({mode:'open'});
  root.append(element('link', null, {rel:'stylesheet', href:'/library/components/cover.css'}), element('style', styles));
  const shell = element('details');
  const summary = element('summary', 'House of Wisdom');
  summary.append(element('span', 'بيت الحكمة', {lang:'ar'}));
  const stats = element('div', null, {id:'stats'});
  const popular = element('details', null, {id:'ranking'});
  popular.append(element('summary', 'Most-highlighted chapters · published editions'), element('ol'));
  const toolbar = element('div', null, {class:'bar'});
  toolbar.append(field('Edition', element('select', null, {id:'edition'})),
    button('refresh', 'Refresh'), element('a', 'Open library ↗', {href:'/library/index.html',target:'_blank',rel:'noopener'}));
  const editor = element('fieldset', null, {id:'editor',disabled:''});
  const layout = element('div', null, {class:'layout'});
  const form = element('div', null, {class:'fields'});
  const categories = element('datalist', null, {id:'categories'});
  for (const title of ['العقيدة والتأصيل','السياسة الشرعية والأموال','تزكية النفس والآداب','الفكر والحضارة']) {
    categories.append(option(title, title));
  }
  const category = input('category', 120);
  category.setAttribute('list','categories');
  form.append(element('h3','Book details'),field('Title',input('title',300)),field('Author',input('author',200)),
    field('Category', category),categories,
    field('Introduction (optional)',element('textarea',null,{
      id:'introduction',maxlength:900,rows:4,lang:'ar',dir:'auto'
    })));
  const art = element('aside');
  art.append(element('div', null, {id:'cover',lang:'ar',dir:'rtl'}),element('small','Live cover'));
  layout.append(form,art);
  const files = element('div', null, {id:'files'});
  const file = element('input', null, {type:'file',id:'file',accept:'.epub,.html,.htm,.md,.markdown',disabled:''});
  const tools = element('div',null,{class:'bar'});
  tools.append(button('preview','Preview sanitized text'),button('suggest','Suggest title & intro with AI'));
  files.append(element('h3','Upload a book from this device'),element('p',null,{id:'storage',hidden:''}),
    field('EPUB, HTML or Markdown · up to 16 MiB',file),tools,
    element('small','Preview before saving. Only the AI button sends the first 1,200 words or fewer to DeepSeek. Review suggestions before saving a draft.'),
    element('p',null,{id:'report'}),element('blockquote',null,{dir:'auto',id:'sample',hidden:''}));
  const gate = element('div', null, {id:'gate'});
  const license = element('select',null,{id:'licenseType'});
  license.append(option('','Choose a license'),option('PUBLIC_DOMAIN','Public domain'),
    option('OPEN_ELECTRONIC_LICENSE','Open electronic license'),option('WRITTEN_PERMISSION','Written permission'),
    option('PRIVATE_PERSONAL_ONLY','Private · personal only'));
  const attestation = field('4. I verified the rights to this exact edition, including the تحقيق.',
    element('input',null,{type:'checkbox',id:'verified'}));
  attestation.className = 'check';
  gate.append(element('h3','Publication review'), field('1. License type',license),
    field('2. Source URL', input('sourceUrl',2048,'url')),
    field('3. Edition note · identify the editor and edition',element('textarea',null,{id:'editionNote',maxlength:1000,dir:'auto'})),
    attestation,element('p',null,{id:'hint'}));
  const actions = element('div',null,{class:'bar'});
  actions.append(button('save','Save draft'),button('publish','Publish edition'));
  editor.append(files,layout,gate,actions);
  shell.append(summary,stats,popular,toolbar,editor,element('p',null,{role:'status',id:'status'}));
  root.append(shell);
  return root;
}

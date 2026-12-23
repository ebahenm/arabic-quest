// Build the standalone House of Wisdom link and its gold arch and open-book emblem.
const svgNamespace = 'http://www.w3.org/2000/svg';

function shape(name, attributes) {
    const node = document.createElementNS(svgNamespace, name);
    for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
    return node;
}

function emblem() {
    const svg = shape('svg', {
        viewBox:'0 0 100 100', width:96, height:96, 'aria-hidden':'true', focusable:'false',
        fill:'none', stroke:'currentColor', 'stroke-width':1.7, 'stroke-linecap':'round', 'stroke-linejoin':'round'
    });
    const line = (d, extra) => shape('path', {d, ...extra});
    const star = (x, y, scale) => line('M0-6 1.5-1.5 6 0 1.5 1.5 0 6-1.5 1.5-6 0-1.5-1.5Z', {
        transform:'translate(' + x + ' ' + y + ') scale(' + scale + ')', fill:'#ffdf94', stroke:'none'
    });
    svg.append(
        line('M14 78V54Q7 40 27 27Q45 17 50 10Q55 17 73 27Q93 40 86 54V78', {fill:'#103f3d'}),
        line('M20 62V52Q15 42 30 32Q46 23 50 18Q54 23 70 32Q85 42 80 52V62', {'stroke-width':1}),
        line('M50 10V6M11 54H19M81 54H89M10 78H16M84 78H90'),
        star(50, 5, .62), star(34, 44, .68), star(66, 44, .68),
        line('M50 27 54 34 62 34 58 41 62 48 54 48 50 55 46 48 38 48 42 41 38 34 46 34Z', {'stroke-width':1.2}),
        star(50, 41, 1.1),
        line('M19 67V86Q35 83 50 92Q65 83 81 86V67', {fill:'#0b2f30'}),
        line('M50 65Q40 56 24 59V80Q39 78 50 88Q61 78 76 80V59Q60 56 50 65Z', {fill:'#fff1ca'}),
        line('M50 65V87M29 65Q37 64 45 69M29 71Q37 70 45 75M55 69Q63 64 71 65M55 75Q63 70 71 71',
            {stroke:'#90652b','stroke-width':1.4}),
        star(9, 27, .7), star(91, 27, .7)
    );
    return svg;
}

export function libraryNavigation() {
    const style = document.createElement('link');
    style.rel = 'stylesheet';
    style.href = '/library/components/library-navigation.css';
    document.head.append(style);
    const card = document.createElement('a');
    card.className = 'wisdom-link';
    card.href = '/library/index.html';
    const label = document.createElement('span');
    const arabic = document.createElement('strong');
    arabic.lang = 'ar';
    arabic.dir = 'rtl';
    arabic.textContent = 'بيت الحكمة';
    const english = document.createElement('span');
    english.textContent = 'The House of Wisdom';
    label.append(arabic, english);
    const action = document.createElement('span');
    action.className = 'wisdom-enter';
    action.textContent = 'Arabic Library';
    const arrow = shape('svg', {width:20, height:20, viewBox:'0 0 20 20', 'aria-hidden':'true'});
    arrow.append(shape('path', {d:'M3 10H17M11 4L17 10 11 16', fill:'none', stroke:'currentColor',
        'stroke-width':1.6, 'stroke-linejoin':'round', 'stroke-linecap':'round'}));
    action.append(arrow);
    card.append(emblem(), label, action);
    return card;
}

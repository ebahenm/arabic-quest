// Use compositor-only page turns and synthesize a quiet paper rustle after explicit opt-in.
const byId = id => document.getElementById(id);
const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const sound = byId('sound');
const curl = byId('curl');
let audio;
let active = [];

function stopMotion() {
  active.forEach(animation => animation.cancel());
  active = [];
  curl.disabled = reduced.matches;
}

export function setupBook() {
  byId('corner').onclick = () => byId('next').click();
  stopMotion();
  reduced.addEventListener('change', stopMotion);
  sound.checked = false;
  sound.disabled = !window.AudioContext;
  sound.onchange = async () => {
    if (!sound.checked) return;
    try {
      audio ??= new AudioContext();
      await audio.resume();
    } catch {
      sound.checked = false;
      sound.disabled = true;
    }
  };
}

function rustle() {
  if (!sound.checked || audio?.state !== 'running') return;
  const buffer = audio.createBuffer(1, Math.floor(audio.sampleRate * .18), audio.sampleRate);
  const samples = buffer.getChannelData(0);
  for (let i = 0; i < samples.length; i++) samples[i] = Math.random() * 2 - 1;
  const source = audio.createBufferSource();
  source.buffer = buffer;
  const band = audio.createBiquadFilter();
  band.type = 'bandpass';
  const now = audio.currentTime;
  band.frequency.setValueAtTime(2300, now);
  band.frequency.exponentialRampToValueAtTime(580, now + .17);
  const envelope = audio.createGain();
  envelope.gain.setValueAtTime(0, now);
  envelope.gain.linearRampToValueAtTime(.045, now + .03);
  envelope.gain.exponentialRampToValueAtTime(.0001, now + .175);
  source.connect(band).connect(envelope).connect(audio.destination);
  source.start();
}

export function animateTurn(direction) {
  stopMotion();
  rustle();
  if (reduced.matches) return;
  const pages = byId('pages');
  const shade = byId('shade');
  const options = {duration: 255, easing: 'cubic-bezier(.17,.68,.26,1)'};
  const angle = curl.checked ? direction * 6 : 0;
  const start = 'perspective(1100px) translateX(' + direction * -5 + '%) rotateY(' + angle + 'deg)';
  active.push(pages.animate([
    {transform: start, opacity: .35},
    {transform: 'perspective(1100px) translateX(0) rotateY(0deg)', opacity: 1}
  ], options));
  active.push(shade.animate([
    {transform: 'translateX(' + direction * -48 + '%)', opacity: 0},
    {opacity: .55, offset: .32},
    {transform: 'translateX(' + direction * 48 + '%)', opacity: 0}
  ], options));
}

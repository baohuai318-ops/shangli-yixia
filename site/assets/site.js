'use strict';

const mast = document.querySelector('.mast');
const menu = document.querySelector('.menu');
const sectionLinks = [...document.querySelectorAll('.sections a')];
const sections = sectionLinks.map(link => document.querySelector(link.hash));
const motion = window.matchMedia('(prefers-reduced-motion: no-preference)');

function setMenu(open) {
  mast.classList.toggle('open', open);
  menu.setAttribute('aria-expanded', String(open));
  menu.setAttribute('aria-label', open ? '关闭导航' : '打开导航');
}
menu.addEventListener('click', () => setMenu(!mast.classList.contains('open')));
document.addEventListener('click', event => {
  if (!menu.contains(event.target) && mast.classList.contains('open')) setMenu(false);
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && mast.classList.contains('open')) {
    setMenu(false);
    menu.focus();
  }
});
mast.addEventListener('focusout', event => {
  if (event.relatedTarget && !mast.contains(event.relatedTarget)) setMenu(false);
});
window.matchMedia('(max-width: 760px)').addEventListener('change', () => setMenu(false));

let ticking = false;
let syncCourses = null;
function syncHeader() {
  ticking = false;
  const y = Math.max(0, window.scrollY);
  const max = Math.max(1, document.documentElement.scrollHeight - innerHeight);
  mast.classList.toggle('stuck', y > 20);
  mast.style.setProperty('--scroll', Math.min(1, y / max));
  const line = innerHeight * .34;
  if (syncCourses) syncCourses(y);
  const current = sections.findIndex(section => {
    const rect = section.getBoundingClientRect();
    return rect.top <= line && rect.bottom > line;
  });
  sectionLinks.forEach((link, i) => {
    if (i === current) link.setAttribute('aria-current', 'location');
    else link.removeAttribute('aria-current');
  });
}
function requestSync() {
  if (!ticking) requestAnimationFrame(syncHeader);
  ticking = true;
}
addEventListener('scroll', requestSync, {passive: true});
addEventListener('resize', requestSync);
addEventListener('pageshow', requestSync);
document.querySelectorAll('details').forEach(el => el.addEventListener('toggle', requestSync));
syncHeader();

const chips = [
  [['book', '下一节课', '材料科学'], ['bolt', '宿舍电量', '46.8', '度']],
  [['week', '周五 · 第 1 节', '材料科学'], ['rooms', '上课教室', '教 305']],
  [['card', '一卡通余额', '186.50', '元'], ['bolt', '空调电量', '18.5', '度']]
];
function showNotes(panel, index) {
  panel.querySelectorAll('.float-card').forEach((card, n) => {
    const [icon, label, value, unit] = chips[index][n];
    card.querySelector('use').setAttribute('href', '#i-' + icon);
    card.querySelector(':scope > div > span').textContent = label;
    const field = card.querySelector('strong');
    field.textContent = value;
    if (unit) {
      const small = document.createElement('small');
      small.textContent = ' ' + unit;
      field.append(small);
    }
  });
}

function initPreview(panel) {
  const isHome = panel.dataset.preview === 'home';
  const controls = panel.querySelector('.picker, .choices');
  const buttons = [...controls.querySelectorAll('button')];
  const shots = [...panel.querySelectorAll('.shot')];
  const surface = panel.querySelector('.display, .stage');
  const description = document.createElement('p');
  if (!isHome) {
    description.className = 'mobile-desc';
    description.setAttribute('aria-live', 'polite');
    description.textContent = buttons[0].querySelector('.desc').textContent;
    controls.after(description);
  }
  controls.hidden = false;
  let current = 0;
  function select(next, focus = false) {
    const index = (next + buttons.length) % buttons.length;
    if (focus) buttons[index].focus({ preventScroll: true });
    if (index === current) return;
    current = index;
    // Make a swipe or keyboard selection load immediately, even near the viewport edge.
    shots[index].loading = 'eager';
    controls.style.setProperty('--selected', index);
    buttons.forEach((button, i) => {
      button.setAttribute('aria-pressed', String(i === index));
      shots[i].classList.toggle('current', i === index);
      shots[i].setAttribute('aria-hidden', String(i !== index));
    });
    if (isHome) showNotes(panel, index);
    else description.textContent = buttons[index].querySelector('.desc').textContent;
    if (motion.matches && surface.animate) {
      surface.animate([{opacity: .85, scale: '.98'}, {opacity: 1, scale: '1'}],
        {duration: 340, easing: 'cubic-bezier(.2,.72,.2,1)'});
    }
  }
  buttons.forEach((button, i) => {
    button.addEventListener('click', () => select(i));
    button.addEventListener('keydown', event => {
      const actions = {ArrowLeft:i-1, ArrowUp:i-1, ArrowRight:i+1, ArrowDown:i+1, Home:0, End:buttons.length-1};
      if (!Object.prototype.hasOwnProperty.call(actions, event.key)) return;
      event.preventDefault();
      select(actions[event.key], true);
    });
  });
  let origin;
  surface.addEventListener('pointerdown', event => {
    if (!event.isPrimary || event.button !== 0) return;
    origin = {id:event.pointerId, x:event.clientX, y:event.clientY};
    surface.setPointerCapture(event.pointerId);
  });
  surface.addEventListener('pointercancel', () => { origin = null; });
  surface.addEventListener('pointerup', event => {
    if (!origin || origin.id !== event.pointerId) return;
    const dx = event.clientX - origin.x, dy = event.clientY - origin.y;
    origin = null;
    if (Math.abs(dx) > 32 && Math.abs(dx) > Math.abs(dy) * 1.3) select(current + (dx < 0 ? 1 : -1));
  });
  if (panel.id === 'courses') attachCourseScroll(panel, select);
}

// Only pin when the whole preview fits. Native scrolling, taps and swipes stay independent.
function attachCourseScroll(panel, select) {
  const stage = panel.querySelector('.layout');
  const wide = matchMedia('(min-width: 960px) and (min-height: 740px)');
  let start, travel, lastBand;
  function measure() {
    const head = mast.offsetHeight;
    let fits = motion.matches && wide.matches;
    panel.classList.toggle('pinned', fits);
    if (fits && stage.offsetHeight > innerHeight - head + 2) {
      panel.classList.remove('pinned');
      fits = false;
    }
    travel = fits ? panel.offsetHeight - stage.offsetHeight : 0;
    start = panel.getBoundingClientRect().top + scrollY - head;
    lastBand = -1;
    requestSync();
  }
  syncCourses = y => {
    if (!travel || y < start - innerHeight * .5 || y > start + travel + innerHeight * .5) return;
    const progress = Math.max(0, Math.min(1, (y - start) / travel));
    const band = progress < .28 ? 0 : progress < .73 ? 1 : 2;
    if (lastBand === band) return;
    lastBand = band;
    select(band);
  };
  measure();
  motion.addEventListener('change', measure);
  addEventListener('resize', measure);
  addEventListener('load', measure, {once:true});
}

document.querySelectorAll('[data-preview]').forEach(initPreview);
if ('IntersectionObserver' in window) {
  const reveal = new IntersectionObserver(entries => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      if (motion.matches && entry.boundingClientRect.top > 0) entry.target.classList.add('entering');
      reveal.unobserve(entry.target);
    }
  }, {threshold: .08});
  document.querySelectorAll('.chapter').forEach(section => reveal.observe(section));
}

const scan = document.querySelector('#scan');
const scanButton = document.querySelector('.qr-btn');
const copyLink = document.querySelector('#copy-link');
const linkField = scan.querySelector('input');
if (typeof scan.showModal === 'function') {
  scanButton.hidden = false;
  scanButton.addEventListener('click', () => {
    linkField.hidden = true;
    copyLink.querySelector('span').textContent = '复制下载页链接';
    scan.showModal();
  });
  scan.addEventListener('click', event => {
    if (event.target !== scan) return;
    const rect = scan.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right ||
        event.clientY < rect.top || event.clientY > rect.bottom) scan.close();
  });
  copyLink.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(linkField.value);
      copyLink.querySelector('span').textContent = '已复制下载页链接';
    } catch {
      linkField.hidden = false;
      linkField.focus();
      linkField.select();
      copyLink.querySelector('span').textContent = '请手动复制下方链接';
    }
  });
}

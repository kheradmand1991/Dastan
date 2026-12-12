import { Capacitor, registerPlugin } from '@capacitor/core';
import './style.css';

const NativeDastan = registerPlugin('DastanNative');
const el = {
  number: document.querySelector('#story-number'),
  elapsed: document.querySelector('#elapsed'),
  toggle: document.querySelector('#play-toggle'),
  play: document.querySelector('#play-icon'),
  pause: document.querySelector('#pause-icon'),
  status: document.querySelector('#status'),
  choose: document.querySelector('#choose-folder')
};

const state = {
  stories: [], index: -1, playing: false, duration: 0, position: 0,
  native: Capacitor.isNativePlatform(), storyAlreadyLogged: false,
  lastPersistAt: 0, ending: false
};

const persianDigits = value => String(value).replace(/\d/g, d => '۰۱۲۳۴۵۶۷۸۹'[Number(d)]);
const pad = n => String(Math.floor(n)).padStart(2, '0');
function timeLabel(seconds) {
  const s = Math.max(0, Math.floor(seconds || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return persianDigits(h ? `${pad(h)}:${pad(m)}:${pad(sec)}` : `${pad(m)}:${pad(sec)}`);
}
function render() {
  const current = state.stories[state.index];
  el.number.textContent = current ? persianDigits(current.number) : '—';
  el.elapsed.textContent = timeLabel(state.position);
  el.play.hidden = state.playing;
  el.pause.hidden = !state.playing;
  el.toggle.setAttribute('aria-label', state.playing ? 'توقف موقت' : 'پخش');
  el.choose.hidden = state.stories.length > 0;
}
function message(text) { el.status.textContent = text || ''; }
async function persistState() {
  const story = state.stories[state.index];
  if (!state.native || !story) return;
  try {
    await NativeDastan.saveState({
      name: story.name, position: state.position, duration: state.duration,
      wasPlaying: state.playing
    });
  } catch { /* state is also periodically refreshed by the native player */ }
}

async function chooseFolder() {
  if (!state.native) { message('این نسخه فقط در APK به فایل‌های گوشی دسترسی دارد.'); return; }
  try {
    const result = await NativeDastan.chooseFolder();
    state.stories = result.stories || [];
    if (!state.stories.length) {
      message('فایل شماره‌دار MKH در این پوشه پیدا نشد.');
      state.index = -1; render(); return;
    }
    state.index = 0;
    state.position = 0;
    state.duration = 0;
    state.storyAlreadyLogged = false;
    render();
    message(`${persianDigits(state.stories.length)} داستان آماده است.`);
  } catch (e) {
    message('انتخاب پوشه انجام نشد. دوباره تلاش کنید.');
  }
}

async function playCurrent({ resume = false, logStart = false } = {}) {
  const story = state.stories[state.index];
  if (!story || state.ending) return;
  try {
    await NativeDastan.play({ name: story.name, position: resume ? state.position : 0 });
    state.playing = true;
    if (!resume) state.position = 0;
    if (logStart && !state.storyAlreadyLogged) {
      try {
        await NativeDastan.appendLog({ name: story.name });
        state.storyAlreadyLogged = true;
      } catch {
        message('داستان پخش شد، اما ثبت گزارش انجام نشد.');
      }
    }
    await persistState();
    render();
    if (!el.status.textContent.includes('ثبت گزارش')) message('');
  } catch (e) {
    state.playing = false; render(); message('پخش داستان با خطا روبه‌رو شد.');
  }
}

async function pauseCurrent() {
  try {
    const result = await NativeDastan.pause();
    if (Number.isFinite(Number(result.position))) state.position = Number(result.position);
    state.playing = false;
    await persistState();
    render();
  } catch { message('توقف پخش انجام نشد.'); }
}

async function togglePlayback() {
  if (!state.stories.length) return chooseFolder();
  if (state.playing) return pauseCurrent();
  if (state.index < 0) state.index = 0;
  const shouldLog = !state.storyAlreadyLogged;
  await playCurrent({ resume: state.position > 0, logStart: shouldLog });
}

async function restoreLibrary() {
  try {
    const result = await NativeDastan.loadStories();
    state.stories = result.stories || [];
    if (!state.stories.length) throw new Error('EMPTY');
    const saved = await NativeDastan.getSavedState();
    const found = state.stories.findIndex(s => s.name === saved.name);
    state.index = found >= 0 ? found : 0;
    state.position = found >= 0 ? Number(saved.position || 0) : 0;
    state.duration = Number(saved.duration || 0);
    state.storyAlreadyLogged = found >= 0 && Boolean(saved.name);
    render();
    if (found >= 0 && saved.wasPlaying) {
      await playCurrent({ resume: true, logStart: false });
    } else {
      state.playing = false; render();
      message('آماده پخش');
    }
  } catch {
    state.stories = []; state.index = -1; render();
    message('برای شروع، پوشه داستان‌ها را انتخاب کنید.');
  }
}

async function tick() {
  if (!state.native || !state.stories.length || state.ending) return;
  try {
    const p = await NativeDastan.getPlaybackState();
    state.position = Number(p.position || 0);
    state.duration = Number(p.duration || 0);
    state.playing = Boolean(p.playing);
    render();
    if (Date.now() - state.lastPersistAt > 2500) {
      state.lastPersistAt = Date.now();
      await persistState();
    }
    if (p.ended) {
      if (state.index + 1 < state.stories.length) {
        state.index += 1;
        state.position = 0; state.duration = 0;
        state.storyAlreadyLogged = false;
        await playCurrent({ resume: false, logStart: true });
      } else {
        state.playing = false; state.position = 0;
        await NativeDastan.stop();
        await persistState();
        render(); message('داستان‌ها به پایان رسیدند.');
      }
    }
  } catch { /* temporary bridge interruption */ }
}

el.toggle.addEventListener('click', togglePlayback);
el.choose.addEventListener('click', chooseFolder);
window.addEventListener('pagehide', persistState);
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') persistState(); });
render();
if (state.native) restoreLibrary();
else message('پیش‌نمایش وب؛ برای دسترسی به فایل‌های گوشی، APK را نصب کنید.');
setInterval(tick, 1000);

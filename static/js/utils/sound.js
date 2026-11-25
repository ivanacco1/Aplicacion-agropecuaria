// Motor de Audio y Síntesis Vocal (Web Audio API)
import { state } from '../state.js';

export class SoundEngine {
  constructor() {
    this.ctx = null;
  }

  init() {
    if (!this.ctx && (window.AudioContext || window.webkitAudioContext)) {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      this.ctx = new AudioCtx();
    }
  }

  // Tono positivo (campana armónica ascendente para sumas y éxitos)
  playPositiveChime() {
    if (!state.soundEnabled) return;
    try {
      this.init();
      if (!this.ctx) return;
      const now = this.ctx.currentTime;
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();

      osc.type = 'sine';
      osc.frequency.setValueAtTime(523.25, now); // C5
      osc.frequency.exponentialRampToValueAtTime(659.25, now + 0.12); // E5
      osc.frequency.exponentialRampToValueAtTime(783.99, now + 0.25); // G5

      gain.gain.setValueAtTime(0.3, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.35);

      osc.connect(gain);
      gain.connect(this.ctx.destination);

      osc.start(now);
      osc.stop(now + 0.35);
    } catch (e) {
      console.warn('AudioContext error:', e);
    }
  }

  // Tono de advertencia / baja (tono más grave y seco para muertes/restas)
  playWarningTone() {
    if (!state.soundEnabled) return;
    try {
      this.init();
      if (!this.ctx) return;
      const now = this.ctx.currentTime;
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();

      osc.type = 'triangle';
      osc.frequency.setValueAtTime(329.63, now); // E4
      osc.frequency.exponentialRampToValueAtTime(261.63, now + 0.2); // C4

      gain.gain.setValueAtTime(0.35, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.3);

      osc.connect(gain);
      gain.connect(this.ctx.destination);

      osc.start(now);
      osc.stop(now + 0.3);
    } catch (e) {
      console.warn('AudioContext error:', e);
    }
  }

  // Síntesis de voz en español para confirmaciones de campo
  speak(text) {
    if (!state.soundEnabled || !('speechSynthesis' in window)) return;
    try {
      window.speechSynthesis.cancel(); // Cancelar cualquier frase anterior
      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = 'es-ES';
      utterance.rate = 1.05; // Ritmo fluido y ágil
      window.speechSynthesis.speak(utterance);
    } catch (e) {
      console.warn('SpeechSynthesis error:', e);
    }
  }
}

export const sounds = new SoundEngine();

// Conmutador del estado de audio para UI
export function toggleMangaSound(onToastCallback) {
  state.soundEnabled = !state.soundEnabled;
  localStorage.setItem('agrostock_sound', state.soundEnabled);
  updateSoundButtonUI();

  if (state.soundEnabled) {
    sounds.playPositiveChime();
    sounds.speak('Audio activado');
    if (typeof onToastCallback === 'function') {
      onToastCallback('Sonido y voz activados', 'success');
    }
  } else {
    if (typeof onToastCallback === 'function') {
      onToastCallback('Sonido silenciado', 'info');
    }
  }
}

// Actualización visual del botón de audio en la barra de herramientas / manga
export function updateSoundButtonUI() {
  const btn = document.getElementById('mangaSoundToggle');
  const text = document.getElementById('mangaSoundText');
  const icon = document.getElementById('mangaSoundIcon');
  if (!btn) return;

  if (state.soundEnabled) {
    btn.className = "px-3 py-2 bg-emerald-100 hover:bg-emerald-200 text-emerald-950 font-black text-xs rounded-xl border border-emerald-400 flex items-center space-x-1.5 transition";
    if (text) text.textContent = "Audio Activado";
    if (icon) {
      icon.setAttribute('data-lucide', 'volume-2');
      icon.setAttribute('class', 'w-4 h-4 text-emerald-700');
    }
  } else {
    btn.className = "px-3 py-2 bg-slate-200 hover:bg-slate-300 text-slate-700 font-bold text-xs rounded-xl border border-slate-300 flex items-center space-x-1.5 transition";
    if (text) text.textContent = "Silenciado";
    if (icon) {
      icon.setAttribute('data-lucide', 'volume-x');
      icon.setAttribute('class', 'w-4 h-4 text-slate-500');
    }
  }

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}

export default sounds;

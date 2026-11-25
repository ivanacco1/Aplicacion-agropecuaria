// Utilidades y Helpers Puros - AgroStock Ganadero
import { state } from '../state.js';
import { sounds } from './sound.js';

/**
 * Escapa caracteres HTML para prevenir vulnerabilidades XSS
 * @param {string|number|null|undefined} text 
 * @returns {string}
 */
export function escapeHtml(text) {
  if (text === null || text === undefined) return '';
  return String(text)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#039;');
}

/**
 * Cierra cualquier modal por su ID de elemento
 * @param {string} id 
 */
export function closeModal(id) {
  const modal = document.getElementById(id);
  if (modal) {
    modal.classList.add('hidden');
  }
}

/**
 * Abre cualquier modal por su ID de elemento
 * @param {string} id 
 */
export function openModal(id) {
  const modal = document.getElementById(id);
  if (modal) {
    modal.classList.remove('hidden');
  }
}

/**
 * Notificación Toast visual y auditiva en esquina inferior
 * @param {string} msg 
 * @param {'success'|'error'|'warning'|'info'} type 
 */
export function showToast(msg, type = 'success') {
  const toast = document.getElementById('toast');
  const toastMsg = document.getElementById('toastMsg');
  const toastEmoji = document.getElementById('toastEmoji');
  if (!toast || !toastMsg) return;

  toastMsg.textContent = msg;
  const icons = {
    success: '<i data-lucide="check-circle-2" class="w-5 h-5 text-emerald-500"></i>',
    error: '<i data-lucide="x-circle" class="w-5 h-5 text-rose-500"></i>',
    warning: '<i data-lucide="alert-triangle" class="w-5 h-5 text-amber-500"></i>',
    info: '<i data-lucide="info" class="w-5 h-5 text-sky-500"></i>'
  };

  const bgClasses = {
    success: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-emerald-500/30 shadow-xl shadow-emerald-500/10 backdrop-blur-md',
    error: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-rose-500/30 shadow-xl shadow-rose-500/10 backdrop-blur-md',
    warning: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-amber-500/30 shadow-xl shadow-amber-500/10 backdrop-blur-md',
    info: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-sky-500/30 shadow-xl shadow-sky-500/10 backdrop-blur-md'
  };

  if (toastEmoji) {
    toastEmoji.innerHTML = icons[type] || icons.success;
    if (window.lucide) window.lucide.createIcons({ nodes: [toastEmoji] });
  }

  toast.className = `fixed bottom-6 right-6 z-50 px-6 py-4 rounded-lg shadow-2xl flex items-center space-x-3 transition transform duration-200 border-2 ${bgClasses[type] || bgClasses.success} translate-y-0 opacity-100 pointer-events-auto`;

  if (type === 'success') {
    sounds.playPositiveChime();
  } else if (type === 'error' || type === 'warning') {
    sounds.playWarningTone();
  }

  if (state.toastTimeout) clearTimeout(state.toastTimeout);
  state.toastTimeout = setTimeout(() => {
    toast.classList.remove('translate-y-0', 'opacity-100', 'pointer-events-auto');
    toast.classList.add('translate-y-24', 'opacity-0', 'pointer-events-none');
  }, 3500);
}

/**
 * Previene doble clic y muestra spinner accesible en botones asíncronos
 * @param {HTMLButtonElement|HTMLElement} btn 
 * @param {Function} asyncFn 
 * @param {string} loadingText 
 */
export async function withButtonLoading(btn, asyncFn, loadingText = 'Procesando...') {
  if (!btn) return await asyncFn();
  if (btn.disabled) return;
  const originalHtml = btn.innerHTML;
  btn.disabled = true;
  btn.classList.add('opacity-75', 'cursor-not-allowed');
  btn.innerHTML = `
    <span class="inline-flex items-center justify-center gap-2">
      <svg class="animate-spin h-4 w-4 text-current" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
        <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
        <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
      </svg>
      <span>${loadingText}</span>
    </span>
  `;
  try {
    return await asyncFn();
  } finally {
    btn.disabled = false;
    btn.classList.remove('opacity-75', 'cursor-not-allowed');
    btn.innerHTML = originalHtml;
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  }
}

/**
 * Formateo numérico con separador de miles y decimales
 * @param {number} val 
 * @param {number} decimals 
 * @returns {string}
 */
export function formatNumber(val, decimals = 0) {
  if (val === null || val === undefined || isNaN(val)) return '0';
  return Number(val).toLocaleString('es-AR', {
    minimumFractionDigits: decimals,
    maximumFractionDigits: decimals
  });
}

/**
 * Formateo de moneda (pesos o dólares)
 * @param {number} val 
 * @param {string} currency 
 * @returns {string}
 */
export function formatCurrency(val, currency = '$') {
  if (val === null || val === undefined || isNaN(val)) return `${currency} 0`;
  return `${currency} ${Number(val).toLocaleString('es-AR', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  })}`;
}

/**
 * Animación fluida de contadores numéricos (Count-up easing)
 * @param {HTMLElement} el 
 * @param {number} endVal 
 * @param {number} [duration=750] 
 * @param {number} [decimals=0] 
 * @param {string} [suffix=''] 
 */
export function animateCountUp(el, endVal, duration = 750, decimals = 0, suffix = '') {
  if (!el) return;
  const target = parseFloat(endVal) || 0;
  const current = parseFloat(el.getAttribute('data-count-val') || '0');
  const startTimestamp = performance.now();

  function step(timestamp) {
    const progress = Math.min((timestamp - startTimestamp) / duration, 1);
    const easeOut = 1 - Math.pow(1 - progress, 3);
    const val = current + (target - current) * easeOut;
    el.textContent = (decimals > 0 ? val.toFixed(decimals) : Math.round(val).toLocaleString('es-AR')) + suffix;
    if (progress < 1) {
      requestAnimationFrame(step);
    } else {
      el.setAttribute('data-count-val', target);
    }
  }
  requestAnimationFrame(step);
}

/**
 * Feedback háptico / vibración física en dispositivos móviles de campo
 * @param {'light'|'success'|'warning'|'danger'} type 
 */
export function hapticFeedback(type = 'light') {
  if (!navigator.vibrate) return;
  try {
    switch (type) {
      case 'light':
        navigator.vibrate(35);
        break;
      case 'success':
        navigator.vibrate([35, 45, 70]);
        break;
      case 'warning':
      case 'danger':
        navigator.vibrate([80, 50, 100]);
        break;
    }
  } catch (_) {}
}

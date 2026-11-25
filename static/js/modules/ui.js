// AgroStock Ganadero - Módulo de Navegación, Temas, Comandos y UI General
import { state } from '../state.js';
import { showToast, hapticFeedback } from '../utils/helpers.js';
import { ROLE_TABS, getActiveRole } from './rbac.js';

let currentTab = 'dashboard';
const tabChangeListeners = {};

export const TAB_GROUPS = [
  {
    parentTab: 'dashboard',
    items: [
      { id: 'dashboard', label: 'Panel General', icon: 'layout-dashboard' },
      { id: 'graficos', label: 'Gráficos & KPI', icon: 'pie-chart' }
    ]
  },
  {
    parentTab: 'hacienda',
    items: [
      { id: 'hacienda', label: 'Lotes & Vacas', icon: 'layers' },
      { id: 'croquis', label: 'Croquis 2D', icon: 'map' },
      { id: 'cria', label: 'Cría & Reproducción', icon: 'heart-pulse' }
    ]
  },
  {
    parentTab: 'sanidad',
    items: [
      { id: 'sanidad', label: 'Vacunar / Curar', icon: 'syringe' },
      { id: 'plan_sanitario', label: 'Plan Sanitario', icon: 'calendar-check' },
      { id: 'tratamientos', label: 'Libro Sanitario', icon: 'clipboard-list' },
      { id: 'farmacia', label: 'Comida y Remedios', icon: 'package' }
    ]
  },
  {
    parentTab: 'guias',
    items: [
      { id: 'guias', label: 'Remitos de Carga', icon: 'truck' },
      { id: 'historial', label: 'Historial', icon: 'file-text' }
    ]
  }
];

const FIELD_TABS = ['manga', 'hacienda', 'croquis', 'cria', 'caravanas', 'sanidad', 'plan_sanitario', 'tratamientos', 'farmacia'];

function getTabGroup(tabName) {
  return TAB_GROUPS.find(g => g.items.some(item => item.id === tabName)) || null;
}

function renderContextualSubtabs(tabName, allowedTabs) {
  const container = document.getElementById('contextualSubtabBar');
  if (!container) return;

  const group = getTabGroup(tabName);
  if (!group) {
    container.classList.add('hidden');
    container.innerHTML = '';
    return;
  }

  const visibleItems = group.items.filter(item => allowedTabs.includes(item.id));
  if (visibleItems.length <= 1) {
    container.classList.add('hidden');
    container.innerHTML = '';
    return;
  }

  container.classList.remove('hidden');
  container.innerHTML = `
    <div class="subtab-bar" role="tablist" aria-label="Subsecciones">
      ${visibleItems.map(item => {
        const isActive = item.id === tabName;
        return `
          <button
            type="button"
            role="tab"
            aria-selected="${isActive ? 'true' : 'false'}"
            onclick="switchTab('${item.id}')"
            class="subtab-pill ${isActive ? 'active' : ''}">
            <i data-lucide="${item.icon}" class="w-3.5 h-3.5"></i>
            <span>${item.label}</span>
          </button>
        `;
      }).join('')}
    </div>
  `;
}

/**
 * Registra una función que se ejecutará cuando el usuario active una pestaña específica
 * @param {string} tabName 
 * @param {Function} handler 
 */
export function registerTabHandler(tabName, handler) {
  tabChangeListeners[tabName] = handler;
}

export function getCurrentTab() {
  if (currentTab) return currentTab;
  const activeContent = document.querySelector('.tab-content:not(.hidden)');
  if (activeContent && activeContent.id) {
    return activeContent.id.replace('view-', '');
  }
  return 'dashboard';
}

/**
 * Conmuta la vista activa verificando permisos RBAC, sub-pestañas y URL hash
 * @param {string} tabName 
 * @param {{ skipHash?: boolean }} [options]
 */
export function switchTab(tabName, options = {}) {
  const activeUserRole = getActiveRole();
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;

  let resolvedTab = tabName;
  if (!allowedTabs.includes(resolvedTab)) {
    const group = getTabGroup(resolvedTab);
    const allowedSibling = group ? group.items.find(item => allowedTabs.includes(item.id)) : null;
    if (allowedSibling) {
      resolvedTab = allowedSibling.id;
    } else {
      console.warn(`[RBAC] Acceso no autorizado a pestaña '${tabName}' para el rol ${activeUserRole}`);
      showToast(`Tu rol actual (${activeUserRole}) no tiene acceso a esta sección`, 'warning');
      return;
    }
  }

  currentTab = resolvedTab;

  // Actualizar URL hash para habilitar botón Atrás y enlaces directos
  if (!options.skipHash && typeof window !== 'undefined' && window.location) {
    const desiredHash = `#${resolvedTab}`;
    if (window.location.hash !== desiredHash) {
      try {
        window.history.pushState(null, '', desiredHash);
      } catch (_) {
        window.location.hash = desiredHash;
      }
    }
  }

  // Ocultar todas las vistas
  document.querySelectorAll('.tab-content').forEach(el => el.classList.add('hidden'));

  // Desactivar items de la sidebar desktop
  document.querySelectorAll('.sidebar-nav-item').forEach(el => {
    el.classList.remove('bg-slate-100', 'dark:bg-slate-800', 'text-slate-900', 'dark:text-white', 'font-semibold', 'bg-emerald-500/10', 'text-emerald-600', 'dark:text-emerald-400', 'font-bold', 'border-r-4', 'border-emerald-500');
    el.classList.add('text-slate-600', 'dark:text-slate-300');
    el.removeAttribute('aria-current');
    const icon = el.querySelector('i');
    if (icon) {
      icon.classList.remove('text-slate-900', 'dark:text-white', 'text-emerald-500');
      icon.classList.add('text-slate-400', 'dark:text-slate-500');
    }
  });

  // Desactivar items de la bottom bar móvil
  document.querySelectorAll('.mobile-bottom-nav-item').forEach(el => {
    el.classList.remove('text-slate-900', 'dark:text-white', 'text-emerald-600', 'dark:text-emerald-400', 'font-bold');
    el.classList.add('text-slate-500', 'dark:text-slate-400');
    el.removeAttribute('aria-current');
  });

  // Retrocompatibilidad con .nav-tab
  document.querySelectorAll('.nav-tab').forEach(el => {
    el.classList.remove('border-emerald-400', 'text-white');
    el.classList.add('border-transparent', 'text-slate-400');
  });

  const group = getTabGroup(resolvedTab);
  const parentTabId = group ? group.parentTab : resolvedTab;

  const targetView = document.getElementById(`view-${resolvedTab}`);
  const targetTab = document.getElementById(`tab-${resolvedTab}`) || document.getElementById(`tab-${parentTabId}`);
  const targetMobileTab = document.getElementById(`mobile-tab-${resolvedTab}`) || document.getElementById(`mobile-tab-${parentTabId}`);

  if (targetView) targetView.classList.remove('hidden');
  if (targetTab) {
    targetTab.classList.add('bg-slate-100', 'dark:bg-slate-800', 'text-slate-900', 'dark:text-white', 'font-semibold');
    targetTab.classList.remove('text-slate-600', 'dark:text-slate-300');
    targetTab.setAttribute('aria-current', 'page');
    const icon = targetTab.querySelector('i');
    if (icon) {
      icon.classList.remove('text-slate-400', 'dark:text-slate-500');
      icon.classList.add('text-slate-900', 'dark:text-white');
    }
  }
  if (targetMobileTab) {
    targetMobileTab.classList.add('text-emerald-600', 'dark:text-emerald-400', 'font-bold');
    targetMobileTab.classList.remove('text-slate-500', 'dark:text-slate-400');
    targetMobileTab.setAttribute('aria-current', 'page');
  }

  // Renderizar barra de sub-pestañas si la vista pertenece a un grupo consolidado
  renderContextualSubtabs(resolvedTab, allowedTabs);

  // Actualizar Breadcrumb del Encabezado
  const breadcrumbEl = document.getElementById('currentViewBreadcrumb');
  const tabTitles = {
    dashboard: 'Inicio / Panel General',
    inteligencia: 'Alertas & Pesajes (GDP)',
    finanzas: 'Finanzas & Margen Bruto',
    manga: 'Manga Táctil',
    croquis: 'Hacienda / Croquis 2D',
    graficos: 'Inicio / Gráficos & KPI',
    hacienda: 'Hacienda & Potreros',
    cria: 'Hacienda / Cría & Reproducción',
    farmacia: 'Sanidad / Comida y Remedios',
    sanidad: 'Sanidad / Vacunar y Curar',
    plan_sanitario: 'Sanidad / Plan Sanitario Preventivo',
    tratamientos: 'Sanidad / Libro Sanitario',
    caravanas: 'Caravanas & Animales',
    guias: 'Remitos de Carga',
    historial: 'Remitos / Historial de Eventos'
  };
  if (breadcrumbEl && tabTitles[resolvedTab]) {
    breadcrumbEl.textContent = tabTitles[resolvedTab];
  }

  // Cerrar sidebar móvil si estaba abierto
  closeMobileSidebar();

  // Scroll suave al inicio del contenido
  const mainEl = document.querySelector('main');
  if (mainEl) mainEl.scrollTop = 0;

  // Ejecutar hook de pestaña si fue registrado
  if (typeof tabChangeListeners[resolvedTab] === 'function') {
    tabChangeListeners[resolvedTab]();
  }

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}

export function initHashRouting() {
  const applyFromHash = () => {
    const raw = (window.location.hash || '').replace(/^#/, '').trim();
    if (!raw) return;
    const exists = document.getElementById(`view-${raw}`);
    if (exists && raw !== currentTab) {
      switchTab(raw, { skipHash: true });
    }
  };

  window.addEventListener('hashchange', applyFromHash);
  window.addEventListener('popstate', applyFromHash);

  const initialHash = (window.location.hash || '').replace(/^#/, '').trim();
  if (initialHash && document.getElementById(`view-${initialHash}`)) {
    switchTab(initialHash, { skipHash: true });
  } else {
    switchTab(currentTab || 'dashboard', { skipHash: true });
  }
}

// ==================== DRAWER MÓVIL ====================

export function toggleMobileSidebar() {
  const sidebar = document.getElementById('mobileSidebar');
  const backdrop = document.getElementById('mobileSidebarBackdrop');
  if (!sidebar || !backdrop) return;
  const isHidden = sidebar.classList.contains('-translate-x-full');
  if (isHidden) {
    sidebar.classList.remove('-translate-x-full');
    backdrop.classList.remove('hidden');
  } else {
    sidebar.classList.add('-translate-x-full');
    backdrop.classList.add('hidden');
  }
}

export function closeMobileSidebar() {
  const sidebar = document.getElementById('mobileSidebar');
  const backdrop = document.getElementById('mobileSidebarBackdrop');
  if (sidebar) sidebar.classList.add('-translate-x-full');
  if (backdrop) backdrop.classList.add('hidden');
}

// ==================== COMMAND PALETTE (CTRL + K) ====================

export const commandPaletteItems = [
  { id: 'dashboard', title: 'Inicio / Panel General', category: 'Navegación', icon: 'layout-dashboard', action: () => switchTab('dashboard') },
  { id: 'manga', title: 'Manga (Conteo Rápido de Corral)', category: 'Campo', icon: 'smartphone', action: () => switchTab('manga') },
  { id: 'hacienda', title: 'Mis Vacas, Lotes y Potreros', category: 'Campo', icon: 'layers', action: () => switchTab('hacienda') },
  { id: 'caravanas', title: 'Caravanas & Trazabilidad Individual', category: 'Campo', icon: 'tag', action: () => switchTab('caravanas') },
  { id: 'new_animal', title: '+ Registrar Nueva Caravana', category: 'Acción', icon: 'plus-circle', action: () => { switchTab('caravanas'); if (window.openNewAnimalModal) window.openNewAnimalModal(); } },
  { id: 'sanidad', title: 'Vacunar o Curar Animales', category: 'Sanidad', icon: 'syringe', action: () => switchTab('sanidad') },
  { id: 'tratamientos', title: 'Libro Sanitario y Períodos de Carencia', category: 'Sanidad', icon: 'clipboard-list', action: () => switchTab('tratamientos') },
  { id: 'farmacia', title: 'Inventario de Comida y Remedios', category: 'Stock', icon: 'package', action: () => switchTab('farmacia') },
  { id: 'guias', title: 'Emitir Remito Interno de Carga / Pre-Despacho', category: 'Logística', icon: 'truck', action: () => switchTab('guias') },
  { id: 'graficos', title: 'Gráficos y Estadísticas del Rodeo', category: 'Reportes', icon: 'pie-chart', action: () => switchTab('graficos') },
  { id: 'historial', title: 'Historial de Movimientos y Eventos', category: 'Auditoría', icon: 'file-text', action: () => switchTab('historial') },
  { id: 'excel', title: 'Descargar Planilla Oficial de Hacienda en Excel', category: 'Exportar', icon: 'file-spreadsheet', action: () => { if (window.downloadExcelReport) window.downloadExcelReport(); } },
  { id: 'backup', title: 'Descargar Copia de Seguridad Completa (.db)', category: 'Sistema', icon: 'hard-drive-download', action: () => { if (window.downloadBackupDb) window.downloadBackupDb(); } },
  { id: 'settings', title: 'Configuración del Establecimiento / Estancia', category: 'Ajustes', icon: 'settings', action: () => { if (window.openSettingsModal) window.openSettingsModal(); } },
  { id: 'field_mode', title: 'Alternar Modo Campo (Interfaz Simplificada de Corral)', category: 'Ajustes', icon: 'tractor', action: () => toggleFieldMode() },
  { id: 'theme', title: 'Cambiar Modo Nocturno / Claro', category: 'Ajustes', icon: 'moon', action: () => toggleTheme() }
];

let selectedCommandIndex = 0;
let filteredCommands = [...commandPaletteItems];

export function openCommandPalette() {
  const modal = document.getElementById('commandPaletteModal');
  const input = document.getElementById('commandPaletteInput');
  if (modal) {
    modal.classList.remove('hidden');
    if (input) {
      input.value = '';
      filterCommandPalette('');
      setTimeout(() => input.focus(), 60);
    }
  }
}

export function closeCommandPalette() {
  const modal = document.getElementById('commandPaletteModal');
  if (modal) modal.classList.add('hidden');
}

export function filterCommandPalette(query) {
  const activeUserRole = getActiveRole();
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;
  const q = (query || '').toLowerCase().trim();

  filteredCommands = commandPaletteItems.filter(item => {
    if (ROLE_TABS.OWNER.includes(item.id) && !allowedTabs.includes(item.id)) {
      return false;
    }
    if (item.id === 'new_animal' && !allowedTabs.includes('caravanas')) {
      return false;
    }
    if (activeUserRole === 'VIEWER' && item.category === 'Acción') {
      return false;
    }
    return !q || item.title.toLowerCase().includes(q) || item.category.toLowerCase().includes(q);
  });
  selectedCommandIndex = 0;
  renderCommandPaletteResults();
}

export function renderCommandPaletteResults() {
  const container = document.getElementById('commandPaletteResults');
  if (!container) return;

  if (filteredCommands.length === 0) {
    container.innerHTML = `<div class="p-4 text-center text-xs text-slate-400 font-medium">No se encontraron comandos coincidentes</div>`;
    return;
  }

  container.innerHTML = filteredCommands.map((item, index) => {
    const isSelected = index === selectedCommandIndex;
    return `
      <div onclick="window.executeCommand(${index})" class="flex items-center justify-between px-3 py-2.5 rounded-xl text-sm font-semibold cursor-pointer transition ${isSelected ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-bold border border-emerald-500/30' : 'text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800/60'}">
        <div class="flex items-center space-x-3">
          <i data-lucide="${item.icon}" class="w-4 h-4 text-slate-400"></i>
          <span>${item.title}</span>
        </div>
        <span class="text-[10px] font-bold uppercase tracking-wider text-slate-400 px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800">${item.category}</span>
      </div>
    `;
  }).join('');

  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}

export function executeCommand(index) {
  const cmd = filteredCommands[index];
  if (cmd) {
    closeCommandPalette();
    cmd.action();
  }
}

// ==================== TEMAS: CLARO, OSCURO Y SOLAR ====================

export function initTheme() {
  const saved = localStorage.getItem('agrostock_theme') || 'light';
  state.theme = saved;
  applyThemeUI(saved);

  const isSolar = localStorage.getItem('agrostock_solar_mode') === 'true';
  if (isSolar) {
    document.documentElement.classList.add('solar-mode');
  }

  const isFieldMode = localStorage.getItem('agrostock_field_mode') === 'true';
  if (isFieldMode) {
    document.documentElement.classList.add('field-mode');
    const fieldBtn = document.getElementById('fieldModeToggleBtn');
    if (fieldBtn) fieldBtn.setAttribute('aria-pressed', 'true');
  }
}

export function toggleFieldMode() {
  const isField = document.documentElement.classList.toggle('field-mode');
  localStorage.setItem('agrostock_field_mode', isField ? 'true' : 'false');
  const fieldBtn = document.getElementById('fieldModeToggleBtn');
  if (fieldBtn) fieldBtn.setAttribute('aria-pressed', isField ? 'true' : 'false');

  if (isField && !FIELD_TABS.includes(currentTab)) {
    const allowedTabs = ROLE_TABS[getActiveRole()] || ROLE_TABS.OWNER;
    const target = FIELD_TABS.find(t => allowedTabs.includes(t));
    if (target) switchTab(target);
  }

  hapticFeedback('success');
  showToast(isField ? 'Modo Campo activado (interfaz simplificada de corral)' : 'Modo Backoffice completo restaurado', 'info');
}

export function toggleTheme(onThemeChangeCallback) {
  const next = state.theme === 'dark' ? 'light' : 'dark';
  state.theme = next;
  localStorage.setItem('agrostock_theme', next);
  applyThemeUI(next);
  if (typeof onThemeChangeCallback === 'function') {
    onThemeChangeCallback(next);
  }
  showToast(next === 'dark' ? 'Modo Nocturno activado 🌙' : 'Modo Claro activado ☀️', 'info');
}

export function applyThemeUI(theme) {
  const isDark = theme === 'dark';
  document.documentElement.classList.toggle('dark', isDark);
  document.body.classList.toggle('dark', isDark);

  const icon = document.getElementById('themeToggleIcon');
  const text = document.getElementById('themeToggleText');
  const btn = document.getElementById('themeToggleBtn');
  if (icon) { icon.innerHTML = isDark ? '<i data-lucide="sun" class="w-4 h-4 text-amber-500"></i>' : '<i data-lucide="moon" class="w-4 h-4 text-slate-400"></i>'; if (window.lucide) lucide.createIcons(); }
  if (text) text.textContent = isDark ? 'Día' : 'Noche';
  if (btn) btn.title = isDark ? 'Cambiar a Modo Día / Claro' : 'Cambiar a Modo Nocturno / Oscuro';
}

export function toggleSolarMode() {
  const isSolar = document.documentElement.classList.toggle('solar-mode');
  localStorage.setItem('agrostock_solar_mode', isSolar ? 'true' : 'false');
  hapticFeedback('success');
  showToast(isSolar ? 'Modo Alto Contraste Solar activado ☀️' : 'Modo Solar desactivado', 'info');
}

// ==================== ATAJOS DE TECLADO ====================

export function initKeyboardShortcuts() {
  window.addEventListener('keydown', (e) => {
    const cmdModal = document.getElementById('commandPaletteModal');
    if (cmdModal && !cmdModal.classList.contains('hidden')) {
      if (e.key === 'ArrowDown') {
        e.preventDefault();
        if (filteredCommands.length > 0) {
          selectedCommandIndex = (selectedCommandIndex + 1) % filteredCommands.length;
          renderCommandPaletteResults();
        }
        return;
      }
      if (e.key === 'ArrowUp') {
        e.preventDefault();
        if (filteredCommands.length > 0) {
          selectedCommandIndex = (selectedCommandIndex - 1 + filteredCommands.length) % filteredCommands.length;
          renderCommandPaletteResults();
        }
        return;
      }
      if (e.key === 'Enter') {
        e.preventDefault();
        if (filteredCommands.length > 0) {
          executeCommand(selectedCommandIndex);
        }
        return;
      }
      if (e.key === 'Escape') {
        e.preventDefault();
        closeCommandPalette();
        return;
      }
    }

    if ((e.ctrlKey || e.metaKey) && (e.key === 'k' || e.key === 'K')) {
      e.preventDefault();
      openCommandPalette();
      return;
    }

    const tag = (e.target.tagName || '').toLowerCase();
    const isInput = tag === 'input' || tag === 'textarea' || tag === 'select';

    if (e.key === 'Escape') {
      const openModals = document.querySelectorAll('.fixed:not(.hidden)');
      openModals.forEach(m => {
        if (m.id !== 'toast') m.classList.add('hidden');
      });
      return;
    }

    if (isInput) return;

    // Teclas 1 a 9: cambio rápido de pestaña
    const tabs = ['dashboard', 'manga', 'croquis', 'graficos', 'hacienda', 'farmacia', 'sanidad', 'tratamientos', 'caravanas', 'guias', 'historial'];
    const num = parseInt(e.key, 10);
    if (!isNaN(num) && num >= 1 && num <= 9) {
      e.preventDefault();
      switchTab(tabs[num - 1]);
      return;
    }

    // Tecla D: toggle tema nocturno
    if (e.key === 'd' || e.key === 'D') {
      e.preventDefault();
      toggleTheme();
      return;
    }

    // Tecla ?: ayuda de atajos
    if (e.key === '?') {
      e.preventDefault();
      openShortcutsModal();
      return;
    }

    // Tecla B o /: foco en buscador activo
    if (e.key === 'b' || e.key === 'B' || e.key === '/') {
      e.preventDefault();
      const currentView = document.querySelector('.tab-content:not(.hidden)');
      if (currentView) {
        if (currentView.id === 'view-caravanas') {
          const inp = document.getElementById('animalSearchInput');
          if (inp) { inp.focus(); inp.select(); }
        } else if (currentView.id === 'view-tratamientos') {
          const inp = document.getElementById('healthSearchInput');
          if (inp) { inp.focus(); inp.select(); }
        }
      }
      return;
    }

    // Tecla N: nuevo registro dinámico según contexto
    if (e.key === 'n' || e.key === 'N') {
      e.preventDefault();
      const currentView = document.querySelector('.tab-content:not(.hidden)');
      if (currentView) {
        if (currentView.id === 'view-caravanas' && window.openNewAnimalModal) window.openNewAnimalModal();
        else if (currentView.id === 'view-hacienda' && window.openNewBatchModal) window.openNewBatchModal();
        else if ((currentView.id === 'view-dashboard' || currentView.id === 'view-croquis') && window.openNewPaddockModal) window.openNewPaddockModal();
        else if (currentView.id === 'view-sanidad') switchTab('sanidad');
        else if (currentView.id === 'view-farmacia' && window.openSupplyMovementModal) window.openSupplyMovementModal();
      }
      return;
    }
  });
}

export function openShortcutsModal() {
  const modal = document.getElementById('shortcutsModal');
  if (modal) modal.classList.remove('hidden');
}

// ==================== SERVICE WORKER & ESTADO DE CONEXIÓN ====================
import { syncOfflineQueue, updatePendingSyncBadge } from '../utils/offlineQueue.js';

export function initServiceWorker(onSyncedCallback) {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
    navigator.serviceWorker.addEventListener('message', (event) => {
      if (event.data && event.data.type === 'SYNC_OFFLINE_OUTBOX') {
        syncOfflineQueue(onSyncedCallback);
      }
    });
  }
}

export function initOnlineListener(onSyncedCallback) {
  const badge = document.getElementById('connectionBadge');
  const sidebarDot = document.getElementById('sidebarConnectionDot');
  const sidebarText = document.getElementById('sidebarConnectionText');

  function update() {
    if (navigator.onLine) {
      if (badge) {
        badge.className = "hidden sm:inline-flex items-center px-3 py-1 rounded text-xs font-bold bg-emerald-500/20 text-emerald-200 border border-emerald-400/30";
        badge.innerHTML = '<span class="w-2.5 h-2.5 mr-2 bg-emerald-400 rounded-full animate-pulse"></span> Conectado';
      }
      if (sidebarDot) sidebarDot.className = 'w-2 h-2 rounded-full bg-emerald-500 animate-pulse';
      if (sidebarText) sidebarText.textContent = 'Conectado';
      syncOfflineQueue(onSyncedCallback);
    } else {
      if (badge) {
        badge.className = "hidden sm:inline-flex items-center px-3 py-1 rounded text-xs font-bold bg-amber-500/20 text-amber-300 border border-amber-400/30";
        badge.innerHTML = '<span class="w-2.5 h-2.5 mr-2 bg-amber-400 rounded-full"></span> Sin Conexión';
      }
      if (sidebarDot) sidebarDot.className = 'w-2 h-2 rounded-full bg-amber-500';
      if (sidebarText) sidebarText.textContent = 'Modo Offline';
    }
  }
  window.addEventListener('online', update);
  window.addEventListener('offline', update);
  update();
  updatePendingSyncBadge();
}

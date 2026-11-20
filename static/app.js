// AgroStock Ganadero - Lógica de Cliente y Campo (Con Audio, Excel y Backup)
function escapeHtml(text) {
  if (text === null || text === undefined) return '';
  return String(text).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#039;');
}

let state = {
  summary: null,
  batches: [],
  paddocks: [],
  categories: [],
  warehouses: [],
  supplies: [],
  healthEvents: [],
  selectedMangaBatchId: null,
  activeSupplyForUse: null,
  activeSupplyForAdd: null,
  soundEnabled: localStorage.getItem('agrostock_sound') !== 'false', // Por defecto activado
  healthFilterText: '',
  healthFilterStatus: 'all', // 'all', 'active', 'ready'
  healthSortColumn: null, // 'vacuna', 'lote', 'cantidad', 'aplicado', 'apto_faena', 'cantidad_consumida'
  healthSortDirection: 'asc', // 'asc' o 'desc'
  theme: localStorage.getItem('agrostock_theme') || 'light',
  animals: [],
  animalFilterChip: 'todos',
  animalViewMode: 'cards', // 'cards' o 'table'
  animalSortColumn: null, // 'tag', 'name', 'weight', 'gdp'
  animalSortDirection: 'asc',
  dispatches: [],
  activeAnimalIdForWeigh: null,
  currentCardAnimalId: null,
  selectedAnimalIds: new Set(),
  dashboardCategoryChart: null,
  dashboardStockingChart: null,
  animalWeightChart: null,
  estanciaSettings: null
};

// ==================== MOTOR DE AUDIO Y VOZ ====================
class SoundEngine {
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
    } catch (e) {}
  }

  // Síntesis de voz en español para confirmar la cantidad en voz alta
  speak(text) {
    if (!state.soundEnabled || !('speechSynthesis' in window)) return;
    try {
      window.speechSynthesis.cancel(); // Cancelar cualquier frase anterior
      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = 'es-ES';
      utterance.rate = 1.05; // Ritmo fluido y ágil
      window.speechSynthesis.speak(utterance);
    } catch (e) {}
  }
}

const sounds = new SoundEngine();

function toggleMangaSound() {
  state.soundEnabled = !state.soundEnabled;
  localStorage.setItem('agrostock_sound', state.soundEnabled);
  updateSoundButtonUI();
  if (state.soundEnabled) {
    sounds.playPositiveChime();
    sounds.speak('Audio activado');
    showToast('Sonido y voz activados', 'success');
  } else {
    showToast('Sonido silenciado', 'success');
  }
}

function updateSoundButtonUI() {
  const btn = document.getElementById('mangaSoundToggle');
  const text = document.getElementById('mangaSoundText');
  const icon = document.getElementById('mangaSoundIcon');
  if (!btn) return;

  if (state.soundEnabled) {
    btn.className = "px-3 py-2 bg-emerald-100 hover:bg-emerald-200 text-emerald-950 font-black text-xs rounded-xl border border-emerald-400 flex items-center space-x-1.5 transition";
    if (text) text.textContent = "Audio Activado";
    if (icon) {
      icon.setAttribute('data-lucide', 'volume-2');
      icon.className = "w-4 h-4 text-emerald-700";
    }
  } else {
    btn.className = "px-3 py-2 bg-slate-200 hover:bg-slate-300 text-slate-700 font-bold text-xs rounded-xl border border-slate-300 flex items-center space-x-1.5 transition";
    if (text) text.textContent = "Silenciado";
    if (icon) {
      icon.setAttribute('data-lucide', 'volume-x');
      icon.className = "w-4 h-4 text-slate-500";
    }
  }
  lucide.createIcons();
}

// Inicialización de la aplicación
document.addEventListener('DOMContentLoaded', () => {
  initServiceWorker();
  initOnlineListener();
  initTheme();
  initKeyboardShortcuts();
  loadEstanciaSettings();
  initMangaInputListeners();
  updateSoundButtonUI();
  refreshData();
  lucide.createIcons();
});

function initServiceWorker() {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('/static/sw.js').catch(() => {});
  }
}

function initOnlineListener() {
  const badge = document.getElementById('connectionBadge');
  function update() {
    if (!badge) return;
    if (navigator.onLine) {
      badge.className = "hidden sm:inline-flex items-center px-3 py-1 rounded-full text-xs font-bold bg-emerald-500/20 text-emerald-200 border border-emerald-400/30";
      badge.innerHTML = '<span class="w-2.5 h-2.5 mr-2 bg-emerald-400 rounded-full animate-pulse"></span> Conectado';
    } else {
      badge.className = "hidden sm:inline-flex items-center px-3 py-1 rounded-full text-xs font-bold bg-amber-500/20 text-amber-300 border border-amber-400/30";
      badge.innerHTML = '<span class="w-2.5 h-2.5 mr-2 bg-amber-400 rounded-full"></span> Sin Conexión';
    }
  }
  window.addEventListener('online', update);
  window.addEventListener('offline', update);
}

// ==================== ACCIONES DE REPORTE Y BACKUP ====================

function downloadExcelReport() {
  showToast('Generando planilla de existencias para Excel...', 'success');
  // Descarga directa a través de la API Java
  window.location.href = '/api/reports/stock-csv';
}

function downloadBackupDb() {
  showToast('Descargando copia de seguridad (ganaderia.db)...', 'success');
  window.location.href = '/api/backup';
}

// ==================== CONFIGURACIÓN CENTRALIZADA DE ROLES RBAC ====================

const ROLE_TABS = {
  OWNER: [
    'dashboard', 'inteligencia', 'finanzas', 'graficos',
    'manga', 'croquis', 'hacienda', 'caravanas',
    'sanidad', 'tratamientos', 'farmacia', 'guias', 'historial'
  ],
  VET: [
    'dashboard', 'sanidad', 'tratamientos', 'farmacia', 'hacienda', 'historial'
  ],
  FOREMAN: [
    'dashboard', 'manga', 'croquis', 'hacienda', 'caravanas', 'guias', 'historial'
  ],
  VIEWER: [
    'dashboard', 'graficos', 'hacienda', 'historial'
  ]
};

let activeUserRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
let currentTab = 'dashboard';

function getCurrentTab() {
  if (currentTab) return currentTab;
  const activeContent = document.querySelector('.tab-content:not(.hidden)');
  if (activeContent && activeContent.id) {
    return activeContent.id.replace('view-', '');
  }
  return 'dashboard';
}

// ==================== NAVEGACIÓN ENTRE PESTAÑAS ====================

function switchTab(tabName) {
  // Verificación de seguridad RBAC por rol
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;
  if (!allowedTabs.includes(tabName)) {
    console.warn(`[RBAC] Acceso no autorizado a pestaña '${tabName}' para el rol ${activeUserRole}`);
    showToast(`Tu rol actual (${activeUserRole}) no tiene acceso a esta sección`, 'warning');
    return;
  }

  currentTab = tabName;

  // Ocultar todas las vistas
  document.querySelectorAll('.tab-content').forEach(el => el.classList.add('hidden'));

  // Desactivar items de la sidebar desktop
  document.querySelectorAll('.sidebar-nav-item').forEach(el => {
    el.classList.remove('bg-slate-100', 'dark:bg-slate-800', 'text-slate-900', 'dark:text-white', 'font-semibold', 'bg-emerald-500/10', 'text-emerald-600', 'dark:text-emerald-400', 'font-bold', 'border-r-4', 'border-emerald-500');
    el.classList.add('text-slate-600', 'dark:text-slate-300');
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
  });

  // Retrocompatibilidad con .nav-tab
  document.querySelectorAll('.nav-tab').forEach(el => {
    el.classList.remove('border-emerald-400', 'text-white');
    el.classList.add('border-transparent', 'text-slate-400');
  });

  const targetView = document.getElementById(`view-${tabName}`);
  const targetTab = document.getElementById(`tab-${tabName}`);
  const targetMobileTab = document.getElementById(`mobile-tab-${tabName}`);

  if (targetView) targetView.classList.remove('hidden');
  if (targetTab) {
    targetTab.classList.add('bg-slate-100', 'dark:bg-slate-800', 'text-slate-900', 'dark:text-white', 'font-semibold');
    targetTab.classList.remove('text-slate-600', 'dark:text-slate-300');
    const icon = targetTab.querySelector('i');
    if (icon) {
      icon.classList.remove('text-slate-400', 'dark:text-slate-500');
      icon.classList.add('text-slate-900', 'dark:text-white');
    }
  }
  if (targetMobileTab) {
    targetMobileTab.classList.add('text-slate-900', 'dark:text-white', 'font-bold');
    targetMobileTab.classList.remove('text-slate-500', 'dark:text-slate-400');
  }

  // Actualizar Breadcrumb del Encabezado
  const breadcrumbEl = document.getElementById('currentViewBreadcrumb');
  const tabTitles = {
    dashboard: 'Inicio / Panel General',
    inteligencia: '🧠 Motor de Decisión & IA Faena',
    finanzas: '💰 Finanzas & Margen Bruto Ganadero',
    manga: '🤠 Manga / Conteo Rápido',
    croquis: '🗺️ Esquema / Croquis 2D',
    graficos: '📊 Gráficos & Estadísticas',
    hacienda: '🐄 Mis Vacas & Lotes',
    farmacia: '📦 Comida y Remedios',
    sanidad: '💉 Sanidad: Vacunar / Curar',
    tratamientos: '📋 Libro Sanitario',
    caravanas: '🏷️ Caravanas & Trazabilidad',
    guias: '🚚 Guía de Carga (DTA)',
    historial: '📜 Historial de Eventos'
  };
  if (breadcrumbEl && tabTitles[tabName]) {
    breadcrumbEl.textContent = tabTitles[tabName];
  }

  // Cerrar sidebar móvil si estaba abierto
  closeMobileSidebar();

  // Scroll suave al inicio del contenido
  const mainEl = document.querySelector('main');
  if (mainEl) mainEl.scrollTop = 0;

  if (tabName === 'inteligencia') {
    loadIntelligenceData();
  } else if (tabName === 'finanzas') {
    loadEconomicsData();
  } else if (tabName === 'manga') {
    onMangaBatchChange();
    updateMangaActionLabels();
    updateSoundButtonUI();
  } else if (tabName === 'tratamientos') {
    applyHealthFilters();
  } else if (tabName === 'caravanas') {
    loadAnimals();
  } else if (tabName === 'guias') {
    initDispatchForm();
    loadDispatches();
  } else if (tabName === 'graficos') {
    if (state.summary) {
      setTimeout(() => {
        renderDashboardCharts(state.summary);
      }, 50);
    }
  } else if (tabName === 'croquis') {
    if (state.summary && state.summary.paddocks) {
      renderPaddockCroquis(state.summary.paddocks);
    }
  }

  if (window.lucide) {
    window.lucide.createIcons();
  }
}

// ==================== DRAWER MÓVIL Y COMMAND PALETTE ====================

function toggleMobileSidebar() {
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

function closeMobileSidebar() {
  const sidebar = document.getElementById('mobileSidebar');
  const backdrop = document.getElementById('mobileSidebarBackdrop');
  if (sidebar) sidebar.classList.add('-translate-x-full');
  if (backdrop) backdrop.classList.add('hidden');
}

const commandPaletteItems = [
  { id: 'dashboard', title: 'Inicio / Panel General', category: 'Navegación', icon: 'layout-dashboard', action: () => switchTab('dashboard') },
  { id: 'manga', title: 'Manga (Conteo Rápido de Corral)', category: 'Campo', icon: 'smartphone', action: () => switchTab('manga') },
  { id: 'croquis', title: 'Esquema y Croquis 2D de Potreros', category: 'Campo', icon: 'map', action: () => switchTab('croquis') },
  { id: 'hacienda', title: 'Mis Vacas y Lotes de Hacienda', category: 'Campo', icon: 'layers', action: () => switchTab('hacienda') },
  { id: 'caravanas', title: 'Caravanas & Trazabilidad Individual', category: 'Campo', icon: 'tag', action: () => switchTab('caravanas') },
  { id: 'new_animal', title: '+ Registrar Nueva Caravana', category: 'Acción', icon: 'plus-circle', action: () => { switchTab('caravanas'); openNewAnimalModal(); } },
  { id: 'sanidad', title: 'Vacunar o Curar Animales', category: 'Sanidad', icon: 'syringe', action: () => switchTab('sanidad') },
  { id: 'tratamientos', title: 'Libro Sanitario y Períodos de Carencia', category: 'Sanidad', icon: 'clipboard-list', action: () => switchTab('tratamientos') },
  { id: 'farmacia', title: 'Inventario de Comida y Remedios', category: 'Stock', icon: 'package', action: () => switchTab('farmacia') },
  { id: 'guias', title: 'Confeccionar Guía de Carga (DTA / Remito)', category: 'Logística', icon: 'truck', action: () => switchTab('guias') },
  { id: 'graficos', title: 'Gráficos y Estadísticas del Rodeo', category: 'Reportes', icon: 'pie-chart', action: () => switchTab('graficos') },
  { id: 'historial', title: 'Historial de Movimientos y Eventos', category: 'Auditoría', icon: 'file-text', action: () => switchTab('historial') },
  { id: 'excel', title: 'Descargar Planilla Oficial de Hacienda en Excel', category: 'Exportar', icon: 'file-spreadsheet', action: () => downloadExcelReport() },
  { id: 'backup', title: 'Descargar Copia de Seguridad Completa (.db)', category: 'Sistema', icon: 'hard-drive-download', action: () => downloadBackupDb() },
  { id: 'settings', title: 'Configuración del Establecimiento / Estancia', category: 'Ajustes', icon: 'settings', action: () => openSettingsModal() },
  { id: 'theme', title: 'Cambiar Modo Nocturno / Claro', category: 'Ajustes', icon: 'moon', action: () => toggleTheme() }
];

let selectedCommandIndex = 0;
let filteredCommands = [...commandPaletteItems];

function openCommandPalette() {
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

function closeCommandPalette() {
  const modal = document.getElementById('commandPaletteModal');
  if (modal) modal.classList.add('hidden');
}

function filterCommandPalette(query) {
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;
  const q = (query || '').toLowerCase().trim();
  filteredCommands = commandPaletteItems.filter(item => {
    // Si el ítem corresponde a una pestaña restringida para el rol, excluirlo
    if (ROLE_TABS.OWNER.includes(item.id) && !allowedTabs.includes(item.id)) {
      return false;
    }
    if (item.id === 'new_animal' && !allowedTabs.includes('caravanas')) {
      return false;
    }
    // Si el rol es VIEWER, ocultar acciones de registro
    if (activeUserRole === 'VIEWER' && item.category === 'Acción') {
      return false;
    }
    return !q || item.title.toLowerCase().includes(q) || item.category.toLowerCase().includes(q);
  });
  selectedCommandIndex = 0;
  renderCommandPaletteResults();
}

function renderCommandPaletteResults() {
  const container = document.getElementById('commandPaletteResults');
  if (!container) return;

  if (filteredCommands.length === 0) {
    container.innerHTML = `<div class="p-4 text-center text-xs text-slate-400 font-medium">No se encontraron comandos coincidentes</div>`;
    return;
  }

  container.innerHTML = filteredCommands.map((item, index) => {
    const isSelected = index === selectedCommandIndex;
    return `
      <div onclick="executeCommand(${index})" class="flex items-center justify-between px-3 py-2.5 rounded-xl text-sm font-semibold cursor-pointer transition ${isSelected ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-bold border border-emerald-500/30' : 'text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800/60'}">
        <div class="flex items-center space-x-3">
          <i data-lucide="${item.icon}" class="w-4 h-4 text-slate-400"></i>
          <span>${item.title}</span>
        </div>
        <span class="text-[10px] font-bold uppercase tracking-wider text-slate-400 px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800">${item.category}</span>
      </div>
    `;
  }).join('');

  if (window.lucide) window.lucide.createIcons();
}

function executeCommand(index) {
  const cmd = filteredCommands[index];
  if (cmd) {
    closeCommandPalette();
    cmd.action();
  }
}

// Cargar todos los datos
async function refreshData() {
  try {
    await Promise.all([
      loadSummary(),
      loadBatches(),
      loadPaddocks(),
      loadCategories(),
      loadWarehouses(),
      loadSupplies(),
      loadHealthEvents(),
      loadHistory(),
      loadDashboardIntelligencePreview(),
      loadDashboardEconomicsPreview()
    ]);
    populateFormSelects();
    lucide.createIcons();
  } catch (err) {
    console.error(err);
    showToast('Error al conectar con la base de datos', 'error');
  }
}

// ==================== CARGADORES API ====================

async function loadSummary() {
  const res = await fetch('/api/summary');
  if (!res.ok) return;
  const data = await res.json();
  state.summary = data;

  animateCountUp(document.getElementById('kpiTotalHeads'), data.total_heads);
  animateCountUp(document.getElementById('kpiTotalPaddocks'), data.total_paddocks);
  document.getElementById('kpiHectares').textContent = `${data.total_hectares} ha totales`;
  document.getElementById('kpiStockingRate').textContent = (data.ranch_avg_ev_ha !== undefined ? data.ranch_avg_ev_ha.toFixed(2) : data.stocking_rate);
  const stockingBadgeEl = document.getElementById('kpiStockingBadge');
  if (stockingBadgeEl) {
    stockingBadgeEl.textContent = data.ranch_stocking_badge || (data.stocking_rate > 1.25 ? 'Alta Carga' : (data.stocking_rate >= 0.4 ? 'Carga Óptima' : 'Baja Carga'));
  }
  document.getElementById('kpiCriticalSupplies').textContent = data.critical_supplies.length;

  // Actualizar KPIs de la pestaña Gráficos si están presentes
  const gTotalHeads = document.getElementById('graficosKpiTotalHeads');
  const gStocking = document.getElementById('graficosKpiStocking');
  const gHerdGdp = document.getElementById('graficosKpiHerdGdp');
  const gPaddocks = document.getElementById('graficosKpiPaddocks');
  if (gTotalHeads) gTotalHeads.textContent = data.total_heads.toLocaleString();
  if (gStocking) gStocking.textContent = data.stocking_rate;
  if (gHerdGdp) gHerdGdp.textContent = data.herd_gdp_text || '+0.51 kg/d';
  if (gPaddocks) gPaddocks.textContent = data.total_paddocks;

  // Funcionalidad 1: Ganancia Diaria de Peso (GDP) Promedio del Rodeo
  const herdGdpEl = document.getElementById('kpiHerdGdp');
  const herdGdpDescEl = document.getElementById('kpiHerdGdpDesc');
  const caravanasGdpVal = document.getElementById('caravanasHerdGdpVal');

  if (herdGdpEl) herdGdpEl.textContent = data.herd_gdp_text || '+0.51 kg/d';
  if (caravanasGdpVal) caravanasGdpVal.textContent = data.herd_gdp_text || '+0.51 kg/d';
  if (herdGdpDescEl) {
    if (data.herd_avg_gdp >= 0.8) {
      herdGdpDescEl.textContent = 'Régimen Excelente';
    } else if (data.herd_avg_gdp >= 0.4) {
      herdGdpDescEl.textContent = 'Régimen Óptimo';
    } else if (data.herd_avg_gdp >= 0) {
      herdGdpDescEl.textContent = 'Mantenimiento';
    } else {
      herdGdpDescEl.textContent = 'Alerta Pérdida';
    }
    herdGdpDescEl.className = 'text-xs text-slate-600 dark:text-slate-400 font-medium bg-slate-100 dark:bg-slate-800/80 px-2 py-0.5 rounded-lg w-max border border-slate-200/60 dark:border-slate-700/60';
  }

  // Alerta de Carencia Sanitaria
  const alertBox = document.getElementById('withdrawalAlertBox');
  const alertList = document.getElementById('withdrawalAlertList');
  if (data.active_withdrawals && data.active_withdrawals.length > 0) {
    alertBox.classList.remove('hidden');
    alertList.innerHTML = data.active_withdrawals.map(w => `
      <div class="bg-white p-3 rounded-xl border border-rose-300 flex flex-col sm:flex-row justify-between sm:items-center gap-2">
        <div>
          <span class="font-black text-rose-900 text-base">${w.batch_name}</span>
          <span class="text-xs text-slate-500 font-semibold block">En ${w.paddock_name} | Medicamento: <strong>${w.medicine_name}</strong></span>
        </div>
        <div class="flex items-center space-x-2">
          <span class="bg-rose-600 text-white text-xs sm:text-sm font-black px-3 py-1 rounded-full whitespace-nowrap">
            Faltan ${w.days_left} días de espera
          </span>
          <span class="text-xs text-rose-700 font-bold hidden sm:inline">(Hasta el ${w.withdrawal_end_date})</span>
        </div>
      </div>
    `).join('');
  } else {
    alertBox.classList.add('hidden');
  }

  // Funcionalidad 2: Semáforo y Calendario de Tareas Semanales
  renderCalendarTasks(data.calendar_tasks);

  // Actualizar Barra de Pastoreo Rotativo (Funcionalidad 5)
  if (data.rotation_summary) {
    const optEl = document.getElementById('rotationStatOptimo');
    const alertEl = document.getElementById('rotationStatAlert');
    const restEl = document.getElementById('rotationStatResting');
    const recovEl = document.getElementById('rotationStatRecovered');
    if (optEl) optEl.textContent = Math.max(0, data.rotation_summary.occupied_count - data.rotation_summary.overgrazing_alerts);
    if (alertEl) alertEl.textContent = data.rotation_summary.overgrazing_alerts;
    if (restEl) restEl.textContent = data.rotation_summary.resting_count;
    if (recovEl) recovEl.textContent = data.rotation_summary.recovered_count;
  }

  // Funcionalidad 4: Renderizar Croquis Visual 2D
  renderPaddockCroquis(data.paddocks);

  // Grilla tradicional de Potreros (Funcionalidad 5: Carga EV/ha)
  const paddocksGrid = document.getElementById('paddocksGrid');
  if (paddocksGrid) {
    paddocksGrid.innerHTML = data.paddocks.map(p => {
      const isOccupied = p.total_heads > 0;
      const rotationBadgeClass = {
        'optimo': 'rotation-badge-optimo',
        'atencion': 'rotation-badge-atencion',
        'sobrepastoreo': 'rotation-badge-sobrepastoreo',
        'descanso': 'rotation-badge-descanso',
        'recuperado': 'rotation-badge-recuperado'
      }[p.rotation_level] || 'bg-slate-100 text-slate-700';

      const stockingBadgeClass = {
        'optimo': 'bg-emerald-100 text-emerald-800 font-bold',
        'baja_carga': 'bg-amber-100 text-amber-800 font-bold',
        'sobrepastoreo': 'bg-rose-100 text-rose-800 font-black',
        'descanso': 'bg-slate-100 text-slate-600 font-semibold'
      }[p.stocking_level] || 'bg-slate-100 text-slate-700';

      return `
        <div class="bg-white p-4 sm:p-5 rounded-2xl shadow-sm border-2 border-slate-200 flex flex-col justify-between agro-card">
          <div>
            <div class="flex justify-between items-start mb-1">
              <h4 class="font-black text-slate-900 text-base sm:text-lg">${p.name}</h4>
              <span class="text-xs font-black px-2.5 py-1 rounded-full ${isOccupied ? 'bg-emerald-100 text-emerald-800' : 'bg-slate-100 text-slate-600'}">
                ${isOccupied ? 'Ocupado' : 'Libre'}
              </span>
            </div>
            <div class="flex justify-between items-center text-xs font-bold text-slate-500 mb-2">
              <span>${p.hectares} Hectáreas</span>
              <span>Biomasa: ${Math.round(p.total_weight_kg || 0).toLocaleString()} kg</span>
            </div>

            <!-- Badge de Carga EV/ha (Funcionalidad 5) -->
            <div class="mb-2 p-2 rounded-xl border border-slate-100 bg-slate-50 flex items-center justify-between text-xs">
              <span class="font-bold text-slate-600">Carga Pastoreo:</span>
              <span class="text-xs font-black px-2 py-0.5 rounded-lg ${stockingBadgeClass}">
                ${p.stocking_badge || (p.stocking_ev_ha ? p.stocking_ev_ha + ' EV/ha' : '0.00 EV/ha')}
              </span>
            </div>

            <!-- Badge de Rotación y Descanso -->
            <div class="mb-3">
              <span class="text-xs font-black px-2.5 py-1 rounded-lg ${rotationBadgeClass} inline-block w-full text-center shadow-xs">
                ${p.rotation_badge || ''}
              </span>
              <p class="text-[11px] text-slate-500 font-medium mt-1 text-center">${p.stocking_desc || p.rotation_desc || ''}</p>
            </div>
          </div>

          <div>
            <div class="border-t-2 border-slate-100 pt-3 flex justify-between items-center">
              <div>
                <span class="text-xs font-bold text-slate-500 block uppercase">Hacienda:</span>
                <span class="text-2xl font-black text-slate-900">${p.total_heads} <span class="text-xs font-bold text-slate-500">cab</span></span>
              </div>
              <div class="text-right">
                <span class="text-xs font-bold text-slate-500 block uppercase">Capacidad:</span>
                <span class="text-sm font-black text-slate-800">
                  ${p.total_ev || 0} <span class="text-xs font-normal text-slate-500">EV Totales</span>
                </span>
              </div>
            </div>

            <!-- Botón de Rotación de Hacienda -->
            <button onclick="openMovePaddockFor('${p.id}')" class="mt-3 w-full py-2 bg-slate-100 hover:bg-emerald-50 hover:text-emerald-900 hover:border-emerald-300 text-slate-700 text-xs font-black rounded-xl border border-slate-200 transition active:scale-95 flex items-center justify-center space-x-1.5">
              <span>🔄</span>
              <span>${isOccupied ? 'Mudar / Rotar Hacienda' : 'Ingresar Hacienda Aquí'}</span>
            </button>
          </div>
        </div>
      `;
    }).join('');
  }

  // Categorías
  const catList = document.getElementById('categoriesList');
  if (catList) {
    catList.innerHTML = data.categories.map(c => `
      <div class="bg-slate-50 p-3 rounded-xl border-2 border-slate-100 text-center">
        <span class="text-xs font-bold text-slate-600 block truncate">${c.name}</span>
        <span class="text-2xl font-black text-slate-900">${c.heads}</span>
      </div>
    `).join('');
  }

  // Gráficos Interactivos del Dashboard (Chart.js - Opción 1)
  renderDashboardCharts(data);
}

// ==================== OPCIÓN 4: CROQUIS / MAPA VISUAL 2D ====================

function setPaddockViewMode(mode) {
  state.paddockViewMode = mode;
  const mapBtn = document.getElementById('btnPaddockViewMap');
  const gridBtn = document.getElementById('btnPaddockViewGrid');
  const croquisEl = document.getElementById('paddocksCroquisView');
  const gridEl = document.getElementById('paddocksGrid');

  if (mode === 'map') {
    if (mapBtn) {
      mapBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-white text-emerald-950 shadow-sm';
    }
    if (gridBtn) {
      gridBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-slate-600 hover:text-slate-950';
    }
    if (croquisEl) croquisEl.classList.remove('hidden');
    if (gridEl) gridEl.classList.add('hidden');
  } else {
    if (gridBtn) {
      gridBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-white text-emerald-950 shadow-sm';
    }
    if (mapBtn) {
      mapBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-slate-600 hover:text-slate-950';
    }
    if (croquisEl) croquisEl.classList.add('hidden');
    if (gridEl) gridEl.classList.remove('hidden');
  }
}

function renderPaddockCroquis(paddocks) {
  const container = document.getElementById('paddocksCroquisView');
  if (!container || !paddocks) return;

  const plotCards = paddocks.map(p => {
    const isOccupied = p.total_heads > 0;
    const levelClass = {
      'optimo': 'plot-optimo',
      'atencion': 'plot-atencion',
      'sobrepastoreo': 'plot-sobrepastoreo',
      'descanso': 'plot-descanso',
      'recuperado': 'plot-recuperado'
    }[p.rotation_level] || 'bg-white border-slate-300';

    const statusPillClass = {
      'optimo': 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 font-bold',
      'atencion': 'bg-amber-500/15 text-amber-700 dark:text-amber-400 border border-amber-500/25 font-bold',
      'sobrepastoreo': 'bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 font-bold',
      'descanso': 'bg-slate-200/80 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-300/50 dark:border-slate-700 font-bold',
      'recuperado': 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 font-bold'
    }[p.rotation_level] || 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 font-medium';

    const gridCol = p.grid_col || 'auto';
    const gridRow = p.grid_row || 'auto';
    const heatmapClass = state.showHeatmap ? getPaddockHeatmapClass(p.stocking_rate) : '';

    return `
      <div class="croquis-plot ${levelClass} ${heatmapClass} paddock-drop-zone p-4 sm:p-5 flex flex-col justify-between shadow-sm cursor-pointer transition"
           style="grid-column: ${gridCol}; grid-row: ${gridRow};"
           ${isOccupied ? `draggable="true" ondragstart="handlePaddockDragStart(event, '${p.id}', '${escapeHtml(p.name)}', '${escapeHtml(p.batch_name || 'Rodeo')}', ${p.total_heads})"` : ''}
           ondragover="handlePaddockDragOver(event)"
           ondragleave="handlePaddockDragLeave(event)"
           ondrop="handlePaddockDrop(event, '${p.id}', '${escapeHtml(p.name)}')"
           onclick="openMovePaddockFor('${p.id}')"
           title="Haga clic para detalles o arrastre hacia otro potrero para rotar hacienda">
        
        <!-- Cabecera del Potrero en el Croquis -->
        <div>
          <div class="flex justify-between items-start gap-2 mb-2">
            <div>
              <div class="flex items-center space-x-1.5">
                <span class="croquis-tranquera">🚪 TRANQUERA</span>
                <span class="text-[10px] font-bold text-slate-500 uppercase tracking-wider">División</span>
              </div>
              <h4 class="font-black text-slate-900 text-base sm:text-lg leading-tight mt-0.5">${p.name}</h4>
              <span class="text-xs font-bold text-slate-600">${p.hectares} ha</span>
            </div>
            
            <span class="text-xs px-2.5 py-1 rounded-full ${statusPillClass} shadow-xs whitespace-nowrap">
              ${p.rotation_badge || (isOccupied ? 'Ocupado' : 'Libre')}
            </span>
          </div>

          <!-- Pastura y Aguada -->
          <div class="bg-white/75 backdrop-blur-xs p-2 rounded-xl border border-black/5 space-y-1 mb-3 text-xs">
            <div class="flex items-center space-x-1.5 text-slate-700 font-semibold truncate" title="${p.forage_type || 'Pastura natural'}">
              <span>🌾</span>
              <span class="truncate">${p.forage_type || 'Pastura Natural'}</span>
            </div>
            <div class="flex items-center space-x-1.5 text-sky-800 font-bold truncate" title="${p.water_source || 'Aguada'}">
              <span>💧</span>
              <span class="truncate">${p.water_source || 'Bebedero'}</span>
            </div>
          </div>
        </div>

        <!-- Contenido Central: Rodeo / Cabezas -->
        <div class="border-t-2 border-black/5 pt-3">
          ${isOccupied ? `
            <div class="bg-white/90 p-2.5 rounded-xl border border-emerald-400/30 mb-2.5 shadow-xs">
              <div class="flex items-center justify-between text-xs">
                <span class="font-black text-slate-800 truncate">${p.batch_name || 'Rodeo General'}</span>
                <span class="text-[11px] font-bold text-slate-500">${p.category_name || ''}</span>
              </div>
              <div class="flex justify-between items-baseline mt-1">
                <span class="text-2xl font-black text-slate-900">${p.total_heads} <span class="text-xs font-bold text-slate-500">cabezas</span></span>
                <span class="text-xs font-black ${p.stocking_rate > 1.25 ? 'text-rose-800' : 'text-slate-800'}">
                  ${p.stocking_ev_ha ? p.stocking_ev_ha + ' EV/ha' : p.stocking_rate + ' v/ha'}
                </span>
              </div>
              <div class="flex items-center justify-between text-[11px] font-bold text-slate-600 mt-1.5 pt-1 border-t border-black/5">
                <span>Biomasa: ${Math.round(p.total_weight_kg || 0).toLocaleString()} kg (${p.total_ev || 0} EV)</span>
                <span class="px-2 py-0.5 rounded text-[10px] ${p.stocking_level === 'sobrepastoreo' ? 'bg-rose-100 text-rose-800 font-black' : (p.stocking_level === 'optimo' ? 'bg-emerald-100 text-emerald-800 font-bold' : 'bg-amber-100 text-amber-800')}">${p.stocking_badge || ''}</span>
              </div>
            </div>
          ` : `
            <div class="bg-white/70 p-2.5 rounded-xl border border-slate-200/50 mb-2.5 text-center">
              <span class="text-xs font-bold text-slate-500 block">🌿 Potrero sin animales</span>
              <span class="text-xs font-black text-emerald-800 block mt-0.5">${p.rotation_desc || 'En descanso'}</span>
            </div>
          `}

          <!-- Botón de Acción Directo en el Croquis -->
          <button onclick="event.stopPropagation(); openMovePaddockFor('${p.id}')"
                  class="w-full py-2 bg-slate-900 hover:bg-slate-800 text-white text-xs font-black rounded-xl shadow transition active:scale-95 flex items-center justify-center space-x-1.5">
            <span>🔄</span>
            <span>${isOccupied ? 'Mudar / Rotar Hacienda' : 'Ingresar Hacienda Aquí'}</span>
          </button>
        </div>
      </div>
    `;
  }).join('');

  container.innerHTML = `
    <div class="croquis-blueprint p-4 sm:p-6 shadow-inner">
      <!-- Encabezado del Plano / Croquis -->
      <div class="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-3 mb-4 pb-3 border-b-2 border-slate-300">
        <div class="flex items-center space-x-3">
          <div class="bg-slate-900 text-amber-300 p-2 rounded-xl text-xl font-black shadow">
            🗺️
          </div>
          <div>
            <h3 class="text-base sm:text-lg font-black text-slate-900">Plano General de Potreros • Estancia Santa María</h3>
            <p class="text-xs text-slate-600 font-medium">Croquis esquemático 2D con aguadas, tipos de pastura y alambrados perimetrales</p>
          </div>
        </div>
        <div class="flex items-center space-x-2 text-xs font-bold bg-white/90 px-3 py-1.5 rounded-xl border border-slate-300 shadow-xs">
          <span>🧭 Orientación:</span>
          <span class="text-slate-900 font-black">Norte ⬆️</span>
        </div>
      </div>

      <!-- Leyenda Rápida (Paleta Sobria) -->
      <div class="flex flex-wrap items-center gap-2 mb-4 text-[11px] font-semibold text-slate-600 dark:text-slate-400">
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-emerald-500"></span> Pastoreo Óptimo (≤ 7d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-amber-500"></span> Atención (8-14d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-rose-500"></span> Sobrepastoreo (> 14d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-slate-400"></span> En Descanso</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-emerald-600"></span> Listo / Recuperado</span>
      </div>

      <!-- Grilla 2D Responsiva del Campo -->
      <div class="grid grid-cols-1 md:grid-cols-4 gap-3 sm:gap-4 auto-rows-fr">
        ${plotCards}
      </div>
    </div>
  `;
}

// ==================== OPCIÓN 2: CALENDARIO Y SEMÁFORO DE TAREAS ====================

state.calendarFilter = 'all';
state.calendarTasks = [];

function renderCalendarTasks(tasks) {
  if (tasks) state.calendarTasks = tasks;
  const container = document.getElementById('calendarTasksList');
  if (!container) return;

  const filter = state.calendarFilter || 'all';
  const filtered = state.calendarTasks.filter(t => {
    if (filter === 'all') return true;
    if (filter === 'urgente') return t.urgency === 'urgente';
    if (filter === 'parto') return t.category === 'parto';
    if (filter === 'pastoreo') return t.category === 'pastoreo' || t.category === 'potrero_listo';
    if (filter === 'carencia') return t.category === 'carencia';
    if (filter === 'faena') return t.category === 'faena';
    return true;
  });

  // Contador de tareas urgentes
  const urgentCount = state.calendarTasks.filter(t => t.urgency === 'urgente').length;
  const urgentBadge = document.getElementById('calendarUrgentCountBadge');
  const urgentText = document.getElementById('calendarUrgentCountText');
  if (urgentText) urgentText.textContent = `${urgentCount} ${urgentCount === 1 ? 'Acción Urgente' : 'Acciones Urgentes'}`;
  if (urgentBadge) {
    if (urgentCount === 0) {
      urgentBadge.className = 'bg-slate-800 text-slate-300 border border-slate-700 text-xs font-semibold px-3 py-1.5 rounded-xl shadow-xs flex items-center space-x-1.5';
      if (urgentText) urgentText.textContent = 'Todo al Día';
    } else {
      urgentBadge.className = 'bg-slate-800 text-slate-200 border border-slate-700 text-xs font-semibold px-3 py-1.5 rounded-xl shadow-xs flex items-center space-x-1.5';
    }
  }

  if (filtered.length === 0) {
    container.innerHTML = `
      <div class="col-span-full py-8 text-center text-slate-500 font-bold space-y-1">
        <span class="text-3xl">🎉</span>
        <p class="text-sm text-slate-700 font-black">No hay tareas pendientes en este filtro</p>
        <p class="text-xs text-slate-400">El rodeo y los potreros se encuentran al día.</p>
      </div>
    `;
    return;
  }

  container.innerHTML = filtered.map(t => {
    const cardClass = {
      'urgente': 'task-urgente',
      'atencion': 'task-atencion',
      'programado': 'task-programado',
      'al_dia': 'task-al_dia'
    }[t.urgency] || 'bg-white';

    const urgencyPill = {
      'urgente': '<span class="bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase">🚨 Urgente</span>',
      'atencion': '<span class="bg-amber-500/15 text-amber-700 dark:text-amber-400 border border-amber-500/25 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase">Atención</span>',
      'programado': '<span class="bg-slate-200/70 dark:bg-slate-700/60 text-slate-700 dark:text-slate-300 border border-slate-300/60 dark:border-slate-600 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase">Programado</span>',
      'al_dia': '<span class="bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase">Al Día</span>'
    }[t.urgency] || '';

    const icon = {
      'parto': '🤰',
      'pastoreo': '🌾',
      'potrero_listo': '🌿',
      'carencia': '🛡️',
      'faena': '🔪'
    }[t.category] || '📌';

    return `
      <div class="task-card ${cardClass} p-3.5 rounded-2xl border border-slate-200 flex flex-col justify-between">
        <div>
          <div class="flex justify-between items-start gap-2 mb-1">
            <div class="flex items-center space-x-1.5">
              <span class="text-lg">${icon}</span>
              <h5 class="font-black text-slate-900 text-sm leading-snug">${t.title}</h5>
            </div>
            ${urgencyPill}
          </div>
          <p class="text-xs text-slate-600 font-medium pl-6 mb-2">${t.subtitle}</p>
        </div>

        <div class="pl-6 pt-2 border-t border-black/5 flex justify-between items-center">
          <span class="text-[11px] font-bold text-slate-500">
            ${t.date_label ? `Fecha: <strong>${t.date_label}</strong>` : ''}
          </span>
          <button onclick="executeCalendarTask('${t.target_tab}', '${t.target_id}', '${t.category}')"
                  class="px-3 py-1.5 bg-slate-900 hover:bg-slate-800 text-white text-xs font-black rounded-xl shadow-xs transition active:scale-95 flex items-center space-x-1">
            <span>${t.action_label}</span>
            <span>➔</span>
          </button>
        </div>
      </div>
    `;
  }).join('');
}

function filterCalendarTasks(filter) {
  state.calendarFilter = filter;
  document.querySelectorAll('#calendarFilterBar .calendar-pill').forEach(btn => {
    btn.classList.toggle('active', btn.getAttribute('data-filter') === filter);
  });
  renderCalendarTasks();
}

function executeCalendarTask(targetTab, targetId, category) {
  if (targetTab === 'caravanas') {
    switchTab('caravanas');
    if (targetId) {
      setTimeout(() => openAnimalCard(targetId), 250);
    }
  } else if (targetTab === 'dashboard' || targetTab === 'croquis') {
    switchTab('croquis');
    if (targetId) {
      setTimeout(() => openMovePaddockFor(targetId), 250);
    }
  } else if (targetTab === 'tratamientos') {
    switchTab('tratamientos');
  } else if (targetTab === 'guias') {
    switchTab('guias');
  }
}

async function loadBatches() {
  const res = await fetch('/api/batches');
  if (!res.ok) return;
  state.batches = await res.json();

  const tbody = document.getElementById('batchesTableBody');
  if (state.batches.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="5" class="py-10 text-center">
          <div class="empty-state-box max-w-sm mx-auto">
            <span class="text-4xl">🐄</span>
            <h4 class="font-black text-slate-800 text-base mt-2">No hay lotes de hacienda creados</h4>
            <p class="text-xs text-slate-500 mt-1 mb-3">Comienza creando tu primer lote para asignar cabezas a un potrero.</p>
            <button onclick="openNewBatchModal()" class="px-4 py-2 bg-emerald-700 text-white font-black text-xs rounded-xl shadow">+ Crear Primer Lote</button>
          </div>
        </td>
      </tr>
    `;
    return;
  }

  tbody.innerHTML = state.batches.map(b => `
    <tr class="hover:bg-slate-50 transition">
      <td class="py-3.5 px-4 font-black text-slate-900">${b.name}</td>
      <td class="py-3.5 px-4">
        <span class="bg-slate-100 text-slate-800 text-xs px-2.5 py-1 rounded-full font-bold">
          ${b.category_name}
        </span>
      </td>
      <td class="py-3.5 px-4 text-slate-700 font-bold">${b.paddock_name}</td>
      <td class="py-3.5 px-4 text-right font-black text-slate-900 text-lg">${b.head_count}</td>
      <td class="py-3.5 px-4 text-center">
        <div class="flex items-center justify-center space-x-1.5">
          <button onclick="selectBatchForManga('${b.id}')" class="text-xs bg-amber-500 hover:bg-amber-600 text-slate-950 font-black px-3 py-1.5 rounded-xl transition shadow-xs flex items-center gap-1" title="Contar en Manga">
            <span>🤠 Manga</span>
          </button>
          <button onclick="openEditBatchModal('${b.id}')" class="text-xs bg-slate-100 hover:bg-slate-200 text-slate-800 font-bold px-2.5 py-1.5 rounded-xl border border-slate-300 transition" title="Editar lote">
            <span>✏️</span>
          </button>
          <button onclick="openDeleteBatchModal('${b.id}')" class="text-xs bg-rose-50 hover:bg-rose-100 text-rose-700 font-bold px-2.5 py-1.5 rounded-xl border border-rose-300 transition" title="Eliminar lote">
            <span>🗑️</span>
          </button>
        </div>
      </td>
    </tr>
  `).join('');

  const mangaSelect = document.getElementById('mangaBatchSelect');
  mangaSelect.innerHTML = state.batches.map(b => `
    <option value="${b.id}">${b.name} (${b.head_count} cab en ${b.paddock_name})</option>
  `).join('');

  if (!state.selectedMangaBatchId && state.batches.length > 0) {
    state.selectedMangaBatchId = state.batches[0].id;
  }
}

async function loadPaddocks() {
  const res = await fetch('/api/paddocks');
  if (!res.ok) return;
  state.paddocks = await res.json();
}

async function loadCategories() {
  const res = await fetch('/api/categories');
  if (!res.ok) return;
  state.categories = await res.json();
}

async function loadWarehouses() {
  const res = await fetch('/api/warehouses');
  if (!res.ok) return;
  state.warehouses = await res.json();
}

async function loadSupplies() {
  const res = await fetch('/api/supplies');
  if (!res.ok) return;
  state.supplies = await res.json();

  const grid = document.getElementById('suppliesGrid');
  grid.innerHTML = state.supplies.map(s => {
    const isCritical = s.total_stock <= s.min_stock_alert;
    const isPharma = s.supply_type === 'medicamento' || s.supply_type === 'vacuna';
    return `
      <div class="bg-white p-5 rounded-2xl shadow-sm border-2 ${isCritical ? 'border-rose-400 bg-rose-50/20' : 'border-slate-200'} flex flex-col justify-between">
        <div>
          <div class="flex justify-between items-start mb-2">
            <span class="text-xs font-black uppercase px-2.5 py-1 rounded-md ${isPharma ? 'bg-purple-100 text-purple-800' : 'bg-amber-100 text-amber-900'}">
              ${isPharma ? '💊 Fármaco' : '🌾 Alimento / Insumo'}
            </span>
            ${isCritical ? '<span class="text-xs bg-rose-600 text-white font-black px-2.5 py-1 rounded-full animate-pulse">Queda Poco</span>' : ''}
          </div>
          <h4 class="font-black text-slate-900 text-lg mb-1">${s.name}</h4>
          
          ${s.withdrawal_days > 0 ? `
            <div class="text-xs font-black text-rose-700 bg-rose-100/70 px-2.5 py-1 rounded-lg inline-block mt-1">
              ⚠️ ${s.withdrawal_days} días de carencia para faena
            </div>
          ` : ''}

          <div class="mt-4 pt-3 border-t-2 border-slate-100">
            <span class="text-xs font-bold text-slate-500 uppercase block">Hay en galpón:</span>
            <div class="text-3xl font-black ${isCritical ? 'text-rose-600' : 'text-slate-900'}">
              ${s.total_stock} <span class="text-sm font-bold text-slate-500">${s.unit_of_measure}</span>
            </div>
          </div>
        </div>

        <div class="grid grid-cols-2 gap-2 mt-4 pt-3 border-t border-slate-100">
          <button onclick="openUseSupplyModal('${s.id}')" class="py-2.5 px-3 bg-amber-500 hover:bg-amber-600 active:scale-95 text-slate-950 font-black text-xs sm:text-sm rounded-xl flex items-center justify-center space-x-1 shadow-sm">
            <span>🚜 Usar / Dar</span>
          </button>
          <button onclick="openAddSupplyStockModal('${s.id}')" class="py-2.5 px-3 bg-emerald-600 hover:bg-emerald-700 active:scale-95 text-white font-black text-xs sm:text-sm rounded-xl flex items-center justify-center space-x-1 shadow-sm">
            <span>📥 Entró</span>
          </button>
        </div>
      </div>
    `;
  }).join('');
}

// ==================== LIBRO SANITARIO Y TRATAMIENTOS ====================

async function loadHealthEvents() {
  const res = await fetch('/api/health-events');
  if (!res.ok) return;
  state.healthEvents = await res.json();

  // Actualizar contadores en los botones de filtro
  const total = state.healthEvents.length;
  const activeCount = state.healthEvents.filter(e => e.is_active_withdrawal).length;
  const readyCount = total - activeCount;

  const countAll = document.getElementById('countHealthAll');
  const countActive = document.getElementById('countHealthActive');
  const countReady = document.getElementById('countHealthReady');

  if (countAll) countAll.textContent = total;
  if (countActive) countActive.textContent = activeCount;
  if (countReady) countReady.textContent = readyCount;

  applyHealthFilters();
}

function setHealthStatusFilter(status) {
  state.healthFilterStatus = status;

  const btnAll = document.getElementById('filterHealthAll');
  const btnActive = document.getElementById('filterHealthActive');
  const btnReady = document.getElementById('filterHealthReady');

  const activeClasses = "px-3 sm:px-4 py-2 rounded-lg font-black text-xs sm:text-sm transition bg-white text-slate-900 shadow-sm whitespace-nowrap";
  const inactiveClasses = "px-3 sm:px-4 py-2 rounded-lg font-black text-xs sm:text-sm transition text-slate-600 hover:text-slate-900 whitespace-nowrap";

  if (btnAll) btnAll.className = status === 'all' ? activeClasses : inactiveClasses;
  if (btnActive) btnActive.className = status === 'active' ? activeClasses : inactiveClasses;
  if (btnReady) btnReady.className = status === 'ready' ? activeClasses : inactiveClasses;

  applyHealthFilters();
}

function sortHealthTable(column) {
  if (state.healthSortColumn === column) {
    // Si ya estaba seleccionada esta columna, invierte el sentido (asc <-> desc)
    state.healthSortDirection = state.healthSortDirection === 'asc' ? 'desc' : 'asc';
  } else {
    state.healthSortColumn = column;
    // Vacuna y Lote arrancan de la A a la Z (asc); fechas y números arrancan de mayor a menor (desc)
    state.healthSortDirection = (column === 'vacuna' || column === 'lote') ? 'asc' : 'desc';
  }

  updateSortHeaderIcons();
  applyHealthFilters();
}

function updateSortHeaderIcons() {
  const columns = ['vacuna', 'lote', 'cantidad', 'aplicado', 'apto_faena', 'cantidad_consumida'];
  const labels = {
    vacuna: 'Vacuna',
    lote: 'Lote',
    cantidad: 'Cantidad',
    aplicado: 'Fecha de Aplicación',
    apto_faena: 'Días Faltantes de Carencia',
    cantidad_consumida: 'Cantidad Consumida'
  };

  columns.forEach(col => {
    const icon = document.getElementById(`sortIcon-${col}`);
    if (!icon) return;

    if (state.healthSortColumn === col) {
      icon.textContent = state.healthSortDirection === 'asc' ? ' ▲' : ' ▼';
      icon.className = 'text-xs font-black text-emerald-700';
    } else {
      icon.textContent = ' ↕';
      icon.className = 'text-xs font-black text-slate-400';
    }
  });

  const activeLabel = document.getElementById('activeSortLabel');
  if (activeLabel) {
    if (state.healthSortColumn) {
      const orderTxt = state.healthSortDirection === 'asc' ? 'A a la Z / menor a mayor' : 'Z a la A / mayor a menor';
      activeLabel.textContent = `Orden: ${labels[state.healthSortColumn]} (${orderTxt})`;
    } else {
      activeLabel.textContent = 'Sin orden activo';
    }
  }
}

function clearHealthFilters() {
  const input = document.getElementById('healthSearchInput');
  if (input) input.value = '';
  state.healthFilterText = '';
  state.healthSortColumn = null;
  state.healthSortDirection = 'asc';
  updateSortHeaderIcons();
  setHealthStatusFilter('all');
}

function applyHealthFilters() {
  const searchInput = document.getElementById('healthSearchInput');
  const query = (searchInput ? searchInput.value : '').toLowerCase().trim();
  state.healthFilterText = query;

  let filtered = state.healthEvents.filter(e => {
    // Filtro por texto (vacuna o lote)
    const matchesText = !query || 
      (e.supply_name && e.supply_name.toLowerCase().includes(query)) ||
      (e.batch_name && e.batch_name.toLowerCase().includes(query));

    // Filtro por estado
    let matchesStatus = true;
    if (state.healthFilterStatus === 'active') {
      matchesStatus = e.is_active_withdrawal === true;
    } else if (state.healthFilterStatus === 'ready') {
      matchesStatus = e.is_active_withdrawal === false;
    }

    return matchesText && matchesStatus;
  });

  // ORDENAMIENTO AL TOCAR EL TEXTO DEL ENCABEZADO
  if (state.healthSortColumn) {
    const col = state.healthSortColumn;
    const isAsc = state.healthSortDirection === 'asc';
    const mult = isAsc ? 1 : -1;

    filtered.sort((a, b) => {
      // 1. Vacuna: de la A a la Z
      if (col === 'vacuna') {
        const nameA = (a.supply_name || '').toLowerCase();
        const nameB = (b.supply_name || '').toLowerCase();
        return nameA.localeCompare(nameB, 'es', { sensitivity: 'base' }) * mult;
      }

      // 2. Lote: orden por lote
      if (col === 'lote') {
        const loteA = (a.batch_name || '').toLowerCase();
        const loteB = (b.batch_name || '').toLowerCase();
        return loteA.localeCompare(loteB, 'es', { sensitivity: 'base' }) * mult;
      }

      // 3. Cantidad: por cantidad de cabezas
      if (col === 'cantidad') {
        const qtyA = Number(a.heads_treated) || 0;
        const qtyB = Number(b.heads_treated) || 0;
        return (qtyA - qtyB) * mult;
      }

      // 4. Aplicado: por fecha de aplicación
      if (col === 'aplicado') {
        const dateA = new Date(a.application_date || '1970-01-01').getTime();
        const dateB = new Date(b.application_date || '1970-01-01').getTime();
        return (dateA - dateB) * mult;
      }

      // 5. Apto Faena: para los días faltantes de carencia
      if (col === 'apto_faena') {
        const daysA = Number(a.days_left) || 0;
        const daysB = Number(b.days_left) || 0;
        return (daysA - daysB) * mult;
      }

      // 6. Cantidad Consumida: por cantidad consumida
      if (col === 'cantidad_consumida') {
        const consA = Number(a.total_consumed) || 0;
        const consB = Number(b.total_consumed) || 0;
        return (consA - consB) * mult;
      }

      return 0;
    });
  }

  const tbody = document.getElementById('healthTreatmentsTableBody');
  const feedback = document.getElementById('healthFilterFeedback');

  if (feedback) {
    feedback.textContent = `Mostrando ${filtered.length} de ${state.healthEvents.length} tratamientos`;
  }

  if (!tbody) return;

  if (filtered.length === 0) {
    tbody.innerHTML = `
      <tr>
        <td colspan="6" class="text-center py-8 text-slate-400 font-bold">
          No se encontraron tratamientos con los filtros seleccionados.
        </td>
      </tr>
    `;
    return;
  }

  tbody.innerHTML = filtered.map(e => {
    const isUnderWithdrawal = e.is_active_withdrawal;
    return `
      <tr class="hover:bg-slate-50 transition">
        <!-- 1. Vacuna / Medicamento -->
        <td class="py-3.5 px-4 font-black text-slate-900">
          <div class="flex items-center space-x-2">
            <span class="p-1.5 bg-emerald-100 text-emerald-800 rounded-lg"><i data-lucide="syringe" class="w-4 h-4"></i></span>
            <span>${e.supply_name}</span>
          </div>
        </td>

        <!-- 2. Lote Tratado -->
        <td class="py-3.5 px-4 font-bold text-slate-800">
          <div>${e.batch_name}</div>
          <div class="text-xs font-semibold text-slate-400">${e.operator_name || 'Personal de campo'}</div>
        </td>

        <!-- 3. Cantidad (Cabezas) -->
        <td class="py-3.5 px-4 text-center font-black text-slate-900 text-base">
          ${e.heads_treated} <span class="text-xs font-bold text-slate-500">cab</span>
        </td>

        <!-- 4. Aplicado (Fecha) -->
        <td class="py-3.5 px-4 text-center font-bold text-slate-700">
          ${e.application_date}
        </td>

        <!-- 5. Apto Faena (Carencia) -->
        <td class="py-3.5 px-4">
          ${isUnderWithdrawal ? `
            <div class="inline-flex flex-col">
              <span class="bg-rose-100 text-rose-800 border border-rose-300 text-xs px-2.5 py-1 rounded-full font-black flex items-center space-x-1">
                <span class="w-2 h-2 bg-rose-600 rounded-full animate-ping"></span>
                <span>Faltan ${e.days_left} días</span>
              </span>
              <span class="text-xs text-rose-700 font-bold mt-1">Apto: ${e.withdrawal_end_date}</span>
            </div>
          ` : `
            <div class="inline-flex flex-col">
              <span class="bg-emerald-100 text-emerald-800 border border-emerald-300 text-xs px-2.5 py-1 rounded-full font-black">
                ✅ Apto para faena
              </span>
              ${e.withdrawal_end_date ? `<span class="text-xs text-slate-500 font-medium mt-1">Venció: ${e.withdrawal_end_date}</span>` : ''}
            </div>
          `}
        </td>

        <!-- 6. Cantidad Consumida -->
        <td class="py-3.5 px-4 text-right font-black text-slate-900 text-base">
          ${e.total_consumed} <span class="text-xs font-bold text-slate-500">${e.unit_of_measure}</span>
          <div class="text-xs font-normal text-slate-400">(${e.dose_per_head} ${e.unit_of_measure}/cab)</div>
        </td>
      </tr>
    `;
  }).join('');

  lucide.createIcons();
}

async function loadHistory() {
  const res = await fetch('/api/history');
  if (!res.ok) return;
  const history = await res.json();

  const timeline = document.getElementById('historyTimeline');
  if (history.length === 0) {
    timeline.innerHTML = `<p class="text-xs text-slate-400 font-bold text-center py-4">No hay movimientos registrados.</p>`;
    return;
  }

  timeline.innerHTML = history.map(h => {
    let color = 'bg-slate-100 text-slate-700';
    let label = h.movement_type;
    let emoji = '📌';

    if (h.movement_type === 'nacimiento') { color = 'bg-emerald-100 text-emerald-900'; label = 'NACIMIENTO / ENTRADA'; emoji = '🌱'; }
    else if (h.movement_type === 'muerte') { color = 'bg-rose-100 text-rose-900'; label = 'BAJA / MUERTE'; emoji = '⚠️'; }
    else if (h.movement_type === 'traslado_potrero') { color = 'bg-blue-100 text-blue-900'; label = 'MUDANZA DE POTRERO'; emoji = '🚚'; }
    else if (h.movement_type === 'venta') { color = 'bg-purple-100 text-purple-900'; label = 'VENTA'; emoji = '💰'; }

    return `
      <div class="p-3 bg-white rounded-xl border border-slate-200 flex items-start space-x-3 text-xs sm:text-sm">
        <span class="text-2xl">${emoji}</span>
        <div class="flex-1">
          <div class="flex justify-between items-baseline">
            <span class="font-black text-slate-900">${h.batch_name}</span>
            <span class="text-slate-400 font-bold text-xs">${h.movement_date}</span>
          </div>
          <p class="text-slate-700 mt-0.5 font-medium">
            <span class="px-2 py-0.5 rounded font-black text-xs ${color}">${label}</span>
            <strong>${h.quantity > 0 ? '+' : ''}${h.quantity} cabezas</strong>.
            ${h.cause_reason ? `<span class="text-rose-700 font-bold">[Causa: ${h.cause_reason}]</span>` : ''}
            ${h.origin_paddock && h.destination_paddock ? `(De ${h.origin_paddock} a ${h.destination_paddock})` : ''}
            ${h.notes ? ` - ${h.notes}` : ''}
          </p>
        </div>
      </div>
    `;
  }).join('');
}

// ==================== MODO MANGA CON AUDIO Y CANTIDADES FLEXIBLES ====================

function initMangaInputListeners() {
  const input = document.getElementById('mangaQuantityInput');
  if (input) {
    input.addEventListener('input', () => {
      updateMangaActionLabels();
    });
  }
}

function getSelectedQty() {
  const input = document.getElementById('mangaQuantityInput');
  const val = parseInt(input.value) || 1;
  return Math.max(1, val);
}

function setSelectedQty(val) {
  const input = document.getElementById('mangaQuantityInput');
  input.value = Math.max(1, val);
  updateMangaActionLabels();
}

function alterSelectedQty(delta) {
  const input = document.getElementById('mangaQuantityInput');
  let current = parseInt(input.value) || 1;
  current = Math.max(1, current + delta);
  input.value = current;
  updateMangaActionLabels();
}

function updateMangaActionLabels() {
  const qty = getSelectedQty();
  document.getElementById('btnLabelSumar').textContent = `+ ${qty}`;
  document.getElementById('btnLabelRestar').textContent = `- ${qty}`;
  document.getElementById('btnLabelMudar').textContent = `Mover ${qty}`;
  document.getElementById('btnLabelVender').textContent = `Vender ${qty}`;

  const deathCountNotice = document.getElementById('deathCountNotice');
  if (deathCountNotice) {
    deathCountNotice.textContent = `Se restarán ${qty} cabezas por muerte/baja`;
  }
  const saleNoticeText = document.getElementById('saleNoticeText');
  if (saleNoticeText) {
    saleNoticeText.textContent = `Se darán de baja ${qty} cabezas por venta`;
  }
}

function selectBatchForManga(batchId) {
  state.selectedMangaBatchId = batchId;
  const select = document.getElementById('mangaBatchSelect');
  if (select) select.value = batchId;
  switchTab('manga');
  onMangaBatchChange();
}

function onMangaBatchChange() {
  const select = document.getElementById('mangaBatchSelect');
  if (!select) return;
  const bId = select.value;
  state.selectedMangaBatchId = bId;

  const batch = state.batches.find(b => b.id === bId);
  const display = document.getElementById('mangaCounterDisplay');
  const padName = document.getElementById('mangaPaddockName');
  const catName = document.getElementById('mangaCategoryName');

  if (batch) {
    display.textContent = batch.head_count;
    padName.textContent = `📍 Potrero: ${batch.paddock_name}`;
    catName.textContent = `🏷️ Tipo: ${batch.category_name}`;
  }
}

// Acción de sumar con feedback sonoro y de voz
async function executeMangaAction(action_type, cause_reason = null) {
  if (!state.selectedMangaBatchId) return;
  const qty = getSelectedQty();

  const currentBatch = state.batches.find(b => b.id === state.selectedMangaBatchId);
  if (!currentBatch) return;

  const delta = (action_type === 'muerte') ? -qty : qty;
  const newCount = currentBatch.head_count + delta;
  if (newCount < 0) {
    showToast('No puedes restar más animales de los que hay en el lote', 'error');
    return;
  }

  // Actualización optimista
  currentBatch.head_count = newCount;
  const counterDisplay = document.getElementById('mangaCounterDisplay');
  if (counterDisplay) {
    counterDisplay.textContent = newCount;
    // Micro-animación de resorte en el número
    counterDisplay.classList.remove('scale-110');
    void counterDisplay.offsetWidth;
    counterDisplay.classList.add('scale-110', 'transition-transform', 'duration-150');
    setTimeout(() => counterDisplay.classList.remove('scale-110'), 200);
  }

  // Feedback háptico en móviles
  if (navigator.vibrate) {
    if (delta > 0) navigator.vibrate(40);
    else navigator.vibrate([40, 50, 40]);
  }

  // Feedback sonoro inmediato
  if (delta > 0) {
    sounds.playPositiveChime();
    sounds.speak(`Sumadas ${qty} cabezas`);
  } else {
    sounds.playWarningTone();
    sounds.speak(`Baja de ${qty} cabezas`);
  }

  try {
    const res = await fetch('/api/batches/quick-counter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        batch_id: state.selectedMangaBatchId,
        delta: delta,
        action_type: action_type,
        cause_reason: cause_reason,
        notes: `${action_type === 'nacimiento' ? 'Ingreso/Nacimiento' : 'Baja'} de ${qty} cabezas`
      })
    });
    if (!res.ok) throw new Error();
    showToast(`Registrado: ${delta > 0 ? '+' : ''}${delta} cabezas`, 'success');
    refreshData();
  } catch (err) {
    showToast('Error al conectar con el servidor', 'error');
  }
}

// Muerte / Baja con Causa
function openMangaDeathModal() {
  updateMangaActionLabels();
  document.getElementById('mangaDeathModal').classList.remove('hidden');
}

function confirmMangaDeath() {
  const cause = document.getElementById('deathCauseSelect').value;
  closeModal('mangaDeathModal');
  executeMangaAction('muerte', cause);
}

// Mudar de Potrero con sonido
function openMovePaddockModal() {
  const qty = getSelectedQty();
  document.getElementById('moveQuantityInput').value = qty;
  document.getElementById('movePaddockModal').classList.remove('hidden');
  updateMovePaddockPreview();
}

function updateMovePaddockPreview() {
  const destId = document.getElementById('moveDestinationPaddock')?.value;
  const qty = parseInt(document.getElementById('moveQuantityInput')?.value) || 0;
  const previewBox = document.getElementById('movePaddockLoadPreview');
  const previewTitle = document.getElementById('movePreviewTitle');
  const previewDesc = document.getElementById('movePreviewDesc');
  if (!previewBox || !destId) return;

  const destPaddock = (state.paddocks || []).find(p => p.id === destId);
  const currentBatch = (state.batches || []).find(b => b.id === state.selectedMangaBatchId);

  if (!destPaddock) {
    previewBox.classList.add('hidden');
    return;
  }

  previewBox.classList.remove('hidden');
  const destHa = destPaddock.hectares || 1;
  const avgWeight = (currentBatch && currentBatch.average_weight_kg > 0) ? currentBatch.average_weight_kg : 380;
  const movedWeight = qty * avgWeight;
  const movedEv = movedWeight / 400.0;
  const currentDestWeight = destPaddock.total_weight_kg || 0;
  const newDestWeight = currentDestWeight + movedWeight;
  const newDestEv = newDestWeight / 400.0;
  const newDestEvHa = newDestEv / destHa;

  let semaforo = '🟢 Carga Óptima';
  let semaforoColor = 'text-emerald-800 font-bold';
  if (newDestEvHa > 1.25) {
    semaforo = '🔴 Sobrepastoreo Crítico';
    semaforoColor = 'text-rose-700 font-black';
  } else if (newDestEvHa < 0.40) {
    semaforo = '🟡 Carga Baja / Holgada';
    semaforoColor = 'text-amber-800 font-bold';
  }

  if (previewTitle) previewTitle.textContent = `Impacto forrajero en ${destPaddock.name} (${destHa} ha):`;
  if (previewDesc) {
    previewDesc.innerHTML = `
      Se trasladarán <strong>${qty} cabezas</strong> (~${Math.round(movedWeight).toLocaleString()} kg = ${movedEv.toFixed(1)} EV).<br>
      Carga actual: <strong>${(destPaddock.stocking_ev_ha || 0).toFixed(2)} EV/ha</strong> ➔ Carga resultante: <strong class="${semaforoColor}">${newDestEvHa.toFixed(2)} EV/ha (${semaforo})</strong>.
    `;
  }
}

async function confirmMovePaddock() {
  const destPaddockId = document.getElementById('moveDestinationPaddock').value;
  const qty = parseInt(document.getElementById('moveQuantityInput').value);

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    const res = await fetch('/api/batches/move', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        batch_id: state.selectedMangaBatchId,
        movement_type: 'traslado_potrero',
        quantity: qty,
        destination_paddock_id: destPaddockId
      })
    });
    if (!res.ok) throw new Error();
    closeModal('movePaddockModal');

    sounds.playPositiveChime();
    sounds.speak(`Mudadas ${qty} cabezas`);

    showToast(`Se mudaron ${qty} cabezas correctamente`, 'success');
    refreshData();
  } catch (err) {
    showToast('Error al trasladar la hacienda', 'error');
  }
}

// Venta de Animales con sonido
function openSaleModal() {
  const qty = getSelectedQty();
  document.getElementById('saleQuantityInput').value = qty;
  document.getElementById('saleModal').classList.remove('hidden');
}

async function confirmSale() {
  const qty = parseInt(document.getElementById('saleQuantityInput').value);
  const notes = document.getElementById('saleNotesInput').value.trim();

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    const res = await fetch('/api/batches/move', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        batch_id: state.selectedMangaBatchId,
        movement_type: 'venta',
        quantity: qty,
        notes: notes || `Venta de ${qty} cabezas`
      })
    });
    if (!res.ok) throw new Error();
    closeModal('saleModal');

    sounds.playPositiveChime();
    sounds.speak(`Venta de ${qty} cabezas guardada`);

    showToast(`Venta de ${qty} cabezas guardada`, 'success');
    refreshData();
  } catch {
    showToast('Error al registrar la venta', 'error');
  }
}

// ==================== COMIDA Y REMEDIOS ====================

function openUseSupplyModal(supplyId) {
  const supply = state.supplies.find(s => s.id === supplyId);
  if (!supply) return;
  state.activeSupplyForUse = supply;

  document.getElementById('useSupplyTitle').textContent = `Usar / Dar de comer: ${supply.name}`;
  document.getElementById('useSupplySubtitle').textContent = `Stock actual disponible: ${supply.total_stock} ${supply.unit_of_measure}`;
  document.getElementById('useSupplyUnitBadge').textContent = supply.unit_of_measure;
  document.getElementById('useSupplyQuantity').value = 1;

  document.getElementById('useSupplyModal').classList.remove('hidden');
}

function setUseSupplyQty(val) {
  document.getElementById('useSupplyQuantity').value = val;
}

async function confirmUseSupply() {
  if (!state.activeSupplyForUse) return;
  const qty = parseFloat(document.getElementById('useSupplyQuantity').value);
  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  const wh = state.activeSupplyForUse.stocks.find(st => st.current_quantity > 0) || state.activeSupplyForUse.stocks[0];
  const whId = wh ? wh.warehouse_id : state.warehouses[0].id;

  try {
    const res = await fetch('/api/supplies/movement', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        supply_id: state.activeSupplyForUse.id,
        warehouse_id: whId,
        movement_type: 'consumo_animal',
        quantity: qty,
        notes: `Uso / Entrega a animales (${qty} ${state.activeSupplyForUse.unit_of_measure})`
      })
    });
    if (!res.ok) {
      const errData = await res.json();
      throw new Error(errData.detail || 'Error');
    }
    closeModal('useSupplyModal');
    sounds.playPositiveChime();
    showToast(`Se descontaron ${qty} ${state.activeSupplyForUse.unit_of_measure}`, 'success');
    refreshData();
  } catch (err) {
    showToast(err.message || 'Error al descontar stock', 'error');
  }
}

function openAddSupplyStockModal(supplyId) {
  const supply = state.supplies.find(s => s.id === supplyId);
  if (!supply) return;
  state.activeSupplyForAdd = supply;

  document.getElementById('addSupplyTitle').textContent = `Entró Compra: ${supply.name}`;
  document.getElementById('addSupplySubtitle').textContent = `Sumar a galpón (${supply.unit_of_measure})`;
  document.getElementById('addSupplyUnitBadge').textContent = supply.unit_of_measure;
  document.getElementById('addSupplyQuantity').value = 10;
  document.getElementById('addSupplyInvoice').value = '';

  document.getElementById('addSupplyStockModal').classList.remove('hidden');
}

async function confirmAddSupplyStock() {
  if (!state.activeSupplyForAdd) return;
  const qty = parseFloat(document.getElementById('addSupplyQuantity').value);
  const inv = document.getElementById('addSupplyInvoice').value.trim();

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  const whId = state.warehouses[0].id;

  try {
    const res = await fetch('/api/supplies/movement', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        supply_id: state.activeSupplyForAdd.id,
        warehouse_id: whId,
        movement_type: 'ingreso_compra',
        quantity: qty,
        reference_invoice: inv,
        notes: `Entrada de compra (${qty} ${state.activeSupplyForAdd.unit_of_measure})`
      })
    });
    if (!res.ok) throw new Error();
    closeModal('addSupplyStockModal');
    sounds.playPositiveChime();
    showToast(`Se sumaron ${qty} ${state.activeSupplyForAdd.unit_of_measure}`, 'success');
    refreshData();
  } catch {
    showToast('Error al sumar la compra', 'error');
  }
}

// ==================== TRATAMIENTOS SANITARIOS ====================

function onHealthBatchSelect() {
  const sel = document.getElementById('healthBatchSelect');
  if (!sel || !sel.selectedOptions[0]) return;
  const heads = sel.selectedOptions[0].getAttribute('data-heads');
  document.getElementById('healthHeadsTreated').value = heads || 1;
  calculateHealthConsumption();
}

function onHealthSupplySelect() {
  const sel = document.getElementById('healthSupplySelect');
  if (!sel || !sel.selectedOptions[0]) return;
  const withdrawal = sel.selectedOptions[0].getAttribute('data-withdrawal');
  const preview = document.getElementById('healthWithdrawalText');
  if (preview) {
    preview.textContent = `${withdrawal} días de espera`;
  }
  calculateHealthConsumption();
}

function calculateHealthConsumption() {
  const heads = parseFloat(document.getElementById('healthHeadsTreated').value) || 0;
  const dose = parseFloat(document.getElementById('healthDosePerHead').value) || 0;
  const total = (heads * dose).toFixed(1);

  const sel = document.getElementById('healthSupplySelect');
  const unit = sel && sel.selectedOptions[0] ? sel.selectedOptions[0].getAttribute('data-unit') : 'ml';
  document.getElementById('healthTotalDisplay').textContent = `${total} ${unit}`;
}

async function submitHealthEvent(e) {
  e.preventDefault();
  const batchId = document.getElementById('healthBatchSelect').value;
  const supplyId = document.getElementById('healthSupplySelect').value;
  const heads = parseInt(document.getElementById('healthHeadsTreated').value);
  const dose = parseFloat(document.getElementById('healthDosePerHead').value);
  const whId = document.getElementById('healthWarehouseSelect').value;
  const operator = document.getElementById('healthOperatorName').value;

  try {
    const res = await fetch('/api/health-events', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        batch_id: batchId,
        supply_id: supplyId,
        heads_treated: heads,
        dose_per_head: dose,
        warehouse_id: whId,
        operator_name: operator
      })
    });
    if (!res.ok) throw new Error();
    sounds.playPositiveChime();
    showToast('Tratamiento guardado y stock descontado', 'success');
    await refreshData();
    switchTab('tratamientos');
  } catch {
    showToast('Error al guardar el tratamiento', 'error');
  }
}

// ==================== SELECTS DE FORMULARIOS ====================

function populateFormSelects() {
  const movePaddock = document.getElementById('moveDestinationPaddock');
  if (movePaddock) {
    movePaddock.innerHTML = state.paddocks.map(p => `<option value="${p.id}">${p.name} (${p.hectares} ha)</option>`).join('');
  }

  const newCat = document.getElementById('newBatchCategory');
  if (newCat) {
    newCat.innerHTML = state.categories.map(c => `<option value="${c.id}">${c.name}</option>`).join('');
  }
  const newPad = document.getElementById('newBatchPaddock');
  if (newPad) {
    newPad.innerHTML = state.paddocks.map(p => `<option value="${p.id}">${p.name}</option>`).join('');
  }

  const smSupply = document.getElementById('supplyMoveSupplySelect');
  if (smSupply) {
    smSupply.innerHTML = state.supplies.map(s => `<option value="${s.id}">${s.name} (${s.unit_of_measure})</option>`).join('');
  }
  const smWh = document.getElementById('supplyMoveWarehouseSelect');
  if (smWh) {
    smWh.innerHTML = state.warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
  }

  const hBatch = document.getElementById('healthBatchSelect');
  if (hBatch) {
    hBatch.innerHTML = state.batches.map(b => `<option value="${b.id}" data-heads="${b.head_count}">${b.name} (${b.head_count} cab)</option>`).join('');
    onHealthBatchSelect();
  }
  const hSupply = document.getElementById('healthSupplySelect');
  if (hSupply) {
    const pharmaSupplies = state.supplies.filter(s => s.supply_type === 'medicamento' || s.supply_type === 'vacuna');
    hSupply.innerHTML = pharmaSupplies.map(s => `
      <option value="${s.id}" data-unit="${s.unit_of_measure}" data-withdrawal="${s.withdrawal_days}">${s.name} (${s.withdrawal_days}d carencia)</option>
    `).join('');
    onHealthSupplySelect();
  }
  const hWh = document.getElementById('healthWarehouseSelect');
  if (hWh) {
    hWh.innerHTML = state.warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
  }
}

// Crear nuevo Potrero
function openNewPaddockModal() {
  document.getElementById('newPaddockModal').classList.remove('hidden');
}

async function submitNewPaddock() {
  const name = document.getElementById('newPaddockName').value.trim();
  const ha = parseFloat(document.getElementById('newPaddockHectares').value);
  if (!name || !ha) {
    showToast('Escribe nombre y hectáreas', 'error');
    return;
  }
  try {
    const res = await fetch('/api/paddocks', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, hectares: ha })
    });
    if (!res.ok) throw new Error();
    closeModal('newPaddockModal');
    sounds.playPositiveChime();
    showToast('Potrero creado', 'success');
    refreshData();
  } catch {
    showToast('Error al crear el potrero', 'error');
  }
}

// Crear nuevo Lote
function openNewBatchModal() {
  document.getElementById('newBatchModal').classList.remove('hidden');
}

async function submitNewBatch() {
  const name = document.getElementById('newBatchName').value.trim();
  const catId = document.getElementById('newBatchCategory').value;
  const padId = document.getElementById('newBatchPaddock').value;
  const heads = parseInt(document.getElementById('newBatchHeadCount').value);

  if (!name || !heads) {
    showToast('Completa el nombre y la cantidad', 'error');
    return;
  }

  try {
    const res = await fetch('/api/batches', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name, category_id: catId, paddock_id: padId, head_count: heads, average_weight_kg: 0
      })
    });
    if (!res.ok) throw new Error();
    closeModal('newBatchModal');
    sounds.playPositiveChime();
    showToast('Lote de vacas creado', 'success');
    refreshData();
  } catch {
    showToast('Error al crear el lote', 'error');
  }
}

// Modal Compra General
function openSupplyMovementModal() {
  document.getElementById('supplyMovementModal').classList.remove('hidden');
}

async function submitSupplyMovement() {
  const supplyId = document.getElementById('supplyMoveSupplySelect').value;
  const whId = document.getElementById('supplyMoveWarehouseSelect').value;
  const qty = parseFloat(document.getElementById('supplyMoveQuantity').value);
  const inv = document.getElementById('supplyMoveInvoice').value;

  if (!qty || qty <= 0) {
    showToast('Ingresa una cantidad válida', 'error');
    return;
  }

  try {
    const res = await fetch('/api/supplies/movement', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        supply_id: supplyId,
        warehouse_id: whId,
        movement_type: 'ingreso_compra',
        quantity: qty,
        reference_invoice: inv
      })
    });
    if (!res.ok) throw new Error();
    closeModal('supplyMovementModal');
    sounds.playPositiveChime();
    showToast('Entrada guardada', 'success');
    refreshData();
  } catch {
    showToast('Error al guardar la entrada', 'error');
  }
}

// ==================== AUXILIARES ====================

function closeModal(id) {
  document.getElementById(id).classList.add('hidden');
}

function showToast(msg, type = 'success') {
  const toast = document.getElementById('toast');
  const toastMsg = document.getElementById('toastMsg');
  const toastEmoji = document.getElementById('toastEmoji');
  if (!toast || !toastMsg) return;

  toastMsg.textContent = msg;
  const icons = {
    success: '✅',
    error: '❌',
    warning: '⚠️',
    info: 'ℹ️'
  };
  const bgClasses = {
    success: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-emerald-500/30 shadow-xl shadow-emerald-500/10 backdrop-blur-md',
    error: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-rose-500/30 shadow-xl shadow-rose-500/10 backdrop-blur-md',
    warning: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-amber-500/30 shadow-xl shadow-amber-500/10 backdrop-blur-md',
    info: 'bg-white/95 dark:bg-slate-900/95 text-slate-900 dark:text-white border border-sky-500/30 shadow-xl shadow-sky-500/10 backdrop-blur-md'
  };

  toastEmoji.textContent = icons[type] || '✅';
  toast.className = `fixed bottom-6 right-6 z-50 px-6 py-4 rounded-2xl shadow-2xl flex items-center space-x-3 transition transform duration-200 border-2 ${bgClasses[type] || bgClasses.success} translate-y-0 opacity-100 pointer-events-auto`;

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

// Prevención de Doble Clic y Loading Spinner en Botones (Opción 12)
async function withButtonLoading(btn, asyncFn, loadingText = 'Procesando...') {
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
    lucide.createIcons();
  }
}


// ==================== FUNCIONALIDAD 5: ROTACIÓN RÁPIDA DE POTRERO ====================

function openMovePaddock(batchId) {
  state.selectedMangaBatchId = batchId;
  const batch = (state.batches || []).find(b => b.id === batchId);
  const qtyInput = document.getElementById('moveQuantityInput');
  if (qtyInput && batch) {
    qtyInput.value = batch.head_count || 1;
  }
  const modal = document.getElementById('movePaddockModal');
  if (modal) {
    modal.classList.remove('hidden');
    updateMovePaddockPreview();
  }
}

function openMovePaddockFor(paddockId) {
  const batch = state.batches.find(b => b.paddock_id === paddockId);
  if (batch) {
    openMovePaddock(batch.id);
  } else {
    showToast('Elige qué lote deseas mudar a este potrero', 'success');
    switchTab('hacienda');
  }
}

// ==================== FUNCIONALIDAD 4: CARAVANAS Y TRAZABILIDAD ====================

async function loadAnimals() {
  try {
    const res = await fetch('/api/animals');
    if (!res.ok) return;
    state.animals = await res.json();
    populateAnimalCategoryFilter();
    renderAnimals();
  } catch (e) {
    console.error('Error al cargar animales:', e);
  }
}

function populateAnimalCategoryFilter() {
  const select = document.getElementById('animalCategoryFilter');
  if (!select) return;
  const currentVal = select.value;
  select.innerHTML = '<option value="">Todas las categorías</option>' +
    state.categories.map(c => `<option value="${c.id}" ${c.id === currentVal ? 'selected' : ''}>${c.name}</option>`).join('');
}

function setAnimalFilterChip(chip) {
  state.animalFilterChip = chip;
  const chips = ['todos', 'toro', 'vaca', 'prenada', 'celo', 'lactando', 'faena', 'carencia'];
  chips.forEach(c => {
    const el = document.getElementById(`chip-animal-${c}`);
    if (el) {
      if (c === chip) {
        el.className = "animal-filter-chip px-3 py-1.5 rounded-xl bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900 font-bold shadow-xs transition";
      } else {
        el.className = "animal-filter-chip px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-700 border border-slate-200/60 dark:border-slate-700/60 font-medium transition";
      }
    }
  });
  renderAnimals();
}

function filterAnimals() {
  renderAnimals();
}

function renderAnimals() {
  const grid = document.getElementById('animalsGrid');
  const countLabel = document.getElementById('animalCountLabel');
  if (!grid) return;

  const search = (document.getElementById('animalSearchInput')?.value || '').trim().toLowerCase();
  const catFilter = document.getElementById('animalCategoryFilter')?.value || '';
  const chip = state.animalFilterChip;

  const filtered = state.animals.filter(a => {
    const textMatch = !search ||
      a.tag_number.toLowerCase().includes(search) ||
      (a.name && a.name.toLowerCase().includes(search)) ||
      (a.breed && a.breed.toLowerCase().includes(search));
    if (!textMatch) return false;

    if (catFilter && a.category_id !== catFilter) return false;

    if (chip === 'todos') return true;
    if (chip === 'carencia') return a.is_under_withdrawal;
    if (chip === 'toro') return (a.category_name || '').toLowerCase().includes('toro');
    if (chip === 'vaca') return (a.category_name || '').toLowerCase().includes('vaca');
    if (chip === 'prenada') return a.reproductive_status === 'prenada';
    if (chip === 'celo') return a.reproductive_status === 'en_celo';
    if (chip === 'lactando') return a.reproductive_status === 'lactando';
    if (chip === 'faena') return Boolean(a.slaughter_target_date);
    if (chip === 'gdp_alta') return a.gdp_kg_day !== null && a.gdp_kg_day !== undefined && a.gdp_kg_day >= 0.5;
    if (chip === 'gdp_baja') return a.gdp_kg_day === null || a.gdp_kg_day === undefined || a.gdp_kg_day < 0.5;
    return true;
  });

  if (countLabel) {
    countLabel.textContent = `Mostrando ${filtered.length} de ${state.animals.length} animales`;
  }

  // Ordenamiento si está seleccionado (Opción 6)
  if (state.animalSortColumn) {
    const col = state.animalSortColumn;
    const dir = state.animalSortDirection === 'desc' ? -1 : 1;
    filtered.sort((a, b) => {
      if (col === 'tag') return dir * (a.tag_number || '').localeCompare(b.tag_number || '');
      if (col === 'name') return dir * (a.name || '').localeCompare(b.name || '');
      if (col === 'weight') return dir * ((a.weight_kg || 0) - (b.weight_kg || 0));
      if (col === 'gdp') return dir * ((a.gdp_kg_day || 0) - (b.gdp_kg_day || 0));
      return 0;
    });
  }

  // Guardar visibles para selección masiva
  state.visibleAnimals = filtered;
  updateBulkActionsBar();

  if (filtered.length === 0) {
    grid.innerHTML = `
      <div class="col-span-full bg-white p-8 rounded-2xl border-2 border-dashed border-slate-300 text-center space-y-3">
        <span class="text-4xl">🏷️</span>
        <h4 class="font-black text-slate-700 text-lg">No se encontraron caravanas con ese filtro</h4>
        <p class="text-xs text-slate-500 font-medium">Prueba con otro filtro o registra una nueva caravana.</p>
        <button onclick="openNewAnimalModal()" class="px-4 py-2 bg-amber-400 text-slate-950 font-black rounded-xl text-xs shadow">
          + Registrar Nueva Caravana
        </button>
      </div>
    `;
    const tableBody = document.getElementById('animalsTableBody');
    if (tableBody) {
      tableBody.innerHTML = `<tr><td colspan="10" class="py-8 text-center text-slate-400 font-bold">No se encontraron caravanas con ese filtro</td></tr>`;
    }
    return;
  }

  grid.innerHTML = filtered.map(a => {
    const isWithdrawal = a.is_under_withdrawal;
    const isSelected = state.selectedAnimalIds && state.selectedAnimalIds.has(a.id);
    const genderIcon = a.gender === 'hembra' ? '♀' : '♂';
    const isFemale = a.gender === 'hembra';

    // Badges reproductivos y de gestación (Paleta Sobria)
    let reproBadge = '';
    if (a.reproductive_status === 'prenada') {
      const isMaternity = a.is_maternity_alert || (a.days_to_calving !== null && a.days_to_calving <= 25 && a.days_to_calving >= 0);
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border ${isMaternity ? 'border-rose-400/80' : 'border-slate-200 dark:border-slate-700'} p-2 rounded-xl text-xs font-semibold space-y-1 my-1.5">
          <div class="flex items-center justify-between">
            <span class="flex items-center space-x-1.5 font-bold">
              <span>🤰</span>
              <span>${isMaternity ? 'Parto próximo: ' + a.days_to_calving + 'd' : 'Gestación: Día ' + (a.gestation_days || 0) + ' / 283d'}</span>
            </span>
            <span class="text-[10px] bg-slate-200 dark:bg-slate-700 px-1.5 py-0.2 rounded font-bold">${a.gestation_progress_pct || 0}%</span>
          </div>
          <div class="w-full bg-slate-200 dark:bg-slate-700 h-1.5 rounded-full overflow-hidden">
            <div class="${isMaternity ? 'bg-rose-500' : 'bg-slate-700 dark:bg-slate-300'} h-full rounded-full" style="width: ${a.gestation_progress_pct || 0}%"></div>
          </div>
          <div class="flex justify-between items-center text-[10px] text-slate-500 dark:text-slate-400 font-medium">
            <span>Parto: ${a.expected_calving_date || 'A confirmar'}</span>
            <span>${a.tacto_badge ? '🩺 ' + a.tacto_badge : ''}</span>
          </div>
        </div>
      `;
    } else if (a.reproductive_status === 'en_celo') {
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-1.5 rounded-xl text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>❤️</span>
          <span>En Celo (Apta servicio o IA)</span>
        </div>
      `;
    } else if (a.reproductive_status === 'lactando') {
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-1.5 rounded-xl text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>🍼</span>
          <span>Lactando / Ternero al pie</span>
        </div>
      `;
    }

    // Badge de faena y proyección de crecimiento
    let slaughterBadge = '';
    if (a.is_slaughter_ready) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-2 rounded-xl text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>🎯</span>
          <span class="truncate">¡Listo para Faena! (${a.weight_kg} kg de ${a.target_weight_kg || 420}k)</span>
        </div>
      `;
    } else if (a.slaughter_progress_pct && a.slaughter_progress_pct >= 50) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-2 rounded-xl text-xs font-medium space-y-1 my-1.5">
          <div class="flex justify-between items-center text-[11px]">
            <span class="font-bold text-slate-700 dark:text-slate-300 flex items-center gap-1">
              <span>🎯</span>
              <span>A Faena: ${a.weight_kg} / ${a.target_weight_kg || 420} kg</span>
            </span>
            <span class="font-bold bg-slate-200 dark:bg-slate-700 px-1.5 py-0.5 rounded text-[10px]">${a.slaughter_progress_pct}%</span>
          </div>
          <div class="w-full bg-slate-200 dark:bg-slate-700 h-1.5 rounded-full overflow-hidden">
            <div class="bg-slate-700 dark:bg-slate-300 h-full rounded-full" style="width: ${a.slaughter_progress_pct}%"></div>
          </div>
          <p class="text-[10px] text-slate-500 dark:text-slate-400 font-medium truncate">${a.slaughter_projection_text || ''}</p>
        </div>
      `;
    } else if (a.slaughter_target_date) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-700 dark:text-slate-300 border border-slate-200 dark:border-slate-700 p-1.5 rounded-xl text-xs font-medium flex items-center space-x-1.5 my-1.5">
          <span>🔪</span>
          <span class="truncate">${a.slaughter_status_text || 'Faena programada: ' + a.slaughter_target_date}</span>
        </div>
      `;
    }

    return `
      <div class="bg-white dark:bg-slate-900 p-4 sm:p-5 rounded-2xl shadow-sm border ${isSelected ? 'border-slate-900 dark:border-slate-100 ring-2 ring-slate-900/20 dark:ring-white/20' : (isWithdrawal ? 'border-rose-400/50' : 'border-slate-200/80 dark:border-slate-800/80')} ear-tag-card flex flex-col justify-between">
        <div>
          <!-- Cabecera de Caravana con Checkbox de Selección Múltiple -->
          <div class="flex justify-between items-center mb-2">
            <div class="flex items-center space-x-2">
              <input type="checkbox" onchange="toggleAnimalSelection('${a.id}')" ${isSelected ? 'checked' : ''} class="w-4 h-4 text-slate-900 rounded border border-slate-300 focus:ring-slate-500 cursor-pointer" title="Seleccionar para acción en lote">
              <div class="ear-tag-badge text-base">
                <span>🏷️</span>
                <span>${a.tag_number}</span>
              </div>
            </div>
            <span class="text-xs font-semibold px-2 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200/60 dark:border-slate-700/60">
              ${genderIcon} ${a.gender === 'hembra' ? 'Hembra' : 'Macho'}
            </span>
          </div>

          <h4 class="font-extrabold text-slate-900 dark:text-white text-base leading-tight mt-1">${a.name || 'Sin apodo'}</h4>
          <p class="text-xs font-semibold text-slate-400 dark:text-slate-500 mb-1.5">${a.breed} • ${a.category_name || 'Hacienda'}</p>

          <!-- Badges de Estado Reproductivo y Faena -->
          ${reproBadge}
          ${slaughterBadge}

          <!-- Ubicación y Potrero -->
          <div class="bg-slate-50 dark:bg-slate-800/50 p-2.5 rounded-xl border border-slate-200/60 dark:border-slate-700/60 my-1.5 space-y-1 text-xs">
            <div class="flex justify-between font-medium text-slate-500 dark:text-slate-400">
              <span>📍 Potrero:</span>
              <span class="font-bold text-slate-900 dark:text-slate-100 truncate ml-1">${a.paddock_name || 'Sin asignar'}</span>
            </div>
            <div class="flex justify-between font-medium text-slate-500 dark:text-slate-400">
              <span>🐄 Rodeo:</span>
              <span class="font-bold text-slate-900 dark:text-slate-100 truncate ml-1">${a.batch_name || 'Sin lote'}</span>
            </div>
          </div>

          <!-- Estado Sanitario / Carencia -->
          <div class="my-1.5">
            ${isWithdrawal ? `
              <div class="bg-rose-500/10 border border-rose-500/30 text-rose-800 dark:text-rose-300 p-2 rounded-xl text-xs font-semibold flex items-center space-x-1.5">
                <span class="text-rose-600">⚠️</span>
                <span>Carencia activa (${a.withdrawal_days_left}d)</span>
              </div>
            ` : `
              <div class="bg-slate-50 dark:bg-slate-800/60 border border-slate-200/80 dark:border-slate-700/80 text-slate-600 dark:text-slate-400 p-1.5 rounded-xl text-xs font-medium flex items-center space-x-1.5">
                <span>🟢</span>
                <span>Apto Faena / Sano</span>
              </div>
            `}
          </div>
        </div>

        <div class="pt-3 border-t border-slate-100 dark:border-slate-800 mt-2">
          <!-- Peso Actual y Ganancia Diaria de Peso -->
          <div class="flex justify-between items-end mb-3">
            <div>
              <span class="text-[10px] font-bold text-slate-400 uppercase block">Peso Actual:</span>
              <span class="text-2xl font-black text-slate-900 dark:text-white tabular-nums">${a.weight_kg} <span class="text-xs font-bold text-slate-400">kg</span></span>
            </div>
            <div class="text-right">
              <span class="text-[10px] font-bold text-slate-400 uppercase block">Ganancia Diaria:</span>
              ${a.gdp_kg_day !== null && a.gdp_kg_day !== undefined ? `
                <span class="inline-flex items-center gap-1 font-bold text-xs px-2 py-0.5 rounded-lg ${a.gdp_kg_day >= 0.8 ? 'gdp-badge-excelente' : (a.gdp_kg_day >= 0.4 ? 'gdp-badge-bueno' : (a.gdp_kg_day >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'))}">
                  <span>${a.gdp_kg_day >= 0 ? '📈' : '📉'}</span>
                  <span>${a.gdp_text}</span>
                </span>
              ` : `
                <span class="text-[11px] text-slate-400 font-semibold italic">${a.gdp_text || 'Sin datos'}</span>
              `}
            </div>
          </div>

          <!-- Acciones -->
          <div class="grid grid-cols-2 gap-2">
            <button onclick="openAnimalCard('${a.id}')" class="py-2 bg-slate-900 hover:bg-slate-800 text-white font-bold text-xs rounded-xl shadow-xs transition active:scale-95 flex items-center justify-center space-x-1">
              <span>🔍 Ver Ficha</span>
            </button>
            <button onclick="openAnimalWeigh('${a.id}')" class="py-2 bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 font-bold text-xs rounded-xl border border-slate-200/80 dark:border-slate-700/80 transition active:scale-95 flex items-center justify-center space-x-1">
              <span>⚖️ Pesar</span>
            </button>
          </div>
        </div>
      </div>
    `;
  }).join('');

  // Renderizar Vista Tabla Compacta (Opción 6)
  const tableBody = document.getElementById('animalsTableBody');
  if (tableBody) {
    tableBody.innerHTML = filtered.map(a => {
      const isSelected = state.selectedAnimalIds && state.selectedAnimalIds.has(a.id);
      const gdpClass = a.gdp_kg_day >= 0.8 ? 'gdp-badge-excelente' : (a.gdp_kg_day >= 0.4 ? 'gdp-badge-bueno' : (a.gdp_kg_day >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'));
      const gdpText = a.gdp_kg_day !== null && a.gdp_kg_day !== undefined ? `${a.gdp_kg_day >= 0 ? '+' : ''}${a.gdp_kg_day} kg/d` : '-';
      
      let reproText = '<span class="text-slate-500">Normal</span>';
      if (a.reproductive_status === 'prenada') {
        const isMat = a.is_maternity_alert || (a.days_to_calving !== null && a.days_to_calving <= 25 && a.days_to_calving >= 0);
        reproText = `<span class="${isMat ? 'bg-rose-100 text-rose-900 border border-rose-300 font-black' : 'bg-purple-100 text-purple-900 border border-purple-300 font-bold'} px-2 py-0.5 rounded-full text-[11px] block text-center">${isMat ? '🚨 Parto ' + a.days_to_calving + 'd' : '🤰 ' + (a.gestation_progress_pct || 0) + '% (' + (a.gestation_days || 0) + 'd)'}</span>`;
      } else if (a.reproductive_status === 'en_celo') {
        reproText = `<span class="bg-pink-100 text-pink-900 border border-pink-300 px-2 py-0.5 rounded-full text-[11px] font-black">❤️ En Celo</span>`;
      } else if (a.reproductive_status === 'lactando') {
        reproText = `<span class="bg-sky-100 text-sky-900 border border-sky-300 px-2 py-0.5 rounded-full text-[11px] font-black">🍼 Lactando</span>`;
      }
      
      if (a.is_slaughter_ready) {
        reproText += ` <span class="bg-emerald-100 text-emerald-950 border border-emerald-400 px-2 py-0.5 rounded-full text-[10px] font-black block mt-0.5">🎉 Listo Faena</span>`;
      } else if (a.slaughter_progress_pct && a.slaughter_progress_pct >= 50) {
        reproText += ` <span class="bg-amber-100 text-amber-950 border border-amber-300 px-2 py-0.5 rounded-full text-[10px] font-bold block mt-0.5">🎯 Faena ${a.slaughter_progress_pct}%</span>`;
      } else if (a.slaughter_target_date) {
        reproText += ` <span class="bg-amber-100 text-amber-950 border border-amber-300 px-2 py-0.5 rounded-full text-[10px] font-bold block mt-0.5">🔪 Faena</span>`;
      }

      return `
        <tr class="hover:bg-slate-50 transition ${isSelected ? 'bg-amber-50/40' : ''}">
          <td class="py-3 px-3 text-center">
            <input type="checkbox" onchange="toggleAnimalSelection('${a.id}')" ${isSelected ? 'checked' : ''} class="w-4 h-4 text-amber-600 rounded cursor-pointer">
          </td>
          <td class="py-3 px-3">
            <div class="ear-tag-badge text-xs"><span>🏷️</span><span>${a.tag_number}</span></div>
          </td>
          <td class="py-3 px-3 font-black text-slate-900">${a.name || '<span class="text-slate-400 font-normal italic">Sin apodo</span>'}</td>
          <td class="py-3 px-3 text-xs font-bold text-slate-700">${a.category_name || '-'}</td>
          <td class="py-3 px-3 text-xs text-slate-600">${a.breed} (${a.gender === 'hembra' ? '♀ Hembra' : '♂ Macho'})</td>
          <td class="py-3 px-3 text-right font-black text-slate-900">${a.weight_kg} kg</td>
          <td class="py-3 px-3 text-center">
            <span class="text-xs font-black px-2 py-0.5 rounded-lg ${gdpClass}">${gdpText}</span>
          </td>
          <td class="py-3 px-3 text-center text-xs font-bold">${reproText}</td>
          <td class="py-3 px-3 text-xs font-bold text-slate-700">${a.paddock_name || 'Sin potrero'}</td>
          <td class="py-3 px-3 text-center">
            <div class="flex items-center justify-center space-x-1.5">
              <button onclick="openAnimalCard('${a.id}')" class="px-2.5 py-1 bg-slate-900 hover:bg-slate-800 text-white font-bold text-xs rounded-lg shadow-xs" title="Ver Ficha">🔍 Ficha</button>
              <button onclick="openAnimalWeigh('${a.id}')" class="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-700 text-white font-black text-xs rounded-lg shadow-xs" title="Pesar">⚖️ Pesar</button>
            </div>
          </td>
        </tr>
      `;
    }).join('');
  }
}

// Selector de Vista: Tarjetas vs Tabla (Opción 6)
function setAnimalViewMode(mode) {
  state.animalViewMode = mode;
  const cardsBtn = document.getElementById('btnAnimalViewCards');
  const tableBtn = document.getElementById('btnAnimalViewTable');
  const grid = document.getElementById('animalsGrid');
  const table = document.getElementById('animalsTableView');

  if (mode === 'table') {
    if (cardsBtn) cardsBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-amber-200 hover:text-white';
    if (tableBtn) tableBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-amber-400 text-slate-950 shadow-sm';
    if (grid) grid.classList.add('hidden');
    if (table) table.classList.remove('hidden');
  } else {
    if (cardsBtn) cardsBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-amber-400 text-slate-950 shadow-sm';
    if (tableBtn) tableBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-amber-200 hover:text-white';
    if (grid) grid.classList.remove('hidden');
    if (table) table.classList.add('hidden');
  }
}

// Ordenamiento de Columnas en Tabla de Caravanas (Opción 6)
function sortAnimalsTable(col) {
  if (state.animalSortColumn === col) {
    state.animalSortDirection = state.animalSortDirection === 'asc' ? 'desc' : 'asc';
  } else {
    state.animalSortColumn = col;
    state.animalSortDirection = 'asc';
  }

  const label = document.getElementById('activeAnimalSortLabel');
  if (label) {
    const colNames = {
      tag: 'Caravana',
      name: 'Nombre',
      weight: 'Peso',
      gdp: 'Ganancia GDP'
    };
    label.textContent = `${colNames[col] || col} (${state.animalSortDirection === 'asc' ? 'Ascendente ⬆' : 'Descendente ⬇'})`;
  }

  ['tag', 'name', 'weight', 'gdp'].forEach(c => {
    const icon = document.getElementById(`sortAnimIcon-${c}`);
    if (icon) {
      if (c === col) {
        icon.textContent = state.animalSortDirection === 'asc' ? '▲' : '▼';
        icon.className = 'text-xs text-amber-600 font-black';
      } else {
        icon.textContent = '↕';
        icon.className = 'text-xs text-slate-400';
      }
    }
  });

  renderAnimals();
}

// ==================== SELECCIÓN Y ELIMINACIÓN MASIVA ====================

function toggleAnimalSelection(id) {
  if (!state.selectedAnimalIds) state.selectedAnimalIds = new Set();
  if (state.selectedAnimalIds.has(id)) {
    state.selectedAnimalIds.delete(id);
  } else {
    state.selectedAnimalIds.add(id);
  }
  updateBulkActionsBar();
  renderAnimals();
}

function toggleSelectAllAnimals(checked) {
  if (!state.selectedAnimalIds) state.selectedAnimalIds = new Set();
  const visible = state.visibleAnimals || state.animals;
  if (checked) {
    visible.forEach(a => state.selectedAnimalIds.add(a.id));
  } else {
    state.selectedAnimalIds.clear();
  }
  updateBulkActionsBar();
  renderAnimals();
}

function updateBulkActionsBar() {
  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  const badge = document.getElementById('selectedCountBadge');
  const btn = document.getElementById('btnBulkDelete');
  const allChk = document.getElementById('selectAllAnimalsChk');

  if (badge) {
    if (count > 0) {
      badge.textContent = `${count} seleccionados`;
      badge.classList.remove('hidden');
    } else {
      badge.classList.add('hidden');
    }
  }

  if (btn) {
    btn.disabled = count === 0;
    btn.innerHTML = `<i data-lucide="trash-2" class="w-4 h-4"></i><span>🗑️ Eliminar (${count})</span>`;
    lucide.createIcons();
  }

  if (allChk && state.visibleAnimals && state.visibleAnimals.length > 0) {
    allChk.checked = state.visibleAnimals.every(a => state.selectedAnimalIds.has(a.id));
  }
}

function openBulkDeleteModal() {
  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  if (count === 0) return;

  const countText = document.getElementById('bulkDeleteCountText');
  if (countText) countText.textContent = `Se eliminarán ${count} animales seleccionados de la trazabilidad`;

  const preview = document.getElementById('bulkDeleteTagsPreview');
  if (preview) {
    const selectedAnimals = state.animals.filter(a => state.selectedAnimalIds.has(a.id));
    preview.innerHTML = selectedAnimals.map(a => `
      <span class="bg-slate-100 text-slate-800 px-2 py-0.5 rounded text-xs border border-slate-300">
        ${a.tag_number} (${a.name || a.category_name || 'Animal'})
      </span>
    `).join('');
  }

  document.getElementById('bulkDeleteModal').classList.remove('hidden');
}

async function confirmBulkDelete() {
  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  if (count === 0) return;

  const deduct = document.getElementById('bulkDeleteDeductStock')?.checked ?? true;
  const ids = Array.from(state.selectedAnimalIds);

  try {
    const res = await fetch('/api/animals/bulk-delete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        animal_ids: ids,
        deduct_from_batch: deduct
      })
    });

    if (!res.ok) throw new Error();
    const resData = await res.json();

    state.selectedAnimalIds.clear();
    closeModal('bulkDeleteModal');
    sounds.playWarningTone();
    showToast(`${resData.deleted_count} animales eliminados correctamente`, 'success');

    await Promise.all([refreshData(), loadAnimals()]);
  } catch {
    showToast('Error al eliminar los animales seleccionados', 'error');
  }
}

// ==================== FICHA DETALLADA Y ESTADOS REPRODUCTIVOS ====================

async function openAnimalCard(idOrTag) {
  try {
    const res = await fetch(`/api/animals/${idOrTag}`);
    if (!res.ok) throw new Error();
    const data = await res.json();
    state.currentCardAnimalId = data.id;

    document.getElementById('cardAnimalTag').textContent = data.tag_number;
    document.getElementById('cardAnimalName').textContent = data.name || 'Sin apodo registrado';
    document.getElementById('cardAnimalBreedGender').textContent = `${data.breed} • ${data.gender === 'hembra' ? 'Hembra' : 'Macho'} • ${data.category_name || ''}`;
    document.getElementById('cardAnimalCategory').textContent = data.category_name || '-';
    document.getElementById('cardAnimalWeight').textContent = `${data.weight_kg} kg`;
    document.getElementById('cardAnimalPaddock').textContent = data.paddock_name || 'Sin potrero';
    document.getElementById('cardAnimalBatch').textContent = data.batch_name || 'Sin lote';

    // Funcionalidad 1: Ganancia Diaria de Peso (GDP) en Ficha Individual
    const gdpValEl = document.getElementById('cardAnimalGdp');
    const gdpBadgeEl = document.getElementById('cardAnimalGdpBadge');
    if (gdpValEl) {
      gdpValEl.textContent = data.gdp_text || 'Sin datos';
      gdpValEl.className = data.gdp_kg_day >= 0 ? "text-base sm:text-lg font-black text-emerald-700" : "text-base sm:text-lg font-black text-rose-700";
    }
    if (gdpBadgeEl) {
      const gdpLevelLabels = {
        'excelente': '🟢 Excelente (Invernada)',
        'bueno': '🟢 Buen Aumento',
        'mantenimiento': '🟡 Mantenimiento',
        'alerta': '🔴 Pérdida de Peso',
        'inicial': '⚪ 1er Pesaje'
      };
      gdpBadgeEl.textContent = gdpLevelLabels[data.gdp_level] || data.gdp_level || 'Normal';
    }

    // Banner de Salud
    const healthBanner = document.getElementById('cardAnimalHealthBanner');
    if (data.is_under_withdrawal) {
      healthBanner.className = "p-3.5 rounded-xl border-2 bg-rose-50 border-rose-400 text-rose-900 flex items-start space-x-3";
      healthBanner.innerHTML = `
        <span class="text-2xl">🚨</span>
        <div>
          <span class="font-black text-sm uppercase block">Hacienda bajo Carencia Sanitaria</span>
          <p class="text-xs font-medium mt-0.5">
            Tratado con <strong>${data.withdrawal_medicine}</strong>. No apto para faena hasta el <strong>${data.withdrawal_end_date}</strong> (faltan <strong>${data.withdrawal_days_left} días</strong>).
          </p>
        </div>
      `;
    } else {
      healthBanner.className = "p-3.5 rounded-xl border-2 bg-emerald-50 border-emerald-400 text-emerald-900 flex items-center space-x-3";
      healthBanner.innerHTML = `
        <span class="text-2xl">🟢</span>
        <div>
          <span class="font-black text-sm uppercase block">Apto para Faena y Comercialización</span>
          <p class="text-xs font-medium mt-0.5">Sin tiempos de espera sanitarios vigentes. Cumplimiento de normas SENASA.</p>
        </div>
      `;
    }

    // Configurar sección editable de Estado Reproductivo y Faena (Funcionalidades 4 y 6)
    state.currentCardAnimalData = data;

    const reproSelect = document.getElementById('cardEditReproStatus');
    if (reproSelect) reproSelect.value = data.reproductive_status || 'normal';

    const insInput = document.getElementById('cardEditInseminationDate');
    if (insInput) insInput.value = data.insemination_date || '';

    const calvingInput = document.getElementById('cardEditCalvingDate');
    if (calvingInput) calvingInput.value = data.expected_calving_date || '';

    const targetWeightInput = document.getElementById('cardEditTargetWeight');
    if (targetWeightInput) targetWeightInput.value = data.target_weight_kg || 420;

    const slaughterInput = document.getElementById('cardEditSlaughterDate');
    if (slaughterInput) slaughterInput.value = data.slaughter_target_date || data.projected_slaughter_date || '';

    updateCardReproUI(data);
    updateCardSlaughterUI(data);

    // Historial de Pesajes con Variación y GDP
    const weighBody = document.getElementById('cardAnimalWeighingsBody');
    const weighEvents = (data.events || []).filter(e => e.event_type === 'pesaje');
    if (weighEvents.length === 0) {
      weighBody.innerHTML = `<tr><td colspan="5" class="text-center py-3 text-slate-400 font-bold">No hay pesajes registrados</td></tr>`;
    } else {
      weighBody.innerHTML = weighEvents.map(ev => {
        const gainText = ev.interval_gain_kg !== undefined ? (ev.interval_gain_kg >= 0 ? `+${ev.interval_gain_kg} kg` : `${ev.interval_gain_kg} kg`) : '-';
        const gainClass = ev.interval_gain_kg > 0 ? 'text-emerald-700 font-bold' : (ev.interval_gain_kg < 0 ? 'text-rose-700 font-bold' : 'text-slate-500');
        const gdpText = ev.interval_gdp_text || (ev.interval_gdp ? `+${ev.interval_gdp} kg/d` : '-');
        const gdpClass = ev.interval_gdp >= 0.8 ? 'gdp-badge-excelente' : (ev.interval_gdp >= 0.4 ? 'gdp-badge-bueno' : (ev.interval_gdp >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'));

        return `
          <tr class="hover:bg-slate-50">
            <td class="py-2.5 px-3 font-bold text-slate-700">${ev.event_date}</td>
            <td class="py-2.5 px-3 font-black text-slate-900 text-base">${ev.weight_kg} kg</td>
            <td class="py-2.5 px-3 ${gainClass}">${gainText} ${ev.interval_days ? `<span class="text-[11px] text-slate-400 font-normal">(${ev.interval_days}d)</span>` : ''}</td>
            <td class="py-2.5 px-3">
              ${ev.interval_gdp_text ? `<span class="text-xs font-black px-2 py-0.5 rounded-full ${gdpClass} inline-block">${gdpText}</span>` : '<span class="text-slate-400 text-xs italic">1er pesaje</span>'}
            </td>
            <td class="py-2.5 px-3 text-slate-600 font-medium">${ev.description || ''} <span class="text-slate-400 text-xs">(${ev.operator_name || 'Operario'})</span></td>
          </tr>
        `;
      }).join('');
    }

    // Historial de Vacunación del Lote
    const vacBody = document.getElementById('cardAnimalVaccinesBody');
    if (!data.batch_vaccines || data.batch_vaccines.length === 0) {
      vacBody.innerHTML = `<tr><td colspan="4" class="text-center py-3 text-slate-400 font-bold">Sin vacunas registradas para el lote</td></tr>`;
    } else {
      vacBody.innerHTML = data.batch_vaccines.map(v => `
        <tr class="hover:bg-slate-50">
          <td class="py-2.5 px-3 font-bold text-slate-700">${v.application_date}</td>
          <td class="py-2.5 px-3 font-bold text-slate-900">${v.supply_name}</td>
          <td class="py-2.5 px-3 font-medium text-slate-600">${v.dose_per_head} ${v.unit_of_measure}/cab</td>
          <td class="py-2.5 px-3 font-bold text-slate-700">${v.withdrawal_days || 0} días</td>
        </tr>
      `).join('');
    }

    document.getElementById('cardAnimalNotesText').textContent = data.notes || 'Sin observaciones registradas.';

    // Renderizar Curva de Ganancia de Peso (Chart.js - Opción 1)
    renderAnimalWeightChart(weighEvents, data.gdp_text);

    document.getElementById('animalCardModal').classList.remove('hidden');
    lucide.createIcons();
  } catch (e) {
    showToast('Error al abrir la ficha del animal', 'error');
  }
}

function updateCardReproUI(data) {
  const badge = document.getElementById('cardReproStatusBadge');
  const status = data.reproductive_status || 'normal';

  if (badge) {
    if (status === 'prenada') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-purple-600 text-white shadow-xs";
      badge.textContent = `🤰 Preñada (${data.calving_status_text || 'En gestación'})`;
    } else if (status === 'en_celo') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-pink-500 text-white shadow-xs";
      badge.textContent = `❤️ En Celo`;
    } else if (status === 'lactando') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-sky-600 text-white shadow-xs";
      badge.textContent = `🍼 Lactando`;
    } else {
      badge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-slate-200 text-slate-800";
      badge.textContent = `Normal / Vacía`;
    }
  }

  const widget = document.getElementById('cardGestationalWidget');
  if (status === 'prenada') {
    if (widget) widget.classList.remove('hidden');

    const trimEl = document.getElementById('cardGestationalTrimester');
    if (trimEl) trimEl.textContent = data.gestation_trimester || '1er Tercio de Gestación';

    const labelEl = document.getElementById('cardGestationalProgressLabel');
    if (labelEl) labelEl.textContent = `Día ${data.gestation_days || 0} de 283 (${data.gestation_progress_pct || 0}%)`;

    const barEl = document.getElementById('cardGestationalProgressBar');
    if (barEl) barEl.style.width = `${Math.min(100, Math.max(0, data.gestation_progress_pct || 0))}%`;

    const tactoDateEl = document.getElementById('cardTactoDate');
    if (tactoDateEl) tactoDateEl.textContent = data.tacto_date || '-';
    const tactoBadgeEl = document.getElementById('cardTactoBadge');
    if (tactoBadgeEl) tactoBadgeEl.textContent = data.tacto_status || data.tacto_badge || '-';

    const dryingDateEl = document.getElementById('cardDryingDate');
    if (dryingDateEl) dryingDateEl.textContent = data.drying_date || '-';
    const dryingBadgeEl = document.getElementById('cardDryingBadge');
    if (dryingBadgeEl) dryingBadgeEl.textContent = data.drying_status || data.drying_badge || '-';

    const calvingDateEl = document.getElementById('cardCalvingWindowDate');
    if (calvingDateEl) calvingDateEl.textContent = data.expected_calving_date || '-';
    const calvingBadgeEl = document.getElementById('cardCalvingWindowBadge');
    if (calvingBadgeEl) calvingBadgeEl.textContent = data.calving_status_text || '-';

    const matAlert = document.getElementById('cardMaternityAlertBox');
    if (matAlert) {
      if (data.is_maternity_alert || (data.days_to_calving !== null && data.days_to_calving <= 25 && data.days_to_calving >= 0)) {
        matAlert.classList.remove('hidden');
      } else {
        matAlert.classList.add('hidden');
      }
    }
  } else {
    if (widget) widget.classList.add('hidden');
  }

  onCardEditReproChange();
  updateCardCalvingCountdown();
}

function onCardEditReproChange() {
  const status = document.getElementById('cardEditReproStatus')?.value;
  const widget = document.getElementById('cardGestationalWidget');
  if (widget) {
    if (status === 'prenada') {
      widget.classList.remove('hidden');
      calcCardGestational();
    } else {
      widget.classList.add('hidden');
    }
  }
}

function calcCardGestational() {
  const insInput = document.getElementById('cardEditInseminationDate');
  const calvingInput = document.getElementById('cardEditCalvingDate');
  if (!insInput || !insInput.value) return;

  const insDate = new Date(insInput.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  // Fecha parto estimada = insDate + 283 días
  const calvingDate = new Date(insDate);
  calvingDate.setDate(calvingDate.getDate() + 283);
  const calvingIso = calvingDate.toISOString().split('T')[0];
  if (calvingInput) calvingInput.value = calvingIso;

  // Hitos
  const tactoDate = new Date(insDate);
  tactoDate.setDate(tactoDate.getDate() + 45);
  const dryingDate = new Date(insDate);
  dryingDate.setDate(dryingDate.getDate() + 223);

  const gestationDays = Math.max(0, Math.round((today - insDate) / (1000 * 60 * 60 * 24)));
  const progressPct = Math.min(100, Math.max(0, Math.round((gestationDays / 283) * 100)));

  const labelEl = document.getElementById('cardGestationalProgressLabel');
  if (labelEl) labelEl.textContent = `Día ${gestationDays} de 283 (${progressPct}%)`;

  const barEl = document.getElementById('cardGestationalProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const trimEl = document.getElementById('cardGestationalTrimester');
  if (trimEl) {
    if (gestationDays <= 94) trimEl.textContent = '1er Tercio (0-94d • Fijación Embrionaria)';
    else if (gestationDays <= 188) trimEl.textContent = '2do Tercio (95-188d • Crecimiento Estable)';
    else trimEl.textContent = '3er Tercio (189-283d • Máximo Desarrollo)';
  }

  const tactoDateEl = document.getElementById('cardTactoDate');
  if (tactoDateEl) tactoDateEl.textContent = tactoDate.toISOString().split('T')[0];

  const dryingDateEl = document.getElementById('cardDryingDate');
  if (dryingDateEl) dryingDateEl.textContent = dryingDate.toISOString().split('T')[0];

  const calvingDateEl = document.getElementById('cardCalvingWindowDate');
  if (calvingDateEl) calvingDateEl.textContent = calvingIso;

  updateCardCalvingCountdown();
}

function calcCardFromCalving() {
  const calvingInput = document.getElementById('cardEditCalvingDate');
  const insInput = document.getElementById('cardEditInseminationDate');
  if (!calvingInput || !calvingInput.value) return;

  const calvingDate = new Date(calvingInput.value + 'T00:00:00');
  const insDate = new Date(calvingDate);
  insDate.setDate(insDate.getDate() - 283);
  if (insInput) insInput.value = insDate.toISOString().split('T')[0];

  calcCardGestational();
}

function updateCardCalvingCountdown() {
  const input = document.getElementById('cardEditCalvingDate');
  const display = document.getElementById('cardCalvingCountdownDisplay');
  const calvingWindowBadge = document.getElementById('cardCalvingWindowBadge');
  const matAlert = document.getElementById('cardMaternityAlertBox');
  if (!input || !display) return;

  if (!input.value) {
    display.textContent = 'Sin fecha estimada fijada';
    if (calvingWindowBadge) calvingWindowBadge.textContent = 'Sin fecha';
    return;
  }

  const targetDate = new Date(input.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const diffDays = Math.round((targetDate - today) / (1000 * 60 * 60 * 24));
  if (diffDays > 0) {
    display.textContent = `⏳ Faltan ${diffDays} días para que nazca`;
    display.className = "text-[11px] font-black text-purple-700 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `Faltan ${diffDays}d`;
    if (matAlert) {
      if (diffDays <= 25) matAlert.classList.remove('hidden');
      else matAlert.classList.add('hidden');
    }
  } else if (diffDays === 0) {
    display.textContent = `🚨 ¡Fecha estimada de parto es HOY!`;
    display.className = "text-[11px] font-black text-rose-600 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `¡Parto HOY!`;
    if (matAlert) matAlert.classList.remove('hidden');
  } else {
    display.textContent = `⚠️ Cumplida hace ${Math.abs(diffDays)} días`;
    display.className = "text-[11px] font-bold text-slate-500 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `Hace ${Math.abs(diffDays)}d`;
    if (matAlert) matAlert.classList.add('hidden');
  }
}

// ===== FUNCIONALIDAD 6: PROYECTOR DE FAENA =====
function setCardTargetWeight(kg) {
  const input = document.getElementById('cardEditTargetWeight');
  if (input) {
    input.value = kg;
    updateCardSlaughterProjection();
  }
}

function updateCardSlaughterUI(data) {
  const currentWeight = data.weight_kg || 0;
  const targetWeight = data.target_weight_kg || 420;

  const currentVsTarget = document.getElementById('cardCurrentVsTargetWeightText');
  if (currentVsTarget) currentVsTarget.textContent = `${currentWeight} kg de ${targetWeight} kg`;

  const progressPct = currentWeight > 0 ? Math.min(100, Math.max(0, Math.round((currentWeight / targetWeight) * 100))) : 0;
  const pctEl = document.getElementById('cardSlaughterProgressPct');
  if (pctEl) pctEl.textContent = `${progressPct}%`;

  const barEl = document.getElementById('cardSlaughterProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const kgLeft = Math.max(0, targetWeight - currentWeight);
  const kgLeftEl = document.getElementById('cardSlaughterKgLeft');
  if (kgLeftEl) kgLeftEl.textContent = `${kgLeft.toFixed(1)} kg`;

  const gdp = data.gdp_kg_day && data.gdp_kg_day > 0.05 ? data.gdp_kg_day : 0.65;
  const gdpRateEl = document.getElementById('cardSlaughterGdpRate');
  if (gdpRateEl) gdpRateEl.textContent = data.gdp_text || `+${gdp.toFixed(2)} kg/d`;

  const daysLeft = Math.ceil(kgLeft / gdp);
  const daysLeftEl = document.getElementById('cardSlaughterDaysLeft');
  if (daysLeftEl) daysLeftEl.textContent = `~${daysLeft} días`;

  const projDateEl = document.getElementById('cardSlaughterDateProj');
  if (projDateEl) projDateEl.textContent = data.projected_slaughter_date || '-';

  const readyBox = document.getElementById('cardSlaughterReadyBox');
  const readyBadge = document.getElementById('cardSlaughterReadyBadge');
  if (currentWeight >= targetWeight && currentWeight > 0) {
    if (readyBox) readyBox.classList.remove('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-emerald-600 text-white shadow-xs";
      readyBadge.textContent = `🎉 ¡Listo para Faena! (${currentWeight} kg)`;
    }
  } else {
    if (readyBox) readyBox.classList.add('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-amber-200 text-amber-950 shadow-xs";
      readyBadge.textContent = `En Engorde (${progressPct}%)`;
    }
  }

  // Configurar simulador
  const simSlider = document.getElementById('cardSimGdpSlider');
  if (simSlider) {
    simSlider.value = (data.gdp_kg_day && data.gdp_kg_day > 0.1 ? data.gdp_kg_day : 0.90).toFixed(2);
    onCardSimGdpChange();
  }

  updateCardSlaughterCountdown();
}

function updateCardSlaughterProjection() {
  const currentWeight = state.currentCardAnimalData ? (state.currentCardAnimalData.weight_kg || 0) : 0;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const kgLeft = Math.max(0, targetWeight - currentWeight);
  const progressPct = currentWeight > 0 ? Math.min(100, Math.max(0, Math.round((currentWeight / targetWeight) * 100))) : 0;

  const currentVsTarget = document.getElementById('cardCurrentVsTargetWeightText');
  if (currentVsTarget) currentVsTarget.textContent = `${currentWeight} kg de ${targetWeight} kg`;

  const pctEl = document.getElementById('cardSlaughterProgressPct');
  if (pctEl) pctEl.textContent = `${progressPct}%`;

  const barEl = document.getElementById('cardSlaughterProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const kgLeftEl = document.getElementById('cardSlaughterKgLeft');
  if (kgLeftEl) kgLeftEl.textContent = `${kgLeft.toFixed(1)} kg`;

  const gdp = state.currentCardAnimalData && state.currentCardAnimalData.gdp_kg_day > 0.05 ? state.currentCardAnimalData.gdp_kg_day : 0.65;
  const daysLeft = Math.ceil(kgLeft / gdp);
  const daysLeftEl = document.getElementById('cardSlaughterDaysLeft');
  if (daysLeftEl) daysLeftEl.textContent = `~${daysLeft} días`;

  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const projDate = new Date(today);
  projDate.setDate(projDate.getDate() + daysLeft);
  const projIso = projDate.toISOString().split('T')[0];

  const projDateEl = document.getElementById('cardSlaughterDateProj');
  if (projDateEl) projDateEl.textContent = projIso;

  const slaughterInput = document.getElementById('cardEditSlaughterDate');
  if (slaughterInput && !slaughterInput.value) {
    slaughterInput.value = projIso;
  }

  const readyBox = document.getElementById('cardSlaughterReadyBox');
  const readyBadge = document.getElementById('cardSlaughterReadyBadge');
  if (currentWeight >= targetWeight && currentWeight > 0) {
    if (readyBox) readyBox.classList.remove('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-emerald-600 text-white shadow-xs";
      readyBadge.textContent = `🎉 ¡Listo para Faena! (${currentWeight} kg)`;
    }
  } else {
    if (readyBox) readyBox.classList.add('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded-full bg-amber-200 text-amber-950 shadow-xs";
      readyBadge.textContent = `En Engorde (${progressPct}%)`;
    }
  }

  onCardSimGdpChange();
  updateCardSlaughterCountdown();
}

function onCardSimGdpChange() {
  const slider = document.getElementById('cardSimGdpSlider');
  const display = document.getElementById('cardSimGdpDisplay');
  const resultText = document.getElementById('cardSimResultText');
  if (!slider || !display) return;

  const simGdp = parseFloat(slider.value) || 0.85;
  display.textContent = `+${simGdp.toFixed(2)} kg/día`;

  const currentWeight = state.currentCardAnimalData ? (state.currentCardAnimalData.weight_kg || 0) : 0;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const kgLeft = Math.max(0, targetWeight - currentWeight);

  if (kgLeft <= 0) {
    if (resultText) resultText.textContent = 'El animal ya completó el peso objetivo de faena.';
    return;
  }

  const baseGdp = state.currentCardAnimalData && state.currentCardAnimalData.gdp_kg_day > 0.05 ? state.currentCardAnimalData.gdp_kg_day : 0.65;
  const baseDays = Math.ceil(kgLeft / baseGdp);
  const simDays = Math.ceil(kgLeft / simGdp);
  const diffDays = baseDays - simDays;

  if (resultText) {
    if (diffDays > 0) {
      resultText.innerHTML = `Con suplementación a <strong>+${simGdp.toFixed(2)} kg/d</strong>, alcanzará el peso en <strong>${simDays} días</strong> (<span class="text-emerald-700 font-bold">${diffDays} días antes</span>).`;
    } else if (diffDays < 0) {
      resultText.innerHTML = `A <strong>+${simGdp.toFixed(2)} kg/d</strong> tardará <strong>${simDays} días</strong> (<span class="text-rose-700 font-bold">${Math.abs(diffDays)} días más</span>).`;
    } else {
      resultText.innerHTML = `Ritmo actual proyectado: <strong>${simDays} días</strong> para completar <strong>${kgLeft.toFixed(1)} kg</strong>.`;
    }
  }
}

function updateCardSlaughterCountdown() {
  const input = document.getElementById('cardEditSlaughterDate');
  const display = document.getElementById('cardSlaughterCountdownDisplay');
  if (!input || !display) return;

  if (!input.value) {
    display.textContent = 'Sin fecha fijada';
    return;
  }

  const targetDate = new Date(input.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const diffDays = Math.round((targetDate - today) / (1000 * 60 * 60 * 24));
  if (diffDays > 0) {
    display.textContent = `🔪 Faena en ${diffDays} días (${input.value})`;
    display.className = "text-[11px] font-black text-amber-800 block mt-0.5";
  } else if (diffDays === 0) {
    display.textContent = `🔪 ¡Fecha de faena es HOY!`;
    display.className = "text-[11px] font-black text-rose-600 block mt-0.5";
  } else {
    display.textContent = `Fecha cumplida hace ${Math.abs(diffDays)} días`;
    display.className = "text-[11px] font-bold text-slate-500 block mt-0.5";
  }
}

async function saveCardAnimalReproStatus() {
  if (!state.currentCardAnimalId) return;

  const repro = document.getElementById('cardEditReproStatus').value;
  const insDate = document.getElementById('cardEditInseminationDate')?.value || null;
  const calvingDate = document.getElementById('cardEditCalvingDate')?.value || null;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const slaughterDate = document.getElementById('cardEditSlaughterDate')?.value || null;

  try {
    const res = await fetch(`/api/animals/${state.currentCardAnimalId}/status`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        reproductive_status: repro,
        insemination_date: insDate,
        expected_calving_date: calvingDate,
        slaughter_target_date: slaughterDate,
        target_weight_kg: targetWeight
      })
    });

    if (!res.ok) throw new Error();
    sounds.playPositiveChime();
    showToast('Estado reproductivo, gestación y faena guardados', 'success');

    await loadAnimals();
    await openAnimalCard(state.currentCardAnimalId);
  } catch {
    showToast('Error al actualizar el estado reproductivo y faena', 'error');
  }
}

// ===== FUNCIONALIDAD 4 Y 6 EN MODAL NUEVA CARAVANA =====
function onNewAnimalReproChange() {
  const status = document.getElementById('newAnimalReproStatus')?.value;
  const insBox = document.getElementById('newAnimalInseminationBox');
  const calvingBox = document.getElementById('newAnimalCalvingBox');

  if (status === 'prenada' || status === 'en_celo') {
    if (insBox) insBox.classList.remove('hidden');
    if (calvingBox) calvingBox.classList.remove('hidden');
    calcNewAnimalGestational();
  } else {
    if (insBox) insBox.classList.add('hidden');
    if (calvingBox) calvingBox.classList.add('hidden');
  }
}

function calcNewAnimalGestational() {
  const insInput = document.getElementById('newAnimalInseminationDate');
  const calvingInput = document.getElementById('newAnimalCalvingDate');
  if (!insInput || !insInput.value) return;

  const insDate = new Date(insInput.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const calvingDate = new Date(insDate);
  calvingDate.setDate(calvingDate.getDate() + 283);
  const calvingIso = calvingDate.toISOString().split('T')[0];
  if (calvingInput) calvingInput.value = calvingIso;

  const gestationDays = Math.max(0, Math.round((today - insDate) / (1000 * 60 * 60 * 24)));
  const progressPct = Math.min(100, Math.max(0, Math.round((gestationDays / 283) * 100)));

  const textEl = document.getElementById('newAnimalGestationDaysText');
  if (textEl) textEl.textContent = `Días de Gestación: ${gestationDays} / 283d (${progressPct}%)`;

  const barEl = document.getElementById('newAnimalGestationBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const tactoDate = new Date(insDate);
  tactoDate.setDate(tactoDate.getDate() + 45);
  const tactoEl = document.getElementById('newAnimalTactoPreview');
  if (tactoEl) tactoEl.textContent = tactoDate.toISOString().split('T')[0];

  const dryingDate = new Date(insDate);
  dryingDate.setDate(dryingDate.getDate() + 223);
  const dryingEl = document.getElementById('newAnimalDryingPreview');
  if (dryingEl) dryingEl.textContent = dryingDate.toISOString().split('T')[0];
}

function calcNewAnimalFromCalving() {
  const calvingInput = document.getElementById('newAnimalCalvingDate');
  const insInput = document.getElementById('newAnimalInseminationDate');
  if (!calvingInput || !calvingInput.value) return;

  const calvingDate = new Date(calvingInput.value + 'T00:00:00');
  const insDate = new Date(calvingDate);
  insDate.setDate(insDate.getDate() - 283);
  if (insInput) insInput.value = insDate.toISOString().split('T')[0];

  calcNewAnimalGestational();
}

function setNewAnimalTargetWeight(kg) {
  const input = document.getElementById('newAnimalTargetWeight');
  if (input) {
    input.value = kg;
    calcNewAnimalSlaughterProjection();
  }
}

function calcNewAnimalSlaughterProjection() {
  const weight = parseFloat(document.getElementById('newAnimalWeight')?.value) || 0;
  const targetWeight = parseFloat(document.getElementById('newAnimalTargetWeight')?.value) || 420;
  const previewText = document.getElementById('newAnimalSlaughterPreviewText');
  const slaughterInput = document.getElementById('newAnimalSlaughterDate');

  if (weight <= 0) {
    if (previewText) previewText.textContent = 'Ingresa el peso actual para calcular la fecha de llegada a faena.';
    return;
  }

  const kgLeft = Math.max(0, targetWeight - weight);
  if (kgLeft === 0) {
    if (previewText) previewText.innerHTML = `🎉 <strong>¡Peso alcanzado!</strong> Este animal ya supera el objetivo de ${targetWeight} kg.`;
    if (slaughterInput) slaughterInput.value = new Date().toISOString().split('T')[0];
    return;
  }

  const gdp = 0.65; // Estándar de engorde
  const daysLeft = Math.ceil(kgLeft / gdp);
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const projDate = new Date(today);
  projDate.setDate(projDate.getDate() + daysLeft);
  const projIso = projDate.toISOString().split('T')[0];

  if (previewText) {
    previewText.innerHTML = `Faltan <strong>${kgLeft.toFixed(1)} kg</strong>. Al ritmo promedio (+0.65 kg/d) alcanzará <strong>${targetWeight} kg</strong> en <strong>~${daysLeft} días</strong> (${projIso}).`;
  }
  if (slaughterInput && !slaughterInput.value) {
    slaughterInput.value = projIso;
  }
}

function openAnimalWeighFromCard() {
  if (state.currentCardAnimalId) {
    closeModal('animalCardModal');
    openAnimalWeigh(state.currentCardAnimalId);
  }
}

function openAnimalWeigh(idOrTag) {
  const animal = state.animals.find(a => a.id === idOrTag || a.tag_number === idOrTag);
  if (!animal) return;
  state.activeAnimalIdForWeigh = animal.id;
  state.currentWeighPrevWeight = animal.weight_kg || 0;

  const notice = document.getElementById('weighAnimalTagNotice');
  if (notice) notice.textContent = `Caravana: ${animal.tag_number} (${animal.name || animal.breed}) • Último peso: ${animal.weight_kg} kg`;

  const input = document.getElementById('weighInputKg');
  if (input) {
    input.value = animal.weight_kg || '';
    setTimeout(() => input.focus(), 150);
  }

  const preview = document.getElementById('weighLivePreview');
  if (preview) preview.classList.add('hidden');

  document.getElementById('animalWeighModal').classList.remove('hidden');
}

function onWeighInputChange() {
  const preview = document.getElementById('weighLivePreview');
  const input = document.getElementById('weighInputKg');
  if (!preview || !input) return;

  const newW = parseFloat(input.value);
  const prevW = state.currentWeighPrevWeight || 0;
  if (!newW || newW <= 0 || !prevW) {
    preview.classList.add('hidden');
    return;
  }

  const diff = Math.round((newW - prevW) * 10.0) / 10.0;
  // Usar 30 días de intervalo estándar para proyección inmediata si no hay fecha exacta
  const days = 30;
  const estGdp = Math.round((diff / days) * 100.0) / 100.0;

  preview.classList.remove('hidden');
  const diffEl = document.getElementById('weighPreviewDiff');
  const gdpEl = document.getElementById('weighPreviewGdp');
  const descEl = document.getElementById('weighPreviewDesc');
  const levelBadge = document.getElementById('weighPreviewGdpLevel');

  if (diffEl) {
    diffEl.textContent = (diff >= 0 ? `+${diff}` : `${diff}`) + ' kg';
    diffEl.className = diff >= 0 ? "text-sm font-black text-emerald-800" : "text-sm font-black text-rose-800";
  }
  if (gdpEl) {
    gdpEl.textContent = (estGdp >= 0 ? `+${estGdp}` : `${estGdp}`) + ' kg/día aprox.';
  }
  if (descEl) {
    descEl.textContent = `Último peso registrado: ${prevW} kg • Variación estimada en manga`;
  }
  if (levelBadge) {
    if (diff > 15) {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded-full bg-emerald-200 text-emerald-900 uppercase';
      levelBadge.textContent = '¡Excelente Ganancia!';
    } else if (diff >= 0) {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded-full bg-teal-200 text-teal-900 uppercase';
      levelBadge.textContent = 'Aumento Normal';
    } else {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded-full bg-rose-200 text-rose-900 uppercase';
      levelBadge.textContent = '⚠️ Pérdida de Peso';
    }
  }
}

async function submitAnimalWeighing() {
  if (!state.activeAnimalIdForWeigh) return;
  const weight = parseFloat(document.getElementById('weighInputKg').value);
  if (!weight || weight <= 0) {
    showToast('Ingresa un peso válido en kg', 'error');
    return;
  }

  const op = document.getElementById('weighOperator').value.trim();
  const notes = document.getElementById('weighNotes').value.trim();

  try {
    const res = await fetch(`/api/animals/${state.activeAnimalIdForWeigh}/weigh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        weight_kg: weight,
        operator_name: op || 'Operario de Manga',
        notes: notes || 'Pesaje registrado en control'
      })
    });

    if (!res.ok) throw new Error();
    const respData = await res.json();
    closeModal('animalWeighModal');
    sounds.playPositiveChime();

    if (respData.new_gdp_text) {
      sounds.speak(`Pesaje registrado: ${weight} kilos. Ganancia diaria de ${respData.new_gdp_kg_day} kilos por día.`);
      showToast(`Pesaje de ${weight} kg registrado • GDP: ${respData.new_gdp_text}`, 'success');
    } else {
      sounds.speak(`Pesaje registrado: ${weight} kilos`);
      showToast(`Pesaje de ${weight} kg registrado`, 'success');
    }

    await loadAnimals();
    await loadSummary();
  } catch {
    showToast('Error al registrar el pesaje', 'error');
  }
}

function openNewAnimalModal() {
  const catSel = document.getElementById('newAnimalCategory');
  if (catSel) {
    catSel.innerHTML = state.categories.map(c => `<option value="${c.id}">${c.name}</option>`).join('');
  }

  const batchSel = document.getElementById('newAnimalBatch');
  if (batchSel) {
    batchSel.innerHTML = state.batches.map(b => `<option value="${b.id}">${b.name} (${b.paddock_name})</option>`).join('');
  }

  document.getElementById('newAnimalTag').value = '';
  document.getElementById('newAnimalName').value = '';
  document.getElementById('newAnimalWeight').value = '';
  document.getElementById('newAnimalRfid').value = '';
  document.getElementById('newAnimalNotes').value = '';
  document.getElementById('newAnimalReproStatus').value = 'normal';
  document.getElementById('newAnimalCalvingDate').value = '';
  document.getElementById('newAnimalSlaughterDate').value = '';
  onNewAnimalReproChange();

  document.getElementById('newAnimalModal').classList.remove('hidden');
}

async function submitNewAnimal() {
  const tag = document.getElementById('newAnimalTag').value.trim();
  if (!tag) {
    showToast('El número de caravana es obligatorio', 'error');
    return;
  }

  const catId = document.getElementById('newAnimalCategory').value;
  const breed = document.getElementById('newAnimalBreed').value;
  const gender = document.getElementById('newAnimalGender').value;
  const batchId = document.getElementById('newAnimalBatch').value;
  const name = document.getElementById('newAnimalName').value.trim();
  const weight = parseFloat(document.getElementById('newAnimalWeight').value) || 0;
  const rfid = document.getElementById('newAnimalRfid').value.trim();
  const notes = document.getElementById('newAnimalNotes').value.trim();
  const repro = document.getElementById('newAnimalReproStatus').value;
  const insDate = document.getElementById('newAnimalInseminationDate')?.value || null;
  const calvingDate = document.getElementById('newAnimalCalvingDate')?.value || null;
  const targetWeight = parseFloat(document.getElementById('newAnimalTargetWeight')?.value) || 420;
  const slaughterDate = document.getElementById('newAnimalSlaughterDate')?.value || null;

  try {
    const res = await fetch('/api/animals', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        tag_number: tag,
        name: name || null,
        category_id: catId,
        breed: breed,
        gender: gender,
        batch_id: batchId,
        weight_kg: weight,
        rfid_chip: rfid || null,
        notes: notes || null,
        reproductive_status: repro,
        insemination_date: insDate,
        expected_calving_date: calvingDate,
        slaughter_target_date: slaughterDate,
        target_weight_kg: targetWeight
      })
    });

    if (!res.ok) {
      const err = await res.json();
      throw new Error(err.message || 'Error al guardar');
    }

    closeModal('newAnimalModal');
    sounds.playPositiveChime();
    showToast(`Caravana ${tag.toUpperCase()} registrada con éxito`, 'success');
    await loadAnimals();
  } catch (e) {
    showToast(e.message || 'Error al registrar la caravana', 'error');
  }
}

// ==================== FUNCIONALIDAD 6: GUÍAS DE CARGA Y REMITOS ====================

async function loadDispatches() {
  try {
    const res = await fetch('/api/dispatches');
    if (!res.ok) return;
    state.dispatches = await res.json();
    renderDispatches();
  } catch (e) {
    console.error('Error al cargar guías:', e);
  }
}

function renderDispatches() {
  const tbody = document.getElementById('dispatchesTableBody');
  if (!tbody) return;

  if (state.dispatches.length === 0) {
    tbody.innerHTML = `<tr><td colspan="8" class="text-center py-6 text-slate-400 font-bold">No se han emitido guías de carga aún</td></tr>`;
    return;
  }

  tbody.innerHTML = state.dispatches.map(d => {
    const isWithdrawal = d.has_active_withdrawal === 1;

    return `
      <tr class="hover:bg-slate-50 transition">
        <td class="py-3 px-4 font-mono font-black text-slate-900">${d.dispatch_number}</td>
        <td class="py-3 px-4 font-semibold text-slate-600 text-xs">${d.dispatch_date}</td>
        <td class="py-3 px-4">
          <span class="font-bold text-slate-900 block">${d.destination_name}</span>
          <span class="text-xs text-slate-400 font-semibold">${d.destination_locality || d.destination_type}</span>
        </td>
        <td class="py-3 px-4">
          <span class="font-bold text-slate-800 block">${d.driver_name}</span>
          <span class="font-mono text-xs font-black text-slate-600 bg-slate-100 px-1.5 py-0.5 rounded">${d.truck_plate}</span>
        </td>
        <td class="py-3 px-4 text-center font-black text-slate-900 text-base">${d.head_count} <span class="text-xs font-normal text-slate-500">cab</span></td>
        <td class="py-3 px-4 text-center font-bold text-slate-700">${d.total_weight_kg ? d.total_weight_kg.toLocaleString() + ' kg' : '-'}</td>
        <td class="py-3 px-4 text-center">
          ${isWithdrawal ? `
            <span class="inline-flex items-center px-2.5 py-1 rounded-full text-xs font-black bg-rose-100 text-rose-800 border border-rose-300">
              ⚠️ En Carencia
            </span>
          ` : `
            <span class="inline-flex items-center px-2.5 py-1 rounded-full text-xs font-black bg-emerald-100 text-emerald-800 border border-emerald-300">
              🟢 Apto Faena
            </span>
          `}
        </td>
        <td class="py-3 px-4 text-right">
          <button onclick="viewDispatchReceipt('${d.id}')" class="px-3 py-1.5 bg-blue-600 hover:bg-blue-700 text-white font-bold text-xs rounded-xl shadow transition active:scale-95 flex items-center space-x-1 ml-auto">
            <i data-lucide="printer" class="w-3.5 h-3.5"></i>
            <span>Ver Remito</span>
          </button>
        </td>
      </tr>
    `;
  }).join('');
  lucide.createIcons();
}

function initDispatchForm() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel) return;
  sel.innerHTML = state.batches.map(b => `<option value="${b.id}">${b.name} (${b.head_count} cab en ${b.paddock_name})</option>`).join('');
  onDispatchBatchChange();
}

async function onDispatchBatchChange() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel) return;
  const batchId = sel.value;
  const batch = state.batches.find(b => b.id === batchId);

  const paddockEl = document.getElementById('dispatchOriginPaddock');
  const stockEl = document.getElementById('dispatchBatchStock');
  const avgInput = document.getElementById('dispatchAvgWeight');
  const noticeEl = document.getElementById('dispatchWithdrawalNotice');

  if (batch) {
    if (paddockEl) paddockEl.textContent = `📍 Potrero: ${batch.paddock_name}`;
    if (stockEl) stockEl.textContent = `🐄 Stock Disponible: ${batch.head_count} cabezas`;
    if (avgInput && (!avgInput.value || avgInput.value === '0')) {
      avgInput.value = batch.average_weight_kg || 450;
    }
  }

  if (batchId && noticeEl) {
    try {
      const res = await fetch(`/api/dispatches/check-withdrawal/${batchId}`);
      if (res.ok) {
        const check = await res.json();
        if (check.has_active_withdrawal) {
          noticeEl.className = "p-4 rounded-xl border-2 bg-rose-50 border-rose-500 text-rose-950 flex items-start space-x-3";
          noticeEl.innerHTML = `
            <span class="text-3xl text-rose-600">🚨</span>
            <div>
              <span class="font-black text-sm uppercase block text-rose-900 tracking-wider">¡ALERTA SANITARIA! Hacienda bajo tiempo de carencia</span>
              <p class="text-xs text-rose-800 font-semibold mt-1">
                ${check.warning_message}
              </p>
              <span class="inline-block mt-2 text-[11px] font-black bg-rose-600 text-white px-2.5 py-0.5 rounded-full uppercase tracking-wider">
                Rechazo automático en Frigorífico / Faena
              </span>
            </div>
          `;
          noticeEl.classList.remove('hidden');
        } else {
          noticeEl.className = "p-3 rounded-xl border-2 bg-emerald-50 border-emerald-400 text-emerald-950 flex items-center space-x-2";
          noticeEl.innerHTML = `
            <span class="text-xl">✅</span>
            <span class="text-xs font-bold text-emerald-900">Hacienda apta para traslado y faena. Sin carencias farmacológicas vigentes.</span>
          `;
          noticeEl.classList.remove('hidden');
        }
      }
    } catch (e) {
      noticeEl.classList.add('hidden');
    }
  }

  updateDispatchTotalWeight();
}

function onDispatchDestTypeChange() {
  const destType = document.getElementById('dispatchDestType').value;
  const nameInput = document.getElementById('dispatchDestName');
  if (nameInput && !nameInput.value) {
    if (destType === 'frigorifico') nameInput.placeholder = 'Ej: Frigorífico Rioplatense';
    else if (destType === 'remate_feria') nameInput.placeholder = 'Ej: Sociedad Rural / Mercado Ganadero';
    else if (destType === 'otro_campo') nameInput.placeholder = 'Ej: Establecimiento La Fortuna';
  }
}

function updateDispatchTotalWeight() {
  const heads = parseInt(document.getElementById('dispatchHeadCount')?.value) || 0;
  const avg = parseFloat(document.getElementById('dispatchAvgWeight')?.value) || 0;
  const total = Math.round(heads * avg);
  const display = document.getElementById('dispatchTotalWeightDisplay');
  if (display) {
    display.textContent = total.toLocaleString() + ' kg';
  }
}

function setDispatchAllStock() {
  const sel = document.getElementById('dispatchBatchSelect');
  if (!sel) return;
  const batch = state.batches.find(b => b.id === sel.value);
  if (batch) {
    const headInput = document.getElementById('dispatchHeadCount');
    if (headInput) headInput.value = batch.head_count;
    updateDispatchTotalWeight();
  }
}

function scrollToDispatchForm() {
  const el = document.getElementById('dispatchFormContainer');
  if (el) el.scrollIntoView({ behavior: 'smooth' });
}

async function submitDispatchForm() {
  const batchId = document.getElementById('dispatchBatchSelect').value;
  const destType = document.getElementById('dispatchDestType').value;
  const destName = document.getElementById('dispatchDestName').value.trim();
  const destLoc = document.getElementById('dispatchDestLoc').value.trim();
  const transp = document.getElementById('dispatchTranspName').value.trim();
  const driver = document.getElementById('dispatchDriverName').value.trim();
  const dni = document.getElementById('dispatchDriverDni').value.trim();
  const plate = document.getElementById('dispatchTruckPlate').value.trim();
  const heads = parseInt(document.getElementById('dispatchHeadCount').value);
  const avgWeight = parseFloat(document.getElementById('dispatchAvgWeight').value) || 0;
  const deduct = document.getElementById('dispatchDeductStock').checked;
  const operator = document.getElementById('dispatchOperator').value.trim();
  const notes = document.getElementById('dispatchNotes').value.trim();

  if (!destName) {
    showToast('Indica el nombre del establecimiento de destino', 'error');
    return;
  }
  if (!driver) {
    showToast('Indica el nombre del chofer', 'error');
    return;
  }
  if (!plate) {
    showToast('Indica la patente del camión', 'error');
    return;
  }
  if (!heads || heads <= 0) {
    showToast('Indica cuántas cabezas se van a cargar', 'error');
    return;
  }

  const batch = state.batches.find(b => b.id === batchId);
  if (batch && heads > batch.head_count) {
    showToast(`No puedes cargar ${heads} cabezas porque el lote tiene solo ${batch.head_count}`, 'error');
    return;
  }

  try {
    const res = await fetch('/api/dispatches', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        batch_id: batchId,
        destination_type: destType,
        destination_name: destName,
        destination_locality: destLoc,
        transport_name: transp,
        driver_name: driver,
        driver_dni: dni,
        truck_plate: plate,
        head_count: heads,
        average_weight_kg: avgWeight,
        deduct_from_stock: deduct,
        operator_name: operator || 'Encargado de Campo',
        notes: notes
      })
    });

    if (!res.ok) {
      const err = await res.json();
      throw new Error(err.message || 'Error al emitir guía');
    }

    const created = await res.json();
    sounds.playPositiveChime();
    sounds.speak(`Guía de carga emitida: ${heads} animales`);
    showToast(`Guía ${created.dispatch_number} emitida con éxito`, 'success');

    await Promise.all([refreshData(), loadDispatches()]);
    viewDispatchReceipt(created.id);
  } catch (e) {
    showToast(e.message || 'Error al emitir la guía de carga', 'error');
  }
}

async function viewDispatchReceipt(idOrNumber) {
  try {
    const res = await fetch(`/api/dispatches/${idOrNumber}`);
    if (!res.ok) throw new Error();
    const data = await res.json();

    document.getElementById('receiptDispatchNumber').textContent = data.dispatch_number;
    document.getElementById('receiptDate').textContent = `Fecha: ${data.dispatch_date}`;
    document.getElementById('receiptTransport').textContent = data.transport_name || 'Transporte Particular';
    document.getElementById('receiptDriver').textContent = data.driver_name;
    document.getElementById('receiptDni').textContent = data.driver_dni || 'No informado';
    document.getElementById('receiptPlate').textContent = data.truck_plate;

    document.getElementById('receiptOrigin').textContent = `${data.origin_paddock_name || 'Potrero'} (${data.batch_name || 'Lote'})`;
    document.getElementById('receiptDestination').textContent = `${data.destination_name} ${data.destination_locality ? ' - ' + data.destination_locality : ''}`;
    document.getElementById('receiptCategory').textContent = data.category_name || 'Hacienda General';
    document.getElementById('receiptHeads').textContent = `${data.head_count} cab`;
    document.getElementById('receiptAvgWeight').textContent = `${data.average_weight_kg || 0} kg`;
    document.getElementById('receiptTotalWeight').textContent = `${(data.total_weight_kg || 0).toLocaleString()} kg`;

    const healthBox = document.getElementById('receiptHealthDeclarationBox');
    const healthText = document.getElementById('receiptHealthText');
    if (data.has_active_withdrawal === 1) {
      healthBox.className = "border-2 border-rose-400 rounded-2xl p-4 bg-rose-50 space-y-1.5 text-rose-950";
      healthText.innerHTML = `<strong>⚠️ ADVERTENCIA DE CARENCIA SANITARIA:</strong> ${data.withdrawal_warning_text}`;
    } else {
      healthBox.className = "border-2 border-slate-300 rounded-2xl p-4 bg-slate-50 space-y-1.5";
      healthText.textContent = "Se certifica que la tropa arriba detallada no presenta síntomas clínicos de enfermedades infectocontagiosas ni ectoparasitarias. Se ha cumplido con los tiempos de retiro y carencia de los productos veterinarios aplicados, según la normativa vigente de SENASA.";
    }

    document.getElementById('receiptNotesText').textContent = data.notes || 'Carga normal sin novedades.';
    document.getElementById('receiptOperatorSign').textContent = data.operator_name || 'Encargado de Campo';
    document.getElementById('receiptDriverSign').textContent = data.driver_name;

    document.getElementById('dispatchReceiptModal').classList.remove('hidden');
    lucide.createIcons();
  } catch (e) {
    showToast('Error al abrir el remito de carga', 'error');
  }
}

// ==================== OPCIÓN 4: MODO OSCURO / NOCTURNO ====================

function initTheme() {
  const saved = localStorage.getItem('agrostock_theme') || 'light';
  state.theme = saved;
  applyThemeUI(saved);
}

function toggleTheme() {
  const next = state.theme === 'dark' ? 'light' : 'dark';
  state.theme = next;
  localStorage.setItem('agrostock_theme', next);
  applyThemeUI(next);
  if (state.summary) {
    renderDashboardCharts(state.summary);
  }
  showToast(next === 'dark' ? 'Modo Nocturno activado 🌙' : 'Modo Claro activado ☀️', 'info');
}

function applyThemeUI(theme) {
  const isDark = theme === 'dark';
  document.documentElement.classList.toggle('dark', isDark);
  document.body.classList.toggle('dark', isDark);

  const icon = document.getElementById('themeToggleIcon');
  const text = document.getElementById('themeToggleText');
  const btn = document.getElementById('themeToggleBtn');
  if (icon) icon.textContent = isDark ? '☀️' : '🌙';
  if (text) text.textContent = isDark ? 'Día' : 'Noche';
  if (btn) btn.title = isDark ? 'Cambiar a Modo Día / Claro' : 'Cambiar a Modo Nocturno / Oscuro';
}

// ==================== OPCIÓN 1: GRÁFICOS INTERACTIVOS (CHART.JS) ====================

function renderDashboardCharts(summary) {
  if (typeof Chart === 'undefined' || !summary) return;

  const isDark = state.theme === 'dark';
  const textColor = isDark ? '#e2e8f0' : '#1e293b';
  const gridColor = isDark ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.06)';

  // 1. Gráfico de Torta / Donut: Categorías de Hacienda
  const catCanvas = document.getElementById('dashboardCategoryChart');
  if (catCanvas && summary.categories && summary.categories.length > 0) {
    if (state.dashboardCategoryChart) {
      state.dashboardCategoryChart.destroy();
      state.dashboardCategoryChart = null;
    }

    const labels = summary.categories.map(c => c.name);
    const dataValues = summary.categories.map(c => c.heads);
    const colors = [
      '#10b981', '#3b82f6', '#f59e0b', '#8b5cf6', '#ec4899', '#06b6d4', '#64748b'
    ];

    state.dashboardCategoryChart = new Chart(catCanvas, {
      type: 'doughnut',
      data: {
        labels: labels,
        datasets: [{
          data: dataValues,
          backgroundColor: colors.slice(0, labels.length),
          borderColor: isDark ? '#1e293b' : '#ffffff',
          borderWidth: 2,
          hoverOffset: 6
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: {
            position: 'right',
            labels: {
              boxWidth: 12,
              font: { size: 11, weight: 'bold' },
              color: textColor
            }
          },
          tooltip: {
            callbacks: {
              label: function(ctx) {
                const total = ctx.dataset.data.reduce((a, b) => a + b, 0);
                const val = ctx.raw || 0;
                const pct = total > 0 ? Math.round((val / total) * 100) : 0;
                return ` ${ctx.label}: ${val} cab (${pct}%)`;
              }
            }
          }
        },
        cutout: '62%'
      }
    });

    const badge = document.getElementById('chartCategoriesTotalBadge');
    if (badge) badge.textContent = `${summary.total_heads || 0} cabezas`;
  }

  // 2. Gráfico de Barras: Carga y Stocking por Potrero
  const stockCanvas = document.getElementById('dashboardStockingChart');
  if (stockCanvas && summary.paddocks && summary.paddocks.length > 0) {
    if (state.dashboardStockingChart) {
      state.dashboardStockingChart.destroy();
      state.dashboardStockingChart = null;
    }

    const pLabels = summary.paddocks.map(p => p.name);
    const rates = summary.paddocks.map(p => p.stocking_rate || 0);
    const heads = summary.paddocks.map(p => p.total_heads || 0);
    const barColors = summary.paddocks.map(p => {
      if (p.rotation_level === 'sobrepastoreo') return '#f43f5e';
      if (p.rotation_level === 'atencion') return '#f59e0b';
      if (p.rotation_level === 'descanso') return '#0284c7';
      if (p.rotation_level === 'recuperado') return '#10b981';
      return '#059669';
    });

    state.dashboardStockingChart = new Chart(stockCanvas, {
      type: 'bar',
      data: {
        labels: pLabels,
        datasets: [{
          label: 'Carga (cab/ha)',
          data: rates,
          backgroundColor: barColors,
          borderRadius: 8,
          borderSkipped: false
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            callbacks: {
              afterLabel: function(ctx) {
                const idx = ctx.dataIndex;
                return `Hacienda: ${heads[idx]} cabezas`;
              }
            }
          }
        },
        scales: {
          x: {
            grid: { display: false },
            ticks: {
              color: textColor,
              font: { size: 10, weight: 'bold' }
            }
          },
          y: {
            beginAtZero: true,
            grid: { color: gridColor },
            ticks: {
              color: textColor,
              callback: val => `${val} v/ha`
            }
          }
        }
      }
    });
  }
}

function renderAnimalWeightChart(events, gdpText) {
  if (typeof Chart === 'undefined') return;
  const canvas = document.getElementById('cardAnimalWeightChart');
  if (!canvas) return;

  if (state.animalWeightChart) {
    state.animalWeightChart.destroy();
    state.animalWeightChart = null;
  }

  const notice = document.getElementById('cardChartGdpNotice');
  if (notice && gdpText) notice.textContent = `Ganancia: ${gdpText}`;

  const weighings = (events || []).filter(e => e.event_type === 'pesaje');
  if (weighings.length === 0) return;

  // Ordenar cronológicamente ascendente
  const sorted = [...weighings].sort((a, b) => (a.event_date || '').localeCompare(b.event_date || ''));
  const labels = sorted.map(e => e.event_date);
  const data = sorted.map(e => e.weight_kg);

  const isDark = state.theme === 'dark';
  const textColor = isDark ? '#e2e8f0' : '#334155';
  const gridColor = isDark ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.06)';

  state.animalWeightChart = new Chart(canvas, {
    type: 'line',
    data: {
      labels: labels,
      datasets: [{
        label: 'Peso (kg)',
        data: data,
        borderColor: '#10b981',
        backgroundColor: 'rgba(16, 185, 129, 0.15)',
        fill: true,
        tension: 0.3,
        pointBackgroundColor: '#047857',
        pointBorderColor: '#ffffff',
        pointBorderWidth: 2,
        pointRadius: 6,
        pointHoverRadius: 8
      }]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { display: false },
        tooltip: {
          callbacks: {
            label: function(ctx) {
              const idx = ctx.dataIndex;
              const val = ctx.raw;
              const prev = idx > 0 ? sorted[idx - 1].weight_kg : null;
              if (prev !== null) {
                const diff = (val - prev).toFixed(1);
                return ` Peso: ${val} kg (${diff >= 0 ? '+' : ''}${diff} kg)`;
              }
              return ` Peso: ${val} kg (Inicial)`;
            }
          }
        }
      },
      scales: {
        x: {
          grid: { display: false },
          ticks: { color: textColor, font: { size: 10, weight: 'bold' } }
        },
        y: {
          grid: { color: gridColor },
          ticks: {
            color: textColor,
            callback: v => `${v} kg`
          }
        }
      }
    }
  });
}

// ==================== OPCIÓN 8: ATAJOS DE TECLADO ====================

function initKeyboardShortcuts() {
  window.addEventListener('keydown', (e) => {
    // Manejo de la Paleta de Comandos (Ctrl+K)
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

    // Atajo universal para abrir la barra de búsqueda / comando: Ctrl + K o Cmd + K
    if ((e.ctrlKey || e.metaKey) && (e.key === 'k' || e.key === 'K')) {
      e.preventDefault();
      openCommandPalette();
      return;
    }

    // Si el usuario escribe en un campo de texto, solo procesar Escape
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

    // Tecla D: toggle modo oscuro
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

    // Tecla B o /: foco en buscador
    if (e.key === 'b' || e.key === 'B' || e.key === '/') {
      e.preventDefault();
      const currentTab = document.querySelector('.tab-content:not(.hidden)');
      if (currentTab) {
        if (currentTab.id === 'view-caravanas') {
          const inp = document.getElementById('animalSearchInput');
          if (inp) { inp.focus(); inp.select(); }
        } else if (currentTab.id === 'view-tratamientos') {
          const inp = document.getElementById('healthSearchInput');
          if (inp) { inp.focus(); inp.select(); }
        }
      }
      return;
    }

    // Tecla N: nuevo registro
    if (e.key === 'n' || e.key === 'N') {
      e.preventDefault();
      const currentTab = document.querySelector('.tab-content:not(.hidden)');
      if (currentTab) {
        if (currentTab.id === 'view-caravanas') openNewAnimalModal();
        else if (currentTab.id === 'view-hacienda') openNewBatchModal();
        else if (currentTab.id === 'view-dashboard' || currentTab.id === 'view-croquis') openNewPaddockModal();
        else if (currentTab.id === 'view-sanidad') switchTab('sanidad');
        else if (currentTab.id === 'view-farmacia') openSupplyMovementModal();
        else if (currentTab.id === 'view-guias') scrollToDispatchForm();
      }
      return;
    }
  });
}

function openShortcutsModal() {
  document.getElementById('shortcutsModal').classList.remove('hidden');
}

// ==================== OPCIÓN 14: EDITAR Y ELIMINAR LOTES ====================

function openEditBatchModal(batchId) {
  const b = state.batches.find(x => x.id === batchId);
  if (!b) return;

  document.getElementById('editBatchId').value = b.id;
  document.getElementById('editBatchName').value = b.name;
  document.getElementById('editBatchHeadCount').value = b.head_count;
  document.getElementById('editBatchAvgWeight').value = b.average_weight_kg || 0;

  const catSel = document.getElementById('editBatchCategory');
  const padSel = document.getElementById('editBatchPaddock');
  if (catSel) {
    catSel.innerHTML = state.categories.map(c => `
      <option value="${c.id}" ${c.id === b.category_id ? 'selected' : ''}>${c.name}</option>
    `).join('');
  }
  if (padSel) {
    padSel.innerHTML = state.paddocks.map(p => `
      <option value="${p.id}" ${p.id === b.paddock_id ? 'selected' : ''}>${p.name}</option>
    `).join('');
  }

  document.getElementById('editBatchModal').classList.remove('hidden');
}

async function submitEditBatch() {
  const id = document.getElementById('editBatchId').value;
  const name = document.getElementById('editBatchName').value.trim();
  const category_id = document.getElementById('editBatchCategory').value;
  const paddock_id = document.getElementById('editBatchPaddock').value;
  const head_count = parseInt(document.getElementById('editBatchHeadCount').value, 10);
  const average_weight_kg = parseFloat(document.getElementById('editBatchAvgWeight').value) || 0;

  if (!name) {
    showToast('Debes ingresar el nombre del lote', 'error');
    return;
  }
  if (isNaN(head_count) || head_count < 0) {
    showToast('La cantidad de cabezas no puede ser negativa', 'error');
    return;
  }

  const btn = document.getElementById('btnSubmitEditBatch');
  await withButtonLoading(btn, async () => {
    try {
      const res = await fetch(`/api/batches/${id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name, category_id, paddock_id, head_count, average_weight_kg })
      });
      if (!res.ok) throw new Error('Error al actualizar el lote');
      closeModal('editBatchModal');
      showToast('Lote actualizado exitosamente', 'success');
      await refreshData();
    } catch (e) {
      showToast(e.message || 'Error al guardar los cambios', 'error');
    }
  }, 'Guardando...');
}

function openDeleteBatchModal(batchId) {
  const b = state.batches.find(x => x.id === batchId);
  if (!b) return;

  document.getElementById('deleteBatchTargetId').value = b.id;
  document.getElementById('deleteBatchNameText').textContent = b.name;
  document.getElementById('deleteBatchHeadsText').textContent = b.head_count;
  document.getElementById('deleteBatchModal').classList.remove('hidden');
}

async function confirmDeleteBatch() {
  const id = document.getElementById('deleteBatchTargetId').value;
  if (!id) return;

  const btn = document.getElementById('btnSubmitDeleteBatch');
  await withButtonLoading(btn, async () => {
    try {
      const res = await fetch(`/api/batches/${id}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Error al eliminar el lote');
      closeModal('deleteBatchModal');
      showToast('Lote eliminado correctamente', 'success');
      await refreshData();
    } catch (e) {
      showToast(e.message || 'Error al eliminar el lote', 'error');
    }
  }, 'Eliminando...');
}

// ==================== OPCIÓN 15: AJUSTES DE ESTABLECIMIENTO ====================

function loadEstanciaSettings() {
  const defaultSettings = {
    name: 'Estancia Santa María',
    location: 'Ruta Nac. 5 Km 240, 9 de Julio, Buenos Aires',
    renspa: '01.234.0.01234/00',
    cuit: '30-71123456-9',
    owner: 'Juan Gómez'
  };

  try {
    const raw = localStorage.getItem('agrostock_settings');
    state.estanciaSettings = raw ? { ...defaultSettings, ...JSON.parse(raw) } : defaultSettings;
  } catch (e) {
    state.estanciaSettings = defaultSettings;
  }

  applyEstanciaSettingsUI();
}

function applyEstanciaSettingsUI() {
  const s = state.estanciaSettings;
  if (!s) return;

  const hName = document.getElementById('headerEstanciaName');
  if (hName) hName.innerHTML = `<span>${s.name}</span><i data-lucide="edit-3" class="w-3 h-3 text-emerald-400"></i>`;

  const rName = document.querySelector('.printable-receipt h2');
  if (rName) rName.textContent = s.name.toUpperCase();
}

function openSettingsModal() {
  const s = state.estanciaSettings || {};
  document.getElementById('settingEstanciaName').value = s.name || 'Estancia Santa María';
  document.getElementById('settingLocation').value = s.location || '';
  document.getElementById('settingRenspa').value = s.renspa || '';
  document.getElementById('settingCuit').value = s.cuit || '';
  document.getElementById('settingOwner').value = s.owner || '';
  document.getElementById('settingsModal').classList.remove('hidden');
}

function saveEstanciaSettings() {
  const name = document.getElementById('settingEstanciaName').value.trim();
  if (!name) {
    showToast('El nombre del establecimiento no puede estar vacío', 'error');
    return;
  }

  state.estanciaSettings = {
    name: name,
    location: document.getElementById('settingLocation').value.trim(),
    renspa: document.getElementById('settingRenspa').value.trim(),
    cuit: document.getElementById('settingCuit').value.trim(),
    owner: document.getElementById('settingOwner').value.trim()
  };

  localStorage.setItem('agrostock_settings', JSON.stringify(state.estanciaSettings));
  applyEstanciaSettingsUI();
  closeModal('settingsModal');
  showToast('Datos del establecimiento actualizados', 'success');
  lucide.createIcons();
}

// ==================== FUNCIONALIDAD A: MOTOR DE DECISIÓN & INTELIGENCIA ====================

let rawIntelProjections = [];

async function loadDashboardIntelligencePreview() {
  try {
    const res = await fetch('/api/intelligence/slaughter-projections');
    if (!res.ok) return;
    const data = await res.json();
    const readyEl = document.getElementById('dashIntelReady');
    const badgeEl = document.getElementById('dashIntelBadge');
    const descEl = document.getElementById('dashIntelDesc');
    if (readyEl) readyEl.textContent = `${data.total_ready_for_slaughter} listos para venta`;
    if (badgeEl) {
      if (data.total_ready_for_slaughter > 0) {
        badgeEl.textContent = `🎯 ${data.total_ready_for_slaughter} Faena Inmediata`;
        badgeEl.className = 'text-[11px] font-bold bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 px-2 py-0.5 rounded-full';
      } else {
        badgeEl.textContent = `🌱 En Engorde (~${data.average_days_to_finish}d)`;
        badgeEl.className = 'text-[11px] font-bold bg-sky-500/20 text-sky-300 border border-sky-500/30 px-2 py-0.5 rounded-full';
      }
    }
    if (descEl) {
      descEl.textContent = `Demanda de forraje: ${data.herd_daily_intake_tons_dm} ton MS/d • ${data.total_anomalies} desvíos clínicos detectados.`;
    }
  } catch (e) {
    console.error('Error al cargar preview IA:', e);
  }
}

async function loadDashboardEconomicsPreview() {
  try {
    const res = await fetch('/api/economics/summary');
    if (!res.ok) return;
    const data = await res.json();
    const valEl = document.getElementById('dashEconValuation');
    const marginEl = document.getElementById('dashEconMargin');
    const costKgEl = document.getElementById('dashEconCostKg');
    if (valEl) valEl.textContent = `$${data.total_livestock_valuation.toLocaleString()}`;
    if (marginEl) marginEl.textContent = `(${data.projected_gross_margin_pct}% margen est.)`;
    if (costKgEl) costKgEl.textContent = `$${data.cost_per_kg_produced.toLocaleString()}/kg costo prod.`;
  } catch (e) {
    console.error('Error al cargar preview finanzas:', e);
  }
}

async function loadIntelligenceData() {
  try {
    const [projRes, rotRes] = await Promise.all([
      fetch('/api/intelligence/slaughter-projections'),
      fetch('/api/intelligence/rotation-advice')
    ]);

    if (projRes.ok) {
      const pData = await projRes.json();
      rawIntelProjections = pData.projections || [];

      // KPIs
      const readyEl = document.getElementById('intelReadyCount');
      const fatEl = document.getElementById('intelFatteningCount');
      const daysEl = document.getElementById('intelAvgDaysFinish');
      const forageEl = document.getElementById('intelForageDemand');
      const anomEl = document.getElementById('intelAnomaliesCount');

      if (readyEl) readyEl.textContent = pData.total_ready_for_slaughter;
      if (fatEl) fatEl.textContent = pData.total_in_fattening;
      if (daysEl) daysEl.textContent = `~${pData.average_days_to_finish} días prom. a faena`;
      if (forageEl) forageEl.textContent = pData.herd_daily_intake_tons_dm;
      if (anomEl) anomEl.textContent = pData.total_anomalies;

      // Anomalías Clínicas
      const anomBox = document.getElementById('intelAnomaliesContainer');
      const anomList = document.getElementById('intelAnomaliesList');
      if (anomBox && anomList) {
        if (pData.anomalies && pData.anomalies.length > 0) {
          anomBox.classList.remove('hidden');
          anomList.innerHTML = pData.anomalies.map(a => `
            <div class="p-3.5 rounded-xl border border-rose-500/40 bg-rose-500/10 dark:bg-rose-950/40 flex items-start space-x-3">
              <div class="p-2 bg-rose-500 text-white rounded-lg flex-shrink-0">
                <i data-lucide="alert-triangle" class="w-4 h-4"></i>
              </div>
              <div class="flex-1">
                <div class="flex items-center justify-between">
                  <h4 class="text-xs font-black text-rose-900 dark:text-rose-200">Caravana ${a.tag_number} (${a.name})</h4>
                  <span class="text-[10px] font-bold uppercase tracking-wider bg-rose-500/20 text-rose-700 dark:text-rose-300 px-2 py-0.5 rounded">${a.type}</span>
                </div>
                <p class="text-xs text-rose-800 dark:text-rose-300 mt-1">${a.detail}</p>
                <div class="mt-2 text-[11px] font-bold text-rose-900 dark:text-rose-200 bg-white/60 dark:bg-slate-900/60 p-2 rounded-lg border border-rose-500/20">
                  🩺 Acción sugerida: ${a.action_required}
                </div>
              </div>
            </div>
          `).join('');
        } else {
          anomBox.classList.add('hidden');
        }
      }

      renderIntelAnimalsTable(rawIntelProjections);
    }

    if (rotRes.ok) {
      const rData = await rotRes.json();
      const rotList = document.getElementById('intelRotationList');
      if (rotList) {
        const recs = rData.rotation_recommendations || [];
        if (recs.length === 0) {
          rotList.innerHTML = `
            <div class="p-4 bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 rounded-xl text-center">
              <span class="text-sm font-bold text-emerald-800 dark:text-emerald-300">🌿 Régimen forrajero equilibrado</span>
              <p class="text-xs text-emerald-700 dark:text-emerald-400 mt-1">Todos los potreros se encuentran dentro de los tiempos sustentables de pastoreo. No se requieren traslados urgentes.</p>
            </div>
          `;
        } else {
          rotList.innerHTML = recs.map(r => `
            <div class="p-4 rounded-xl border ${r.priority === 'alta' ? 'border-rose-400 bg-rose-50/50 dark:bg-rose-950/20 dark:border-rose-800' : 'border-amber-400 bg-amber-50/50 dark:bg-amber-950/20 dark:border-amber-800'} flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div class="space-y-1.5 flex-1">
                <div class="flex items-center space-x-2">
                  <span class="text-[10px] uppercase font-black px-2 py-0.5 rounded-full ${r.priority === 'alta' ? 'bg-rose-500 text-white' : 'bg-amber-500 text-white'}">
                    ${r.priority === 'alta' ? '🔴 Rotación Crítica' : '🟡 Planificar'}
                  </span>
                  <span class="text-xs font-bold text-slate-700 dark:text-slate-300">Lote: ${r.batch_name} (${r.head_count} cab)</span>
                </div>
                <h4 class="text-sm font-black text-slate-900 dark:text-white">${r.action_text}</h4>
                <p class="text-xs text-slate-600 dark:text-slate-400 leading-relaxed">${r.technical_justification}</p>
                <div class="flex flex-wrap items-center gap-2 pt-1 text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                  <span class="bg-white dark:bg-slate-800 px-2 py-0.5 rounded border border-slate-200 dark:border-slate-700">Origen: ${r.origin_paddock} (${r.origin_grazing_days}d pastoreo)</span>
                  <span class="bg-white dark:bg-slate-800 px-2 py-0.5 rounded border border-slate-200 dark:border-slate-700">Destino: ${r.destination_paddock} (${r.destination_rest_days || 0}d descanso)</span>
                </div>
              </div>
              <button onclick="switchTab('hacienda'); openBatchMoveModalByName('${r.batch_name}', '${r.destination_paddock}')" class="px-3.5 py-2 bg-slate-900 hover:bg-slate-800 dark:bg-indigo-600 dark:hover:bg-indigo-500 text-white font-bold text-xs rounded-xl transition flex items-center justify-center space-x-1.5 whitespace-nowrap shadow-sm">
                <i data-lucide="arrow-right-left" class="w-3.5 h-3.5"></i>
                <span>Mover Hacienda</span>
              </button>
            </div>
          `).join('');
        }
      }
    }

    if (window.lucide) window.lucide.createIcons();
  } catch (err) {
    console.error('Error al cargar datos de IA:', err);
    showToast('Error al procesar algoritmos de IA', 'error');
  }
}

function renderIntelAnimalsTable(list) {
  const tbody = document.getElementById('intelAnimalsTableBody');
  if (!tbody) return;

  if (!list || list.length === 0) {
    tbody.innerHTML = '<tr><td colspan="9" class="p-4 text-center text-slate-400">No se encontraron animales registrados</td></tr>';
    return;
  }

  tbody.innerHTML = list.map(a => {
    let badgeClass = 'bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border border-sky-300 dark:border-sky-800';
    if (a.status_code === 'listo_para_faena') {
      badgeClass = 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-300 dark:border-emerald-800';
    } else if (a.status_code === 'alerta_perdida_peso') {
      badgeClass = 'bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-300 dark:border-rose-800';
    } else if (a.status_code === 'estancado') {
      badgeClass = 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-300 dark:border-amber-800';
    }

    const gdpText = a.gdp_kg_day != null ? `${a.gdp_kg_day > 0 ? '+' : ''}${a.gdp_kg_day.toFixed(2)} kg/d` : 'Sin datos';

    return `
      <tr class="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
        <td class="py-3 px-4 font-bold text-slate-900 dark:text-white">
          <div class="flex items-center space-x-1.5">
            <span class="font-mono">${a.tag_number}</span>
          </div>
          <span class="text-[11px] text-slate-400 font-normal block">${a.name || a.breed || ''}</span>
        </td>
        <td class="py-3 px-3">
          <span class="font-semibold block">${a.batch_name || 'Sin lote'}</span>
          <span class="text-[11px] text-slate-400">${a.paddock_name || 'Sin potrero'}</span>
        </td>
        <td class="py-3 px-3 font-bold text-slate-900 dark:text-white">${a.weight_kg} kg</td>
        <td class="py-3 px-3 text-slate-500">${a.target_weight_kg} kg</td>
        <td class="py-3 px-3 font-mono font-bold ${a.gdp_kg_day < 0 ? 'text-rose-600' : 'text-slate-700 dark:text-slate-300'}">${gdpText}</td>
        <td class="py-3 px-3 font-bold">${a.days_to_slaughter <= 0 ? '🎯 0 días' : `${a.days_to_slaughter} días`}</td>
        <td class="py-3 px-3 font-mono text-slate-500">${a.projected_slaughter_date}</td>
        <td class="py-3 px-3 text-slate-500">${a.daily_intake_kg_dm} kg MS/d</td>
        <td class="py-3 px-4 text-right">
          <span class="text-[10px] font-bold px-2 py-0.5 rounded-full uppercase tracking-wider inline-block ${badgeClass}">
            ${a.status_badge}
          </span>
        </td>
      </tr>
    `;
  }).join('');
}

function filterIntelAnimals() {
  const query = (document.getElementById('intelAnimalSearch')?.value || '').toLowerCase().trim();
  if (!query) {
    renderIntelAnimalsTable(rawIntelProjections);
    return;
  }
  const filtered = rawIntelProjections.filter(a =>
    (a.tag_number && a.tag_number.toLowerCase().includes(query)) ||
    (a.name && a.name.toLowerCase().includes(query)) ||
    (a.batch_name && a.batch_name.toLowerCase().includes(query)) ||
    (a.paddock_name && a.paddock_name.toLowerCase().includes(query))
  );
  renderIntelAnimalsTable(filtered);
}

// ==================== FUNCIONALIDAD C: FINANZAS & MARGEN BRUTO ====================

async function loadEconomicsData() {
  try {
    const [summaryRes, pricesRes, batchesRes] = await Promise.all([
      fetch('/api/economics/summary'),
      fetch('/api/economics/market-prices'),
      fetch('/api/economics/batch-margins')
    ]);

    if (summaryRes.ok) {
      const s = await summaryRes.json();
      document.getElementById('econTotalValuation').textContent = `$${s.total_livestock_valuation.toLocaleString()}`;
      document.getElementById('econTotalWeight').textContent = `${s.total_weight_kg.toLocaleString()} kg en pie (${s.total_heads} cab)`;
      document.getElementById('econAvgPriceKg').textContent = `$${s.weighted_avg_price_per_kg.toLocaleString()}`;
      document.getElementById('econValuePerHead').textContent = `$${s.avg_value_per_head.toLocaleString()}`;
      document.getElementById('econGrossMargin').textContent = `$${s.projected_gross_margin.toLocaleString()}`;
      document.getElementById('econGrossMarginPct').textContent = `${s.projected_gross_margin_pct}% s/ventas`;
      document.getElementById('econCostPerKg').textContent = `$${s.cost_per_kg_produced.toLocaleString()}`;
    }

    if (pricesRes.ok) {
      const prices = await pricesRes.json();
      const listEl = document.getElementById('econMarketPricesList');
      if (listEl) {
        listEl.innerHTML = prices.map(p => `
          <div class="flex items-center justify-between p-2.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50">
            <div>
              <span class="text-xs font-bold text-slate-800 dark:text-slate-200 block">${p.category_name}</span>
              <span class="text-[10px] text-slate-400">Actualizado: ${(p.updated_at || '').substring(0, 10)}</span>
            </div>
            <div class="flex items-center space-x-1.5">
              <span class="text-xs font-semibold text-slate-400">$</span>
              <input type="number" step="10" id="inputPrice_${p.category_name}" value="${p.price_per_kg}" class="w-20 text-xs font-bold font-mono py-1 px-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-1 focus:ring-emerald-500 text-right">
              <button onclick="saveMarketPrice('${p.category_name}')" class="px-2 py-1 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-[10px] font-bold transition shadow-xs">
                Guardar
              </button>
            </div>
          </div>
        `).join('');
      }
    }

    if (batchesRes.ok) {
      const batches = await batchesRes.json();
      const tbody = document.getElementById('econBatchTableBody');
      if (tbody) {
        tbody.innerHTML = batches.map(b => `
          <tr class="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
            <td class="py-3 px-4 font-bold text-slate-900 dark:text-white">
              ${b.batch_name}
              <span class="text-[11px] text-slate-400 font-normal block">${b.paddock_name}</span>
            </td>
            <td class="py-3 px-3 text-slate-600 dark:text-slate-300 font-medium">${b.category_name}</td>
            <td class="py-3 px-3 font-bold">${b.head_count} cab</td>
            <td class="py-3 px-3 font-bold text-emerald-600 dark:text-emerald-400">$${b.valuation.toLocaleString()}</td>
            <td class="py-3 px-3 font-mono text-slate-500">$${b.health_expenses.toLocaleString()}</td>
            <td class="py-3 px-4 text-right">
              <span class="font-bold text-slate-900 dark:text-white block">$${b.estimated_margin.toLocaleString()}</span>
              <span class="text-[11px] text-emerald-600 dark:text-emerald-400 font-semibold">$${b.margin_per_head.toLocaleString()} /cab</span>
            </td>
          </tr>
        `).join('');
      }
    }

    if (window.lucide) window.lucide.createIcons();
  } catch (err) {
    console.error('Error al cargar datos económicos:', err);
    showToast('Error al cargar datos financieros', 'error');
  }
}

async function saveMarketPrice(categoryName) {
  const input = document.getElementById(`inputPrice_${categoryName}`);
  if (!input) return;
  const price = parseFloat(input.value);
  if (isNaN(price) || price <= 0) {
    showToast('El precio debe ser un número mayor a cero', 'error');
    return;
  }

  try {
    const res = await fetch(`/api/economics/market-prices/${encodeURIComponent(categoryName)}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ price_per_kg: price })
    });
    if (!res.ok) throw new Error();
    showToast(`Precio de ${categoryName} actualizado a $${price}/kg`, 'success');
    loadEconomicsData();
    loadDashboardEconomicsPreview();
  } catch (e) {
    showToast('Error al actualizar el precio de mercado', 'error');
  }
}

function openBatchMoveModalByName(batchName, destinationPaddockName) {
  const batch = (state.batches || []).find(b => b.name === batchName);
  if (batch) {
    openBatchMoveModal(batch.id);
  } else {
    showToast(`Seleccione el lote ${batchName} en la lista`, 'info');
  }
}


// ==========================================================================
// AGROSTOCK DESIGN SYSTEM v3.0 - LOGICA INDUSTRIAL AGTECH & MODOS DE CAMPO
// ==========================================================================

// 1. MOTOR HÁPTICO INDUSTRIAL (VIBRACIÓN EN CAMPO)
function hapticFeedback(type = 'light') {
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
  } catch (e) {}
}

// 2. MODO ALTO CONTRASTE SOLAR (PLENO SOL DE MEDIODÍA)
function toggleSolarMode() {
  const isSolar = document.documentElement.classList.toggle('solar-mode');
  localStorage.setItem('agrostock_solar_mode', isSolar ? 'true' : 'false');
  hapticFeedback('success');
  const btn = document.getElementById('solarToggleBtn');
  if (btn) {
    btn.classList.toggle('bg-amber-400', isSolar);
    btn.classList.toggle('text-black', isSolar);
  }
  showToast(isSolar ? '☀️ Modo Alto Contraste Solar activado' : '🌙 Modo Solar desactivado', 'info');
}

function initSolarMode() {
  if (localStorage.getItem('agrostock_solar_mode') === 'true') {
    document.documentElement.classList.add('solar-mode');
    const btn = document.getElementById('solarToggleBtn');
    if (btn) {
      btn.classList.add('bg-amber-400', 'text-black');
    }
  }
}

// 3. ANIMADOR DE CONTADORES NUMÉRICOS (COUNT-UP ANIMATION FINTECH)
function animateCountUp(el, endVal, duration = 750, decimals = 0, suffix = '') {
  if (!el) return;
  const target = parseFloat(endVal) || 0;
  const current = parseFloat(el.getAttribute('data-count-val') || '0');
  const startTimestamp = performance.now();

  function step(timestamp) {
    const progress = Math.min((timestamp - startTimestamp) / duration, 1);
    const easeOut = 1 - Math.pow(1 - progress, 3);
    const val = current + (target - current) * easeOut;
    el.textContent = (decimals > 0 ? val.toFixed(decimals) : Math.round(val).toLocaleString()) + suffix;
    if (progress < 1) {
      requestAnimationFrame(step);
    } else {
      el.setAttribute('data-count-val', target);
    }
  }
  requestAnimationFrame(step);
}

// 4. CONTROLADOR DE ROLES RBAC & MULTI-TENANCY VISUAL
let activeTenantId = localStorage.getItem('agrostock_active_tenant') || '00000000-0000-0000-0000-000000000001';

function toggleRoleDropdown() {
  const menu = document.getElementById('roleDropdownMenu');
  if (menu) menu.classList.toggle('hidden');
}

function closeRoleDropdown() {
  const menu = document.getElementById('roleDropdownMenu');
  if (menu) menu.classList.add('hidden');
}

function toggleTenantDropdown() {
  const menu = document.getElementById('tenantDropdownMenu');
  if (menu) menu.classList.toggle('hidden');
}

function selectTenant(tenantId, tenantName) {
  activeTenantId = tenantId;
  localStorage.setItem('agrostock_active_tenant', tenantId);
  const nameEl = document.getElementById('navTenantName');
  if (nameEl) nameEl.textContent = tenantName;
  const menu = document.getElementById('tenantDropdownMenu');
  if (menu) menu.classList.add('hidden');
  hapticFeedback('success');
  showToast(`Establecimiento activo: ${tenantName}`, 'success');
  refreshData();
}

function switchActiveRole(newRole) {
  activeUserRole = newRole;
  localStorage.setItem('agrostock_active_role', newRole);
  updateRoleBadgeUI();
  applyRBACPermissions(newRole);
  closeRoleDropdown();
  hapticFeedback('success');
  showToast(`Rol cambiado a ${newRole} (Simulación)`, 'info');
}

function updateRoleBadgeUI() {
  const pill = document.getElementById('roleSwitcherPill');
  const icon = document.getElementById('roleBadgeIcon');
  const text = document.getElementById('roleBadgeText');
  if (!pill || !icon || !text) return;

  pill.className = 'px-2.5 py-1.5 rounded-xl text-xs font-extrabold flex items-center gap-1.5 transition active:scale-95 shadow-xs ';

  switch (activeUserRole) {
    case 'OWNER':
      pill.className += 'badge-role-owner';
      icon.textContent = '👑';
      text.textContent = 'OWNER';
      break;
    case 'VET':
      pill.className += 'badge-role-vet';
      icon.textContent = '🩺';
      text.textContent = 'VET';
      break;
    case 'FOREMAN':
      pill.className += 'badge-role-foreman';
      icon.textContent = '🤠';
      text.textContent = 'FOREMAN';
      break;
    case 'VIEWER':
      pill.className += 'badge-role-viewer';
      icon.textContent = '📊';
      text.textContent = 'VIEWER';
      break;
  }
}

function applyRBACPermissions(role) {
  const currentRole = role || activeUserRole || 'OWNER';
  const allowedTabs = ROLE_TABS[currentRole] || ROLE_TABS.OWNER;

  // 1. Visibilidad granular de botones de pestañas (Sidebar Desktop, Mobile Drawer y Bottom Bar)
  document.querySelectorAll('[data-tab]').forEach(btn => {
    const tabName = btn.getAttribute('data-tab');
    const isAllowed = allowedTabs.includes(tabName);
    btn.classList.toggle('hidden', !isAllowed);
  });

  // 2. Ocultar encabezados y grupos del sidebar si todas las pestañas de esa sección quedan invisibles
  document.querySelectorAll('.sidebar-nav-group').forEach(group => {
    const tabsInGroup = group.querySelectorAll('[data-tab]');
    const hasVisibleTab = Array.from(tabsInGroup).some(btn => !btn.classList.contains('hidden'));
    group.classList.toggle('hidden', !hasVisibleTab);
  });

  // 3. Redirección automática si la pestaña activa no está permitida para el nuevo rol
  const currentActiveTab = getCurrentTab();
  if (!allowedTabs.includes(currentActiveTab)) {
    const fallbackTab = allowedTabs[0] || 'dashboard';
    switchTab(fallbackTab);
  }

  // 4. Banner para rol VIEWER
  const viewerBanner = document.getElementById('viewerReadOnlyBanner');
  if (viewerBanner) {
    viewerBanner.classList.toggle('hidden', currentRole !== 'VIEWER');
  }

  // 5. Control granular de botones según rol (deshabilitar botones de escritura en VIEWER)
  const isViewer = currentRole === 'VIEWER';
  document.querySelectorAll('.btn-write-action').forEach(btn => {
    btn.disabled = isViewer;
    btn.classList.toggle('opacity-50', isViewer);
    btn.classList.toggle('cursor-not-allowed', isViewer);
  });
}

function initRBACUI() {
  updateRoleBadgeUI();
  applyRBACPermissions(activeUserRole);
  document.addEventListener('click', (e) => {
    const rolePill = document.getElementById('roleSwitcherPill');
    const roleMenu = document.getElementById('roleDropdownMenu');
    if (rolePill && roleMenu && !rolePill.contains(e.target) && !roleMenu.contains(e.target)) {
      roleMenu.classList.add('hidden');
    }
    const tenantBtn = document.getElementById('tenantDropdownBtn');
    const tenantMenu = document.getElementById('tenantDropdownMenu');
    if (tenantBtn && tenantMenu && !tenantBtn.contains(e.target) && !tenantMenu.contains(e.target)) {
      tenantMenu.classList.add('hidden');
    }
  });
}

// 5. CROQUIS 2D: DRAG & DROP Y MAPA DE CALOR (HEATMAP)
state.showHeatmap = false;
let draggedPaddockInfo = null;

function togglePaddockHeatmap() {
  state.showHeatmap = !state.showHeatmap;
  const btn = document.getElementById('btnHeatmapToggle');
  if (btn) {
    btn.classList.toggle('bg-amber-500', state.showHeatmap);
    btn.classList.toggle('text-white', state.showHeatmap);
  }
  hapticFeedback('light');
  if (state.summary && state.summary.paddocks) {
    renderPaddockCroquis(state.summary.paddocks);
  }
}

function getPaddockHeatmapClass(rate) {
  if (rate >= 1.25) return 'heatmap-critical';
  if (rate >= 0.8) return 'heatmap-warning';
  if (rate >= 0.4) return 'heatmap-optimal';
  return 'heatmap-low';
}

function handlePaddockDragStart(e, paddockId, paddockName, batchName, heads) {
  draggedPaddockInfo = { id: paddockId, name: paddockName, batchName, heads };
  e.dataTransfer.setData('text/plain', paddockId);
  e.dataTransfer.effectAllowed = 'move';
  hapticFeedback('light');
}

function handlePaddockDragOver(e) {
  e.preventDefault();
  e.dataTransfer.dropEffect = 'move';
  const target = e.currentTarget;
  if (!target.classList.contains('drag-over')) {
    target.classList.add('drag-over');
  }
}

function handlePaddockDragLeave(e) {
  e.currentTarget.classList.remove('drag-over');
}

function handlePaddockDrop(e, destPaddockId, destPaddockName) {
  e.preventDefault();
  e.currentTarget.classList.remove('drag-over');
  if (!draggedPaddockInfo || draggedPaddockInfo.id === destPaddockId) return;

  hapticFeedback('success');
  openQuickPaddockTransferModal(draggedPaddockInfo, destPaddockId, destPaddockName);
}

let pendingTransfer = null;

function openQuickPaddockTransferModal(originInfo, destId, destName) {
  pendingTransfer = { originId: originInfo.id, destId, heads: originInfo.heads };
  document.getElementById('transferOriginName').textContent = originInfo.name;
  document.getElementById('transferDestName').textContent = destName;
  document.getElementById('transferHeadsCount').textContent = `${originInfo.heads} cabezas (${originInfo.batchName})`;
  document.getElementById('quickTransferDesc').textContent = `¿Confirmar rotación de ${originInfo.heads} cabezas?`;
  document.getElementById('quickTransferModal').classList.remove('hidden');
}

function closeQuickTransferModal() {
  document.getElementById('quickTransferModal').classList.add('hidden');
  pendingTransfer = null;
}

async function confirmQuickTransfer() {
  if (!pendingTransfer) return;
  try {
    const res = await fetch('/api/batches/move', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        destination_paddock_id: pendingTransfer.destId,
        quantity: pendingTransfer.heads
      })
    });
    if (!res.ok) throw new Error();
    hapticFeedback('success');
    showToast('Hacienda mudada de potrero exitosamente', 'success');
    closeQuickTransferModal();
    refreshData();
  } catch (err) {
    showToast('Error al trasladar hacienda', 'error');
  }
}

// 6. TECLADO NUMÉRICO TÁCTIL (NUMPAD MANGA DE PESADA RÁPIDA)
let numpadCurrentVal = '0';
let activeWeighAnimalId = null;

function openQuickWeighNumpad(animalId, tagNumber, currentWeight = 380) {
  activeWeighAnimalId = animalId;
  numpadCurrentVal = currentWeight ? String(currentWeight) : '0';
  document.getElementById('numpadDisplayValue').textContent = numpadCurrentVal;
  document.getElementById('numpadAnimalTag').textContent = tagNumber ? `Caravana: ${tagNumber}` : 'Pesaje Rápido en Manga';
  document.getElementById('quickWeighNumpadModal').classList.remove('hidden');
  hapticFeedback('light');
}

function closeQuickWeighNumpad() {
  document.getElementById('quickWeighNumpadModal').classList.add('hidden');
  activeWeighAnimalId = null;
}

function numpadPress(val) {
  hapticFeedback('light');
  if (numpadCurrentVal === '0' && val !== '.5') {
    numpadCurrentVal = val;
  } else if (val === '.5') {
    if (!numpadCurrentVal.includes('.')) {
      numpadCurrentVal += '.5';
    }
  } else {
    if (numpadCurrentVal.length < 5) {
      numpadCurrentVal += val;
    }
  }
  document.getElementById('numpadDisplayValue').textContent = numpadCurrentVal;
}

function numpadBackspace() {
  hapticFeedback('light');
  if (numpadCurrentVal.length > 1) {
    numpadCurrentVal = numpadCurrentVal.slice(0, -1);
    if (numpadCurrentVal.endsWith('.')) {
      numpadCurrentVal = numpadCurrentVal.slice(0, -1);
    }
  } else {
    numpadCurrentVal = '0';
  }
  document.getElementById('numpadDisplayValue').textContent = numpadCurrentVal;
}

async function confirmNumpadWeigh() {
  const weight = parseFloat(numpadCurrentVal);
  if (isNaN(weight) || weight <= 0) {
    showToast('Ingrese un peso válido', 'error');
    return;
  }

  hapticFeedback('success');
  if (soundEngine) soundEngine.playPositiveChime();

  if (activeWeighAnimalId) {
    try {
      const res = await fetch(`/api/animals/${activeWeighAnimalId}/weigh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ weight_kg: weight, operator_name: 'Manga Táctil' })
      });
      if (!res.ok) throw new Error();
      showToast(`Pesaje de ${weight} kg registrado`, 'success');
      closeQuickWeighNumpad();
      refreshData();
    } catch (e) {
      showToast('Error al registrar pesada', 'error');
    }
  } else {
    showToast(`Pesada de ${weight} kg registrada en lote`, 'success');
    closeQuickWeighNumpad();
  }
}

// 7. INICIALIZADOR DE MODOS EN DOMContentLoaded
document.addEventListener('DOMContentLoaded', () => {
  initSolarMode();
  initRBACUI();
});

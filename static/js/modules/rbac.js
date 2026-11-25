// AgroStock Ganadero - Control de Accesos Basado en Roles (RBAC) y Multi-Tenant
import { showToast, hapticFeedback } from '../utils/helpers.js';

export const ROLE_TABS = {
  OWNER: [
    'dashboard', 'inteligencia', 'finanzas', 'graficos',
    'manga', 'croquis', 'hacienda', 'cria', 'caravanas',
    'sanidad', 'plan_sanitario', 'tratamientos', 'farmacia', 'guias', 'historial'
  ],
  VET: [
    'dashboard', 'sanidad', 'plan_sanitario', 'tratamientos', 'farmacia', 'hacienda', 'cria', 'guias', 'historial'
  ],
  FOREMAN: [
    'dashboard', 'manga', 'croquis', 'hacienda', 'cria', 'caravanas', 'guias', 'historial'
  ],
  VIEWER: [
    'dashboard', 'graficos', 'hacienda', 'cria', 'caravanas', 'historial'
  ]
};

export let activeUserRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
export let activeTenantId = localStorage.getItem('agrostock_active_tenant') || '00000000-0000-0000-0000-000000000001';

export function getActiveRole() {
  return activeUserRole;
}

export function isViewerRole() {
  return activeUserRole === 'VIEWER';
}

export function canManageLivestock() {
  return activeUserRole === 'OWNER' || activeUserRole === 'FOREMAN';
}

export function toggleRoleDropdown() {
  const menu = document.getElementById('roleDropdownMenu');
  if (menu) menu.classList.toggle('hidden');
}

export function closeRoleDropdown() {
  const menu = document.getElementById('roleDropdownMenu');
  if (menu) menu.classList.add('hidden');
}

export function toggleTenantDropdown() {
  const menu = document.getElementById('tenantDropdownMenu');
  if (menu) menu.classList.toggle('hidden');
}

export function selectTenant(tenantId, tenantName, refreshCallback) {
  activeTenantId = tenantId;
  localStorage.setItem('agrostock_active_tenant', tenantId);
  const nameEl = document.getElementById('navTenantName');
  if (nameEl) nameEl.textContent = tenantName;
  const menu = document.getElementById('tenantDropdownMenu');
  if (menu) menu.classList.add('hidden');
  hapticFeedback('success');
  showToast(`Establecimiento activo: ${tenantName}`, 'success');
  if (typeof refreshCallback === 'function') {
    refreshCallback();
  }
}

export function switchActiveRole(newRole, switchTabCallback) {
  activeUserRole = newRole;
  localStorage.setItem('agrostock_active_role', newRole);
  updateRoleBadgeUI();
  applyRBACPermissions(newRole, switchTabCallback);
  closeRoleDropdown();
  hapticFeedback('success');
  showToast(`Rol cambiado a ${newRole} (Simulación)`, 'info');
  window.dispatchEvent(new CustomEvent('roleChanged', { detail: { role: newRole } }));
}

export function updateRoleBadgeUI() {
  const pill = document.getElementById('roleSwitcherPill');
  const icon = document.getElementById('roleBadgeIcon');
  const text = document.getElementById('roleBadgeText');
  if (!pill || !icon || !text) return;

  pill.className = 'px-2.5 py-1.5 rounded-xl text-xs font-extrabold flex items-center gap-1.5 transition active:scale-95 shadow-xs ';

  switch (activeUserRole) {
    case 'OWNER':
      pill.className += 'badge-role-owner';
      icon.innerHTML = '<i data-lucide="crown" class="w-3.5 h-3.5 text-amber-500"></i>'; if (window.lucide) lucide.createIcons();
      text.textContent = 'OWNER';
      break;
    case 'VET':
      pill.className += 'badge-role-vet';
      icon.innerHTML = '<i data-lucide="stethoscope" class="w-3.5 h-3.5 text-emerald-500"></i>'; if (window.lucide) lucide.createIcons();
      text.textContent = 'VET';
      break;
    case 'FOREMAN':
      pill.className += 'badge-role-foreman';
      icon.innerHTML = '<i data-lucide="compass" class="w-3.5 h-3.5 text-amber-500"></i>'; if (window.lucide) lucide.createIcons();
      text.textContent = 'FOREMAN';
      break;
    case 'VIEWER':
      pill.className += 'badge-role-viewer';
      icon.innerHTML = '<i data-lucide="bar-chart-2" class="w-3.5 h-3.5 text-purple-500"></i>'; if (window.lucide) lucide.createIcons();
      text.textContent = 'VIEWER';
      break;
  }
}

export function applyRBACPermissions(role, switchTabCallback) {
  const currentRole = role || activeUserRole || 'OWNER';
  const allowedTabs = ROLE_TABS[currentRole] || ROLE_TABS.OWNER;

  // 1. Visibilidad granular de botones de pestañas (Sidebar Desktop, Mobile Drawer, Bottom Bar y Modo Campo)
  document.querySelectorAll('[data-tab]').forEach(btn => {
    const groupAttr = btn.getAttribute('data-tab-group');
    let isAllowed;
    if (groupAttr) {
      const groupTabs = groupAttr.split(',').map(t => t.trim());
      isAllowed = groupTabs.some(t => allowedTabs.includes(t));
    } else {
      const tabName = btn.getAttribute('data-tab');
      isAllowed = allowedTabs.includes(tabName);
    }
    btn.classList.toggle('hidden', !isAllowed);
  });

  // 2. Ocultar grupos de navegación si todas sus pestañas quedan ocultas
  document.querySelectorAll('.sidebar-nav-group').forEach(group => {
    const tabsInGroup = group.querySelectorAll('[data-tab]');
    const hasVisibleTab = Array.from(tabsInGroup).some(btn => !btn.classList.contains('hidden'));
    group.classList.toggle('hidden', !hasVisibleTab);
  });

  // 3. Redirección si la vista actual no está permitida
  const activeContent = document.querySelector('.tab-content:not(.hidden)');
  const currentActiveTab = activeContent ? activeContent.id.replace('view-', '') : 'dashboard';
  if (!allowedTabs.includes(currentActiveTab)) {
    const fallbackTab = allowedTabs[0] || 'dashboard';
    if (typeof switchTabCallback === 'function') {
      switchTabCallback(fallbackTab);
    }
  }

  // 4. Banner para rol VIEWER
  const viewerBanner = document.getElementById('viewerReadOnlyBanner');
  if (viewerBanner) {
    viewerBanner.classList.toggle('hidden', currentRole !== 'VIEWER');
  }

  // 5. Ocultar y deshabilitar controles de escritura en rol de solo lectura
  const isViewer = currentRole === 'VIEWER';
  document.querySelectorAll('.btn-write-action, .write-action').forEach(el => {
    el.classList.toggle('hidden', isViewer);
    if (el.tagName === 'BUTTON' || el.tagName === 'INPUT' || el.tagName === 'SELECT') {
      el.disabled = isViewer;
    }
  });

  const bulkBar = document.getElementById('bulkActionsBar');
  if (bulkBar) {
    bulkBar.classList.toggle('hidden', isViewer);
  }
}

export function initRBACUI(switchTabCallback) {
  updateRoleBadgeUI();
  applyRBACPermissions(activeUserRole, switchTabCallback);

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

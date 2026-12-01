// AgroStock Ganadero - Módulo de Autenticación Real, Sesiones JWT y Gestión de Equipo (RBAC)
import { api } from '../api.js';
import { showToast, hapticFeedback, escapeHtml, openModal, closeModal } from '../utils/helpers.js';
import { switchActiveRole, updateRoleBadgeUI, applyRBACPermissions, activeUserRole } from './rbac.js';

export let currentUser = null;

try {
  const cachedUser = localStorage.getItem('agrostock_user');
  if (cachedUser) {
    currentUser = JSON.parse(cachedUser);
  }
} catch (_) {}

/**
 * Inicializa el estado de autenticación al arrancar la app.
 * @param {Function} refreshDataCallback 
 */
let quickLoginEnabled = false;

export async function initAuth(refreshDataCallback) {
  const token = localStorage.getItem('agrostock_token');

  // Consultar configuración cliente (solo muestra Quick Login en modo dev)
  try {
    const res = await fetch('/api/auth/client-config', { headers: { 'Accept': 'application/json' } });
    if (res.ok) {
      const cfg = await res.json();
      quickLoginEnabled = Boolean(cfg && cfg.quickLoginEnabled);
      const qlSection = document.getElementById('quickLoginSection');
      if (qlSection) {
        qlSection.classList.toggle('hidden', !quickLoginEnabled);
      }
    }
  } catch (_) {}

  // Escuchar expiración de token
  window.addEventListener('agrostock:auth_expired', () => {
    showToast('Tu sesión ha expirado por seguridad. Ingresa nuevamente.', 'warning');
    logout(false);
  });

  if (token) {
    try {
      const user = await api.auth.getCurrentUser();
      currentUser = user;
      localStorage.setItem('agrostock_user', JSON.stringify(user));
      localStorage.setItem('agrostock_active_role', user.role);
      updateUserNavbarUI(user);
      switchActiveRole(user.role);
    } catch (err) {
      if (!err.status && currentUser) {
        // Sin señal / modo offline: conservar sesión cacheada para operar en campo
        console.warn('Sin conexión al validar sesión; usando sesión offline cacheada:', err);
        updateUserNavbarUI(currentUser);
        switchActiveRole(currentUser.role);
        return;
      }
      console.warn('Token no válido o expirado:', err);
      // Limpiar y requerir login solo ante rechazo real (401/403) o sin usuario cacheado
      localStorage.removeItem('agrostock_token');
      localStorage.removeItem('agrostock_user');
      openLoginModal();
    }
  } else {
    // Si no hay token, solicitar login
    openLoginModal();
  }
}

/**
 * Actualiza la información del usuario en el navbar superior
 */
export function updateUserNavbarUI(user) {
  const nameEl = document.getElementById('navUserFullName');
  const roleEl = document.getElementById('navUserRoleBadge');
  const emailEl = document.getElementById('navUserEmail');
  const manageTeamBtn = document.getElementById('navManageTeamBtn');

  if (nameEl) nameEl.textContent = user ? user.fullName || user.email : 'Sin Sesión';
  if (emailEl) emailEl.textContent = user ? user.email : '';
  if (roleEl && user) {
    roleEl.textContent = user.role;
    roleEl.className = 'text-[9px] font-black uppercase px-1.5 py-0.5 rounded tracking-wide ';
    if (user.role === 'OWNER') roleEl.className += 'bg-blue-100 text-blue-700 dark:bg-blue-900/60 dark:text-blue-300';
    else if (user.role === 'VET') roleEl.className += 'bg-emerald-100 text-emerald-700 dark:bg-emerald-900/60 dark:text-emerald-300';
    else if (user.role === 'FOREMAN') roleEl.className += 'bg-amber-100 text-amber-700 dark:bg-amber-900/60 dark:text-amber-300';
    else roleEl.className += 'bg-purple-100 text-purple-700 dark:bg-purple-900/60 dark:text-purple-300';
  }

  // El botón de gestión de equipo solo es visible para OWNER
  if (manageTeamBtn) {
    manageTeamBtn.classList.toggle('hidden', !user || user.role !== 'OWNER');
  }
}

/**
 * Realiza el inicio de sesión con email y contraseña
 */
export async function handleLoginSubmit(event, refreshDataCallback) {
  if (event) event.preventDefault();

  const emailInput = document.getElementById('loginEmailInput');
  const passInput = document.getElementById('loginPasswordInput');
  const errorBox = document.getElementById('loginErrorBox');
  const submitBtn = document.getElementById('loginSubmitBtn');

  if (!emailInput || !passInput) return;

  const email = emailInput.value.trim();
  const password = passInput.value;

  if (!email || !password) {
    if (errorBox) {
      errorBox.textContent = 'Por favor completa todos los campos.';
      errorBox.classList.remove('hidden');
    }
    return;
  }

  if (errorBox) errorBox.classList.add('hidden');
  if (submitBtn) {
    submitBtn.disabled = true;
    submitBtn.innerHTML = '<span class="inline-block animate-spin mr-2">⏳</span> Verificando credenciales...';
  }

  try {
    const res = await api.auth.login({ email, password });
    localStorage.setItem('agrostock_token', res.accessToken);
    localStorage.setItem('agrostock_active_role', res.role);

    currentUser = {
      userId: res.userId,
      email: res.email,
      fullName: res.fullName || res.email,
      role: res.role
    };
    localStorage.setItem('agrostock_user', JSON.stringify(currentUser));

    updateUserNavbarUI(currentUser);
    switchActiveRole(res.role);
    closeLoginModal();
    hapticFeedback('success');
    showToast(`Sesión iniciada como ${res.role} (${res.email})`, 'success');

    if (typeof refreshDataCallback === 'function') {
      refreshDataCallback();
    }
  } catch (err) {
    hapticFeedback('error');
    if (errorBox) {
      errorBox.textContent = err.message || 'Error al iniciar sesión. Verifica tus credenciales.';
      errorBox.classList.remove('hidden');
    }
  } finally {
    if (submitBtn) {
      submitBtn.disabled = false;
      submitBtn.innerHTML = 'Iniciar Sesión';
    }
  }
}

/**
 * Acceso rápido para desarrollo / testing con las 4 cuentas precargadas
 */
export function quickLogin(role, refreshDataCallback) {
  if (!quickLoginEnabled) return;
  const credentials = {
    OWNER: { email: 'owner@agrostock.com', pass: 'password123' },
    VET: { email: 'vet@agrostock.com', pass: 'password123' },
    FOREMAN: { email: 'capataz@agrostock.com', pass: 'password123' },
    VIEWER: { email: 'inversor@agrostock.com', pass: 'password123' }
  };

  const cred = credentials[role];
  if (!cred) return;

  const emailInput = document.getElementById('loginEmailInput');
  const passInput = document.getElementById('loginPasswordInput');

  if (emailInput && passInput) {
    emailInput.value = cred.email;
    passInput.value = cred.pass;
    handleLoginSubmit(null, refreshDataCallback);
  }
}

/**
 * Cierre de sesión seguro
 */
export async function logout(notifyServer = true) {
  if (notifyServer) {
    try {
      await api.auth.logout();
    } catch (_) {}
  }

  localStorage.removeItem('agrostock_token');
  localStorage.removeItem('agrostock_user');
  currentUser = null;
  updateUserNavbarUI(null);

  hapticFeedback('light');
  showToast('Has cerrado sesión.', 'info');
  openLoginModal();
}

function setLoginPasswordVisibility(visible) {
  const passInput = document.getElementById('loginPasswordInput');
  const toggleBtn = document.getElementById('toggleLoginPasswordBtn');
  const eyeIcon = document.getElementById('loginPasswordEyeIcon');
  const eyeOffIcon = document.getElementById('loginPasswordEyeOffIcon');

  if (passInput) {
    passInput.type = visible ? 'text' : 'password';
  }
  if (eyeIcon) {
    eyeIcon.classList.toggle('hidden', visible);
  }
  if (eyeOffIcon) {
    eyeOffIcon.classList.toggle('hidden', !visible);
  }
  if (toggleBtn) {
    const label = visible ? 'Ocultar contraseña' : 'Mostrar contraseña';
    toggleBtn.setAttribute('aria-label', label);
    toggleBtn.setAttribute('title', label);
    toggleBtn.setAttribute('aria-pressed', String(visible));
  }
}

export function toggleLoginPasswordVisibility() {
  const passInput = document.getElementById('loginPasswordInput');
  if (!passInput) return;
  setLoginPasswordVisibility(passInput.type === 'password');
}

export function openLoginModal() {
  const modal = document.getElementById('authLoginModal');
  const errorBox = document.getElementById('loginErrorBox');
  if (errorBox) errorBox.classList.add('hidden');
  setLoginPasswordVisibility(false);
  if (modal) modal.classList.remove('hidden');
}

export function closeLoginModal() {
  const modal = document.getElementById('authLoginModal');
  setLoginPasswordVisibility(false);
  if (modal) modal.classList.add('hidden');
}

// ==================== GESTIÓN DE EQUIPO / USUARIOS (OWNER) ====================

export async function openTeamModal() {
  const modal = document.getElementById('teamManagementModal');
  if (!modal) return;

  modal.classList.remove('hidden');
  await loadTeamMembers();
}

export function closeTeamModal() {
  const modal = document.getElementById('teamManagementModal');
  if (modal) modal.classList.add('hidden');
}

export async function loadTeamMembers() {
  const tbody = document.getElementById('teamTableBody');
  if (!tbody) return;

  tbody.innerHTML = `
    <tr>
      <td colspan="5" class="py-6 text-center text-slate-400">
        <span class="inline-block animate-spin mr-2">⏳</span> Cargando miembros del establecimiento...
      </td>
    </tr>
  `;

  try {
    const users = await api.users.list();
    if (!users || users.length === 0) {
      tbody.innerHTML = `
        <tr>
          <td colspan="5" class="py-6 text-center text-slate-400">
            No hay colaboradores registrados aún.
          </td>
        </tr>
      `;
      return;
    }

    tbody.innerHTML = users.map(u => {
      const isSelf = currentUser && (currentUser.userId === u.id || currentUser.email === u.email);
      const roleBadges = {
        OWNER: 'bg-blue-100 text-blue-700 dark:bg-blue-900/40 dark:text-blue-300',
        VET: 'bg-emerald-100 text-emerald-700 dark:bg-emerald-900/40 dark:text-emerald-300',
        FOREMAN: 'bg-amber-100 text-amber-700 dark:bg-amber-900/40 dark:text-amber-300',
        VIEWER: 'bg-purple-100 text-purple-700 dark:bg-purple-900/40 dark:text-purple-300'
      };

      const statusBadge = u.active
        ? '<span class="px-2 py-0.5 text-[11px] font-bold rounded bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300">Activo</span>'
        : '<span class="px-2 py-0.5 text-[11px] font-bold rounded bg-rose-100 text-rose-700 dark:bg-rose-950 dark:text-rose-300">Inactivo</span>';

      return `
        <tr class="border-b border-slate-100 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
          <td class="py-3 px-3">
            <div class="font-bold text-slate-800 dark:text-slate-100">${escapeHtml(u.fullName)}</div>
            <div class="text-xs text-slate-400">${escapeHtml(u.email)}</div>
          </td>
          <td class="py-3 px-3">
            <span class="px-2 py-0.5 rounded text-xs font-black tracking-wider ${roleBadges[u.role] || 'bg-slate-100 text-slate-700'}">
              ${escapeHtml(u.role)}
            </span>
          </td>
          <td class="py-3 px-3">
            ${statusBadge}
          </td>
          <td class="py-3 px-3 text-xs text-slate-400">
            ${escapeHtml(u.createdAt || '-')}
          </td>
          <td class="py-3 px-3 text-right space-x-1">
            ${isSelf ? '<span class="text-xs font-semibold text-slate-400 italic">Tu cuenta</span>' : `
              <button onclick="toggleUserStatus('${escapeHtml(u.id)}')" class="px-2.5 py-1 text-xs font-bold rounded-lg ${u.active ? 'bg-amber-50 text-amber-700 hover:bg-amber-100 dark:bg-amber-950/40 dark:text-amber-300' : 'bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-950/40 dark:text-emerald-300'} transition">
                ${u.active ? 'Suspender' : 'Activar'}
              </button>
              <button onclick="deleteUser('${escapeHtml(u.id)}')" class="px-2.5 py-1 text-xs font-bold rounded-lg bg-rose-50 text-rose-700 hover:bg-rose-100 dark:bg-rose-950/40 dark:text-rose-300 transition">
                Eliminar
              </button>
            `}
          </td>
        </tr>
      `;
    }).join('');

  } catch (err) {
    tbody.innerHTML = `
      <tr>
        <td colspan="5" class="py-6 text-center text-rose-500">
          Error al cargar usuarios: ${escapeHtml(err.message)}
        </td>
      </tr>
    `;
  }
}

export async function handleCreateUserSubmit(event) {
  if (event) event.preventDefault();

  const nameInput = document.getElementById('newUserNameInput');
  const emailInput = document.getElementById('newUserEmailInput');
  const passInput = document.getElementById('newUserPasswordInput');
  const roleSelect = document.getElementById('newUserRoleSelect');
  const errorBox = document.getElementById('newUserErrorBox');
  const submitBtn = document.getElementById('newUserSubmitBtn');

  if (!nameInput || !emailInput || !passInput || !roleSelect) return;

  const fullName = nameInput.value.trim();
  const email = emailInput.value.trim();
  const password = passInput.value;
  const role = roleSelect.value;

  if (!fullName || !email || !password || !role) {
    if (errorBox) {
      errorBox.textContent = 'Por favor completa todos los campos obligatorios.';
      errorBox.classList.remove('hidden');
    }
    return;
  }

  if (password.length < 8) {
    if (errorBox) {
      errorBox.textContent = 'La contraseña debe tener al menos 8 caracteres por seguridad.';
      errorBox.classList.remove('hidden');
    }
    return;
  }

  if (errorBox) errorBox.classList.add('hidden');
  if (submitBtn) {
    submitBtn.disabled = true;
    submitBtn.textContent = 'Guardando...';
  }

  try {
    await api.users.create({ fullName, email, password, role });
    hapticFeedback('success');
    showToast(`Usuario ${fullName} (${role}) creado exitosamente`, 'success');
    
    // Resetear formulario
    nameInput.value = '';
    emailInput.value = '';
    passInput.value = '';

    await loadTeamMembers();
  } catch (err) {
    hapticFeedback('error');
    if (errorBox) {
      errorBox.textContent = err.message || 'Error al crear el colaborador.';
      errorBox.classList.remove('hidden');
    }
  } finally {
    if (submitBtn) {
      submitBtn.disabled = false;
      submitBtn.textContent = 'Crear Colaborador';
    }
  }
}

export async function toggleUserStatus(userId) {
  try {
    await api.users.toggleStatus(userId);
    hapticFeedback('success');
    showToast('Estado de usuario actualizado', 'success');
    await loadTeamMembers();
  } catch (err) {
    hapticFeedback('error');
    showToast(err.message || 'Error al modificar estado', 'error');
  }
}

export async function deleteUser(userId) {
  if (!confirm('¿Estás seguro de que deseas eliminar este colaborador del establecimiento? Esta acción no se puede deshacer.')) {
    return;
  }

  try {
    await api.users.delete(userId);
    hapticFeedback('success');
    showToast('Colaborador eliminado del establecimiento', 'success');
    await loadTeamMembers();
  } catch (err) {
    hapticFeedback('error');
    showToast(err.message || 'Error al eliminar usuario', 'error');
  }
}

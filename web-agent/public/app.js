let cachedReports = [];

document.querySelectorAll('.tab-btn').forEach((btn) => {
  btn.addEventListener('click', () => {
    document.querySelectorAll('.tab-btn').forEach((b) => b.classList.remove('active'));
    document.querySelectorAll('.tab-panel').forEach((p) => p.classList.remove('active'));
    btn.classList.add('active');
    document.getElementById(`tab-${btn.dataset.tab}`).classList.add('active');
    if (btn.dataset.tab === 'profiles') loadProfiles();
  });
});

function verdictPill(verdict) {
  const v = (verdict || '').toUpperCase();
  if (v === 'APROVADO') return `<span class="pill pill-pass">${verdict}</span>`;
  if (v.includes('RESSALVA')) return `<span class="pill pill-warn">${verdict}</span>`;
  return `<span class="pill pill-fail">${verdict || 'PENDENTE'}</span>`;
}

async function loadReports() {
  const res = await fetch('/api/reports');
  cachedReports = await res.json();
  renderKpis(cachedReports);
  renderReportsTable();
}

function renderKpis(reports) {
  const total = reports.length;
  const approved = reports.filter((r) => r.verdict === 'APROVADO').length;
  const rejected = reports.filter((r) => r.verdict === 'REPROVADO').length;
  const avgSec = total ? Math.round(reports.reduce((s, r) => s + (r.securityScore || 0), 0) / total) : 0;

  document.getElementById('kpi-grid').innerHTML = `
    <div class="kpi-card"><div class="kpi-label">Total de Laudos</div><div class="kpi-value" style="color:var(--cyan)">${total}</div></div>
    <div class="kpi-card"><div class="kpi-label">Aprovados</div><div class="kpi-value" style="color:var(--green)">${approved}</div></div>
    <div class="kpi-card"><div class="kpi-label">Reprovados</div><div class="kpi-value" style="color:var(--red)">${rejected}</div></div>
    <div class="kpi-card"><div class="kpi-label">Score Médio InfoSec</div><div class="kpi-value" style="color:var(--amber)">${avgSec}/100</div></div>
  `;
}

function renderReportsTable() {
  const q = document.getElementById('search-input').value.toLowerCase();
  const profileFilter = document.getElementById('profile-filter').value;

  const filtered = cachedReports.filter((r) => {
    const matchProfile = !profileFilter || r.profile === profileFilter;
    const text = `${r.reportId} ${r.device?.manufacturer} ${r.device?.model} ${r.device?.imei || ''} ${r.operatorName}`.toLowerCase();
    return matchProfile && text.includes(q);
  });

  const tbody = document.getElementById('reports-tbody');
  if (!filtered.length) {
    tbody.innerHTML = '<tr><td colspan="8" class="muted">Nenhum laudo encontrado.</td></tr>';
    return;
  }

  tbody.innerHTML = filtered.map((r) => `
    <tr>
      <td><strong>${r.reportId}</strong></td>
      <td>${r.device?.manufacturer || ''} ${r.device?.model || ''}<br><span class="muted">${r.device?.imei || 'IMEI N/D'}</span></td>
      <td>${r.profileTitle || r.profile}</td>
      <td><strong>${r.overallScore}/100</strong></td>
      <td>${r.securityScore}/100</td>
      <td>${r.cosmeticGrade || 'N/A'}</td>
      <td>${verdictPill(r.verdict)}</td>
      <td>
        <button class="btn-secondary btn-sm" onclick="openReport('${r.reportId}')">Detalhes</button>
        <button class="btn-danger btn-sm" onclick="removeReport('${r.reportId}')">Excluir</button>
      </td>
    </tr>
  `).join('');
}

window.openReport = function (reportId) {
  const r = cachedReports.find((item) => item.reportId === reportId);
  if (!r) return;
  document.getElementById('modal-title').textContent = `Laudo ${r.reportId} — ${r.device?.model || ''}`;

  const blockersHtml = r.blockers?.length
    ? `<div class="status-banner" style="border-color:var(--red);color:var(--red)"><strong>Bloqueadores Críticos:</strong><ul>${r.blockers.map((b) => `<li>${b}</li>`).join('')}</ul></div>`
    : '';

  const benchHtml = r.benchmarks?.completed
    ? `<div class="detail-grid">
        <div class="detail-item"><strong>CPU Single / Multi:</strong><br>${r.benchmarks.cpuSingleScore} / ${r.benchmarks.cpuMultiScore}</div>
        <div class="detail-item"><strong>Storage R/W:</strong><br>${Math.round(r.benchmarks.storageSeqReadMbps)} / ${Math.round(r.benchmarks.storageSeqWriteMbps)} MB/s (${r.benchmarks.storageRand4kIops} IOPS)</div>
        <div class="detail-item"><strong>IA GEMM:</strong><br>${Number(r.benchmarks.aiInferenceOpsPerSec).toFixed(1)} MOPS/s</div>
        <div class="detail-item"><strong>Estabilidade Térmica:</strong><br>${Number(r.benchmarks.thermalStabilityPct).toFixed(1)}% (Pico ${Number(r.benchmarks.thermalPeakTempC).toFixed(1)}°C)</div>
      </div>`
    : '<p class="muted">Benchmarks não executados neste laudo.</p>';

  const rowsHtml = (r.results || []).map((t) => {
    const cls = t.status === 'PASS' ? 'pill-pass' : t.status === 'WARN' ? 'pill-warn' : 'pill-fail';
    return `<tr>
      <td><strong>${t.name}</strong><br><span class="muted">${t.domain}</span></td>
      <td><span class="pill ${cls}">${t.status}</span></td>
      <td>${t.value}<br><span class="muted">${t.details || ''}</span></td>
    </tr>`;
  }).join('');

  document.getElementById('modal-body').innerHTML = `
    <div class="detail-grid">
      <div class="detail-item"><strong>Veredito:</strong><br>${verdictPill(r.verdict)}</div>
      <div class="detail-item"><strong>Score Geral / InfoSec:</strong><br>${r.overallScore}/100 • ${r.securityScore}/100</div>
      <div class="detail-item"><strong>Perfil / Operador:</strong><br>${r.profileTitle || r.profile} (${r.operatorName})</div>
      <div class="detail-item"><strong>Sistema:</strong><br>Android ${r.device?.androidVersion} (API ${r.device?.sdkInt}) • Patch ${r.device?.securityPatch}</div>
      <div class="detail-item"><strong>IMEI / Anatel:</strong><br>${r.device?.imei || 'N/D'} / ${r.device?.anatelCode || 'N/D'}</div>
      <div class="detail-item"><strong>Grading Estético:</strong><br>Grade ${r.cosmeticGrade || 'N/A'} — ${r.cosmeticNotes || ''}</div>
    </div>
    <p class="muted" style="margin-bottom:10px;word-break:break-all;">SHA-256 Auditável: ${r.sha256 || 'N/D'}</p>
    ${blockersHtml}
    <h3 style="margin:14px 0 6px;">Benchmarks & Estabilidade</h3>
    ${benchHtml}
    <h3 style="margin:14px 0 6px;">Verificações Executadas (${(r.results || []).length})</h3>
    <table class="data-table"><thead><tr><th>Teste</th><th>Status</th><th>Resultado</th></tr></thead><tbody>${rowsHtml}</tbody></table>
  `;

  document.getElementById('report-modal').showModal();
};

window.removeReport = async function (reportId) {
  await fetch(`/api/reports/${reportId}`, { method: 'DELETE' });
  loadReports();
};

// ADB Station
async function scanAdb() {
  const statusEl = document.getElementById('adb-status');
  const listEl = document.getElementById('adb-devices-list');
  statusEl.textContent = 'Escaneando dispositivos USB via ADB...';
  const res = await fetch('/api/adb/devices');
  const data = await res.json();
  if (!data.adbAvailable) {
    statusEl.textContent = `ADB indisponível: ${data.error}`;
    listEl.innerHTML = '';
    return;
  }
  if (!data.devices.length) {
    statusEl.textContent = 'ADB ativo, mas nenhum dispositivo USB conectado no momento.';
    listEl.innerHTML = '';
    return;
  }
  statusEl.textContent = `${data.devices.length} dispositivo(s) detectado(s) via ADB.`;
  listEl.innerHTML = data.devices.map((d) => `
    <div class="device-card">
      <div><strong>${d.model}</strong> <span class="pill ${d.state === 'device' ? 'pill-pass' : 'pill-warn'}">${d.state}</span></div>
      <div class="muted">Serial: ${d.serial} • Device: ${d.device}</div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;">
        <button class="btn-primary btn-sm" onclick="inspectAdb('${d.serial}')">Inspecionar ADB</button>
        <button class="btn-secondary btn-sm" onclick="generateAdbReport('${d.serial}')">Gerar Laudo ADB</button>
        <button class="btn-secondary btn-sm" onclick="installApk('${d.serial}')">Instalar & Abrir APK</button>
      </div>
    </div>
  `).join('');
}

window.generateAdbReport = async function (serial) {
  const out = document.getElementById('adb-output');
  out.classList.remove('hidden');
  out.textContent = `Gerando laudo auditável via ADB para ${serial}...`;
  const res = await fetch(`/api/adb/report/${encodeURIComponent(serial)}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ profile: 'infosec', operatorName: 'Estação ADB' })
  });
  const data = await res.json();
  out.textContent = JSON.stringify(data, null, 2);
  loadReports();
};

window.inspectAdb = async function (serial) {
  const out = document.getElementById('adb-output');
  out.classList.remove('hidden');
  out.textContent = `Coletando telemetria profunda de ${serial}...`;
  const res = await fetch(`/api/adb/inspect/${encodeURIComponent(serial)}`, { method: 'POST' });
  const data = await res.json();
  out.textContent = JSON.stringify(data, null, 2);
};

window.installApk = async function (serial) {
  const out = document.getElementById('adb-output');
  out.classList.remove('hidden');
  out.textContent = `Instalando APK HomologCert em ${serial}...`;
  const res = await fetch(`/api/adb/install/${encodeURIComponent(serial)}`, { method: 'POST' });
  const data = await res.json();
  out.textContent = JSON.stringify(data, null, 2);
};

// IMEI Validator
async function validateImei() {
  const imei = document.getElementById('imei-field').value;
  const anatel = document.getElementById('anatel-field').value;
  const res = await fetch(`/api/imei/validate?imei=${encodeURIComponent(imei)}&anatel=${encodeURIComponent(anatel)}`);
  const data = await res.json();
  const box = document.getElementById('imei-result');
  box.classList.remove('hidden');
  box.innerHTML = `
    <p><strong>IMEI:</strong> ${data.imei.valid ? '<span class="pill pill-pass">VÁLIDO (Luhn)</span>' : '<span class="pill pill-fail">INVÁLIDO</span>'} — ${data.imei.reason}</p>
    ${data.imei.tac ? `<p class="muted">TAC (Modelo/Fabricante): <strong>${data.imei.tac}</strong> | Serial: ${data.imei.serialSegment} | DV: ${data.imei.checkDigit}</p>` : ''}
    <p style="margin-top:10px;"><strong>Código Anatel:</strong> ${data.anatel.validFormat ? '<span class="pill pill-pass">FORMATO OK</span>' : '<span class="pill pill-warn">VERIFICAR</span>'} — ${data.anatel.message}</p>
    <div style="margin-top:12px;display:flex;gap:12px;flex-wrap:wrap;">
      <a href="${data.imei.officialLinks.anatelCelularLegal}" target="_blank" style="color:var(--cyan)">Abrir Portal Anatel Celular Legal ↗</a>
      <a href="${data.imei.officialLinks.anatelSch}" target="_blank" style="color:var(--cyan)">Abrir Consulta SCH Anatel ↗</a>
    </div>
  `;
}

// Profiles (Editable thresholds)
async function loadProfiles() {
  const res = await fetch('/api/profiles');
  const profiles = await res.json();
  document.getElementById('profiles-grid').innerHTML = profiles.map((p) => `
    <div class="card" id="profile-card-${p.id}">
      <h3>${p.title}</h3>
      <p class="muted" style="margin-bottom:12px;">${p.subtitle}</p>
      <div class="detail-item" style="margin-bottom:8px;">
        <label>Saúde Bateria mínima (%)</label>
        <input type="number" min="50" max="100" id="bat-${p.id}" value="${p.minBatteryHealthPct}" style="width:100%;margin-top:4px;min-width:0;" />
      </div>
      <div class="detail-item" style="margin-bottom:8px;">
        <label>Estabilidade Térmica mínima (%)</label>
        <input type="number" min="40" max="100" id="therm-${p.id}" value="${p.minThermalStabilityPct}" style="width:100%;margin-top:4px;min-width:0;" />
      </div>
      <div class="detail-item" style="margin-bottom:8px;">
        <label>Idade máxima Patch Segurança (dias)</label>
        <input type="number" min="30" max="1095" id="patch-${p.id}" value="${p.maxPatchAgeDays}" style="width:100%;margin-top:4px;min-width:0;" />
      </div>
      <div class="detail-item" style="margin-bottom:8px;display:flex;flex-direction:column;gap:6px;">
        <label><input type="checkbox" id="wv-${p.id}" ${p.requireWidevineL1 ? 'checked' : ''} style="min-width:0;width:auto;margin-right:6px;" />Exigir Widevine L1</label>
        <label><input type="checkbox" id="bl-${p.id}" ${p.requireLockedBootloader ? 'checked' : ''} style="min-width:0;width:auto;margin-right:6px;" />Exigir Bootloader Bloqueado</label>
        <label><input type="checkbox" id="root-${p.id}" ${p.requireNoRoot ? 'checked' : ''} style="min-width:0;width:auto;margin-right:6px;" />Bloquear Root / Magisk</label>
      </div>
      <button class="btn-primary" style="width:100%;margin-top:6px;" onclick="saveProfile('${p.id}')">Salvar Regras</button>
      <div id="profile-msg-${p.id}" class="muted" style="margin-top:6px;font-size:0.8rem;"></div>
    </div>
  `).join('');
}

window.saveProfile = async function (id) {
  const payload = {
    minBatteryHealthPct: Number(document.getElementById(`bat-${id}`).value),
    minThermalStabilityPct: Number(document.getElementById(`therm-${id}`).value),
    maxPatchAgeDays: Number(document.getElementById(`patch-${id}`).value),
    requireWidevineL1: document.getElementById(`wv-${id}`).checked,
    requireLockedBootloader: document.getElementById(`bl-${id}`).checked,
    requireNoRoot: document.getElementById(`root-${id}`).checked
  };
  const res = await fetch(`/api/profiles/${encodeURIComponent(id)}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
  const msg = document.getElementById(`profile-msg-${id}`);
  msg.style.color = res.ok ? 'var(--green)' : 'var(--red)';
  msg.textContent = res.ok ? 'Regras salvas com sucesso!' : 'Erro ao salvar regras.';
};

document.getElementById('search-input').addEventListener('input', renderReportsTable);
document.getElementById('profile-filter').addEventListener('change', renderReportsTable);
document.getElementById('refresh-reports').addEventListener('click', loadReports);
document.getElementById('scan-adb-btn').addEventListener('click', scanAdb);
document.getElementById('validate-imei-btn').addEventListener('click', validateImei);
document.getElementById('close-modal-btn').addEventListener('click', () => document.getElementById('report-modal').close());
document.getElementById('print-report-btn').addEventListener('click', () => window.print());

loadReports();

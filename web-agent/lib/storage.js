const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const DATA_DIR = path.join(__dirname, '..', 'data');
const REPORTS_FILE = path.join(DATA_DIR, 'reports.json');
const PROFILES_FILE = path.join(DATA_DIR, 'profiles.json');

const DEFAULT_PROFILES = [
  {
    id: 'trade_in',
    title: 'Trade-in / Recommerce',
    subtitle: 'Triagem de hardware, bateria, estética/grading, IMEI e originalidade',
    minBatteryHealthPct: 80,
    minThermalStabilityPct: 65,
    requireWidevineL1: false,
    requireLockedBootloader: true,
    requireNoRoot: true,
    maxPatchAgeDays: 730
  },
  {
    id: 'corporate',
    title: 'Frota Corporativa / TI',
    subtitle: 'Integridade do OS, patch de segurança, criptografia, biometria e MDM',
    minBatteryHealthPct: 85,
    minThermalStabilityPct: 70,
    requireWidevineL1: false,
    requireLockedBootloader: true,
    requireNoRoot: true,
    maxPatchAgeDays: 180
  },
  {
    id: 'engineering',
    title: 'Engenharia / QA / Operadoras',
    subtitle: 'Benchmarks CPU/GPU/IA, throttling térmico, 5G/LTE/RF, DRM e Camera2',
    minBatteryHealthPct: 85,
    minThermalStabilityPct: 75,
    requireWidevineL1: true,
    requireLockedBootloader: false,
    requireNoRoot: false,
    maxPatchAgeDays: 365
  },
  {
    id: 'infosec',
    title: 'Segurança da Informação',
    subtitle: 'Auditoria OWASP MASVS: Root/Frida, Bootloader, SELinux, CAs, Keystore e Apps',
    minBatteryHealthPct: 70,
    minThermalStabilityPct: 60,
    requireWidevineL1: true,
    requireLockedBootloader: true,
    requireNoRoot: true,
    maxPatchAgeDays: 90
  }
];

const SEED_REPORTS = [
  {
    reportId: 'HC-DEMO0001',
    createdAt: new Date(Date.now() - 3600 * 1000 * 3).toISOString(),
    operatorName: 'Lab QA Brasil',
    profile: 'engineering',
    profileTitle: 'Engenharia / QA / Operadoras',
    verdict: 'APROVADO',
    overallScore: 96,
    securityScore: 100,
    cosmeticGrade: 'A+',
    cosmeticNotes: 'Unidade nova de homologação sem marcas.',
    sha256: crypto.createHash('sha256').update('HC-DEMO0001').digest('hex'),
    device: {
      manufacturer: 'Samsung',
      brand: 'samsung',
      model: 'SM-S938B (Galaxy S25 Ultra)',
      deviceCode: 'pa3q',
      soc: 'Qualcomm SM8750',
      androidVersion: '15',
      sdkInt: 35,
      securityPatch: '2026-12-01',
      ramTotalGb: 12.0,
      storageTotalGb: 256.0,
      imei: '356938035643809',
      anatelCode: '08421-25-00953'
    },
    benchmarks: {
      completed: true,
      cpuSingleScore: 2890,
      cpuMultiScore: 9420,
      storageSeqReadMbps: 3420,
      storageSeqWriteMbps: 2680,
      storageRand4kIops: 48200,
      ramBandwidthMbps: 28500,
      aiInferenceOpsPerSec: 1840.5,
      thermalStabilityPct: 84.2,
      thermalStartTempC: 29.4,
      thermalPeakTempC: 41.8
    },
    blockers: [],
    results: [
      { id: 'hw_display_specs', name: 'Especificações do Display & Hz', domain: 'Tela & Touch', mode: 'Automático', status: 'PASS', value: '1440x3120 @ 120Hz', details: 'HDR10+ | Wide Color: true' },
      { id: 'rf_cellular_modem', name: 'Modem Celular, SIM/eSIM & RF (4G/5G)', domain: 'Conectividade & RF', mode: 'Automático', status: 'PASS', value: 'SIM Pronto | Vivo (5G NR)', details: 'eSIM: Sim | 5G SS-RSRP: -82 dBm | SINR: 21 dB' },
      { id: 'sec_widevine_drm', name: 'Widevine DRM (Nível de Segurança)', domain: 'Segurança da Informação', mode: 'Automático', status: 'PASS', value: 'Widevine L1', details: 'TEE íntegro' },
      { id: 'sec_root_magisk', name: 'Detecção de Root / Magisk / KernelSU', domain: 'Segurança da Informação', mode: 'Automático', status: 'PASS', value: 'Limpo (Sem indícios de Root)', details: 'Bootloader bloqueado, SELinux Enforcing' }
    ]
  },
  {
    reportId: 'HC-DEMO0002',
    createdAt: new Date(Date.now() - 3600 * 1000 * 24).toISOString(),
    operatorName: 'Equipe InfoSec',
    profile: 'infosec',
    profileTitle: 'Segurança da Informação',
    verdict: 'REPROVADO',
    overallScore: 62,
    securityScore: 45,
    cosmeticGrade: 'B',
    cosmeticNotes: 'Leves riscos no aro lateral.',
    sha256: crypto.createHash('sha256').update('HC-DEMO0002').digest('hex'),
    device: {
      manufacturer: 'Google',
      brand: 'google',
      model: 'Pixel 8',
      deviceCode: 'shiba',
      soc: 'Google Tensor G3',
      androidVersion: '15',
      sdkInt: 35,
      securityPatch: '2025-04-05',
      ramTotalGb: 8.0,
      storageTotalGb: 128.0,
      imei: '490154203237518',
      anatelCode: ''
    },
    benchmarks: { completed: false },
    blockers: [
      'Bootloader desbloqueado impede aprovação em Segurança da Informação',
      'Certificados CA de Usuário (Risco MITM): 1 CA(s) de usuário instalado(s)'
    ],
    results: [
      { id: 'sec_bootloader_vb', name: 'Bootloader & Android Verified Boot', domain: 'Segurança da Informação', mode: 'Automático', status: 'FAIL', value: 'BOOTLOADER DESBLOQUEADO (ORANGE)', details: 'flash.locked=0' },
      { id: 'sec_user_ca_certs', name: 'Certificados CA de Usuário (Risco MITM)', domain: 'Segurança da Informação', mode: 'Automático', status: 'FAIL', value: '1 CA(s) de usuário instalado(s)', details: 'user:proxy_corp_mitm' },
      { id: 'sec_patch_level', name: 'Nível de Patch de Segurança Android', domain: 'Segurança da Informação', mode: 'Automático', status: 'FAIL', value: '2025-04-05 (acima de 90 dias)', details: 'Limite do perfil InfoSec: 90 dias' }
    ]
  }
];

function ensureFiles() {
  if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
  if (!fs.existsSync(PROFILES_FILE)) {
    fs.writeFileSync(PROFILES_FILE, JSON.stringify(DEFAULT_PROFILES, null, 2));
  }
  if (!fs.existsSync(REPORTS_FILE)) {
    fs.writeFileSync(REPORTS_FILE, JSON.stringify(SEED_REPORTS, null, 2));
  }
}

function getReports() {
  ensureFiles();
  return JSON.parse(fs.readFileSync(REPORTS_FILE, 'utf8'));
}

function saveReport(report) {
  const reports = getReports();
  const payload = {
    ...report,
    reportId: report.reportId || `HC-${crypto.randomBytes(4).toString('hex').toUpperCase()}`,
    createdAt: report.createdAt || new Date().toISOString()
  };
  if (!payload.sha256) {
    payload.sha256 = crypto.createHash('sha256').update(JSON.stringify(payload)).digest('hex');
  }
  const idx = reports.findIndex((r) => r.reportId === payload.reportId);
  if (idx >= 0) reports[idx] = payload;
  else reports.unshift(payload);
  fs.writeFileSync(REPORTS_FILE, JSON.stringify(reports, null, 2));
  return payload;
}

function deleteReport(reportId) {
  const reports = getReports();
  const next = reports.filter((r) => r.reportId !== reportId);
  fs.writeFileSync(REPORTS_FILE, JSON.stringify(next, null, 2));
  return next.length !== reports.length;
}

function getProfiles() {
  ensureFiles();
  return JSON.parse(fs.readFileSync(PROFILES_FILE, 'utf8'));
}

function updateProfile(id, patch) {
  const profiles = getProfiles();
  const idx = profiles.findIndex((p) => p.id === id);
  if (idx < 0) return null;
  profiles[idx] = { ...profiles[idx], ...patch, id };
  fs.writeFileSync(PROFILES_FILE, JSON.stringify(profiles, null, 2));
  return profiles[idx];
}

module.exports = { getReports, saveReport, deleteReport, getProfiles, updateProfile };

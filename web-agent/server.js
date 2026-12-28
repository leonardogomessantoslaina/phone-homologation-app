const express = require('express');
const cors = require('cors');
const path = require('path');
const storage = require('./lib/storage');
const adbBridge = require('./lib/adbBridge');
const { validateImeiLuhn, validateAnatelCode } = require('./lib/imeiValidator');

const app = express();
const PORT = process.env.PORT || 3000;

app.use(cors());
app.use(express.json({ limit: '5mb' }));
app.use(express.static(path.join(__dirname, 'public')));

app.get('/api/health', (_req, res) => {
  res.json({ status: 'ok', service: 'HomologCert Web Agent', timestamp: new Date().toISOString() });
});

// Reports API
app.get('/api/reports', (_req, res) => {
  res.json(storage.getReports());
});

app.get('/api/reports/:id', (req, res) => {
  const found = storage.getReports().find((r) => r.reportId === req.params.id);
  if (!found) return res.status(404).json({ error: 'Laudo não encontrado' });
  res.json(found);
});

app.post('/api/reports', (req, res) => {
  if (!req.body || !req.body.device) {
    return res.status(400).json({ error: 'Payload inválido: campo device obrigatório' });
  }
  const saved = storage.saveReport(req.body);
  res.status(201).json(saved);
});

app.delete('/api/reports/:id', (req, res) => {
  const removed = storage.deleteReport(req.params.id);
  if (!removed) return res.status(404).json({ error: 'Laudo não encontrado' });
  res.json({ deleted: true });
});

// Profiles API
app.get('/api/profiles', (_req, res) => {
  res.json(storage.getProfiles());
});

app.put('/api/profiles/:id', (req, res) => {
  const updated = storage.updateProfile(req.params.id, req.body);
  if (!updated) return res.status(404).json({ error: 'Perfil não encontrado' });
  res.json(updated);
});

// ADB Station API
app.get('/api/adb/devices', async (_req, res) => {
  const result = await adbBridge.listDevices();
  res.json(result);
});

app.post('/api/adb/inspect/:serial', async (req, res) => {
  try {
    const data = await adbBridge.inspectDevice(req.params.serial);
    res.json(data);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/adb/install/:serial', async (req, res) => {
  try {
    const out = await adbBridge.installAndLaunchApk(req.params.serial);
    res.json({ ok: true, ...out });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/adb/report/:serial', async (req, res) => {
  try {
    const profileId = req.body?.profile || 'infosec';
    const profile = storage.getProfiles().find((p) => p.id === profileId) || storage.getProfiles()[0];
    const data = await adbBridge.inspectDevice(req.params.serial);

    const results = [
      {
        id: 'adb_bootloader',
        name: 'Bootloader & Verified Boot (ADB)',
        domain: 'Segurança da Informação',
        mode: 'Automático',
        status: data.security.flashLocked || data.security.verifiedBootState === 'green' ? 'PASS' : 'FAIL',
        value: `Locked=${data.security.flashLocked} | VB=${data.security.verifiedBootState}`,
        details: `vbmeta=${data.security.vbmetaState}`
      },
      {
        id: 'adb_selinux',
        name: 'SELinux (ADB getenforce)',
        domain: 'Segurança da Informação',
        mode: 'Automático',
        status: String(data.security.selinux).toLowerCase() === 'enforcing' ? 'PASS' : 'FAIL',
        value: data.security.selinux,
        details: 'Verificado via shell ADB'
      },
      {
        id: 'adb_encryption',
        name: 'Criptografia de Armazenamento (ADB)',
        domain: 'Segurança da Informação',
        mode: 'Automático',
        status: String(data.security.encryptionState).toLowerCase() === 'encrypted' ? 'PASS' : 'WARN',
        value: data.security.encryptionState,
        details: 'ro.crypto.state'
      },
      {
        id: 'adb_battery',
        name: 'Bateria & Temperatura (ADB dumpsys)',
        domain: 'Bateria & Térmico',
        mode: 'Automático',
        status: data.battery.temperatureC <= 42 ? 'PASS' : 'WARN',
        value: `${data.battery.level}% | ${data.battery.temperatureC.toFixed(1)}°C | ${data.battery.voltageMv}mV`,
        details: `AC=${data.battery.acPowered} | USB=${data.battery.usbPowered}`
      }
    ];

    const passCount = results.filter((r) => r.status === 'PASS').length;
    const score = Math.round((passCount / results.length) * 100);
    const blockers = results.filter((r) => r.status === 'FAIL').map((r) => `${r.name}: ${r.value}`);
    const verdict = blockers.length ? 'REPROVADO' : score >= 90 ? 'APROVADO' : 'APROVADO COM RESSALVAS';

    const saved = storage.saveReport({
      operatorName: req.body?.operatorName || 'Estação ADB',
      profile: profile.id,
      profileTitle: profile.title,
      verdict,
      overallScore: score,
      securityScore: score,
      cosmeticGrade: 'N/A',
      cosmeticNotes: `Inspeção automatizada via USB/ADB (serial ${req.params.serial})`,
      device: data.device,
      benchmarks: { completed: false },
      blockers,
      results
    });
    res.status(201).json(saved);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// IMEI & Anatel Validator API
app.get('/api/imei/validate', (req, res) => {
  const imeiResult = validateImeiLuhn(req.query.imei || '');
  const anatelResult = validateAnatelCode(req.query.anatel || '');
  res.json({ imei: imeiResult, anatel: anatelResult });
});

app.listen(PORT, () => {
  console.log(`HomologCert Web Agent rodando em http://localhost:${PORT}`);
});

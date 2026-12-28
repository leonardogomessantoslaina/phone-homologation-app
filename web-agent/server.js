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

// IMEI & Anatel Validator API
app.get('/api/imei/validate', (req, res) => {
  const imeiResult = validateImeiLuhn(req.query.imei || '');
  const anatelResult = validateAnatelCode(req.query.anatel || '');
  res.json({ imei: imeiResult, anatel: anatelResult });
});

app.listen(PORT, () => {
  console.log(`HomologCert Web Agent rodando em http://localhost:${PORT}`);
});

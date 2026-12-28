const { execFile } = require('child_process');
const path = require('path');
const fs = require('fs');

function runAdb(args, timeoutMs = 12000) {
  return new Promise((resolve, reject) => {
    execFile('adb', args, { timeout: timeoutMs }, (err, stdout, stderr) => {
      if (err) {
        return reject(new Error(stderr?.trim() || err.message));
      }
      resolve(stdout.trim());
    });
  });
}

async function listDevices() {
  try {
    const out = await runAdb(['devices', '-l']);
    const lines = out.split('\n').slice(1).map((l) => l.trim()).filter(Boolean);
    return {
      adbAvailable: true,
      devices: lines.map((line) => {
        const parts = line.split(/\s+/);
        const serial = parts[0];
        const state = parts[1] || 'unknown';
        const meta = {};
        parts.slice(2).forEach((kv) => {
          const [k, v] = kv.split(':');
          if (k && v) meta[k] = v;
        });
        return {
          serial,
          state,
          model: meta.model || 'Desconhecido',
          product: meta.product || '',
          device: meta.device || ''
        };
      })
    };
  } catch (err) {
    return { adbAvailable: false, error: err.message, devices: [] };
  }
}

async function getProp(serial, prop) {
  try {
    return await runAdb(['-s', serial, 'shell', 'getprop', prop]);
  } catch {
    return '';
  }
}

async function inspectDevice(serial) {
  const [
    manufacturer,
    brand,
    model,
    deviceCode,
    soc,
    androidVersion,
    sdkInt,
    securityPatch,
    fingerprint,
    verifiedBoot,
    flashLocked,
    vbmetaState,
    cryptoState,
    selinuxEnforce,
    batteryDump
  ] = await Promise.all([
    getProp(serial, 'ro.product.manufacturer'),
    getProp(serial, 'ro.product.brand'),
    getProp(serial, 'ro.product.model'),
    getProp(serial, 'ro.product.device'),
    getProp(serial, 'ro.soc.model'),
    getProp(serial, 'ro.build.version.release'),
    getProp(serial, 'ro.build.version.sdk'),
    getProp(serial, 'ro.build.version.security_patch'),
    getProp(serial, 'ro.build.fingerprint'),
    getProp(serial, 'ro.boot.verifiedbootstate'),
    getProp(serial, 'ro.boot.flash.locked'),
    getProp(serial, 'ro.boot.vbmeta.device_state'),
    getProp(serial, 'ro.crypto.state'),
    runAdb(['-s', serial, 'shell', 'getenforce']).catch(() => 'Unknown'),
    runAdb(['-s', serial, 'shell', 'dumpsys', 'battery']).catch(() => '')
  ]);

  const parseBattery = (key) => {
    const m = batteryDump.match(new RegExp(`${key}:\\s*(.+)`, 'i'));
    return m ? m[1].trim() : null;
  };

  return {
    serial,
    inspectedAt: new Date().toISOString(),
    device: {
      manufacturer,
      brand,
      model,
      deviceCode,
      soc: soc || (await getProp(serial, 'ro.board.platform')),
      androidVersion,
      sdkInt: Number(sdkInt) || 0,
      securityPatch,
      fingerprint
    },
    security: {
      verifiedBootState: verifiedBoot || 'unknown',
      flashLocked: flashLocked === '1',
      vbmetaState: vbmetaState || 'unknown',
      encryptionState: cryptoState || 'unknown',
      selinux: selinuxEnforce
    },
    battery: {
      level: Number(parseBattery('level')) || 0,
      temperatureC: (Number(parseBattery('temperature')) || 0) / 10,
      voltageMv: Number(parseBattery('voltage')) || 0,
      healthCode: parseBattery('health') || 'unknown',
      acPowered: parseBattery('AC powered') === 'true',
      usbPowered: parseBattery('USB powered') === 'true'
    }
  };
}

async function installAndLaunchApk(serial) {
  const apkPath = path.resolve(
    __dirname,
    '../../android-app/app/build/outputs/apk/debug/app-debug.apk'
  );
  if (!fs.existsSync(apkPath)) {
    throw new Error(`APK não encontrado em ${apkPath}. Compile o app Android primeiro com ./gradlew assembleDebug.`);
  }
  const installOut = await runAdb(['-s', serial, 'install', '-r', apkPath], 45000);
  const launchOut = await runAdb([
    '-s', serial, 'shell', 'am', 'start', '-n', 'com.homologcert.app/.MainActivity'
  ]);
  return { apkPath, installOut, launchOut };
}

module.exports = { listDevices, inspectDevice, installAndLaunchApk };

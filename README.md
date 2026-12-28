# HomologCert — Plataforma Completa de Homologação de Celulares

Solução completa de homologação, diagnóstico de hardware, benchmarks, auditoria de **Segurança da Informação (OWASP MASVS)** e gestão centralizada de laudos, composta por:

1. **App Android Nativo (`android-app/`)** — Kotlin + Jetpack Compose + Material 3 (API 26–35).
2. **Agente Desktop ADB & Painel Web (`web-agent/`)** — Node.js + Express + ADB USB Bridge + Validador IMEI/Anatel.

---

## Perfis de Homologação Integrados

| Perfil | Foco Principal | Critérios Críticos |
| :--- | :--- | :--- |
| **Trade-in / Recommerce** | Triagem de hardware, tela, touch, áudio, bateria, estética (`A+` a `D`), IMEI e bloqueios | Sem Root, Bootloader bloqueado, Bateria ≥ 80%, Estabilidade ≥ 65% |
| **Frota Corporativa / TI** | Integridade do OS, patch de segurança, criptografia FBE, biometria Classe 3, apps instalados | Sem Root, Bootloader bloqueado, Patch ≤ 180 dias, Bateria ≥ 85% |
| **Engenharia / QA / Operadoras** | Benchmarks CPU/Storage/RAM/IA, *thermal throttling*, 4G/5G RSRP/SINR, eSIM, Camera2, Widevine L1 | Widevine L1 obrigatório, Estabilidade Térmica ≥ 75%, Bateria ≥ 85% |
| **Segurança da Informação** | Auditoria OWASP MASVS: Root/Magisk/KernelSU, Frida/LSPosed, Bootloader/Verified Boot, SELinux, FBE, CAs de Usuário (MITM), StrongBox, Widevine L1, Sideload | Sem Root, Bootloader bloqueado, Widevine L1, Patch ≤ 90 dias, Score InfoSec ≥ 80 |

---

## Módulos Implementados

### App Android Nativo (`android-app`)
* **`HardwareDiagnosticsEngine`**: Display (resolução, DPI, Hz, HDR, Wide Color), Camera2 API (todas as lentes, OIS, nível `LEGACY`..`LEVEL_3`, flash), Áudio (sample rate, buffer, low-latency/pro-audio), Háptico, Inventário completo de sensores, Biometria Classe 3, Bateria (saúde, tensão, corrente, temperatura, capacidade estimada), RAM e Armazenamento.
* **`ConnectivityRfEngine`**: Modem celular (SIM/eSIM, slots, 4G LTE / 5G NR, RSRP/RSRQ/SINR/PCI), Wi-Fi (2.4/5/6 GHz, RSSI, link speed), Bluetooth/BLE, NFC/HCE, UWB e GNSS.
* **`SecurityPostureEngine`**: Detecção de Root/Magisk/KernelSU, Anti-Tampering (Frida porta 27042, Xposed/LSPosed), Bootloader & Verified Boot, SELinux Enforcing, Criptografia FBE, idade do Patch de Segurança, ADB/Developer Options, Certificados CA de Usuário (risco MITM), Hardware Keystore / StrongBox, Widevine DRM (L1/L3), Lockscreen e auditoria de apps *sideloaded*.
* **`BenchmarkEngine`**: CPU Single-Core e Multi-Core, Armazenamento (leitura/escrita sequencial MB/s + 4KB Random IOPS), Largura de banda RAM, Inferência IA (GEMM) e Estresse Térmico com curva de estabilidade e pico de temperatura real.
* **Testes Interativos Assistidos (`AssistedTestsScreen`)**:
  * Display fullscreen (R/G/B/Branco/Preto/Cinza 50%) para *dead/stuck pixel* e *burn-in*.
  * Grade tátil 6x10 para cobertura de toque e bordas.
  * Emissor de tom calibrado para alto-falantes.
  * Teste de vibração **auto-validado pelo acelerômetro linear**.
  * Leitura ao vivo de Proximidade, Luz Ambiente e Barômetro (teste de vedação IP).
  * Classificação cosmética **Grading A+, A, B, C, D**.
* **`ReportExportEngine`**: Hash **SHA-256** auditável, **QR Code** (ZXing), exportação nativa de **PDF** (`PdfDocument`) e **JSON**, além de sincronização direta via HTTP POST com o Painel Web.

### Agente Desktop ADB & Painel Web (`web-agent`)
* **Dashboard de Laudos**: KPIs, filtros por perfil/texto, visualização detalhada com impressão em PDF e hash SHA-256.
* **Estação USB / ADB**: Detecta aparelhos via `adb devices -l`, coleta propriedades profundas (`getprop`, `dumpsys battery`, `getenforce`, bootloader/verity) e instala/abre o APK do HomologCert com um clique.
* **Validador IMEI & Anatel**: Algoritmo de Luhn (15 dígitos), extração de TAC, validação de formato do código Anatel (`HHHHH-AA-FFFFF`) e links diretos para **Celular Legal** e **SCH Anatel**.
* **Perfis & Regras**: Visualização e gestão dos critérios dos 4 perfis via API REST (`/api/profiles`).

---

## Como Executar

### 1. Compilar o App Android (APK)
```bash
cd android-app
gradle assembleDebug
```
O APK gerado ficará em: `android-app/app/build/outputs/apk/debug/app-debug.apk`.

### 2. Iniciar o Painel Web & Agente ADB
```bash
cd web-agent
npm install
npm start
```
Acesse `http://localhost:3000`. Para sincronizar o app Android rodando no emulador com o servidor local, use `http://10.0.2.2:3000` (ou o IP local da máquina na rede Wi-Fi para aparelhos físicos).

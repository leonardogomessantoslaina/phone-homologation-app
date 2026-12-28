function validateImeiLuhn(raw) {
  const digits = String(raw || '').replace(/\D/g, '');
  if (digits.length !== 15) {
    return {
      valid: false,
      imei: digits,
      reason: 'IMEI deve conter exatamente 15 dígitos numéricos.'
    };
  }
  let sum = 0;
  for (let i = 0; i < 15; i++) {
    let n = Number(digits[i]);
    if (i % 2 === 1) {
      n *= 2;
      if (n > 9) n -= 9;
    }
    sum += n;
  }
  const valid = sum % 10 === 0;
  const tac = digits.slice(0, 8);
  const snr = digits.slice(8, 14);
  const cd = digits[14];
  return {
    valid,
    imei: digits,
    tac,
    serialSegment: snr,
    checkDigit: cd,
    reason: valid ? 'Dígito verificador Luhn válido.' : 'Falha no algoritmo de Luhn (IMEI inválido ou adulterado).',
    officialLinks: {
      anatelCelularLegal: 'https://www.gov.br/anatel/pt-br/assuntos/celular-legal/consulte-sua-situacao',
      anatelSch: 'https://sistemas.anatel.gov.br/sch/publico/consulta'
    }
  };
}

function validateAnatelCode(raw) {
  const code = String(raw || '').trim();
  if (!code) {
    return { provided: false, validFormat: false, message: 'Código Anatel não informado.' };
  }
  // Padrão Anatel: HHHHH-AA-FFFFF (5 dígitos homologação - 2 dígitos ano - 5 dígitos fabricante)
  const regex = /^\d{5}-\d{2}-\d{5}$/;
  const validFormat = regex.test(code);
  return {
    provided: true,
    code,
    validFormat,
    message: validFormat
      ? 'Formato padrão Anatel (HHHHH-AA-FFFFF) válido. Confirme o status ativo no sistema SCH.'
      : 'Formato fora do padrão HHHHH-AA-FFFFF (ex.: 12345-25-01234).'
  };
}

module.exports = { validateImeiLuhn, validateAnatelCode };

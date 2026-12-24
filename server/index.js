// Озвучь (c) Ник Сланченко · slanchenko.art
// Сервер PRO для Yandex Cloud Functions (Node.js, без зависимостей).
// Ничего не хранит: оплату каждый раз спрашивает у Robokassa.
//
// Переменные окружения: RK_LOGIN, RK_PASS1, RK_PASS2, PRO_KEY (приватный ключ PEM или его base64).
// В кабинете Robokassa: Result URL (POST), Success URL и Fail URL (GET) — просто адрес функции.
'use strict';
const crypto = require('crypto');

const PRICE = '299.00';
const ITEM = 'Озвучь PRO, бессрочная лицензия';
const MAIL = 'nick.slanch@gmail.com';
const ALGO = process.env.RK_HASH || 'md5';
const OPSTATE = 'https://auth.robokassa.ru/Merchant/WebService/Service.asmx/OpStateExt';

const env = (n) => { const v = (process.env[n] || '').trim(); if (!v) throw new Error('не задана переменная ' + n); return v; };
const hash = (s) => crypto.createHash(ALGO).update(s, 'utf8').digest('hex');
const same = (a, b) => {
  const x = Buffer.from(String(a).toLowerCase()), y = Buffer.from(String(b).toLowerCase());
  return x.length === y.length && crypto.timingSafeEqual(x, y);
};
const okInv = (s) => /^[1-9]\d{0,9}$/.test(s || '') && Number(s) <= 2147483647;
const okTok = (s) => /^[0-9a-f]{32}$/.test(s || '');

function payUrl(inv, tok) {
  const login = env('RK_LOGIN');
  // Позиция для чека. В подпись и в ссылку идёт уже закодированной — так требует Robokassa.
  const receipt = encodeURIComponent(JSON.stringify({ items: [{ name: ITEM, quantity: 1, sum: Number(PRICE), tax: 'none' }] }));
  const q = new URLSearchParams({
    MerchantLogin: login, OutSum: PRICE, InvId: inv, Description: ITEM, Culture: 'ru', Encoding: 'utf-8',
    Receipt: receipt, Shp_t: tok, SignatureValue: hash(`${login}:${PRICE}:${inv}:${receipt}:${env('RK_PASS1')}:Shp_t=${tok}`),
  });
  return 'https://auth.robokassa.ru/Merchant/Index.aspx?' + q;
}

const tag = (xml, name) => { const m = xml.match(new RegExp(`<${name}>\\s*([^<]*?)\\s*</${name}>`)); return m ? m[1] : null; };
const block = (xml, name) => { const m = xml.match(new RegExp(`<${name}>([\\s\\S]*?)</${name}>`)); return m ? m[1] : ''; };

/** paid | wait | none — только если счёт принадлежит этому телефону */
function readState(xml, tok) {
  if (tag(block(xml, 'Result'), 'Code') !== '0') return 'none';
  const f = [...xml.matchAll(/<Field>([\s\S]*?)<\/Field>/g)].find((m) => (tag(m[1], 'Name') || '').toLowerCase() === 'shp_t');
  if (!f || tag(f[1], 'Value') !== tok) return 'none';
  const code = tag(block(xml, 'State'), 'Code');
  if (code === '100') return Number(tag(xml, 'OutSum')) >= Number(PRICE) ? 'paid' : 'none';
  return ['5', '20', '50', '80'].includes(code) ? 'wait' : 'none';
}

async function state(inv, tok) {
  const login = env('RK_LOGIN');
  const q = new URLSearchParams({ MerchantLogin: login, InvoiceID: inv, Signature: hash(`${login}:${inv}:${env('RK_PASS2')}`) });
  const r = await fetch(OPSTATE + '?' + q, { signal: AbortSignal.timeout(7000) });
  if (!r.ok) throw new Error('Robokassa ответила ' + r.status);
  return readState(await r.text(), tok);
}

function proCode(inv) {
  let pem = env('PRO_KEY');
  if (!pem.includes('BEGIN')) pem = Buffer.from(pem, 'base64').toString('utf8');
  // Поле в консоли однострочное и съедает переносы, поэтому берём только тело ключа
  const der = Buffer.from(pem.replace(/-----[^-]+-----/g, '').replace(/\\n|\s/g, ''), 'base64');
  const key = crypto.createPrivateKey({ key: der, format: 'der', type: pem.includes('EC PRIVATE KEY') ? 'sec1' : 'pkcs8' });
  const data = Buffer.from(`NZ1:заказ № ${inv}`, 'utf8');
  return data.toString('base64url') + '.' + crypto.sign('sha256', data, key).toString('base64url');
}

function page(status, title, body, refresh) {
  return {
    statusCode: status,
    headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer' },
    body: `<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex">${
      refresh ? `<meta http-equiv="refresh" content="4;url=${refresh}">` : ''}<title>Озвучь PRO</title><style>
body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0d0d2b;color:#fff;font:18px/1.5 system-ui,sans-serif}
main{width:min(420px,100% - 40px);padding:32px 0}h1{font-size:32px;line-height:1.15;margin:0 0 12px}p{color:#cfc9ee;margin:0 0 20px}
a.b{display:block;text-align:center;padding:16px;border-radius:18px;background:#c6f33a;color:#160035;font-weight:700;text-decoration:none}
a{color:#c6f33a}code{display:block;overflow-wrap:anywhere;user-select:all;background:#1b1a45;border-radius:14px;padding:14px;font-size:13px}small{display:block;color:#a9a3cf;margin:24px 0 8px}
</style><main><h1>${title}</h1>${body}</main></html>`,
  };
}

const help = `<small>Не получается? Напишите на <a href="mailto:${MAIL}">${MAIL}</a>, приложите чек.</small>`;

async function check(invs, tok, n) {
  const st = await Promise.all(invs.map((i) => state(i, tok)));
  const paid = invs[st.indexOf('paid')];
  if (paid) {
    const code = proCode(paid);
    return page(200, 'Оплата прошла', `<p>Нажмите кнопку, и PRO включится сам.</p><a class="b" href="ozvuch://pro?code=${code}">Включить PRO</a>
<small>Код на случай переустановки. Сохраните его.</small><code>${code}</code>${help}`);
  }
  const again = `?a=check&o=${invs.join(',')}&t=${tok}`;
  // Robokassa заводит операцию не мгновенно, поэтому первые попытки ждём и при «none»
  if (n < (st.includes('wait') ? 30 : 5)) return page(200, 'Проверяем оплату', '<p>Обычно это занимает несколько секунд. Страница обновится сама.</p>', `${again.replace(/&/g, '&amp;')}&amp;n=${n + 1}`);
  return page(200, 'Оплаты пока не видно', `<p>Если деньги списались, подождите пару минут и проверьте ещё раз. Второй раз платить не нужно.</p><a class="b" href="${again.replace(/&/g, '&amp;')}">Проверить ещё раз</a>${help}`);
}

module.exports.handler = async (event) => {
  try {
    const get = event.queryStringParameters || {};
    const raw = event.isBase64Encoded ? Buffer.from(event.body || '', 'base64').toString('utf8') : event.body || '';
    if (event.httpMethod === 'POST') { // Result URL: Robokassa сообщает об оплате
      const p = { ...get, ...Object.fromEntries(new URLSearchParams(raw)) };
      const good = okInv(p.InvId) && okTok(p.Shp_t) && p.OutSum && p.SignatureValue &&
        same(p.SignatureValue, hash(`${p.OutSum}:${p.InvId}:${env('RK_PASS2')}:Shp_t=${p.Shp_t}`));
      return { statusCode: good ? 200 : 400, headers: { 'Content-Type': 'text/plain' }, body: good ? 'OK' + p.InvId : 'bad sign' };
    }
    const tok = get.t || get.Shp_t;
    if (get.a === 'buy' && okInv(get.o) && okTok(tok)) return { statusCode: 302, headers: { Location: payUrl(get.o, tok), 'Cache-Control': 'no-store' }, body: '' };
    const invs = (get.a === 'check' ? get.o || '' : get.InvId || '').split(',').filter(okInv).slice(0, 5);
    if (invs.length && okTok(tok)) return await check(invs, tok, Math.max(0, parseInt(get.n, 10) || 0));
    return page(400, 'Озвучь PRO', '<p>Откройте покупку из приложения: «Настройки», карточка PRO.</p>' + help);
  } catch (e) {
    console.error(e.message);
    return page(503, 'Не удалось проверить', '<p>Платёжный сервис не ответил. Подождите минуту и обновите страницу. Второй раз платить не нужно.</p>' + help);
  }
};
module.exports._ = { readState, proCode, payUrl, hash };

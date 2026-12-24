// node server/test.js
const assert = require('assert'), crypto = require('crypto');
const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
Object.assign(process.env, { RK_LOGIN: 'shop', RK_PASS1: 'p1', RK_PASS2: 'p2', PRO_KEY: Buffer.from(privateKey.export({ type: 'pkcs8', format: 'pem' })).toString('base64') });
const { handler, _ } = require('./index.js');
const T = 'a'.repeat(32), md5 = (s) => crypto.createHash('md5').update(s).digest('hex');
const xml = (st, t = T, sum = '299.000000', res = 0) => `<?xml version="1.0"?><OperationStateResponse xmlns="http://merchant.roboxchange.com/WebService/"><Result><Code>${res}</Code></Result><State><Code>${st}</Code></State><Info><IncSum>299</IncSum><OutSum>${sum}</OutSum></Info><UserField><Field><Name>Shp_t</Name><Value>${t}</Value></Field></UserField></OperationStateResponse>`;
let answer; global.fetch = async (u) => { assert(String(u).includes('Signature=' + md5('shop:7:p2')) || String(u).includes('InvoiceID=8')); return { ok: true, text: async () => answer }; };
const get = (q) => handler({ httpMethod: 'GET', queryStringParameters: q });
(async () => {
  let r = await get({ a: 'buy', o: '7', t: T }); const u = new URL(r.headers.Location);
  assert.equal(r.statusCode, 302); assert.equal(u.searchParams.get('SignatureValue'), md5(`shop:299.00:7:${u.searchParams.get('Receipt')}:p1:Shp_t=${T}`));
  assert.equal(JSON.parse(decodeURIComponent(u.searchParams.get('Receipt'))).items[0].sum, 299);
  answer = xml(100); r = await get({ InvId: '7', Shp_t: T, OutSum: '299.00', SignatureValue: 'x' });
  const code = r.body.match(/pro\?code=([^"]+)/)[1], [d, s] = code.split('.').map((x) => Buffer.from(x, 'base64url'));
  assert(crypto.verify('sha256', d, publicKey, s)); assert.equal(d.toString(), 'NZ1:заказ № 7');
  const no = async (x, q = { a: 'check', o: '7', t: T, n: '99' }) => { answer = x; assert(!(await get(q)).body.includes('code=')); };
  await no(xml(100, 'b'.repeat(32))); await no(xml(100, T, '1.00')); await no(xml(5)); await no(xml(60)); await no(xml(100, T, '299', 3)); await no('мусор');
  answer = xml(5); assert((await get({ a: 'check', o: '7', t: T })).body.includes('http-equiv="refresh"'));
  answer = xml(100); assert((await get({ a: 'check', o: '7,8', t: T })).body.includes('code='));
  const post = (sig) => handler({ httpMethod: 'POST', isBase64Encoded: true, body: Buffer.from(new URLSearchParams({ OutSum: '299.000000', InvId: '7', Shp_t: T, SignatureValue: sig }).toString()).toString('base64') });
  assert.equal((await post(md5(`299.000000:7:p2:Shp_t=${T}`).toUpperCase())).body, 'OK7'); assert.equal((await post('bad')).statusCode, 400);
  assert.equal((await get({ a: 'buy', o: '7"><script>', t: T })).statusCode, 400); assert.equal((await get({})).statusCode, 400);
  global.fetch = async () => { throw new Error('нет сети'); }; assert.equal((await get({ a: 'check', o: '7', t: T })).statusCode, 503);
  for (const type of ['pkcs8', 'sec1']) for (const j of ['\n', '', ' ', '\\n']) {
    process.env.PRO_KEY = privateKey.export({ type, format: 'pem' }).trim().split('\n').join(j);
    const [d2, s2] = _.proCode('9').split('.').map((x) => Buffer.from(x, 'base64url')); assert(crypto.verify('sha256', d2, publicKey, s2));
  }
  console.log('ок');
})();

import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdtemp, mkdir, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { request } from 'playwright';

const work = await mkdtemp(join(tmpdir(), 'c-probe-'));
const outDir = 'D:\\download\\b\\online-shopping-mvp-main\\logs';
await mkdir(outDir, { recursive: true });
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java';
const sessions = [];
const lines = [];
const records = [];
let app, base;

const log = (s) => { lines.push(s); console.log(s); };
const check = (id, label, actual, expected) => {
    const ok = JSON.stringify(actual) === JSON.stringify(expected);
    log(`${ok ? '✓' : '✗'} ${id} ${label}：实测 ${JSON.stringify(actual)}　期望 ${JSON.stringify(expected)}`);
    records.push({ case: id.split('-')[0], step: id, label, actual, expected, ok });
    if (!ok) throw new Error(`${id} ${label} 不一致`);
    return ok;
};

async function start() {
    app = spawn(java, ['-Dfile.encoding=UTF-8', '-jar', 'backend-java/target/online-shopping.jar',
        '--server.port=0', '--server.address=127.0.0.1', '--shop.db-path=' + join(work, 'shop.db'),
        '--shop.initial-password=seller12345']);
    let buf = '';
    app.stdout.on('data', (c) => { buf += c; });
    app.stderr.on('data', (c) => { buf += c; });
    for (let i = 0; i < 150; i++) {
        const m = buf.match(/Tomcat started on port (\d+)/);
        if (m && buf.includes('Started ShopApplication')) { base = 'http://127.0.0.1:' + m[1]; return; }
        if (app.exitCode !== null) break;
        await delay(200);
    }
    throw new Error(buf);
}
async function stop() {
    if (!app?.pid || app.exitCode !== null) return;
    const exited = once(app, 'exit');
    app.kill();
    await exited;
}
async function client() {
    const ctx = await request.newContext({ baseURL: base, extraHTTPHeaders: { 'X-Requested-With': 'ShopApp' } });
    sessions.push(ctx);
    return ctx;
}
async function call(ctx, path, data, expected = 200) {
    const resp = data === undefined ? await ctx.get(path) : await ctx.post(path, { data });
    const text = await resp.text();
    if (resp.status() !== expected) throw new Error(`${path} 期望 ${expected} 实际 ${resp.status()}: ${text}`);
    return JSON.parse(text);
}

const dataImage = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jSioAAAAASUVORK5CYII=';
const account = (u) => ({ username: u, password: 'initial12345', phone: '13800000000', default_location: 'Library' });
const C = '/api/c';

try {
    await start();
    const guest = await client(), seller = await client(), alice = await client(), bob = await client();
    await call(seller, '/api/login', { username: 'seller', password: 'seller12345' });
    for (const [ctx, name] of [[alice, 'c-alice'], [bob, 'c-bob']]) {
        await call(ctx, '/api/a/customer/register', account(name));
        await call(ctx, '/api/a/customer/login', account(name));
    }
    const parent = (await call(seller, '/api/a/seller/categories', { name: 'Workshop' })).id;
    const leaf = (await call(seller, '/api/a/seller/categories', { name: 'Ceramics', parent_id: parent })).id;
    const publish = async (name, stock) => (await call(seller, '/api/a/seller/products', {
        name, stock, price: '19.90', description: 'Test', category_id: leaf, images: [dataImage]
    })).id;
    const cup = await publish('Delivery mug', 2);
    const bowl = await publish('Delivery bowl', 2);
    const addr = (ctx, address) => call(ctx, C + '/addresses', { recipient: 'Customer', phone: '13800000000', address });
    const stock = async (id) => {
        const { product } = await call(guest, '/api/a/products/' + id);
        return [product.stock, product.reserved, product.available];
    };

    // ============ C01 地址列表 ============
    log('');
    log('===== C01 地址列表：鉴权 / 默认地址切换 / 账号隔离 =====');
    check('C01-1', '未登录读取地址列表', (await guest.get(C + '/addresses')).status(), 401);
    const first = (await addr(alice, 'Dorm 1')).id;
    const second = (await addr(alice, 'Dorm 2')).id;
    const other = (await addr(bob, 'Dorm 3')).id;
    check('C01-2', '新建两条后默认仍是第一条', (await call(alice, C + '/addresses')).addresses.map(a => [a.id, a.is_default]), [[first, 1], [second, 0]]);
    check('C01-3', 'bob 不能把 alice 的地址设为默认', (await bob.post(C + '/addresses/' + second + '/default', { data: {} })).status(), 404);
    await call(alice, C + '/addresses/' + second + '/default', {});
    check('C01-4', '切换默认地址后列表顺序', (await call(alice, C + '/addresses')).addresses.map(a => [a.id, a.is_default]), [[second, 1], [first, 0]]);
    check('C01-5', 'bob 只看到自己的地址', (await call(bob, C + '/addresses')).addresses.map(a => a.id), [other]);

    // ============ C02 待支付订单 ============
    log('');
    log('===== C02 待支付记录：配送快照 / 多件结算 / 重试幂等 / 共享预留 =====');
    await call(alice, '/api/b/cart', { product_id: cup, quantity: 2 });
    await call(alice, '/api/b/cart', { product_id: bowl, quantity: 1 });
    check('C02-0', '加购后购物车条目数', (await call(alice, '/api/b/cart')).items.length, 2);
    const key = crypto.randomUUID();
    const payload = { product_ids: [cup, bowl], address_id: second, request_key: key };
    check('C02-1', '用他人地址结算被拒', (await alice.post(C + '/orders', { data: { ...payload, address_id: other } })).status(), 404);
    const created = await call(alice, C + '/orders', payload);
    const id = created.order.id;
    check('C02-2', '下单后明细条数', created.order.items.length, 2);
    check('C02-3', '订单锁定下单时的地址快照', created.order.delivery.address, 'Dorm 2');
    check('C02-4', '订单初始支付状态', created.order.delivery.payment_status, 'unpaid');
    check('C02-5', '订单总额按分计算 2×1990+1990', created.order.total_cents, 5970);
    check('C02-6', '同 request_key 重试返回同一单', (await call(alice, C + '/orders', payload)).order.id, id);
    check('C02-7', '同 key 换地址重试被拒', (await alice.post(C + '/orders', { data: { ...payload, address_id: first } })).status(), 409);
    await call(alice, C + '/addresses/' + first + '/default', {});
    const afterSwitch = (await call(alice, C + '/orders')).orders;
    check('C02-8', '改默认地址不影响已有订单快照', afterSwitch[0].delivery.address, 'Dorm 2');
    check('C02-9', 'C 配送订单不进 B 订单列表', (await call(alice, '/api/b/orders')).orders.length, 0);
    check('C02-10', '下单即预留库存 [总量,预留,可购]', await stock(cup), [2, 2, 0]);

    // ============ C03 演示回执 ============
    log('');
    log('===== C03 演示回执：支付门槛 / 精确金额 / 幂等 / 状态门禁 =====');
    const state = (action, extra = {}, expected = 200) => call(seller, '/api/b/seller/orders/' + id, { action, ...extra }, expected);
    check('C03-1', '未支付时卖家不能确认订单', (await seller.post('/api/b/seller/orders/' + id, { data: { action: 'confirm' } })).status(), 409);
    check('C03-2', '他人不能代付', (await bob.post(C + '/orders/' + id + '/pay', { data: { method: 'alipay' } })).status(), 404);
    check('C03-3', '不支持的支付方式被拒', (await alice.post(C + '/orders/' + id + '/pay', { data: { method: 'unsupported' } })).status(), 400);
    const pay = await call(alice, C + '/orders/' + id + '/pay', { method: 'alipay' });
    check('C03-4', '回执金额与订单总额一致', pay.total_cents, 5970);
    check('C03-5', '回执支付状态', pay.payment_status, 'paid');
    check('C03-6', '重复支付返回同一回执号', (await call(alice, C + '/orders/' + id + '/pay', { method: 'alipay' })).payment_ref, pay.payment_ref);
    check('C03-7', '已支付后更换支付方式被拒', (await alice.post(C + '/orders/' + id + '/pay', { data: { method: 'wechat' } })).status(), 409);
    await state('confirm');
    await state('ready');
    const flow = (await call(alice, C + '/orders')).orders.find(o => o.id === id);
    check('C03-8', '支付后订单可推进到备货完成', flow.status, 'ready');

    log('');
    log(`合计 ${records.filter(r => r.ok).length} / ${records.length} 项断言通过`);
    await writeFile(join(outDir, 'c01-c03-复核日志.txt'), lines.join('\n') + '\n', 'utf8');
    await writeFile(join(outDir, 'c01-c03-复核.json'), JSON.stringify({
        generated: new Date().toISOString(), jar: 'backend-java/target/online-shopping.jar',
        passed: records.filter(r => r.ok).length, total: records.length, records
    }, null, 2), 'utf8');
} finally {
    await Promise.all(sessions.map((c) => c.dispose()));
    await stop();
    await rm(work, { recursive: true, force: true });
}
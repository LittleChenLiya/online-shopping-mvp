import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdtemp, mkdir, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';

const { chromium, request } = await import(process.env.SHOP_PLAYWRIGHT || 'playwright');
const work = await mkdtemp(join(tmpdir(), 'challenge-c-'));
const output = process.env.SHOP_TEST_OUTPUT || 'docs/review-05/evidence';
await mkdir(output, { recursive: true });
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java';
const sessions = [];
let app, browser, base;
let passed = 0;

async function start() {
    app = spawn(java, ['-Dfile.encoding=UTF-8', '-jar', 'backend-java/target/online-shopping.jar',
        '--server.port=0', '--server.address=127.0.0.1', '--shop.db-path=' + join(work, 'shop.db'),
        '--shop.initial-password=seller12345']);
    let log = '';
    app.stdout.on('data', chunk => { log += chunk; });
    app.stderr.on('data', chunk => { log += chunk; });
    app.on('error', error => { log += error.message; });
    for (let i = 0; i < 150; i++) {
        const match = log.match(/Tomcat started on port (\d+)/);
        if (match && log.includes('Started ShopApplication')) {
            base = 'http://127.0.0.1:' + match[1];
            return;
        }
        if (app.exitCode !== null) break;
        await delay(200);
    }
    throw new Error(log);
}

async function stop() {
    if (!app?.pid || app.exitCode !== null || app.signalCode !== null) return;
    const exited = once(app, 'exit');
    app.kill();
    await exited;
}

async function client(state) {
    const context = await request.newContext({
        baseURL: base, storageState: state, extraHTTPHeaders: { 'X-Requested-With': 'ShopApp' }
    });
    sessions.push(context);
    return context;
}

async function call(context, path, data, expected = 200) {
    const response = data === undefined ? await context.get(path) : await context.post(path, { data });
    const body = await response.text();
    assert.equal(response.status(), expected, path + ': ' + body);
    return JSON.parse(body);
}

function pass(id, text) {
    console.log(id + ' PASS ' + text);
    passed++;
}

const account = (username) => ({ username, password: 'initial12345', phone: '13800000000', default_location: 'Library' });
const route = '/api/c';
const dataImage = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jSioAAAAASUVORK5CYII=';

try {
    await start();
    const guest = await client(), seller = await client(), alice = await client(), bob = await client();
    await call(seller, '/api/login', { username: 'seller', password: 'seller12345' });
    for (const [user, name] of [[alice, 'c-alice'], [bob, 'c-bob']]) {
        await call(user, '/api/a/customer/register', account(name));
        await call(user, '/api/a/customer/login', account(name));
    }
    const parent = (await call(seller, '/api/a/seller/categories', {name:'Workshop'})).id;
    const leaf = (await call(seller, '/api/a/seller/categories', {name:'Ceramics',parent_id:parent})).id;
    async function publish(name, stock) {
        return (await call(seller, '/api/a/seller/products', {
            name, stock, price:'19.90', description:'Test', category_id:leaf, images:[dataImage]
        })).id;
    }
    const cup = await publish('Delivery mug', 2);
    const bowl = await publish('Delivery bowl', 2);
    const add = (user, id, quantity = 1) => call(user, '/api/b/cart', {product_id:id, quantity});
    const stock = async id => {
        const {product} = await call(guest, '/api/a/products/' + id);
        return [product.stock, product.reserved, product.available];
    };
    const addr = (user, address) => call(user, route + '/addresses', {recipient:'Customer', phone:'13800000000', address});
    const state = (id, action, extra = {}, expected = 200) =>
        call(seller, '/api/b/seller/orders/' + id, {action, ...extra}, expected);
    const orders = async user => (await call(user, route+'/orders')).orders;

    await call(guest, route+'/addresses', undefined, 401);
    const first = (await addr(alice, 'Dorm 1')).id;
    const second = (await addr(alice, 'Dorm 2')).id;
    const other = (await addr(bob, 'Dorm 3')).id;
    await call(bob, route+'/addresses/'+second+'/default', {}, 404);
    await call(alice, route+'/addresses/'+second+'/default', {});
    assert.deepEqual((await call(alice, route+'/addresses')).addresses.map(a=>[a.id,a.is_default]), [[second,1],[first,0]]);
    assert.deepEqual((await call(bob, route+'/addresses')).addresses.map(a=>a.id), [other]);
    pass('C01', 'address authentication, default switch and account isolation');

    await add(alice, cup, 2); await add(alice, bowl);
    const data = {product_ids:[cup,bowl], address_id:second, request_key:crypto.randomUUID()};
    await call(alice, route+'/orders', {...data,address_id:other},404);
    const {order} = await call(alice, route+'/orders', data);
    const id = order.id;
    assert.equal(order.items.length, 2);
    assert.equal(order.delivery.address, 'Dorm 2');
    assert.equal(order.delivery.payment_status,'unpaid');
    assert.equal((await call(alice, route+'/orders', data)).order.id,id);
    await call(alice, route+'/orders', {...data,address_id:first},409);
    await call(alice, route+'/addresses/'+first+'/default',{});
    assert.equal((await orders(alice))[0].delivery.address,'Dorm 2');
    assert.equal((await call(alice,'/api/b/orders')).orders.length,0);
    assert.deepEqual(await stock(cup),[2,2,0]);
    pass('C02','delivery snapshot, multi-item checkout, retry and shared reservation');

    await state(id,'confirm',{},409);
    await call(bob,route+'/orders/'+id+'/pay',{method:'alipay'},404);
    await call(alice,route+'/orders/'+id+'/pay',{method:'unsupported'},400);
    const pay=await call(alice,route+'/orders/'+id+'/pay',{method:'alipay'});
    assert.equal(pay.total_cents,5970);
    assert.equal((await call(alice,route+'/orders/'+id+'/pay',{method:'alipay'})).payment_ref,pay.payment_ref);
    await call(alice,route+'/orders/'+id+'/pay',{method:'wechat'},409);
    await state(id,'confirm'); await state(id,'ready');
    pass('C03','demo payment, exact total, idempotency and payment gate');

    await state(id,'ship',{},400);
    assert.deepEqual(await stock(cup),[2,2,0]);
    await state(id,'ship',{carrier:'SF',tracking_number:'SF-DEMO-001'});
    await call(bob,route+'/orders/'+id+'/tracking',undefined,404);
    const track = async()=> (await call(alice,route+'/orders/'+id+'/tracking')).tracking;
    assert.equal((await track()).tracking_number,'SF-DEMO-001');
    await state(id,'complete',{},409);
    const tracking = route+'/seller/orders/'+id+'/tracking';
    await call(seller,tracking,{status:'delivered'},409);
    await call(seller,tracking,{status:'in_transit'});
    await call(seller,tracking,{status:'delivered'});
    assert.equal((await track()).tracking_status,'delivered');
    await state(id,'complete');
    pass('C04','shipment and tracking order, signature gate and owner lookup');

    const file = route+'/orders/'+id+'/service-cases';
    const formData = {product_id:cup,title:'Handle issue',description:'Issue photo',image:dataImage};
    await call(bob,file,formData,404);
    const requestItem = await call(alice,file,formData);
    await call(alice,file,formData,409);
    const resolve = route+'/seller/service-cases/'+requestItem.id;
    await call(bob,resolve,{result:'refund',resolution:'invalid'},401);
    await call(seller,resolve,{result:'return_refund',resolution:'not received'},409);
    await call(seller,resolve,{result:'return_refund',resolution:'received',received_return:true});
    await call(seller,resolve,{result:'return_refund',resolution:'repeat',received_return:true},409);
    assert.deepEqual(await stock(cup),[2,0,2]);
    const bowlCase = await call(alice,file,{product_id:bowl,title:'Cosmetic issue',description:'Agreed refund'});
    await call(seller,route+'/seller/service-cases/'+bowlCase.id,{result:'refund',resolution:'without return'});
    assert.deepEqual(await stock(bowl),[1,0,1]);
    const cases = (await call(alice,route+'/service-cases')).cases;
    assert.equal(cases.find(item=>item.id===requestItem.id).refund_cents,3980);
    assert.equal(cases.find(item=>item.id===requestItem.id).image,dataImage);
    assert.equal(cases.find(item=>item.id===bowlCase.id).refund_cents,1990);
    assert.equal((await call(bob,route+'/service-cases')).cases.length,0);
    pass('C05','item after-sales, photo, refund snapshot and exact-once stock restoration');

    async function buy(user, address, quantity) {
        await add(user, cup, quantity);
        return call(user,route+'/orders',{product_ids:[cup],address_id:address,request_key:crypto.randomUUID()});
    }
    const race = await Promise.all([buy(alice,first,2),buy(bob,other,2)]);
    assert.equal(race.filter(result=>result.created).length,1);
    const winner=race[0].created?alice:bob;
    const racingOrder=race.find(result=>result.created).order.id;
    assert.deepEqual(await stock(cup),[2,2,0]);
    await call(winner,route+'/orders/'+racingOrder+'/pay',{method:'bank_card'});
    const cancelled = await call(winner,'/api/b/orders/'+racingOrder,{action:'cancel'});
    assert.equal(cancelled.order.delivery.payment_status,'refunded');
    assert.deepEqual(await stock(cup),[2,0,2]);
    pass('C06','concurrent last stock reservation, paid cancellation refunds and releases reservation');

    const aliceStorage=await alice.storageState(), sellerStorage=await seller.storageState();
    await stop(); await start();
    const newAlice=await client(aliceStorage);
    assert.equal((await orders(newAlice)).find(o=>o.id===id).delivery.tracking_status,'delivered');
    assert.equal((await call(newAlice,route+'/service-cases')).cases.length,2);
    assert.equal((await call(newAlice,route+'/addresses')).addresses.length,2);
    pass('C07','SQLite restart preserves addresses, payment, delivery and service results');

    browser=await chromium.launch({channel:process.env.SHOP_BROWSER || 'msedge'});
    const customerUI=await browser.newContext({storageState:aliceStorage,viewport:{width:1366,height:900}});
    const sellerUI=await browser.newContext({storageState:sellerStorage,viewport:{width:1366,height:900}});
    const customerPage=await customerUI.newPage();
    const sellerPage=await sellerUI.newPage();
    const errors=[];
    for (const page of [customerPage,sellerPage]) page.on('pageerror', error=>errors.push(error.message));
    assert.equal((await customerPage.goto(base+'/challenge-c#addresses')).status(), 200);
    await customerPage.getByRole('heading',{name:'收货地址',exact:true}).waitFor();
    await customerPage.getByRole('heading',{name:'Customer · 默认地址'}).waitFor();
    await customerPage.screenshot({path:join(output,'01-addresses.png'),fullPage:true});
    await customerPage.getByRole('link',{name:'我的订单',exact:true}).click();
    await customerPage.getByRole('heading',{name:'订单 #'+id+' · 交易完成'}).waitFor();
    await customerPage.getByText('SF-DEMO-001',{exact:false}).waitFor();
    await customerPage.screenshot({path:join(output,'02-delivery-order.png'),fullPage:true});
    assert.equal((await sellerPage.goto(base+'/challenge-c#seller-service')).status(), 200);
    await sellerPage.getByRole('heading',{name:'售后处理',exact:true}).waitFor();
    await sellerPage.getByRole('heading',{name:'Handle issue',exact:true}).waitFor();
    await sellerPage.screenshot({path:join(output,'03-seller-service.png'),fullPage:true});
    assert.deepEqual(errors,[]);
    pass('C08','Edge address, delivery order and seller service pages without script errors');
    console.log(passed + '/8 passed');
} finally {
    await browser?.close();
    await Promise.all(sessions.map(context=>context.dispose()));
    await stop();
    await rm(work, {recursive:true,force:true});
}

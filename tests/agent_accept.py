"""Run against a disposable database. No real customer, model or seller credentials."""
import json, os, re, sqlite3, subprocess, tempfile, time, uuid, secrets, socket
from urllib.request import Request, build_opener, HTTPCookieProcessor
from urllib.error import HTTPError
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor

root=Path(__file__).resolve().parents[1]
jar=root/'backend-java/target/online-shopping.jar'
key=secrets.token_hex(24)
client=build_opener(HTTPCookieProcessor())
with socket.socket() as s:
    s.bind(('127.0.0.1',0))
    port=s.getsockname()[1]
url='http://127.0.0.1:'+str(port)
def call(path,data=None,status=200,method=None,k=None,auth=key):
    headers={'API-Version':'2026-11-19','Idempotency-Key':k or str(uuid.uuid4()),
             'Content-Type':'application/json','Authorization':'Bearer '+auth}
    if path.startswith('/api/') and not path.startswith('/api/agent/'):
        headers['X-Requested-With']='ShopApp'
    req=Request(url+path,None if data is None else json.dumps(data).encode(),headers,method=method)
    try:r=client.open(req,timeout=15)
    except HTTPError as err:r=err
    payload=json.loads(r.read())
    assert r.code==status,(path,r.code,payload)
    if r.headers.get('Idempotent-Replayed'):assert r.headers['Idempotent-Replayed']=='true'
    print(r.code,req.get_method(),path,'replay' if r.headers.get('Idempotent-Replayed') else '',flush=True)
    return payload

def run():
    for _ in range(120):
        if proc.poll() is not None:raise RuntimeError(log.read_text(errors='replace')[-1200:])
        try:
            if client.open(url+'/challenge-c').status==200:break
        except OSError:time.sleep(.2)
    con=sqlite3.connect(db,timeout=10,isolation_level=None)
    con.execute("insert into a_categories(name) values('水具')")
    con.executemany("insert into a_products(name,description,price_cents,category_id,stock,listed) values(?,?,8900,1,?,1)",
        [('黑杯','500ml',5),('白杯','300ml',1)])
    def stock():return con.execute('select stock from a_products order by id').fetchall()
    feed='/api/agent/feed'
    call(feed,status=401,auth='wrong')
    assert 'carts' in call('/.well-known/acp.json')['endpoints']
    call(feed+'?size=101',status=400)
    assert call(feed+'?page=2&size=1')['products'][0]['name']=='白杯'
    lines={'line_items':[{'id':'1','quantity':2}]}
    feed_item=call(feed)['products'][0]
    assert feed_item['id']=='1' and feed_item['sku']=='G12-1'
    for endpoint in ['/carts','/checkout_sessions']:
        result=call(endpoint,{'line_items':[{'id':feed_item['sku'],'quantity':1}]},201)
        line=result['line_items'][0]
        assert line.get('item',line)['id']==feed_item['id']
        call(endpoint+'/'+result['id']+'/cancel',{})
        call(endpoint,{'line_items':[{'id':'1','quantity':1},{'id':'G12-1','quantity':1}]},400)
    print('PASS Feed id, SKU normalization and duplicate rejection')
    c='/carts/'+call('/carts',lines,201)['id']
    assert call(c)['totals'][0]['amount']==17800
    assert call(c,{'line_items':[]},method='PUT')['line_items']==[]
    call(c+'/cancel',{})
    call(c,status=404)
    sessions='/checkout_sessions'
    def create(items=lines):return sessions+'/'+call(sessions,items,201)['id']
    first=create()
    call(first+'/cancel',{})
    call(first+'/cancel',{},405)
    session=create({'line_items':lines['line_items']+[{'id':'2','quantity':2}]})
    done=session+'/complete'
    call(done,{},400)
    mobile={'phone':'13800000001'}
    buyer={'buyer':mobile}
    assert call(done,buyer,409)['code']=='STOCK_NOT_ENOUGH'
    assert stock()==[(5,),(1,)] and call(session)['status']=='in_progress'
    call(session,lines)
    assert stock()==[(5,),(1,)]
    k=str(uuid.uuid4())
    with ThreadPoolExecutor(2) as pool:
        orders=list(pool.map(lambda _:call(done,buyer,k=k),range(2)))
    assert orders[0]==orders[1] and stock()==[(3,),(1,)]
    oid=orders[0]['order']['id']
    assert call(done,buyer,409)['order']['id']==oid
    assert call(feed)['products'][0]['stock']==3
    assert con.execute('select count(*) from b_orders').fetchone()[0]==1
    call('/api/mobile/code',mobile)
    code=re.search(r'0001\s*·\s*(\d{6})',log.read_text('utf8',errors='replace'))[1]
    login=dict(mobile,code=code)
    call('/api/mobile/login',login)
    call('/api/mobile/login',login,400)
    assert session.split('/')[-1] in json.dumps(call('/api/c/orders'))
    call('/api/c/orders/'+oid+'/pay',{'method':'wechat'})
    call('/api/login',{'username':'seller','password':pw})
    sell='/api/b/seller/orders/'+oid
    call(sell,{'action':'confirm'},409)
    call('/api/mobile/address/'+oid,dict(mobile,recipient='测试客户',address='校内测试地址'))
    for act in ['confirm','ready','ship']:
        call(sell,dict(action=act,carrier='顺丰',tracking_number='SF123456789'))
    assert stock()==[(3,),(1,)]
    second=call(create()+'/complete',buyer)['order']['id']
    call('/api/b/orders/'+second,{'action':'cancel'})
    assert stock()==[(3,),(1,)]
    third=call(create()+'/complete',buyer)['order']['id']
    con.execute('update ap_orders set expires=0 where order_id=?',(third,))
    call('/api/c/orders/'+third+'/pay',{'method':'wechat'},409)
    call('/api/agent/chat',{'question':'能刻字吗','session_id':'test','context':{'product_id':'1'}},503)
    for _ in range(36):
        if stock()==[(3,),(1,)]:break
        time.sleep(1)
    assert stock()==[(3,),(1,)] and con.execute('select status from b_orders where id=?',(third,)).fetchone()[0]=='cancelled'
    if os.getenv('AGENT_UI')=='1':
        call(create()+'/complete',{'buyer':{'phone':'13800000002'}})
        output=root/'evidence'
        output.mkdir(exist_ok=True)
        subprocess.run(['node',str(root/'tests/agent_ui.cjs'),url,str(log),str(output)],check=True)
    con.close()
    print('PASS local HTTP + SQLite. Expiry simulated via DB. Chat failure only. No public or model verification.')

with tempfile.TemporaryDirectory() as work:
    db=Path(work)/'shop.db'
    log=Path(work)/'run.log'
    pw='Test9'+secrets.token_hex(6)
    env=dict(os.environ,SHOP_DB_PATH=str(db),SHOP_PORT=str(port),SHOP_HOST='127.0.0.1',AGENT_KEY=key,
             SHOP_PUBLIC_URL=url,SHOP_INITIAL_PASSWORD=pw,DASHSCOPE_API_KEY='')
    with log.open('wb') as f:
        proc=subprocess.Popen(['java','-Dfile.encoding=UTF-8','-jar',str(jar)],cwd=work,env=env,stdout=f,stderr=f)
        try:run()
        finally:proc.terminate();proc.wait(timeout=10)

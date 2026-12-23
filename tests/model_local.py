import os,sys,subprocess,tempfile,time,sqlite3,socket,secrets,urllib.request,json,uuid,getpass
from pathlib import Path
root=Path(__file__).resolve().parents[1]
key=os.getenv('DASHSCOPE_API_KEY') or getpass.getpass('阿里云百炼北京区 API Key（隐藏输入，粘贴后回车）：').strip()
if not key:sys.exit('Empty key')
out=root/'evidence/model.txt'
out.parent.mkdir(exist_ok=True)
def emit(s):
    print(s,flush=True)
    with out.open('a',encoding='utf8') as f:print(s,file=f)
out.write_text('Qwen · '+time.strftime('%Y-%m-%d %H:%M:%S')+' · '+os.getenv('DASHSCOPE_MODEL','qwen-plus')+'\n','utf8')
with socket.socket() as s:
    s.bind(('127.0.0.1',0))
    port=s.getsockname()[1]
base='http://127.0.0.1:'+str(port)
with tempfile.TemporaryDirectory() as tmp:
    db=Path(tmp)/'demo.db'
    token=secrets.token_hex(32)
    env=dict(os.environ,SHOP_HOST='127.0.0.1',SHOP_PORT=str(port),AGENT_KEY=token,DASHSCOPE_API_KEY=key,SHOP_DB_PATH=str(db))
    with (Path(tmp)/'run.log').open('wb') as log:
        p=subprocess.Popen(['java','-Dfile.encoding=UTF-8','-jar',str(root/'backend-java/target/online-shopping.jar')],env=env,cwd=tmp,stdout=log,stderr=log)
        try:
            for i in range(100):
                try:
                    if urllib.request.urlopen(base+'/challenge-c',timeout=2).status==200:break
                except OSError:time.sleep(.25)
            c=sqlite3.connect(db,isolation_level=None)
            c.execute("INSERT INTO a_categories(name) VALUES('水具')")
            c.execute("INSERT INTO a_products(name,description,price_cents,category_id,stock,listed) VALUES('演示保温杯','500ml，316不锈钢，可刻字，最多8个汉字，工期增加3天。',8900,1,5,1)")
            c.close()
            emit('虚构商品 · 演示保温杯，500ml，316不锈钢，可刻字，最多8个汉字，工期增加3天。')
            for q in ['可以刻多少个字？要加几天？','商品破损如何申请售后？','容量、材质和保温时长分别是多少？']:
                t=time.time()
                req=urllib.request.Request(base+'/api/agent/chat',json.dumps(dict(session_id=str(uuid.uuid4()),question=q,context=dict(product_id='1',history=[]))).encode(),headers={'Content-Type':'application/json','API-Version':'2026-11-19','Idempotency-Key':str(uuid.uuid4()),'Authorization':'Bearer '+token})
                try:
                    with urllib.request.urlopen(req,timeout=26) as r:
                        emit(q+'  HTTP 200 / %.2fs'%(time.time()-t))
                        emit(json.load(r)['answer'].replace(key,'[redacted]'))
                except urllib.error.HTTPError as e:
                    emit('HTTP '+str(e.code))
                    for line in (Path(tmp)/'run.log').read_text('utf8',errors='ignore').splitlines():
                        if line.startswith('DashScope HTTP '):emit(line)
                    break
            else:emit('3/3 HTTP 200')
        finally:p.terminate();p.wait()

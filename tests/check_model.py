"""Opt-in model check, three real calls via the local merchant. Use only public product data."""
import json,sys,os,uuid,urllib.request
if len(sys.argv)!=2:
    sys.exit('python tests/check_model.py PRODUCT_ID')
base='http://127.0.0.1:'+os.getenv('SHOP_PORT','8006')
for q in ('支持刻字定制吗？','收到破损商品如何申请售后？','这款商品的规格是什么？'):
    req=urllib.request.Request(base+'/api/agent/chat',json.dumps(dict(session_id=str(uuid.uuid4()),question=q,
        context=dict(product_id=sys.argv[1],history=[]))).encode(),headers={'Authorization':'Bearer '+os.environ['AGENT_KEY'],
        'API-Version':'2026-11-19','Idempotency-Key':str(uuid.uuid4()),'Content-Type':'application/json'})
    with urllib.request.urlopen(req,timeout=25) as r:
        print(q,json.load(r)['answer'])
print('请逐项核对真实商品资料、商家承诺与售后规则。')

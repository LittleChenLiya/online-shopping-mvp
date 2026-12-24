"""Run against a disposable database. No real customer, model or seller credentials."""

import json, os, re, sqlite3, subprocess, tempfile, time, uuid, secrets, socket
from urllib.request import Request, build_opener, HTTPCookieProcessor
from urllib.error import HTTPError
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor

if not __debug__:
    raise SystemExit("请关闭 Python 优化模式后重试")
root = Path(__file__).resolve().parents[3]
jar = root / "backend-java/target/online-shopping.jar"
key = secrets.token_hex(24)
client = build_opener(HTTPCookieProcessor())
with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = s.getsockname()[1]
url = "http://127.0.0.1:" + str(port)


def call(
    path, data=None, status=200, method=None, k=None, auth=key, version="2026-11-19"
):
    headers = {
        "API-Version": version,
        "Idempotency-Key": k or str(uuid.uuid4()),
        "Content-Type": "application/json",
        "Authorization": "Bearer " + auth,
    }
    if path.startswith("/api/") and not path.startswith("/api/agent/"):
        headers["X-Requested-With"] = "ShopApp"
    req = Request(
        url + path,
        None if data is None else json.dumps(data).encode(),
        headers,
        method=method,
    )
    try:
        r = client.open(req, timeout=15)
    except HTTPError as err:
        r = err
    payload = json.loads(r.read())
    assert r.code == status, (path, r.code, payload)
    if r.headers.get("Idempotent-Replayed"):
        assert r.headers["Idempotent-Replayed"] == "true"
    print(
        r.code,
        req.get_method(),
        path,
        "replay" if r.headers.get("Idempotent-Replayed") else "",
        flush=True,
    )
    return payload


def run():
    for _ in range(120):
        if proc.poll() is not None:
            raise RuntimeError(log.read_text(errors="replace")[-1200:])
        try:
            if client.open(url + "/challenge-c").status == 200:
                break
        except OSError:
            time.sleep(0.2)
    con = sqlite3.connect(db, timeout=10, isolation_level=None)
    con.execute("insert into a_categories(name) values('水具')")
    con.executemany(
        "insert into a_products(name,description,price_cents,category_id,stock,listed) values(?,?,8900,1,?,1)",
        [("黑杯", "500ml", 5), ("白杯", "300ml", 1)],
    )

    def stock():
        return con.execute("select stock from a_products order by id").fetchall()

    feed = "/api/agent/feed"
    sql = con.execute

    def count():
        return sql("select count(*) from b_orders").fetchone()[0]

    def items(q, i="1"):
        return dict(line_items=[dict(id=i, quantity=q)])

    def put(data, status=200):
        return call(c, data, status, method="PUT")

    lines = items(2)
    both = dict(line_items=lines["line_items"] + items(1, "2")["line_items"])
    empty = dict(line_items=[])
    mobile = dict(phone="13800000001")
    buyer = dict(buyer=mobile)
    sessions = "/checkout_sessions"

    def create(data=lines):
        return sessions + "/" + call(sessions, data, 201)["id"]

    print("检查 A01 发现服务", flush=True)
    assert set(call("/.well-known/acp.json")["endpoints"]) >= {
        "product_feed",
        "carts",
        "checkout_sessions",
        "chat",
    }
    print("PASS A01 发现服务")
    print("检查 A02 拒绝错误凭证", flush=True)
    assert call(feed, status=401, auth="wrong")["code"] == "UNAUTHORIZED"
    print("PASS A02 拒绝错误凭证")
    print("检查 A03 校验协议版本", flush=True)
    assert call(feed, status=400, version="old")["param"] == "API-Version"
    print("PASS A03 校验协议版本")
    print("检查 A04 校验请求键", flush=True)
    assert call("/carts", lines, 400, k="abc")["param"] == "Idempotency-Key"
    print("PASS A04 校验请求键")
    print("检查 A05 默认分页", flush=True)
    f = call(feed)
    assert (f["page"], f["size"], f["total"]) == (1, 50, 2)
    print("PASS A05 默认分页")
    print("检查 A06 商品资料", flush=True)
    p = f["products"][0]
    assert [
        p[x] for x in ["name", "sku", "category", "description", "price", "stock"]
    ] == ["黑杯", "G12-1", "水具", "500ml", 8900, 5]
    print("PASS A06 商品资料")
    print("检查 A07 翻页排序", flush=True)
    assert [p["name"] for p in call(feed + "?page=2&size=1")["products"]] == ["白杯"]
    print("PASS A07 翻页排序")
    print("检查 A08 空页", flush=True)
    assert call(feed + "?page=3&size=1")["products"] == []
    print("PASS A08 空页")
    print("检查 A09 页码下限", flush=True)
    call(feed + "?page=0", status=400)
    print("PASS A09 页码下限")
    print("检查 A10 每页上限", flush=True)
    call(feed + "?size=100")
    call(feed + "?size=101", status=400)
    print("PASS A10 每页上限")
    print("检查 A11 下架过滤", flush=True)
    sql("update a_products set listed=0 where id=2")
    assert [x["name"] for x in call(feed)["products"]] == ["黑杯"]
    sql("update a_products set listed=1 where id=2")
    print("PASS A11 下架过滤")
    print("检查 A12 售罄过滤", flush=True)
    sql("update a_products set stock=0 where id=2")
    assert call(feed)["total"] == 1 and call(feed)["products"][0]["name"] == "黑杯"
    sql("update a_products set stock=1 where id=2")
    print("PASS A12 售罄过滤")
    print("检查 A13 创建购物车", flush=True)
    k = str(uuid.uuid4())
    a = call("/carts", lines, 201, k=k)
    c = "/carts/" + a["id"]
    assert a["id"].startswith("cart_") and a["currency"] == "CNY"
    print("PASS A13 创建购物车")
    print("检查 A14 重试创建", flush=True)
    assert call("/carts", lines, 201, k=k) == a
    print("PASS A14 重试创建")
    print("检查 A15 拒绝改参重试", flush=True)
    call("/carts", items(1), 400, k=k)
    print("PASS A15 拒绝改参重试")
    print("检查 A16 读取明细", flush=True)
    r = call(c)["line_items"][0]
    assert (
        r["item"]["id"],
        r["quantity"],
        r["item"]["unit_amount"],
        r["totals"][0]["amount"],
    ) == ("1", 2, 8900, 17800)
    print("PASS A16 读取明细")
    print("检查 A17 跨行汇总", flush=True)
    assert [t["amount"] for t in put(both)["totals"]] == [26700, 26700]
    print("PASS A17 跨行汇总")
    print("检查 A18 删除单行", flush=True)
    put(lines)
    assert [x["item"]["id"] for x in call(c)["line_items"]] == ["1"]
    print("PASS A18 删除单行")
    print("检查 A19 调整数量", flush=True)
    put(items(1))
    assert call(c)["totals"][-1]["amount"] == 8900
    print("PASS A19 调整数量")
    print("检查 A20 价格快照", flush=True)
    sql("update a_products set price_cents=9000 where id=1")
    assert call(c)["totals"][0]["amount"] == 8900
    print("PASS A20 价格快照")
    print("检查 A21 更新重算", flush=True)
    assert put(items(1))["totals"][0]["amount"] == 9000
    sql("update a_products set price_cents=8900 where id=1")
    print("PASS A21 更新重算")
    print("检查 A22 数量上限", flush=True)
    assert put(items(1000000))["totals"][0]["amount"] == 8900000000
    print("PASS A22 数量上限")
    print("检查 A23 拒绝非法数量", flush=True)
    for q in [0, -1, 1.5, "2", 1000001]:
        put(items(q), 400)
    print("PASS A23 拒绝非法数量")
    print("检查 A24 重复商品", flush=True)
    put(dict(line_items=lines["line_items"] * 2), 400)
    print("PASS A24 重复商品")
    print("检查 A25 不存在的商品", flush=True)
    assert put(items(1, "999"), 404)["code"] == "PRODUCT_NOT_FOUND"
    print("PASS A25 不存在的商品")
    print("检查 A26 币种限制", flush=True)
    put(dict(lines, currency="USD"), 400)
    print("PASS A26 币种限制")
    print("检查 A27 失败保持原值", flush=True)
    assert call(c)["line_items"][0]["quantity"] == 1000000
    print("PASS A27 失败保持原值")
    print("检查 A28 明细行数上限", flush=True)
    sql(
        "insert into a_products(name,description,price_cents,category_id,stock,listed) select printf('样品%d',n),'测试',100,1,1,1 from (with recursive t(n) as (select 3 union all select n+1 from t where n<101) select n from t)"
    )
    rows = [dict(id=str(i), quantity=1) for i in range(1, 102)]
    assert len(put(dict(line_items=rows[:100]))["line_items"]) == 100
    print("PASS A28 明细行数上限")
    print("检查 A29 超过行数上限", flush=True)
    put(dict(line_items=rows), 400)
    assert len(call(c)["line_items"]) == 100
    sql("delete from a_products where id>2")
    print("PASS A29 超过行数上限")
    print("检查 A30 清空并复用", flush=True)
    put(empty)
    e = call(c)
    assert e["line_items"] == [] and e["totals"][-1]["amount"] == 0
    assert put(lines)["id"] == a["id"]
    print("PASS A30 清空并复用")
    print("检查 A31 取消购物车", flush=True)
    assert call(c + "/cancel", {})["totals"][0]["amount"] == 17800
    call(c, status=404)
    print("PASS A31 取消购物车")
    print("检查 A32 试算隔离", flush=True)
    assert stock() == [(5,), (1,)] and count() == 0
    print("PASS A32 试算隔离")
    print("检查 A33 非空约束", flush=True)
    call(sessions, empty, 400)
    print("PASS A33 非空约束")
    print("检查 A34 新建会话", flush=True)
    s = create()
    v = call(s)
    assert v["id"].startswith("cs_") and v["status"] == "in_progress"
    print("PASS A34 新建会话")
    print("检查 A35 明细复核", flush=True)
    assert (
        v["line_items"][0]["unit_price"],
        v["line_items"][0]["line_total"],
        v["totals"][0]["amount"],
    ) == (8900, 17800, 17800)
    print("PASS A35 明细复核")
    print("检查 A36 操作入口", flush=True)
    assert {x["rel"] for x in v["links"]} == {"self", "complete", "cancel"}
    print("PASS A36 操作入口")
    print("检查 A37 禁止清空结算", flush=True)
    call(s, empty, 400)
    assert call(s)["line_items"] == v["line_items"]
    print("PASS A37 禁止清空结算")
    print("检查 A38 取消结算", flush=True)
    call(s + "/cancel", {})
    v = call(s)
    assert v["status"] == "canceled" and [i["rel"] for i in v["links"]] == ["self"]
    print("PASS A38 取消结算")
    print("检查 A39 终态保护", flush=True)
    call(s + "/cancel", {}, 405)
    call(s, lines, 405)
    call(s + "/complete", buyer, 405)
    print("PASS A39 终态保护")
    print("检查 A40 买家必填", flush=True)
    s = create(dict(line_items=lines["line_items"] + items(2, "2")["line_items"]))
    done = s + "/complete"
    call(done, {}, 400)
    assert count() == 0
    print("PASS A40 买家必填")
    print("检查 A41 缺货提示", flush=True)
    assert call(done, buyer, 409)["code"] == "STOCK_NOT_ENOUGH"
    print("PASS A41 缺货提示")
    print("检查 A42 整单回滚", flush=True)
    assert (
        stock() == [(5,), (1,)] and count() == 0 and call(s)["status"] == "in_progress"
    )
    print("PASS A42 整单回滚")
    print("检查 A43 修正缺货明细", flush=True)
    assert call(s, lines)["totals"][0]["amount"] == 17800 and stock() == [(5,), (1,)]
    print("PASS A43 修正缺货明细")
    print("检查 A44 并发防重", flush=True)
    k = str(uuid.uuid4())
    pool = ThreadPoolExecutor(2)
    orders = list(pool.map(lambda _: call(done, buyer, k=k), range(2)))
    pool.shutdown()
    assert orders[0] == orders[1] and count() == 1
    print("PASS A44 并发防重")
    print("检查 A45 完成回执", flush=True)
    o = orders[0]["order"]
    oid = o["id"]
    assert (
        orders[0]["status"] == "completed"
        and o["checkout_session_id"] == s.split("/")[-1]
        and o["permalink_url"].endswith("order=" + oid)
    )
    print("PASS A45 完成回执")
    print("检查 A46 库存同步", flush=True)
    assert call(feed)["products"][0]["stock"] == 3 and stock() == [(3,), (1,)]
    print("PASS A46 库存同步")
    print("检查 A47 换键重复完成", flush=True)
    assert call(done, buyer, 409)["order"]["id"] == oid and count() == 1
    print("PASS A47 换键重复完成")
    print("检查 A48 手机号格式", flush=True)
    call("/api/mobile/code", dict(phone="123"), 400)
    print("PASS A48 手机号格式")
    print("检查 A49 错误次数上限", flush=True)
    m = dict(phone="13800000003")
    call("/api/mobile/code", m)
    otp = re.search(r"0003\s*·\s*(\d{6})", log.read_text("utf8", errors="replace"))[1]
    wrong = "000001" if otp == "000000" else "000000"
    for _ in range(5):
        call("/api/mobile/login", dict(m, code=wrong), 400)
    call("/api/mobile/login", dict(m, code=otp), 400)
    print("PASS A49 错误次数上限")
    print("检查 A50 发送验证码", flush=True)
    call("/api/mobile/code", mobile)
    code = re.search(r"0001\s*·\s*(\d{6})", log.read_text("utf8", errors="replace"))[1]
    print("PASS A50 发送验证码")
    print("检查 A51 限制重发", flush=True)
    call("/api/mobile/code", mobile, 429)
    print("PASS A51 限制重发")
    print("检查 A52 验证码登录", flush=True)
    login = dict(mobile, code=code)
    call("/api/mobile/login", login)
    print("PASS A52 验证码登录")
    print("检查 A53 验证码作废", flush=True)
    call("/api/mobile/login", login, 400)
    print("PASS A53 验证码作废")
    print("检查 A54 订单归属", flush=True)
    assert o["checkout_session_id"] in json.dumps(call("/api/c/orders"))
    print("PASS A54 订单归属")
    print("检查 A55 模拟支付", flush=True)
    call("/api/c/orders/" + oid + "/pay", {"method": "wechat"})
    print("PASS A55 模拟支付")
    print("检查 A56 缺地址拦截", flush=True)
    call("/api/login", {"username": "seller", "password": pw})
    sell = "/api/b/seller/orders/" + oid
    call(sell, {"action": "confirm"}, 409)
    print("PASS A56 缺地址拦截")
    print("检查 A57 补录收货信息", flush=True)
    addr = dict(mobile, recipient="测试客户", address="校内测试地址")
    call("/api/mobile/address/" + oid, addr)
    assert (
        sql("select address from c_order_delivery where order_id=?", (oid,)).fetchone()[
            0
        ]
        == addr["address"]
    )
    print("PASS A57 补录收货信息")
    print("检查 A58 确认接单", flush=True)
    call(sell, {"action": "confirm"})
    print("PASS A58 确认接单")
    print("检查 A59 确认后锁定地址", flush=True)
    call("/api/mobile/address/" + oid, addr, 409)
    print("PASS A59 确认后锁定地址")
    print("检查 A60 备货", flush=True)
    call(sell, {"action": "ready"})
    print("PASS A60 备货")
    print("检查 A61 填写物流", flush=True)
    call(sell, dict(action="ship", carrier="顺丰", tracking_number="SF123456789"))
    assert stock() == [(3,), (1,)]
    print("PASS A61 填写物流")
    print("检查 A62 主动取消", flush=True)
    second = call(create() + "/complete", buyer)["order"]["id"]
    assert stock()[0] == (1,)
    call("/api/b/orders/" + second, {"action": "cancel"})
    assert stock() == [(3,), (1,)]
    print("PASS A62 主动取消")
    print("检查 A63 过期拒付", flush=True)
    third = call(create() + "/complete", buyer)["order"]["id"]
    sql("update ap_orders set expires=0 where order_id=?", (third,))
    call("/api/c/orders/" + third + "/pay", {"method": "wechat"}, 409)
    print("PASS A63 过期拒付")
    print("检查 A64 超时释放", flush=True)
    for _ in range(36):
        if stock() == [(3,), (1,)]:
            break
        time.sleep(1)
    assert (
        stock() == [(3,), (1,)]
        and sql("select status from b_orders where id=?", (third,)).fetchone()[0]
        == "cancelled"
    )
    print("PASS A64 超时释放")
    print("检查 A65 空问题", flush=True)
    chat = "/api/agent/chat"
    call(chat, dict(session_id="test", question=" "), 400)
    print("PASS A65 空问题")
    print("检查 A66 缺会话标识", flush=True)
    call(chat, dict(question="容量？"), 400)
    print("PASS A66 缺会话标识")
    print("检查 A67 商品定位", flush=True)
    call(
        chat,
        dict(session_id="test", question="容量？", context=dict(product_id="999")),
        404,
    )
    print("PASS A67 商品定位")
    print("检查 A68 模型不可用", flush=True)
    assert (
        call(
            chat,
            dict(session_id="test", question="能刻字吗", context=dict(product_id="1")),
            503,
        )["code"]
        == "MODEL_UNAVAILABLE"
        and count() == 3
    )
    print("PASS A68 模型不可用")
    con.close()
    print("PASS 68/68")


with tempfile.TemporaryDirectory() as work:
    db = Path(work) / "shop.db"
    log = Path(work) / "run.log"
    pw = "Test9" + secrets.token_hex(6)
    env = dict(
        os.environ,
        SHOP_DB_PATH=str(db),
        SHOP_PORT=str(port),
        SHOP_HOST="127.0.0.1",
        AGENT_KEY=key,
        SHOP_PUBLIC_URL=url,
        SHOP_INITIAL_PASSWORD=pw,
        DASHSCOPE_API_KEY="",
    )
    with log.open("wb") as f:
        proc = subprocess.Popen(
            ["java", "-Dfile.encoding=UTF-8", "-jar", str(jar)],
            cwd=work,
            env=env,
            stdout=f,
            stderr=f,
        )
        try:
            run()
        finally:
            proc.terminate()
            proc.wait(timeout=10)

const cStatus = {
    placed: '客户下单', unpaid: '待支付', paid: '已支付', refunded: '已退款',
    confirmed: '商家确认', ready: '备货完成', shipped: '已发货', in_transit: '运输中',
    delivered: '已签收', completed: '交易完成', cancelled: '已取消',
    open: '待商家处理', rejected: '已拒绝', refund: '退款', return_refund: '退货退款'
};

async function cAddressPicker() {
    const {addresses} = await api('/api/c/addresses');
    if (!addresses.length) return '<p><a href="#addresses">添加收货地址后结算</a></p>';
    return '<label>配送地址<select id="delivery-address">' + addresses.map(a =>
        '<option value="' + a.id + '">' + esc(a.recipient + ' · ' + a.address) +
        (a.is_default ? '（默认）' : '') + '</option>').join('') + '</select></label>';
}

async function cAddressPage() {
    if (!(await api('/api/a/customer/account')).logged_in) return cLoginView();
    const {addresses} = await api('/api/c/addresses');
    return {
        html: intro('收货地址', '配送订单会保存结算时选中的地址。') +
            '<section class="panel"><h2>添加地址</h2><form id="address-form">' +
            '<label>收件人<input name="recipient" maxlength="60" required></label>' +
            '<label>联系电话<input name="phone" type="tel" maxlength="32" required></label>' +
            '<label>详细地址<textarea name="address" maxlength="300" required></textarea></label>' +
            '<button type="submit">保存地址</button></form></section>' +
            addresses.map(a => '<section class="panel"><h2>' + esc(a.recipient) +
                (a.is_default ? ' · 默认地址' : '') + '</h2><p>' + esc(a.phone + ' · ' + a.address) +
                '</p>' + (a.is_default ? '' : '<button data-default-address="' + a.id + '">设为默认</button>') +
                '</section>').join('') + '<p><a href="#cart">返回购物车</a></p>',
        bind() {
            form('#address-form', async data => { await api('/api/c/addresses', data); toast('地址已保存'); await render(); });
            action('[data-default-address]', async el => {
                await api('/api/c/addresses/' + el.dataset.defaultAddress + '/default', {});
                toast('默认地址已更新'); await render();
            });
        }
    };
}

function cLoginView() {
    return {html: intro('请先登录客户账号', '登录后访问自己的地址、订单和售后。') +
        '<a href="#customer" class="button">客户登录</a>'};
}

function cForm(type, id, fields, label) {
    return '<form data-c-form="' + type + '" data-id="' + id + '">' + fields +
        '<button type="submit">' + label + '</button></form>';
}

function cOrderActions(order, admin) {
    const delivery = order.delivery;
    const base = order.status;
    let html = order.checkout_session_id ? '<p>智能体订单 · '+esc(order.checkout_session_id)+'</p>' : '';
    if(!admin && order.checkout_session_id && base==='placed'){
        html+='<details class="ap-edit" '+(delivery.address?'':'open')+'><summary>'+(delivery.address?'修改订单地址':'请在商家确认前补齐地址')+'</summary>'+cForm('editAddress',order.id,'<label>收件人<input name="recipient" required></label><label>手机<input name="phone" required></label><label>地址<input name="address" required></label>','保存订单地址')+'</details>';
    }
    if (!admin && delivery.payment_status === 'unpaid' && base === 'placed') {
        html += cForm('pay', order.id,
            '<label>演示支付方式<select name="method"><option value="bank_card">银行卡</option>' +
            '<option value="credit_card">信用卡</option><option value="alipay">支付宝</option>' +
            '<option value="wechat">微信支付</option></select></label>', '模拟支付');
    }
    if (admin && delivery.payment_status === 'paid') {
        if (base === 'placed') html += cForm('seller', order.id, '<input type="hidden" name="action" value="confirm">', '商家确认');
        if (base === 'confirmed') html += cForm('seller', order.id, '<input type="hidden" name="action" value="ready">', '登记备货完成');
        if (base === 'ready') html += cForm('seller', order.id,
            '<input type="hidden" name="action" value="ship"><label>承运商<input name="carrier" value="顺丰速运" maxlength="40" required></label>' +
            '<label>运单号<input name="tracking_number" maxlength="60" required></label>', '登记发货');
        if (base === 'shipped') {
            const tracking = delivery.tracking_status;
            if (tracking === 'delivered') {
                html += cForm('seller', order.id, '<input type="hidden" name="action" value="complete">', '登记交易完成');
            } else {
                const next = tracking === 'shipped' ? 'in_transit' : 'delivered';
                html += cForm('tracking', order.id, '<input type="hidden" name="status" value="' + next + '">', '登记' + cStatus[next]);
            }
        }
    }
    const cancellable = ['placed', 'confirmed', 'ready'].includes(base) || (admin && base === 'shipped');
    if (cancellable) {
        const returned = base === 'shipped' ? '<label><input type="checkbox" name="received_return" required> 全部商品已退回</label>' : '';
        html += cForm(admin ? 'seller' : 'cancel', order.id,
            '<input type="hidden" name="action" value="cancel">' + returned, '取消订单');
    }
    return html;
}

async function cOrderPage(admin, params) {
    if (!admin && !(await api('/api/a/customer/account')).logged_in) return cLoginView();
    const page = Number(params.get('page')) || 1;
    const query = new URLSearchParams({page});
    if (admin && params.get('customer')) query.set('customer_id', params.get('customer'));
    const {orders, total} = await api('/api/c/' + (admin ? 'seller/orders' : 'orders') + '?' + query);
    const target=params.get('order');
    if(target)orders.sort((a,b)=>Number(String(b.id)===target)-Number(String(a.id)===target));
    const cards = orders.map(order => {
        const d = order.delivery;
        const status = order.status === 'placed' ? d.payment_status : order.status;
        const details = order.items.map(item => '<li>' + esc(item.product_name) + ' × ' + item.quantity +
            ' · ¥' + money(item.subtotal_cents) + '</li>').join('');
        const afterSales = !admin && order.status === 'completed' ?
            cForm('case', order.id, '<label>订单商品<select name="product_id">' + order.items.map(item =>
                '<option value="' + item.product_id + '">' + esc(item.product_name) + '</option>').join('') +
                '</select></label><label>申请标题<input name="title" maxlength="80" required></label>' +
                '<label>问题描述<textarea name="description" maxlength="1000" required></textarea></label>' +
                '<label>问题照片<input name="picture" type="file" accept="image/png,image/jpeg,image/webp"></label>', '提交售后申请') : '';
        return '<section class="panel"><h2>订单 #' + order.id + ' · ' + cStatus[status] + '</h2><p>' +
            (d.address?esc(d.recipient + ' · ' + d.phone + ' · ' + d.address):'缺少收货地址') + '</p><ul>' + details +
            '</ul><p class="price">¥ ' + money(order.total_cents) + '</p><p>支付：' +
            esc(cStatus[d.payment_status]) + (d.payment_ref ? ' · ' + esc(d.payment_ref) : '') + '</p>' +
            (d.tracking_status ? '<p>物流：' + esc(d.carrier + ' · ' + d.tracking_number + ' · ' + cStatus[d.tracking_status]) + '</p>' : '') +
            cOrderActions(order, admin) + afterSales + '<details><summary>订单记录</summary>' +
            order.events.map(e => '<p>' + esc((cStatus[e.status] || e.status) + ' · ' + e.created_at) + '</p>').join('') +
            '</details></section>';
    }).join('');
    return {
        html: intro(admin ? '配送订单管理' : '我的配送订单', '演示支付和卖家登记物流状态。') +
            (admin ? sellerTabs('trades') : '') + (cards || '<section class="panel">暂无配送订单</section>') +
            pager(total, page, 20, admin ? 'trades' : 'orders', params),
        bind() { if (admin) bindSeller(); cBindForms(); }
    };
}

async function cServicePage(admin, params) {
    if (!admin && !(await api('/api/a/customer/account')).logged_in) return cLoginView();
    const page = Number(params.get('page')) || 1;
    const {cases} = await api('/api/c/' + (admin ? 'seller/' : '') + 'service-cases?page=' + page);
    const cards = cases.slice(0, 20).map(item => '<section class="panel"><h2>' + esc(item.title) + '</h2><p>订单 #' +
        item.order_id + ' · ' + esc(item.product_name) + ' · ' + cStatus[item.status] +
        '</p><p>' + esc(item.description) + '</p>' + (item.image ? '<img src="' + esc(item.image) + '" width="180" alt="售后问题照片">' : '') +
        (item.resolution ? '<p>' + esc(item.resolution) + ' · 演示退款 ¥' + money(item.refund_cents) + '</p>' : '') +
        (admin && item.status === 'open' ? cForm('resolve', item.id,
            '<label>线下协商结果<select name="result"><option value="rejected">拒绝</option>' +
            '<option value="refund">仅退款</option><option value="return_refund">退货退款</option></select></label>' +
            '<label>处理说明<textarea name="resolution" maxlength="500" required></textarea></label>' +
            '<label><input type="checkbox" name="received_return"> 已收回整条订单明细的商品</label>', '登记处理结果') : '') +
        '</section>').join('');
    const path = admin ? 'seller-service' : 'service';
    return {
        html: intro(admin ? '售后处理' : '我的售后', '按订单商品登记线下协商结果。') +
            (admin ? sellerTabs('seller-service') : '') + (cards || '<section class="panel">暂无售后单</section>') +
            (page > 1 ? '<a class="button secondary" href="#' + path + '?page=' + (page - 1) + '">上一页</a> ' : '') +
            (cases.length > 20 ? '<a class="button secondary" href="#' + path + '?page=' + (page + 1) + '">下一页</a>' : ''),
        bind() { if (admin) bindSeller(); cBindForms(); }
    };
}

function cBindForms() {
    document.querySelectorAll('[data-c-form]').forEach((element, index) => {
        element.id = 'c-action-' + index;
        form('#' + element.id, async data => {
            const id = element.dataset.id;
            const type = element.dataset.cForm;
            const routes = {
                editAddress: '/api/mobile/address/'+id,
                pay: '/api/c/orders/' + id + '/pay',
                seller: '/api/b/seller/orders/' + id,
                cancel: '/api/b/orders/' + id,
                tracking: '/api/c/seller/orders/' + id + '/tracking',
                case: '/api/c/orders/' + id + '/service-cases',
                resolve: '/api/c/seller/service-cases/' + id
            };
            if (data.action === 'cancel' && !await confirmAction('确认取消这笔订单？')) return;
            if ('received_return' in data) data.received_return = true;
            if (type === 'case') {
                data.product_id = Number(data.product_id);
                const picture = data.picture;
                delete data.picture;
                if (picture?.size) [data.image] = await readPictures([picture]);
            }
            await api(routes[type], data);
            toast('操作已保存');
            if (type === 'case') location.hash = 'service';
            else await render();
        });
    });
}

document.addEventListener('DOMContentLoaded',()=>{
    const login=document.querySelector('#mobile-access');
    async function submit(mode){
        const info=login.querySelector('output');
        try{
            const result=await api('/api/mobile/'+mode,Object.fromEntries(new FormData(login)));
            info.textContent=result.message;
            if(mode==='login'){login.reset();login.parentElement.open=false;if(location.hash.startsWith('#orders'))await render();else location.hash='orders';}
        }catch(error){info.textContent=error.message}
    }
    login.querySelector('#ask-code').onclick=()=>submit('code');
    login.onsubmit=e=>{e.preventDefault();submit('login')};
});

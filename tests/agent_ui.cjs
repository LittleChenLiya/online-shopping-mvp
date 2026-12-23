// Local integration fixture only. Run via agent_accept.py with AGENT_UI=1.
const {chromium}=require('playwright-core');
const fs=require('node:fs');
const path=require('node:path');
(async()=>{
  const [origin,log,output]=process.argv.slice(2);
  if(!/^http:\/\/127\.0\.0\.1:\d+$/.test(origin)) throw Error('Local only');
  const browser=await chromium.launch({channel:'msedge',headless:true});
  try{
    const page=await browser.newPage({viewport:{width:1440,height:940}});
    page.setDefaultTimeout(7000);
    page.on('pageerror',e=>console.error(e.message));
    await page.goto(origin+'/challenge-c');
    await page.locator('summary').filter({hasText:'手机号登录'}).click();
    const form=page.locator('#mobile-access');
    await form.locator('[name=phone]').fill('13800000002');
    await form.locator('#ask-code').click();
    await form.getByText(/五分钟/).waitFor();
    const otp=fs.readFileSync(log,'utf8').match(/0002\s*·\s*(\d{6})/)[1];
    await form.locator('[name=code]').fill(otp);
    await form.getByText('登录并查看订单').click();
    await page.getByText(/智能体订单 · cs_/).waitFor();
    await page.screenshot({path:path.join(output,'订单回流.png'),fullPage:true});
    const edit=page.locator('[data-c-form=editAddress]');
    for(const [k,v] of Object.entries({recipient:'演示买家',phone:'13800000002',address:'浙江省杭州市 校内测试地址'}))
      await edit.locator('[name='+k+']').fill(v);
    await edit.locator('button').click();
    await page.getByText(/浙江省杭州市 校内测试地址/).waitFor();
    await page.screenshot({path:path.join(output,'地址补录.png'),fullPage:true});
    console.log('PASS Edge mobile login, order visibility, address save');
  }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1})

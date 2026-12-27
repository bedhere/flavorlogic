// Check the actual GLB renderer and the original scroll-driven scene transition.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const sharp=require('sharp');
// A GLB can load successfully while the embedded chocolate texture is blocked.
// Sample the middle of the cookie, away from its rim and the landscape.
async function checkCookie(name,x,y) {
 const {data,info}=await sharp(out+name+'.png').removeAlpha().raw().toBuffer({resolveWithObject:true});
 const size=Math.floor(Math.min(info.width, info.height)*0.1);
 const left=Math.floor(info.width*x)-size, top=Math.floor(info.height*y)-size;
 let gold=0, white=0, chip=0;
 for (let i=top;i<top+size*2;i++) for(let j=left;j<left+size*2;j++) {
   const off=(i*info.width+j)*3, red=data[off],green=data[off+1],blue=data[off+2];
   if (red>140 && red-green>43 && green-blue>18) gold++;
   if (red>235 && green>235 && blue>235) white++;
   if (red<158 && red-green>12 && green<92) chip++;
 }
 const pixels=4*size*size;
 console.log(name,'gold',Math.round(gold/pixels*100)+'%', 'chip',Math.round(chip/pixels*100)+'%', 'white',Math.round(white/pixels*100)+'%');
 assert.ok(gold/pixels>0.42 && white/pixels<0.08 && chip/pixels>0.01, name+' lost its baked texture');
}
const out='.runtime/verification/';
fs.mkdirSync(out,{recursive:true});
(async()=>{
 const url=process.env.FL_LANDING_URL||'http://127.0.0.1:18080/flavorlogic/';
 const b=await chromium.launch({channel:'msedge',headless:true,args:['--enable-unsafe-swiftshader']});
 const p=await b.newPage({viewport:{width:1440,height:900}});
 try{
  const errors=[];
  p.on('console',m=>{if(/(Content Security Policy|couldn.t load texture|Refused to connect|Connecting to .blob:)/i.test(m.text())) {
    errors.push(m.text().slice(0,220)); console.log(m.text().slice(0,220));
  }});
  p.on('pageerror',e=>errors.push(e.message));
  p.on('response',r=>{if(r.status()>=400 && r.status()!==401) errors.push(r.status()+' '+r.url().split('?')[0]);});
  const glb=p.waitForResponse(r=>r.url().includes('/cookie.glb'),{timeout:60000});
  const loaded=await p.goto(url,{waitUntil:'domcontentloaded',timeout:60000});
  console.log(loaded.status(),await p.title());
  const r=await glb;assert.equal(r.status(),200);
  console.log('cookie.glb bytes', (await r.body()).length);
  await p.waitForFunction(()=>document.querySelector('canvas#landing-cookie-canvas')?.width>300);
  await p.waitForTimeout(1800);
  const state=await p.evaluate(()=>({three:window.THREE?.REVISION,canvas:document.getElementById('landing-cookie-canvas').width,fallback:getComputedStyle(document.querySelector('.landing-cookie-fallback')).visibility}));
  console.log(state);
  assert.equal(state.fallback,'hidden');
  await p.screenshot({path:out+'cookie-front.png'});
  await p.evaluate(()=>window.scrollTo(0,document.querySelector('.landing-experience').clientHeight-innerHeight-1));
  await p.waitForTimeout(1550);
  await p.screenshot({path:out+'cookie-back.png'});
  assert.ok(await p.locator('.landing-loop-visible').count());
  async function hero(name) {
    await p.evaluate(()=>window.scrollTo({top:document.getElementById('hero').offsetTop-10,behavior:'instant'}));
    await p.waitForTimeout(350);
    await p.screenshot({path:out+name+'.png'});
  }
  await hero('kitchen-light');
  await p.click('.topbar [data-action="theme"]');
  await hero('kitchen-dark');
  const prompt = await p.inputValue('#landingQuestion');
  await p.click('#switchQuestion');
  assert.notEqual(await p.inputValue('#landingQuestion'),prompt);
  await p.click('.topbar [data-action="theme"]');
  await p.setViewportSize({width:390,height:844});
  await p.evaluate(()=>window.scrollTo(0,0));
  await p.waitForTimeout(1650);
  await p.screenshot({path:out+'cookie-phone.png'});
  await p.evaluate(()=>window.scrollTo(0,document.querySelector('.landing-experience').clientHeight-innerHeight-1));
  await p.waitForTimeout(1700);
  await p.screenshot({path:out+'cookie-phone-back.png'});
  await checkCookie('cookie-phone-back',.54,.4);
  await hero('kitchen-phone');
  assert.ok(await p.locator('.topbar a.text-btn').isVisible());
  assert.equal(await p.locator('iframe').count(),0);
  assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth <= innerWidth + 1));
  const draft='每 100 克柠檬汁含多少糖？';
  await p.fill('#landingQuestion',draft);
  await p.click('#landingAsk button[type=submit]');
  await p.waitForSelector('#loginForm');
  assert.equal(new URL(p.url()).searchParams.get('redirect'),'/modules/assistant/assistant.html?draft=1');
  assert.ok(!decodeURIComponent(p.url()).includes(draft));
  await checkCookie('cookie-front',.66,.47);
  await checkCookie('cookie-back',.52,.39);
  await checkCookie('cookie-phone',.5,.60);
  assert.deepEqual(errors,[]);
  console.log('PASS original 3D cookie landing');
 }finally{await b.close()}
})().catch(e=>{console.error(e.message);process.exitCode=1});
